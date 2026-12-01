-- Farmfeed initial schema. Apply in Supabase SQL Editor or with Supabase CLI.
-- All farm-owned records are isolated by Row Level Security (RLS).

create extension if not exists pgcrypto;

create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    full_name text not null default '',
    contact text not null default '',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.farms (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null references auth.users(id) on delete cascade,
    name text not null check (length(trim(name)) > 0),
    location text not null default '',
    currency_code text not null default 'KES' check (currency_code ~ '^[A-Z]{3}$'),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.livestock_groups (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    name text not null check (length(trim(name)) > 0),
    category text not null check (category in ('DAIRY_CATTLE','BEEF_CATTLE','POULTRY','PIGS','GOATS','SHEEP')),
    production_stage text not null,
    age_months integer not null default 0 check (age_months >= 0),
    average_weight_kg numeric(10,2) not null default 0 check (average_weight_kg >= 0),
    breed text not null default '',
    growth_goal_kg_per_day numeric(8,3) check (growth_goal_kg_per_day is null or growth_goal_kg_per_day >= 0),
    current_milk_litres_per_day numeric(8,2) check (current_milk_litres_per_day is null or current_milk_litres_per_day >= 0),
    target_milk_litres_per_day numeric(8,2) check (target_milk_litres_per_day is null or target_milk_litres_per_day >= 0),
    head_count integer not null default 1 check (head_count > 0),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.ingredients (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    name text not null check (length(trim(name)) > 0),
    protein_pct numeric(7,3) not null default 0 check (protein_pct between 0 and 100),
    energy_mcal_kg numeric(8,3) not null default 0 check (energy_mcal_kg >= 0),
    fiber_pct numeric(7,3) not null default 0 check (fiber_pct between 0 and 100),
    minerals jsonb not null default '{}'::jsonb check (jsonb_typeof(minerals) = 'object'),
    price_per_kg numeric(12,4) not null default 0 check (price_per_kg >= 0),
    source_note text not null default '',
    available boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (farm_id, name)
);

create table if not exists public.nutrient_targets (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    category text not null check (category in ('DAIRY_CATTLE','BEEF_CATTLE','POULTRY','PIGS','GOATS','SHEEP')),
    production_stage text not null,
    protein_min_pct numeric(7,3) not null check (protein_min_pct between 0 and 100),
    energy_min_mcal_kg numeric(8,3) not null check (energy_min_mcal_kg >= 0),
    fiber_min_pct numeric(7,3) not null default 0 check (fiber_min_pct between 0 and 100),
    fiber_max_pct numeric(7,3) not null check (fiber_max_pct between fiber_min_pct and 100),
    source text not null default '',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (farm_id, category, production_stage)
);

create table if not exists public.formulations (
    id uuid primary key default gen_random_uuid(),
    farm_id uuid not null references public.farms(id) on delete cascade,
    livestock_group_id uuid references public.livestock_groups(id) on delete set null,
    name text not null default 'Feed formulation',
    batch_kg numeric(12,3) not null check (batch_kg > 0),
    total_cost numeric(14,2) not null default 0 check (total_cost >= 0),
    cost_per_kg numeric(12,4) not null default 0 check (cost_per_kg >= 0),
    protein_pct numeric(7,3) not null default 0 check (protein_pct between 0 and 100),
    energy_mcal_kg numeric(8,3) not null default 0 check (energy_mcal_kg >= 0),
    fiber_pct numeric(7,3) not null default 0 check (fiber_pct between 0 and 100),
    result_status text not null check (result_status in ('ESTIMATE_MEETS_LISTED_TARGETS','INCOMPLETE','TARGETS_NOT_MET')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.formulation_lines (
    id uuid primary key default gen_random_uuid(),
    formulation_id uuid not null references public.formulations(id) on delete cascade,
    ingredient_id uuid references public.ingredients(id) on delete set null,
    ingredient_name text not null,
    quantity_kg numeric(12,3) not null check (quantity_kg > 0),
    unit_price numeric(12,4) not null check (unit_price >= 0),
    line_cost numeric(14,2) not null check (line_cost >= 0),
    created_at timestamptz not null default now()
);

create index if not exists livestock_groups_farm_id_idx on public.livestock_groups(farm_id);
create index if not exists ingredients_farm_id_idx on public.ingredients(farm_id);
create index if not exists nutrient_targets_farm_id_idx on public.nutrient_targets(farm_id);
create index if not exists formulations_farm_created_idx on public.formulations(farm_id, created_at desc);
create index if not exists formulation_lines_formulation_id_idx on public.formulation_lines(formulation_id);

alter table public.profiles enable row level security;
alter table public.farms enable row level security;
alter table public.livestock_groups enable row level security;
alter table public.ingredients enable row level security;
alter table public.nutrient_targets enable row level security;
alter table public.formulations enable row level security;
alter table public.formulation_lines enable row level security;
-- Authenticated app sessions need table privileges; RLS policies still restrict rows.
grant usage on schema public to authenticated;
grant select, insert, update, delete on
    public.profiles,
    public.farms,
    public.livestock_groups,
    public.ingredients,
    public.nutrient_targets,
    public.formulations,
    public.formulation_lines
to authenticated;

drop policy if exists "Users manage own profile" on public.profiles;
create policy "Users manage own profile" on public.profiles
    for all to authenticated using (id = (select auth.uid())) with check (id = (select auth.uid()));

drop policy if exists "Owners manage own farms" on public.farms;
create policy "Owners manage own farms" on public.farms
    for all to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));

drop policy if exists "Farm owners manage livestock groups" on public.livestock_groups;
create policy "Farm owners manage livestock groups" on public.livestock_groups
    for all to authenticated
    using (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())));

drop policy if exists "Farm owners manage ingredients" on public.ingredients;
create policy "Farm owners manage ingredients" on public.ingredients
    for all to authenticated
    using (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())));

drop policy if exists "Farm owners manage nutrient targets" on public.nutrient_targets;
create policy "Farm owners manage nutrient targets" on public.nutrient_targets
    for all to authenticated
    using (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())));

drop policy if exists "Farm owners manage formulations" on public.formulations;
create policy "Farm owners manage formulations" on public.formulations
    for all to authenticated
    using (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())))
    with check (exists (select 1 from public.farms f where f.id = farm_id and f.owner_id = (select auth.uid())));

drop policy if exists "Farm owners manage formulation lines" on public.formulation_lines;
create policy "Farm owners manage formulation lines" on public.formulation_lines
    for all to authenticated
    using (exists (
        select 1 from public.formulations x join public.farms f on f.id = x.farm_id
        where x.id = formulation_id and f.owner_id = (select auth.uid())
    ))
    with check (exists (
        select 1 from public.formulations x join public.farms f on f.id = x.farm_id
        where x.id = formulation_id and f.owner_id = (select auth.uid())
    ));

-- Create a profile row when a new Supabase Auth user registers.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (id, full_name)
    values (new.id, coalesce(new.raw_user_meta_data ->> 'full_name', ''));
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
after insert on auth.users
for each row execute procedure public.handle_new_user();

