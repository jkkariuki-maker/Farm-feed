-- Save feed mixes as daily programs and deduct their daily share on schedule.
-- Apply after 202611180003_save_plan_and_deduct_pantry.sql.

alter table public.formulations
    add column if not exists program_days integer not null default 1,
    add column if not exists remaining_days integer not null default 0,
    add column if not exists feeding_time time not null default time '06:00',
    add column if not exists start_date date not null default current_date,
    add column if not exists program_status text not null default 'PAUSED',
    add column if not exists pause_reason text not null default '';

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'formu```lations_program_days_check') then
        alter table public.formulations add constraint formulations_program_days_check
            check (program_days between 1 and 90);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'formulations_program_status_check') then
        alter table public.formulations add constraint formulations_program_status_check
            check (program_status in ('ACTIVE', 'PAUSED', 'PAUSED_LOW_STOCK', 'PAUSED_ANIMAL_DELETED', 'COMPLETED'));
    end if;
    if not exists (select 1 from pg_constraint where conname = 'formulations_remaining_days_check') then
        alter table public.formulations add constraint formulations_remaining_days_check
            check (remaining_days between 0 and 90);
    end if;
end $$;

create table if not exists public.daily_feed_deductions (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    formulation_id uuid not null references public.formulations(id) on delete cascade,
    feed_date date not null,
    deducted_at timestamptz not null default now(),
    unique (formulation_id, feed_date)
);

create index if not exists daily_feed_deductions_farm_date_idx
    on public.daily_feed_deductions(farm_id, feed_date desc);

alter table public.daily_feed_deductions enable row level security;
grant select, insert on public.daily_feed_deductions to authenticated;
drop policy if exists "Farm owners manage daily feed deductions" on public.daily_feed_deductions;
create policy "Farm owners manage daily feed deductions" on public.daily_feed_deductions
    for all to authenticated
    using (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())));

create or replace function public.save_feed_program(
    p_id uuid,
    p_farm_id uuid,
    p_livestock_group_id uuid,
    p_name text,
    p_batch_kg numeric,
    p_protein_pct numeric,
    p_energy_mcal_kg numeric,
    p_fiber_pct numeric,
    p_result_status text,
    p_program_days integer,
    p_feeding_time time,
    p_start_date date,
    p_lines jsonb
)
returns void
language plpgsql
security invoker
set search_path = public
as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    if p_livestock_group_id is null or not exists (
        select 1 from public.livestock_groups where id = p_livestock_group_id and farm_id = p_farm_id
    ) then
        raise exception 'Select an animal group from this farm before saving a daily program.';
    end if;
    if p_program_days not between 1 and 90 or p_start_date is null or p_feeding_time is null then
        raise exception 'Program duration, start date, and feeding time are required.';
    end if;
    if p_batch_kg <= 0 or jsonb_typeof(p_lines) <> 'array' or jsonb_array_length(p_lines) = 0 then
        raise exception 'A positive batch and at least one feed are required.';
    end if;
    if exists (
        select 1 from jsonb_array_elements(p_lines) as entry(value)
        where coalesce(entry.value->>'ingredient_id', '') = ''
           or coalesce(entry.value->>'ingredient_name', '') = ''
           or coalesce(entry.value->>'quantity_unit', '') not in ('KG', 'LITRE')
           or coalesce((entry.value->>'quantity_amount')::numeric, 0) <= 0
           or coalesce((entry.value->>'quantity_kg')::numeric, 0) <= 0
    ) then
        raise exception 'Each feed line must have a name and positive quantity.';
    end if;
    if abs((
        select coalesce(sum((entry.value->>'quantity_kg')::numeric), 0)
        from jsonb_array_elements(p_lines) as entry(value)
    ) - p_batch_kg) > 0.05 then
        raise exception 'Ingredient masses must add up to the saved batch size.';
    end if;
    if exists (
        select 1 from jsonb_array_elements(p_lines) as entry(value)
        left join public.ingredients i on i.id = (entry.value->>'ingredient_id')::uuid and i.farm_id = p_farm_id
        where i.id is null
    ) then
        raise exception 'A feed in this program is no longer in the farm pantry.';
    end if;

    insert into public.formulations (
        id, farm_id, livestock_group_id, name, batch_kg,
        protein_pct, energy_mcal_kg, fiber_pct, result_status,
        program_days, remaining_days, feeding_time, start_date, program_status, pause_reason
    ) values (
        p_id, p_farm_id, p_livestock_group_id, p_name, p_batch_kg,
        p_protein_pct, p_energy_mcal_kg, p_fiber_pct, p_result_status,
        p_program_days, p_program_days, p_feeding_time, p_start_date, 'ACTIVE', ''
    );

    insert into public.formulation_lines (
        formulation_id, ingredient_id, ingredient_name,
        quantity_kg, quantity_amount, quantity_unit
    )
    select p_id,
           (entry.value->>'ingredient_id')::uuid,
           entry.value->>'ingredient_name',
           (entry.value->>'quantity_kg')::numeric,
           (entry.value->>'quantity_amount')::numeric,
           entry.value->>'quantity_unit'
    from jsonb_array_elements(p_lines) as entry(value);
