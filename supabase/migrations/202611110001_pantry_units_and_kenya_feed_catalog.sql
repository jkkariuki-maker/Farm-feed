-- Pantry purchase packs, unit-aware liquids and shared Kenyan starter feed list.
-- Run once in Supabase SQL Editor after the existing Farmfeed migrations.

alter table public.ingredients
    add column if not exists unit_of_measure text not null default 'KG',
    add column if not exists price_per_unit numeric(12,4) not null default 0,
    add column if not exists package_price_kes numeric(12,2) not null default 0,
    add column if not exists package_quantity numeric(12,3) not null default 1,
    add column if not exists density_kg_per_litre numeric(8,4);

update public.ingredients
set price_per_unit = price_per_kg,
    package_price_kes = price_per_kg,
    package_quantity = 1
where price_per_unit = 0 and price_per_kg > 0;

-- Existing molasses entries were previously treated as dry kg-priced ingredients.
update public.ingredients
set unit_of_measure = 'LITRE',
    density_kg_per_litre = 1.40,
    price_per_unit = price_per_kg * 1.40,
    package_price_kes = price_per_kg * 1.40,
    package_quantity = 1
where lower(trim(name)) in ('molasses', 'sugarcane molasses', 'sugar cane molasses');

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'ingredients_unit_of_measure_check') then
        alter table public.ingredients add constraint ingredients_unit_of_measure_check
            check (unit_of_measure in ('KG', 'LITRE'));
    end if;
    if not exists (select 1 from pg_constraint where conname = 'ingredients_package_price_kes_check') then
        alter table public.ingredients add constraint ingredients_package_price_kes_check
            check (package_price_kes >= 0);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'ingredients_package_quantity_check') then
        alter table public.ingredients add constraint ingredients_package_quantity_check
            check (package_quantity > 0);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'ingredients_density_kg_per_litre_check') then
        alter table public.ingredients add constraint ingredients_density_kg_per_litre_check
            check (density_kg_per_litre is null or density_kg_per_litre > 0);
    end if;
end $$;

alter table public.formulation_lines
    add column if not exists quantity_amount numeric(12,3) not null default 0,
    add column if not exists quantity_unit text not null default 'KG';

update public.formulation_lines
set quantity_amount = quantity_kg
where quantity_amount = 0 and quantity_kg > 0;

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'formulation_lines_quantity_unit_check') then
        alter table public.formulation_lines add constraint formulation_lines_quantity_unit_check
            check (quantity_unit in ('KG', 'LITRE'));
    end if;
    if not exists (select 1 from pg_constraint where conname = 'formulation_lines_quantity_amount_check') then
        alter table public.formulation_lines add constraint formulation_lines_quantity_amount_check
            check (quantity_amount > 0);
    end if;
end $$;

create table if not exists public.feed_catalog (
    id text primary key,
    name text not null,
    category text not null,
    protein_pct numeric(7,3) not null default 0 check (protein_pct between 0 and 100),
    energy_mcal_kg numeric(8,3) not null default 0 check (energy_mcal_kg >= 0),
    fiber_pct numeric(7,3) not null default 0 check (fiber_pct between 0 and 100),
    unit_of_measure text not null default 'KG' check (unit_of_measure in ('KG', 'LITRE')),
    density_kg_per_litre numeric(8,4) check (density_kg_per_litre is null or density_kg_per_litre > 0),
    source_note text not null default '',
    enabled boolean not null default true
);

alter table public.feed_catalog enable row level security;
grant select on public.feed_catalog to anon, authenticated;
drop policy if exists "Anyone can read feed catalog" on public.feed_catalog;
create policy "Anyone can read feed catalog" on public.feed_catalog
    for select to anon, authenticated using (enabled = true);

insert into public.feed_catalog
    (id, name, category, protein_pct, energy_mcal_kg, fiber_pct, unit_of_measure, density_kg_per_litre, source_note)
