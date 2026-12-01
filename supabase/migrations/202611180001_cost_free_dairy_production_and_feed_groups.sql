-- Remove feed-cost storage, add feed audience tags, and dated dairy production records.
-- Apply after 202611110001_pantry_units_and_kenya_feed_catalog.sql.

-- This app no longer records or displays prices or feed costs.
alter table public.ingredients
    drop column if exists price_per_kg,
    drop column if exists price_per_unit,
    drop column if exists package_price_kes,
    drop column if exists package_quantity;
alter table public.farms drop column if exists currency_code;
alter table public.formulations
    drop column if exists total_cost,
    drop column if exists cost_per_kg;
alter table public.formulation_lines
    drop column if exists unit_price,
    drop column if exists line_cost;

alter table public.feed_catalog
    add column if not exists feed_audiences text[] not null default array['GENERAL']::text[];
alter table public.ingredients
    add column if not exists feed_audiences text[] not null default array['GENERAL']::text[];

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'feed_catalog_audiences_check') then
        alter table public.feed_catalog add constraint feed_catalog_audiences_check
            check (cardinality(feed_audiences) > 0 and feed_audiences <@ array['DAIRY_COWS','BEEF_COWS','CALVES','GENERAL']::text[]);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'ingredients_feed_audiences_check') then
        alter table public.ingredients add constraint ingredients_feed_audiences_check
            check (cardinality(feed_audiences) > 0 and feed_audiences <@ array['DAIRY_COWS','BEEF_COWS','CALVES','GENERAL']::text[]);
    end if;
end $$;

update public.feed_catalog
set feed_audiences = case
    when id in ('catalog-dairy-meal','catalog-high-protein-dairy-meal') then array['DAIRY_COWS']::text[]
    when id = 'catalog-beef-meal' then array['BEEF_COWS']::text[]
    else array['GENERAL']::text[]
end;

-- Tag existing farm pantry copies of the common category-specific feeds too.
update public.ingredients
set feed_audiences = case
    when lower(trim(name)) in ('dairy meal','high-protein dairy meal','ordinary dairy meal') then array['DAIRY_COWS']::text[]
    when lower(trim(name)) in ('beef meal','beef / cattle finisher meal','cattle finisher meal') then array['BEEF_COWS']::text[]
    when lower(trim(name)) in ('calf starter meal','calf milk replacer powder') then array['CALVES']::text[]
    else array['GENERAL']::text[]
end;

-- Species-specific poultry and pig feeds are not part of the requested cattle feed library.
update public.feed_catalog set enabled = false
where id in ('catalog-chick-mash','catalog-growers-mash','catalog-layers-mash','catalog-broiler-starter','catalog-broiler-finisher','catalog-pig-starter','catalog-pig-grower','catalog-pig-finisher');

insert into public.feed_catalog
    (id, name, category, protein_pct, energy_mcal_kg, fiber_pct, unit_of_measure, density_kg_per_litre, source_note, feed_audiences)
values
    ('catalog-calf-starter', 'Calf starter meal', 'Calf feeds', 0, 0, 0, 'KG', null, 'Enter nutrient values from the calf starter label before using this feed in estimates.', array['CALVES']::text[]),
    ('catalog-calf-milk-replacer', 'Calf milk replacer powder', 'Calf feeds', 0, 0, 0, 'KG', null, 'Enter nutrient values from the product label before using this feed in estimates.', array['CALVES']::text[])
on conflict (id) do update set
    name = excluded.name,
    category = excluded.category,
    protein_pct = excluded.protein_pct,
    energy_mcal_kg = excluded.energy_mcal_kg,
    fiber_pct = excluded.fiber_pct,
    unit_of_measure = excluded.unit_of_measure,
    density_kg_per_litre = excluded.density_kg_per_litre,
    source_note = excluded.source_note,
    feed_audiences = excluded.feed_audiences,
    enabled = true;

grant select on public.feed_catalog to anon, authenticated;
grant select, insert, update, delete on public.ingredients to authenticated;

create table if not exists public.milk_production_records (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    livestock_group_id uuid not null references public.livestock_groups(id) on delete cascade,
    record_date date not null,
    total_litres numeric(10,2) not null check (total_litres >= 0),
    cows_milked integer not null check (cows_milked > 0),
    created_at timestamptz not null default now(),
    unique (farm_id, livestock_group_id, record_date)
);

create index if not exists milk_production_farm_date_idx
    on public.milk_production_records(farm_id, record_date desc);

alter table public.milk_production_records enable row level security;
grant select, insert, update, delete on public.milk_production_records to authenticated;

drop policy if exists "Farm owners manage dairy production records" on public.milk_production_records;
create policy "Farm owners manage dairy production records" on public.milk_production_records
    for all to authenticated
    using (
        exists (select 1 from public.farms f where f.id = milk_production_records.farm_id and f.owner_id = (select auth.uid()))
        and exists (select 1 from public.livestock_groups g where g.id = livestock_group_id and g.farm_id = milk_production_records.farm_id and g.category = 'DAIRY_CATTLE')
    )
    with check (
        exists (select 1 from public.farms f where f.id = milk_production_records.farm_id and f.owner_id = (select auth.uid()))
        and exists (select 1 from public.livestock_groups g where g.id = livestock_group_id and g.farm_id = milk_production_records.farm_id and g.category = 'DAIRY_CATTLE')
    );

notify pgrst, 'reload schema';