end;
$$;

create or replace function public.delete_livestock_group(p_group_id uuid, p_farm_id uuid)
returns void
language plpgsql
security invoker
set search_path = public
as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    update public.formulations
    set program_status = 'PAUSED_ANIMAL_DELETED',
        pause_reason = 'The linked animal group was deleted.'
    where farm_id = p_farm_id and livestock_group_id = p_group_id;
    delete from public.livestock_groups where id = p_group_id and farm_id = p_farm_id;
end;
$$;

create or replace function public.resume_low_stock_feed_program(p_formulation_id uuid, p_farm_id uuid)
returns void
language plpgsql
security invoker
set search_path = public
as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    update public.formulations
    set program_status = 'ACTIVE',
        start_date = (now() at time zone 'Africa/Nairobi')::date + 1,
        pause_reason = ''
    where id = p_formulation_id
      and farm_id = p_farm_id
      and program_status in ('PAUSED_LOW_STOCK', 'PAUSED')
      and livestock_group_id is not null
      and remaining_days > 0;
    if not found then raise exception 'This feed program cannot be resumed.'; end if;
end;
$$;

create or replace function public.pause_daily_feed_program(p_formulation_id uuid, p_farm_id uuid)
returns void
language plpgsql
security invoker
set search_path = public
as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    update public.formulations
    set program_status = 'PAUSED',
        start_date = (now() at time zone 'Africa/Nairobi')::date + 1,
        pause_reason = 'Paused by farmer.'
    where id = p_formulation_id
      and farm_id = p_farm_id
      and program_status = 'ACTIVE';
    if not found then raise exception 'This feed program cannot be paused.'; end if;
end;
$$;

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
    v_shortage text;
begin
    select id into v_farm_id from public.farms where owner_id = (select auth.uid()) order by created_at limit 1;
    if v_farm_id is null then return; end if;

    for v_program in
        select f.id, f.farm_id, f.program_days, f.remaining_days, f.start_date, f.feeding_time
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
                  select 1 from public.daily_feed_deductions x
                  where x.formulation_id = v_program.id and x.feed_date = feed_day::date
              )
            order by feed_day
        loop
            v_shortage := null;
            for v_shortage in
                select i.name
                from public.ingredients i
                join (
                    select fl.ingredient_id, sum(fl.quantity_amount) / v_program.program_days as daily_amount
                    from public.formulation_lines fl
                    where fl.formulation_id = v_program.id and fl.ingredient_id is not null
                    group by fl.ingredient_id
                ) required on required.ingredient_id = i.id
                where i.farm_id = v_farm_id and i.stock_amount < required.daily_amount
                order by i.id
                limit 1
                for update of i
            loop
                update public.formulations
                set program_status = 'PAUSED_LOW_STOCK',
                    pause_reason = 'Not enough ' || v_shortage || ' in the pantry for the scheduled daily amount.'
                where id = v_program.id;
            end loop;
            if v_shortage is not null then exit; end if;

            perform 1 from public.ingredients i
            join (
                select fl.ingredient_id
                from public.formulation_lines fl
                where fl.formulation_id = v_program.id and fl.ingredient_id is not null
                group by fl.ingredient_id
            ) used on used.ingredient_id = i.id
            where i.farm_id = v_farm_id
            order by i.id
            for update of i;

            insert into public.daily_feed_deductions(farm_id, formulation_id, feed_date)
            values (v_farm_id, v_program.id, v_feed_date)
            on conflict (formulation_id, feed_date) do nothing;

            update public.ingredients i
            set stock_amount = i.stock_amount - required.daily_amount,
                updated_at = now()
            from (
                select fl.ingredient_id, sum(fl.quantity_amount) / v_program.program_days as daily_amount
                from public.formulation_lines fl
                where fl.formulation_id = v_program.id and fl.ingredient_id is not null
                group by fl.ingredient_id
            ) required
            where i.id = required.ingredient_id and i.farm_id = v_farm_id;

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

revoke all on function public.save_feed_program(uuid, uuid, uuid, text, numeric, numeric, numeric, numeric, text, integer, time, date, jsonb) from public;
grant execute on function public.save_feed_program(uuid, uuid, uuid, text, numeric, numeric, numeric, numeric, text, integer, time, date, jsonb) to authenticated;
revoke all on function public.delete_livestock_group(uuid, uuid) from public;
grant execute on function public.delete_livestock_group(uuid, uuid) to authenticated;
revoke all on function public.resume_low_stock_feed_program(uuid, uuid) from public;
grant execute on function public.resume_low_stock_feed_program(uuid, uuid) to authenticated;
revoke all on function public.pause_daily_feed_program(uuid, uuid) from public;
grant execute on function public.pause_daily_feed_program(uuid, uuid) to authenticated;
revoke all on function public.deduct_due_daily_feed_programs() from public;
grant execute on function public.deduct_due_daily_feed_programs() to authenticated;
revoke all on function public.save_feed_plan_and_deduct_stock(uuid, uuid, uuid, text, numeric, numeric, numeric, numeric, text, jsonb) from authenticated;

notify pgrst, 'reload schema';
