-- Daily feeding amounts are explicit as-fed kg per animal, never inferred from batch / program days.
-- Apply after 202611200004_feeding_events_manual_mark_as_fed.sql. Do not run until reviewed.

alter table public.formulations
    add column if not exists mix_per_cow_kg numeric(10,3),
    add column if not exists feedings_per_day smallint not null default 1,
    add column if not exists head_count_at_save integer;

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'formulations_mix_per_cow_positive_check') then
        alter table public.formulations add constraint formulations_mix_per_cow_positive_check
            check (mix_per_cow_kg is null or mix_per_cow_kg > 0);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'formulations_feedings_per_day_check') then
        alter table public.formulations add constraint formulations_feedings_per_day_check
            check (feedings_per_day between 1 and 3);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'formulations_head_count_at_save_check') then
        alter table public.formulations add constraint formulations_head_count_at_save_check
            check (head_count_at_save is null or head_count_at_save > 0);
    end if;
end $$;

-- Legacy rows did not record kg per animal. Pause rather than guess a feeding amount.
update public.formulations
set program_status = 'PAUSED',
    pause_reason = 'Daily amount per animal is missing. Enter it in the feeding sheet before resuming.'
where program_status = 'ACTIVE' and mix_per_cow_kg is null;

-- A mismatch above normal storage rounding cannot be represented as a valid feeding sheet.
update public.formulations f
set program_status = case when f.program_status = 'ACTIVE' then 'PAUSED' else f.program_status end,
    pause_reason = 'Saved recipe totals ' || coalesce(x.recipe_kg, 0)::text || ' kg, but batch says ' || f.batch_kg::text || ' kg. Recreate this plan; amounts were not guessed.'
from (
    select formulation_id, sum(quantity_kg) as recipe_kg
    from public.formulation_lines group by formulation_id
) x
where x.formulation_id = f.id and abs(x.recipe_kg - f.batch_kg) > 0.05;

create or replace function public.save_daily_feed_program(
    p_id uuid, p_farm_id uuid, p_livestock_group_id uuid, p_name text,
    p_batch_kg numeric, p_protein_pct numeric, p_energy_mcal_kg numeric,
    p_fiber_pct numeric, p_result_status text, p_program_days integer,
    p_mix_per_cow_kg numeric, p_feedings_per_day smallint, p_head_count_at_save integer,
    p_feeding_time time, p_start_date date, p_lines jsonb
)
returns void language plpgsql security invoker set search_path = public as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    if p_livestock_group_id is null or not exists (
        select 1 from public.livestock_groups where id = p_livestock_group_id and farm_id = p_farm_id
          and head_count = p_head_count_at_save and head_count > 0
    ) then raise exception 'Select a current animal group with a valid animal count.'; end if;
    if p_mix_per_cow_kg is null or p_mix_per_cow_kg <= 0 then raise exception 'Enter kg per animal per day.'; end if;
    if p_feedings_per_day not between 1 and 3 then raise exception 'Choose 1, 2, or 3 feedings per day.'; end if;
    if p_program_days not between 1 and 90 or p_start_date is null or p_feeding_time is null then
        raise exception 'Program duration, start date, and feeding time are required.';
    end if;
    if p_batch_kg <= 0 or jsonb_typeof(p_lines) <> 'array' or jsonb_array_length(p_lines) = 0 then
        raise exception 'A positive batch and at least one feed are required.';
    end if;
    if exists (select 1 from jsonb_array_elements(p_lines) e(value)
        where coalesce(e.value->>'ingredient_id','') = ''
           or coalesce(e.value->>'ingredient_name','') = ''
           or coalesce(e.value->>'quantity_unit','') not in ('KG','LITRE')
           or coalesce((e.value->>'quantity_amount')::numeric,0) <= 0
           or coalesce((e.value->>'quantity_kg')::numeric,0) <= 0) then
        raise exception 'Each feed line must have a name and positive quantity.';
    end if;
    if abs((select coalesce(sum((e.value->>'quantity_kg')::numeric),0) from jsonb_array_elements(p_lines) e(value)) - p_batch_kg) > 0.05 then
        raise exception 'Ingredient masses must add up to the saved batch size.';
    end if;
    if exists (select 1 from jsonb_array_elements(p_lines) e(value)
        left join public.ingredients i on i.id = (e.value->>'ingredient_id')::uuid and i.farm_id = p_farm_id
        where i.id is null) then raise exception 'A feed in this plan is no longer in the farm pantry.'; end if;

    insert into public.formulations (
        id, farm_id, livestock_group_id, name, batch_kg, protein_pct, energy_mcal_kg,
        fiber_pct, result_status, program_days, remaining_days, feeding_time, start_date,
        program_status, pause_reason, mix_per_cow_kg, feedings_per_day, head_count_at_save
    ) values (
        p_id, p_farm_id, p_livestock_group_id, p_name, p_batch_kg, p_protein_pct, p_energy_mcal_kg,
        p_fiber_pct, p_result_status, p_program_days, p_program_days, p_feeding_time, p_start_date,
        'ACTIVE', '', p_mix_per_cow_kg, p_feedings_per_day, p_head_count_at_save
    );
    insert into public.formulation_lines (formulation_id, ingredient_id, ingredient_name, quantity_kg, quantity_amount, quantity_unit)
    select p_id, (e.value->>'ingredient_id')::uuid, e.value->>'ingredient_name',
        (e.value->>'quantity_kg')::numeric, (e.value->>'quantity_amount')::numeric, e.value->>'quantity_unit'
    from jsonb_array_elements(p_lines) e(value);
