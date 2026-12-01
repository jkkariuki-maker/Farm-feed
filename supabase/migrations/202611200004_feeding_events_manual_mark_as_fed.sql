-- Feature 3: manual feeding events share a group/date/session guard with the
-- existing 15-minute scheduled deduction RPC. Do not run until reviewed.

create table if not exists public.feeding_events (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    livestock_group_id uuid not null references public.livestock_groups(id) on delete cascade,
    feed_date date not null,
    session text not null check (session ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'),
    idempotency_key text not null,
    source text not null check (source in ('MANUAL', 'SCHEDULED')),
    formulation_id uuid references public.formulations(id) on delete set null,
    quantities jsonb not null check (jsonb_typeof(quantities) = 'array' and jsonb_array_length(quantities) > 0),
    created_at timestamptz not null default now(),
    unique (farm_id, idempotency_key)
);

create unique index if not exists feeding_events_group_session_uidx
    on public.feeding_events(farm_id, livestock_group_id, feed_date, session);
create index if not exists feeding_events_farm_date_idx
    on public.feeding_events(farm_id, feed_date desc);

-- Keep request keys after Undo physically removes an event, so a retry of the
-- original request can never deduct stock a second time.
create table if not exists public.feeding_event_requests (
    farm_id uuid not null references public.farms(id) on delete cascade,
    idempotency_key text not null,
    created_at timestamptz not null default now(),
    primary key (farm_id, idempotency_key)
);

alter table public.feeding_events enable row level security;
grant select, insert, update, delete on public.feeding_events to authenticated;
drop policy if exists "Farm owners manage feeding events" on public.feeding_events;
create policy "Farm owners manage feeding events" on public.feeding_events
    for all to authenticated
    using (exists (
        select 1 from public.farms f
        where f.id = feeding_events.farm_id and f.owner_id = (select auth.uid())
    ) and exists (
        select 1 from public.livestock_groups g
        where g.id = feeding_events.livestock_group_id and g.farm_id = feeding_events.farm_id
    ))
    with check (exists (
        select 1 from public.farms f
        where f.id = feeding_events.farm_id and f.owner_id = (select auth.uid())
    ) and exists (
        select 1 from public.livestock_groups g
        where g.id = feeding_events.livestock_group_id and g.farm_id = feeding_events.farm_id
    ));
alter table public.feeding_event_requests enable row level security;
grant select, insert on public.feeding_event_requests to authenticated;
drop policy if exists "Farm owners manage feeding event requests" on public.feeding_event_requests;
create policy "Farm owners manage feeding event requests" on public.feeding_event_requests
    for all to authenticated
    using (exists (
        select 1 from public.farms f
        where f.id = feeding_event_requests.farm_id and f.owner_id = (select auth.uid())
    ))
    with check (exists (
        select 1 from public.farms f
        where f.id = feeding_event_requests.farm_id and f.owner_id = (select auth.uid())
    ));

-- Preserve already-applied scheduled feedings so the first version of this
-- guard cannot allow a manual duplicate for a date/session already deducted.
insert into public.feeding_events(
    farm_id, livestock_group_id, feed_date, session, idempotency_key,
    source, formulation_id, quantities
)
select d.farm_id,
       f.livestock_group_id,
       d.feed_date,
       to_char(f.feeding_time, 'HH24:MI'),
       'scheduled:' || f.id::text || ':' || d.feed_date::text,
       'SCHEDULED',
       f.id,
       q.quantities
from public.daily_feed_deductions d
join public.formulations f on f.id = d.formulation_id
cross join lateral (
    select jsonb_agg(jsonb_build_object(
        'ingredient_id', x.ingredient_id,
        'ingredient_name', x.name,
        'quantity_amount', x.daily_amount,
        'quantity_unit', x.unit_of_measure
    ) order by x.ingredient_id) as quantities
    from (
        select i.id as ingredient_id, i.name, i.unit_of_measure,
               sum(fl.quantity_amount) / greatest(f.program_days, 1) as daily_amount
        from public.formulation_lines fl
        join public.ingredients i on i.id = fl.ingredient_id
        where fl.formulation_id = f.id and fl.ingredient_id is not null
        group by i.id, i.name, i.unit_of_measure
    ) x
) q
where f.livestock_group_id is not null
  and q.quantities is not null
on conflict do nothing;

insert into public.feeding_event_requests(farm_id, idempotency_key)
select farm_id, idempotency_key from public.feeding_events
on conflict do nothing;

create or replace function public.apply_feeding_event(
    p_idempotency_key text,
    p_farm_id uuid,
    p_livestock_group_id uuid,
    p_feed_date date,
    p_session text,
    p_source text,
    p_formulation_id uuid,
    p_quantities jsonb
)
returns jsonb
language plpgsql
security invoker
set search_path = public
as $$
declare
    v_event_id uuid;
    v_item record;
    v_requested_count integer;
    v_found_count integer;
begin
    if p_idempotency_key is null or length(p_idempotency_key) = 0
       or p_source not in ('MANUAL', 'SCHEDULED')
       or p_session !~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' then
        return jsonb_build_object('status', 'INVALID_EVENT', 'message', 'The feeding event is incomplete.');
    end if;
    if p_quantities is null or jsonb_typeof(p_quantities) <> 'array' then
        return jsonb_build_object('status', 'INVALID_EVENT', 'message', 'The feeding event has no feed amounts.');
    end if;
    if jsonb_array_length(p_quantities) = 0 then
        return jsonb_build_object('status', 'INVALID_EVENT', 'message', 'The feeding event has no feed amounts.');
    end if;

    if not exists (
        select 1 from public.farms f
        where f.id = p_farm_id and f.owner_id = (select auth.uid())
    ) or not exists (
        select 1 from public.livestock_groups g
        where g.id = p_livestock_group_id and g.farm_id = p_farm_id
    ) then
        raise exception 'Farm or animal group is not available to this account.';
    end if;

    if exists (
        select 1 from public.feeding_event_requests r
        where r.farm_id = p_farm_id and r.idempotency_key = p_idempotency_key
    ) or exists (
        select 1 from public.feeding_events e
        where e.farm_id = p_farm_id and e.idempotency_key = p_idempotency_key
    ) or exists (
        select 1 from public.feeding_events e
        where e.farm_id = p_farm_id
          and e.livestock_group_id = p_livestock_group_id
          and e.feed_date = p_feed_date
          and e.session = p_session
    ) then
        return jsonb_build_object('status', 'ALREADY_RECORDED');
    end if;

    select count(*) into v_requested_count
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id,
               sum((x.value ->> 'quantity_amount')::numeric) as required
        from jsonb_array_elements(p_quantities) x(value)
        group by (x.value ->> 'ingredient_id')::uuid
    ) requested;
    if exists (
        select 1 from jsonb_array_elements(p_quantities) x(value)
        where (x.value ->> 'ingredient_id') is null
           or (x.value ->> 'quantity_amount') is null
           or (x.value ->> 'quantity_unit') is null
           or (x.value ->> 'quantity_amount')::numeric <= 0
    ) then
        return jsonb_build_object('status', 'INVALID_EVENT', 'message', 'Feed amounts must be positive.');
    end if;

    select count(*) into v_found_count
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id
        from jsonb_array_elements(p_quantities) x(value)
        group by (x.value ->> 'ingredient_id')::uuid
    ) requested
    join public.ingredients i on i.id = requested.ingredient_id and i.farm_id = p_farm_id;
    if v_found_count <> v_requested_count then
        return jsonb_build_object('status', 'MISSING_FEED', 'message', 'A feed in this recipe is no longer in Pantry.');
    end if;

    for v_item in
        select i.id, i.name, i.stock_amount, i.unit_of_measure, requested.required
        from (
            select (x.value ->> 'ingredient_id')::uuid as ingredient_id,
                   sum((x.value ->> 'quantity_amount')::numeric) as required
            from jsonb_array_elements(p_quantities) x(value)
            group by (x.value ->> 'ingredient_id')::uuid
        ) requested
        join public.ingredients i on i.id = requested.ingredient_id and i.farm_id = p_farm_id
        order by i.id
        for update of i
    loop
        if exists (
            select 1 from jsonb_array_elements(p_quantities) x(value)
            where (x.value ->> 'ingredient_id')::uuid = v_item.id
              and (x.value ->> 'quantity_unit') <> v_item.unit_of_measure
        ) then
            return jsonb_build_object('status', 'INVALID_EVENT', 'message', 'A feed unit does not match Pantry.');
        end if;
        if not coalesce((select i.available from public.ingredients i where i.id = v_item.id), false)
           or v_item.stock_amount < v_item.required then
            return jsonb_build_object(
                'status', 'INSUFFICIENT_STOCK', 'feed_name', v_item.name,
                'available', v_item.stock_amount, 'required', v_item.required,
                'unit', v_item.unit_of_measure
            );
        end if;
    end loop;

    insert into public.feeding_event_requests(farm_id, idempotency_key)
    values (p_farm_id, p_idempotency_key)
    on conflict do nothing;
    if not found then
        return jsonb_build_object('status', 'ALREADY_RECORDED');
    end if;

    insert into public.feeding_events(
        farm_id, livestock_group_id, feed_date, session, idempotency_key,
        source, formulation_id, quantities
    ) values (
        p_farm_id, p_livestock_group_id, p_feed_date, p_session, p_idempotency_key,
        p_source, p_formulation_id, p_quantities
    ) on conflict do nothing returning id into v_event_id;
    if v_event_id is null then
        return jsonb_build_object('status', 'ALREADY_RECORDED');
    end if;

    update public.ingredients i
    set stock_amount = i.stock_amount - requested.required,
        updated_at = now()
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id,
               sum((x.value ->> 'quantity_amount')::numeric) as required
        from jsonb_array_elements(p_quantities) x(value)
        group by (x.value ->> 'ingredient_id')::uuid
    ) requested
    where i.id = requested.ingredient_id and i.farm_id = p_farm_id;

    return jsonb_build_object('status', 'APPLIED');
