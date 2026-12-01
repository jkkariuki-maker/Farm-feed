-- Store provenance and estimate warnings alongside reusable feed records.
alter table public.ingredients
    add column if not exists source_note text not null default '';