end; $$;

create or replace function public.update_daily_feed_program_settings(
    p_formulation_id uuid, p_farm_id uuid, p_mix_per_cow_kg numeric,
    p_feedings_per_day smallint, p_head_count_at_save integer
)
returns void language plpgsql security invoker set search_path = public as $$
begin
    if not exists (select 1 from public.farms where id = p_farm_id and owner_id = (select auth.uid())) then
        raise exception 'Farm not found or access denied.';
    end if;
    if p_mix_per_cow_kg is null or p_mix_per_cow_kg <= 0 or p_feedings_per_day not between 1 and 3 or p_head_count_at_save <= 0 then
        raise exception 'Enter a positive per-animal amount, current animal count, and 1 to 3 feedings.';
    end if;
    update public.formulations f
    set mix_per_cow_kg = p_mix_per_cow_kg,
        feedings_per_day = p_feedings_per_day,
        head_count_at_save = p_head_count_at_save,
        pause_reason = case when f.pause_reason like 'Daily amount per animal is missing.%' then '' else f.pause_reason end
    from public.livestock_groups g
    where f.id = p_formulation_id and f.farm_id = p_farm_id
      and g.id = f.livestock_group_id and g.farm_id = p_farm_id and g.head_count = p_head_count_at_save;
    if not found then raise exception 'The selected animal group changed. Refresh the feeding sheet and try again.'; end if;
end; $$;

-- Preserve the existing event transaction/idempotency path, but calculate recipe shares per
-- current animal count and explicit kg/head/day. Program days only set plan duration.
create or replace function public.deduct_due_daily_feed_programs()
returns void language plpgsql security invoker set search_path = public as $$
declare
    v_farm_id uuid;
    v_today date := (now() at time zone 'Africa/Nairobi')::date;
    v_now time := (now() at time zone 'Africa/Nairobi')::time;
    v_program record;
    v_feed_date date;
    v_event jsonb;
    v_quantities jsonb;
    v_recipe_kg numeric;