end;
$$;

create or replace function public.mark_feeding_event(
    p_idempotency_key text,
    p_farm_id uuid,
    p_livestock_group_id uuid,
    p_feed_date date,
    p_session text,
    p_quantities jsonb
)
returns jsonb
language sql
security invoker
set search_path = public
as $$
    select public.apply_feeding_event(
        p_idempotency_key, p_farm_id, p_livestock_group_id, p_feed_date,
        p_session, 'MANUAL', null, p_quantities
    );
$$;

create or replace function public.undo_feeding_event(p_idempotency_key text, p_farm_id uuid)
returns jsonb
language plpgsql
security invoker
set search_path = public
as $$
declare
    v_quantities jsonb;
    v_item record;
    v_expected integer;
    v_found integer;
    v_rows integer;
begin
    if not exists (
        select 1 from public.farms f
        where f.id = p_farm_id and f.owner_id = (select auth.uid())
    ) then raise exception 'Farm is not available to this account.'; end if;

    select e.quantities into v_quantities
    from public.feeding_events e
    where e.farm_id = p_farm_id and e.idempotency_key = p_idempotency_key
      and e.source = 'MANUAL';
    if v_quantities is null then return jsonb_build_object('restored', false); end if;

    select count(*) into v_expected
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id
        from jsonb_array_elements(v_quantities) x(value) group by 1
    ) requested;
    select count(*) into v_found
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id
        from jsonb_array_elements(v_quantities) x(value) group by 1
    ) requested
    join public.ingredients i on i.id = requested.ingredient_id and i.farm_id = p_farm_id;
    if v_expected <> v_found then raise exception 'A feed from this event was removed; the stock cannot be restored automatically.'; end if;

    for v_item in
        select i.id
        from public.ingredients i
        join (
            select (x.value ->> 'ingredient_id')::uuid as ingredient_id
            from jsonb_array_elements(v_quantities) x(value) group by 1
        ) requested on requested.ingredient_id = i.id
        where i.farm_id = p_farm_id
        order by i.id
        for update of i
    loop null; end loop;

    delete from public.feeding_events e
    where e.farm_id = p_farm_id and e.idempotency_key = p_idempotency_key
      and e.source = 'MANUAL';
    get diagnostics v_rows = row_count;
    if v_rows = 0 then return jsonb_build_object('restored', false); end if;

    update public.ingredients i
    set stock_amount = i.stock_amount + requested.quantity_amount,
        updated_at = now()
    from (
        select (x.value ->> 'ingredient_id')::uuid as ingredient_id,
               sum((x.value ->> 'quantity_amount')::numeric) as quantity_amount
        from jsonb_array_elements(v_quantities) x(value)
        group by (x.value ->> 'ingredient_id')::uuid
    ) requested
    where i.id = requested.ingredient_id and i.farm_id = p_farm_id;
    return jsonb_build_object('restored', true);
