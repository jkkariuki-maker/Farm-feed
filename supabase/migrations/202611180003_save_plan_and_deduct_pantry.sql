-- Save the formulation and deduct its feed quantities in one database transaction.
create or replace function public.save_feed_plan_and_deduct_stock(
    p_id uuid,
    p_farm_id uuid,
    p_livestock_group_id uuid,
    p_name text,
    p_batch_kg numeric,
    p_protein_pct numeric,
    p_energy_mcal_kg numeric,
    p_fiber_pct numeric,
    p_result_status text,
    p_lines jsonb
)
returns void
language plpgsql
security invoker
set search_path = public
as $$
declare
    required_feed record;
    locked_count integer := 0;
    requested_count integer;
begin
    if not exists (
        select 1 from public.farms
        where id = p_farm_id and owner_id = (select auth.uid())
    ) then
        raise exception 'Farm not found or access denied.';
    end if;

    if p_livestock_group_id is not null and not exists (
        select 1 from public.livestock_groups
        where id = p_livestock_group_id and farm_id = p_farm_id
    ) then
        raise exception 'The selected animal group does not belong to this farm.';
    end if;

    if p_batch_kg <= 0 or jsonb_typeof(p_lines) <> 'array' or jsonb_array_length(p_lines) = 0 then
        raise exception 'A positive batch and at least one feed are required.';
    end if;

    if exists (
        select 1
        from jsonb_array_elements(p_lines) as entry(value)
        where coalesce(entry.value->>'ingredient_id', '') = ''
           or coalesce(entry.value->>'ingredient_name', '') = ''
           or coalesce(entry.value->>'quantity_unit', '') not in ('KG', 'LITRE')
           or coalesce((entry.value->>'quantity_amount')::numeric, 0) <= 0
           or coalesce((entry.value->>'quantity_kg')::numeric, 0) <= 0
    ) then
        raise exception 'Each feed line must have a name and positive quantity.';
    end if;

    if exists (
        select 1
        from jsonb_array_elements(p_lines) as entry(value)
        left join public.ingredients i
            on i.id = (entry.value->>'ingredient_id')::uuid
           and i.farm_id = p_farm_id
        where i.id is null
    ) then
        raise exception 'A feed in this plan is no longer in the farm pantry.';
    end if;

    select count(*) into requested_count
    from (
        select distinct (entry.value->>'ingredient_id')::uuid as ingredient_id
        from jsonb_array_elements(p_lines) as entry(value)
    ) requested;

    for required_feed in
        select i.id, i.name, i.stock_amount, request.amount
        from public.ingredients i
        join (
            select (entry.value->>'ingredient_id')::uuid as ingredient_id,
                   sum((entry.value->>'quantity_amount')::numeric) as amount
            from jsonb_array_elements(p_lines) as entry(value)
            group by 1
        ) request on request.ingredient_id = i.id
        where i.farm_id = p_farm_id
        order by i.id
        for update of i
    loop
        locked_count := locked_count + 1;
        if required_feed.stock_amount < required_feed.amount then
            raise exception 'Not enough % in pantry: have %, need % %.',
                required_feed.name,
                required_feed.stock_amount,
                required_feed.amount,
                (select entry.value->>'quantity_unit'
                 from jsonb_array_elements(p_lines) as entry(value)
                 where (entry.value->>'ingredient_id')::uuid = required_feed.id
                 limit 1);
        end if;
    end loop;

    if locked_count <> requested_count then
        raise exception 'Could not verify every feed in the pantry.';
    end if;

    insert into public.formulations (
        id, farm_id, livestock_group_id, name, batch_kg,
        protein_pct, energy_mcal_kg, fiber_pct, result_status
    ) values (
        p_id, p_farm_id, p_livestock_group_id, p_name, p_batch_kg,
        p_protein_pct, p_energy_mcal_kg, p_fiber_pct, p_result_status
    );

    insert into public.formulation_lines (
        formulation_id, ingredient_id, ingredient_name,
        quantity_kg, quantity_amount, quantity_unit
    )
    select
        p_id,
        (entry.value->>'ingredient_id')::uuid,
        entry.value->>'ingredient_name',
        (entry.value->>'quantity_kg')::numeric,
        (entry.value->>'quantity_amount')::numeric,
        entry.value->>'quantity_unit'
    from jsonb_array_elements(p_lines) as entry(value);

    update public.ingredients i
    set stock_amount = i.stock_amount - request.amount,
        updated_at = now()
    from (
        select (entry.value->>'ingredient_id')::uuid as ingredient_id,
               sum((entry.value->>'quantity_amount')::numeric) as amount
        from jsonb_array_elements(p_lines) as entry(value)
        group by 1
    ) request
    where i.id = request.ingredient_id
      and i.farm_id = p_farm_id;
end;
$$;

revoke all on function public.save_feed_plan_and_deduct_stock(uuid, uuid, uuid, text, numeric, numeric, numeric, numeric, text, jsonb) from public;
grant execute on function public.save_feed_plan_and_deduct_stock(uuid, uuid, uuid, text, numeric, numeric, numeric, numeric, text, jsonb) to authenticated;

notify pgrst, 'reload schema';
