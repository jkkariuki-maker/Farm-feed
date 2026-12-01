-- Store the current pantry balance for each feed in its own unit (kg or litres).
alter table public.ingredients
    add column if not exists stock_amount numeric(14,3) not null default 0;

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'ingredients_stock_amount_check') then
        alter table public.ingredients add constraint ingredients_stock_amount_check
            check (stock_amount >= 0);
    end if;
end $$;

notify pgrst, 'reload schema';
