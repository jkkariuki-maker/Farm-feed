alter table public.ingredients
    add column if not exists source_note text not null default '';
