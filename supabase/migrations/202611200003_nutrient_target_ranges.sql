-- Feature 2: optional upper bounds and calcium target range for nutrition review.
-- Apply this migration in Supabase before running the updated Android app.
alter table public.nutrient_targets
    add column if not exists protein_max_pct numeric(7,3),
    add column if not exists energy_max_mcal_kg numeric(8,3),
    add column if not exists calcium_min_pct numeric(7,3),
    add column if not exists calcium_max_pct numeric(7,3);

alter table public.nutrient_targets
    drop constraint if exists nutrient_targets_protein_max_range_check,
    add constraint nutrient_targets_protein_max_range_check
        check

        (protein_max_pct is null or protein_max_pct between protein_min_pct and 100),
    drop constraint if exists nutrient_targets_energy_max_range_check,
    add constraint nutrient_targets_energy_max_range_check
        check (energy_max_mcal_kg is null or energy_max_mcal_kg >= energy_min_mcal_kg),
    drop constraint if exists nutrient_targets_calcium_range_check,
    add constraint nutrient_targets_calcium_range_check
        check (
            (calcium_min_pct is null and calcium_max_pct is null)
            or (
                calcium_min_pct is not null
                and calcium_min_pct between 0 and 100
                and (calcium_max_pct is null or calcium_max_pct between calcium_min_pct and 100)
            )
        );