begin
    select id into v_farm_id from public.farms
    where owner_id = (select auth.uid()) order by created_at limit 1;
    if v_farm_id is null then return; end if;

    for v_program in
        select f.id, f.farm_id, f.livestock_group_id, f.program_days, f.remaining_days,
               f.start_date, f.feeding_time, f.batch_kg, f.mix_per_cow_kg,
               g.head_count
        from public.formulations f
        join public.livestock_groups g on g.id = f.livestock_group_id and g.farm_id = f.farm_id
        where f.farm_id = v_farm_id and f.program_status = 'ACTIVE'
        order by f.id for update of f
    loop
        select coalesce(sum(quantity_kg),0) into v_recipe_kg
        from public.formulation_lines where formulation_id = v_program.id;
        if v_program.mix_per_cow_kg is null or v_program.mix_per_cow_kg <= 0 or v_program.head_count <= 0 then
            update public.formulations set program_status='PAUSED', pause_reason='Daily amount or animal count is missing. Update the feeding sheet before resuming.' where id=v_program.id;
            continue;
        end if;
        if v_recipe_kg <= 0 or abs(v_recipe_kg - v_program.batch_kg) > 0.05 then
            update public.formulations set program_status='PAUSED', pause_reason='Saved recipe does not match its batch total. Recreate this plan before resuming.' where id=v_program.id;
            continue;
        end if;

        for v_feed_date in
            select feed_day::date from generate_series(
                v_program.start_date::timestamp,
                least(v_today, v_program.start_date + (v_program.remaining_days - 1))::timestamp,
                interval '1 day'
            ) as dates(feed_day)
            where (feed_day::date < v_today or v_program.feeding_time <= v_now)
              and not exists (select 1 from public.daily_feed_deductions d where d.formulation_id=v_program.id and d.feed_date=feed_day::date)
            order by feed_day
        loop
            select jsonb_agg(jsonb_build_object(
                'ingredient_id', q.ingredient_id, 'ingredient_name', q.name,
                'quantity_amount', q.daily_amount, 'quantity_unit', q.unit_of_measure
            ) order by q.ingredient_id) into v_quantities
            from (
                select i.id as ingredient_id, i.name, i.unit_of_measure,
                    case when i.unit_of_measure = 'LITRE'
                         then sum(fl.quantity_kg) / v_recipe_kg * v_program.head_count * v_program.mix_per_cow_kg / nullif(i.density_kg_per_litre,0)
                         else sum(fl.quantity_kg) / v_recipe_kg * v_program.head_count * v_program.mix_per_cow_kg
                    end as daily_amount
                from public.formulation_lines fl
                join public.ingredients i on i.id=fl.ingredient_id and i.farm_id=v_farm_id
                where fl.formulation_id=v_program.id
                group by i.id, i.name, i.unit_of_measure, i.density_kg_per_litre
            ) q;

            v_event := public.apply_feeding_event(
                'scheduled:' || v_program.id::text || ':' || v_feed_date::text,
                v_farm_id, v_program.livestock_group_id, v_feed_date,
                to_char(v_program.feeding_time, 'HH24:MI'), 'SCHEDULED', v_program.id,
                coalesce(v_quantities, '[]'::jsonb)
            );
            if v_event ->> 'status' in ('INSUFFICIENT_STOCK','MISSING_FEED','INVALID_EVENT') then
                update public.formulations set program_status='PAUSED_LOW_STOCK',
                    pause_reason=case when v_event->>'status'='INSUFFICIENT_STOCK'
                        then 'Not enough '||coalesce(v_event->>'feed_name','feed')||' for this group daily amount.'
                        else coalesce(v_event->>'message','A feed in this plan is unavailable.') end
                where id=v_program.id;
                exit;
            end if;
            insert into public.daily_feed_deductions(farm_id,formulation_id,feed_date)
            values(v_farm_id,v_program.id,v_feed_date) on conflict(formulation_id,feed_date) do nothing;
            update public.formulations set remaining_days=greatest(0,remaining_days-1) where id=v_program.id;
        end loop;
        if exists(select 1 from public.formulations where id=v_program.id and program_status='ACTIVE' and remaining_days=0) then
            update public.formulations set program_status='COMPLETED',pause_reason='' where id=v_program.id;
        end if;
    end loop;
end; $$;

revoke all on function public.save_daily_feed_program(uuid,uuid,uuid,text,numeric,numeric,numeric,numeric,text,integer,numeric,smallint,integer,time,date,jsonb) from public;
grant execute on function public.save_daily_feed_program(uuid,uuid,uuid,text,numeric,numeric,numeric,numeric,text,integer,numeric,smallint,integer,time,date,jsonb) to authenticated;
revoke all on function public.update_daily_feed_program_settings(uuid,uuid,numeric,smallint,integer) from public;
grant execute on function public.update_daily_feed_program_settings(uuid,uuid,numeric,smallint,integer) to authenticated;
revoke all on function public.deduct_due_daily_feed_programs() from public;
grant execute on function public.deduct_due_daily_feed_programs() to authenticated;

notify pgrst, 'reload schema';