end;
$$;

-- Reuse the same transaction and unique group/date/session key from the
-- existing 15-minute WorkManager RPC. It still deducts each program's daily share.
create or replace function public.deduct_due_daily_feed_programs()
returns void
language plpgsql
security invoker
set search_path = public
as $$
declare
    v_farm_id uuid;
    v_today date := (now() at time zone 'Africa/Nairobi')::date;
    v_now time := (now() at time zone 'Africa/Nairobi')::time;
    v_program record;
    v_feed_date date;
    v_event jsonb;
    v_quantities jsonb;
begin
    select id into v_farm_id from public.farms
    where owner_id = (select auth.uid()) order by created_at limit 1;
    if v_farm_id is null then return; end if;

    for v_program in
        select f.id, f.farm_id, f.livestock_group_id, f.program_days,
               f.remaining_days, f.start_date, f.feeding_time
        from public.formulations f
        where f.farm_id = v_farm_id
          and f.program_status = 'ACTIVE'
          and f.livestock_group_id is not null
        order by f.id
        for update of f
    loop
        for v_feed_date in
            select feed_day::date
            from generate_series(
                v_program.start_date::timestamp,
                least(v_today, v_program.start_date + (v_program.remaining_days - 1))::timestamp,
                interval '1 day'
            ) as dates(feed_day)
            where (feed_day::date < v_today or v_program.feeding_time <= v_now)
              and not exists (
                  select 1 from public.daily_feed_deductions d
                  where d.formulation_id = v_program.id and d.feed_date = feed_day::date
              )
            order by feed_day
        loop
            select jsonb_agg(jsonb_build_object(
                'ingredient_id', q.ingredient_id,
                'ingredient_name', q.name,
                'quantity_amount', q.daily_amount,
                'quantity_unit', q.unit_of_measure
            ) order by q.ingredient_id) into v_quantities
            from (
                select i.id as ingredient_id, i.name, i.unit_of_measure,
                       sum(fl.quantity_amount) / greatest(v_program.program_days, 1) as daily_amount
                from public.formulation_lines fl
                join public.ingredients i on i.id = fl.ingredient_id
                where fl.formulation_id = v_program.id and fl.ingredient_id is not null
                group by i.id, i.name, i.unit_of_measure
            ) q;

            v_event := public.apply_feeding_event(
                'scheduled:' || v_program.id::text || ':' || v_feed_date::text,
                v_farm_id,
                v_program.livestock_group_id,
                v_feed_date,
                to_char(v_program.feeding_time, 'HH24:MI'),
                'SCHEDULED',
                v_program.id,
                coalesce(v_quantities, '[]'::jsonb)
            );

            if v_event ->> 'status' in ('INSUFFICIENT_STOCK', 'MISSING_FEED', 'INVALID_EVENT') then
                update public.formulations
                set program_status = 'PAUSED_LOW_STOCK',
                    pause_reason = case
                        when v_event ->> 'status' = 'INSUFFICIENT_STOCK'
                        then 'Not enough ' || coalesce(v_event ->> 'feed_name', 'feed') || ' in the pantry for the scheduled daily amount.'
                        else coalesce(v_event ->> 'message', 'A feed in this program is unavailable.')
                    end
                where id = v_program.id;
                exit;
            end if;

            -- APPLIED deducts now; ALREADY_RECORDED means a manual or another
            -- scheduled event already covered this exact group/date/session.
            insert into public.daily_feed_deductions(farm_id, formulation_id, feed_date)
            values (v_farm_id, v_program.id, v_feed_date)
            on conflict (formulation_id, feed_date) do nothing;
            update public.formulations
            set remaining_days = greatest(0, remaining_days - 1)
            where id = v_program.id;
        end loop;

        if exists (select 1 from public.formulations where id = v_program.id and program_status = 'ACTIVE')
           and exists (select 1 from public.formulations where id = v_program.id and remaining_days = 0) then
            update public.formulations set program_status = 'COMPLETED', pause_reason = '' where id = v_program.id;
        end if;
    end loop;
end;
$$;

revoke all on function public.apply_feeding_event(text, uuid, uuid, date, text, text, uuid, jsonb) from public;
grant execute on function public.apply_feeding_event(text, uuid, uuid, date, text, text, uuid, jsonb) to authenticated;
revoke all on function public.mark_feeding_event(text, uuid, uuid, date, text, jsonb) from public;
grant execute on function public.mark_feeding_event(text, uuid, uuid, date, text, jsonb) to authenticated;
revoke all on function public.undo_feeding_event(text, uuid) from public;
grant execute on function public.undo_feeding_event(text, uuid) to authenticated;
revoke all on function public.deduct_due_daily_feed_programs() from public;
grant execute on function public.deduct_due_daily_feed_programs() to authenticated;

notify pgrst, 'reload schema';
