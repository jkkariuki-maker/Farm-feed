-- Add farm location and individual production context to livestock groups.
-- Safe to apply to projects that already ran 202609230001_initial_schema.sql.

alter table public.livestock_groups
    add column if not exists breed text not null default '',
    add column if not exists growth_goal_kg_per_day numeric(8,3),
    add column if not exists current_milk_litres_per_day numeric(8,2),
    add column if not exists target_milk_litres_per_day numeric(8,2);

alter table public.livestock_groups drop constraint if exists livestock_groups_category_check;
alter table public.livestock_groups add constraint livestock_groups_category_check
    check (category in ('DAIRY_CATTLE','BEEF_CATTLE','POULTRY','PIGS','GOATS','SHEEP'));

alter table public.nutrient_targets drop constraint if exists nutrient_targets_category_check;
alter table public.nutrient_targets add constraint nutrient_targets_category_check
    check (category in ('DAIRY_CATTLE','BEEF_CATTLE','POULTRY','PIGS','GOATS','SHEEP'));

alter table public.livestock_groups
    drop constraint if exists livestock_groups_growth_goal_kg_per_day_check,
    add constraint livestock_groups_growth_goal_kg_per_day_check
        check (growth_goal_kg_per_day is null or growth_goal_kg_per_day >= 0),
    drop constraint if exists livestock_groups_current_milk_litres_per_day_check,
    add constraint livestock_groups_current_milk_litres_per_day_check
        check (current_milk_litres_per_day is null or current_milk_litres_per_day >= 0),
    drop constraint if exists livestock_groups_target_milk_litres_per_day_check,
    add constraint livestock_groups_target_milk_litres_per_day_check
        check (target_milk_litres_per_day is null or target_milk_litres_per_day >= 0);