values
    ('catalog-dairy-meal', 'Dairy meal', 'Commercial cattle feeds', 15.0, 2.55, 9.0, 'KG', null, 'Rough starter estimate. Verify the bag label or laboratory result.'),
    ('catalog-high-protein-dairy-meal', 'High-protein dairy meal', 'Commercial cattle feeds', 18.0, 2.60, 8.0, 'KG', null, 'Rough starter estimate. Verify the bag label or laboratory result.'),
    ('catalog-beef-meal', 'Beef / cattle finisher meal', 'Commercial cattle feeds', 14.0, 2.70, 8.0, 'KG', null, 'Rough starter estimate. Verify the bag label or laboratory result.'),
    ('catalog-chick-mash', 'Chick mash', 'Poultry feeds', 20.0, 2.90, 5.0, 'KG', null, 'Rough starter estimate. Follow the manufacturer label for the bird age and stage.'),
    ('catalog-growers-mash', 'Poultry growers mash', 'Poultry feeds', 16.0, 2.80, 7.0, 'KG', null, 'Rough starter estimate. Follow the manufacturer label for the bird age and stage.'),
    ('catalog-layers-mash', 'Layers mash', 'Poultry feeds', 16.5, 2.70, 7.0, 'KG', null, 'Rough starter estimate. Follow the manufacturer label for the bird age and stage.'),
    ('catalog-broiler-starter', 'Broiler starter crumbs / mash', 'Poultry feeds', 22.0, 3.00, 5.0, 'KG', null, 'Rough starter estimate. Follow the manufacturer label for the bird age and stage.'),
    ('catalog-broiler-finisher', 'Broiler finisher pellets / mash', 'Poultry feeds', 19.0, 3.10, 5.0, 'KG', null, 'Rough starter estimate. Follow the manufacturer label for the bird age and stage.'),
    ('catalog-pig-starter', 'Pig starter meal', 'Pig feeds', 18.0, 3.20, 5.0, 'KG', null, 'Rough starter estimate. Confirm the correct pig age and stage with a livestock adviser.'),
    ('catalog-pig-grower', 'Pig grower meal', 'Pig feeds', 16.0, 3.15, 6.0, 'KG', null, 'Rough starter estimate. Confirm the correct pig age and stage with a livestock adviser.'),
    ('catalog-pig-finisher', 'Pig finisher meal', 'Pig feeds', 14.0, 3.20, 6.0, 'KG', null, 'Rough starter estimate. Confirm the correct pig age and stage with a livestock adviser.'),
    ('catalog-maize-grain', 'Maize grain / crushed maize', 'Cereals and milling by-products', 9.0, 3.30, 2.5, 'KG', null, 'Rough as-fed estimate. Values vary by grain and processing.'),
    ('catalog-maize-germ', 'Maize germ', 'Cereals and milling by-products', 11.0, 3.00, 8.0, 'KG', null, 'Rough estimate. Values vary between millers and batches.'),
    ('catalog-maize-bran', 'Maize bran', 'Cereals and milling by-products', 10.0, 2.50, 10.0, 'KG', null, 'Rough estimate. Values vary between millers and batches.'),
    ('catalog-wheat-bran', 'Wheat bran', 'Cereals and milling by-products', 15.0, 2.55, 11.0, 'KG', null, 'Rough estimate. Values vary between millers and batches.'),
    ('catalog-wheat-pollard', 'Wheat pollard', 'Cereals and milling by-products', 15.0, 2.60, 9.0, 'KG', null, 'Rough estimate. Values vary between millers and batches.'),
    ('catalog-rice-bran', 'Rice bran / polishings', 'Cereals and milling by-products', 13.0, 2.70, 10.0, 'KG', null, 'Rough estimate. Values vary between millers and batches.'),
    ('catalog-sorghum', 'Sorghum grain', 'Cereals and milling by-products', 10.0, 3.20, 3.0, 'KG', null, 'Rough as-fed estimate. Values vary by variety and processing.'),
    ('catalog-soya-meal', 'Soybean meal / cake', 'Protein meals and cakes', 44.0, 3.00, 7.0, 'KG', null, 'Rough estimate. Check processing type and supplier analysis.'),
    ('catalog-sunflower-cake', 'Sunflower seed cake', 'Protein meals and cakes', 30.0, 2.30, 20.0, 'KG', null, 'Rough estimate. Oil extraction method changes nutrient content.'),
    ('catalog-cotton-cake', 'Cottonseed cake', 'Protein meals and cakes', 30.0, 2.40, 18.0, 'KG', null, 'Rough estimate. Confirm supplier analysis and suitability for the animal.'),
    ('catalog-groundnut-cake', 'Groundnut cake', 'Protein meals and cakes', 40.0, 2.80, 8.0, 'KG', null, 'Rough estimate. Store carefully and reject mouldy feed.'),
    ('catalog-omena', 'Omena / fish meal', 'Protein meals and cakes', 55.0, 2.80, 1.0, 'KG', null, 'Rough estimate. Quality and protein vary by source and processing.'),
    ('catalog-brewers-grain', 'Brewers'' spent grain (wet)', 'By-products', 6.0, 0.90, 4.0, 'KG', null, 'Highly variable wet by-product estimate. Dry matter and spoilage affect feed value.'),
    ('catalog-napier-fresh', 'Fresh Napier grass', 'Forages and crop residues', 2.5, 0.50, 8.0, 'KG', null, 'Rough fresh-weight estimate; maturity and dry matter cause large variation.'),
    ('catalog-napier-silage', 'Napier grass silage', 'Forages and crop residues', 2.5, 0.65, 8.0, 'KG', null, 'Rough as-fed estimate; crop maturity and fermentation change nutrient value.'),
    ('catalog-maize-silage', 'Maize silage', 'Forages and crop residues', 2.2, 0.85, 6.6, 'KG', null, 'Rough as-fed estimate; crop maturity and fermentation change nutrient value.'),
    ('catalog-rhodes-hay', 'Rhodes grass hay', 'Forages and crop residues', 8.7, 1.67, 30.5, 'KG', null, 'Rough as-fed estimate; harvest stage and storage matter.'),
    ('catalog-lucerne-hay', 'Lucerne / alfalfa hay', 'Forages and crop residues', 17.0, 2.00, 25.0, 'KG', null, 'Rough as-fed estimate; maturity and storage matter.'),
    ('catalog-maize-stover', 'Chopped maize stover / stalks', 'Forages and crop residues', 7.0, 1.42, 28.0, 'KG', null, 'Rough estimate; leaf, cob and stem proportions cause variation.'),
    ('catalog-bean-haulms', 'Bean stalks / haulms', 'Forages and crop residues', 7.2, 1.64, 37.0, 'KG', null, 'Rough estimate; leaf-to-stem mix causes variation.'),
    ('catalog-calliandra', 'Calliandra leaves', 'Forages and crop residues', 20.0, 1.80, 20.0, 'KG', null, 'Rough estimate; species, maturity and handling matter.'),
    ('catalog-desmodium', 'Desmodium forage', 'Forages and crop residues', 18.0, 1.90, 25.0, 'KG', null, 'Rough estimate; species, maturity and handling matter.'),
    ('catalog-sugarcane-molasses', 'Sugarcane molasses', 'Liquid feeds', 4.0, 1.68, 0.1, 'LITRE', 1.40, 'Rough composition estimate. Density set to 1.40 kg/L as a guide; check the supplier specification.'),
    ('catalog-limestone', 'Limestone / feed lime', 'Minerals and supplements', 0.0, 0.0, 0.0, 'KG', null, 'Mineral ingredient; check the label and use a suitable livestock formulation.'),
    ('catalog-dcp', 'Dicalcium phosphate (DCP)', 'Minerals and supplements', 0.0, 0.0, 0.0, 'KG', null, 'Mineral ingredient; check the label and use a suitable livestock formulation.'),
    ('catalog-mineral-premix', 'Livestock mineral premix', 'Minerals and supplements', 0.0, 0.0, 0.0, 'KG', null, 'Use the livestock-specific product and label inclusion instructions.'),
    ('catalog-salt', 'Common salt / mineral salt', 'Minerals and supplements', 0.0, 0.0, 0.0, 'KG', null, 'Mineral ingredient; use according to a suitable livestock formulation.')
on conflict (id) do update set
    name = excluded.name,
    category = excluded.category,
    protein_pct = excluded.protein_pct,
    energy_mcal_kg = excluded.energy_mcal_kg,
    fiber_pct = excluded.fiber_pct,
    unit_of_measure = excluded.unit_of_measure,
    density_kg_per_litre = excluded.density_kg_per_litre,
    source_note = excluded.source_note,
    enabled = true;

grant select, insert, update, delete on public.ingredients to authenticated;
grant select, insert, update, delete on public.formulation_lines to authenticated;
