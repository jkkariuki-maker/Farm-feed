-- Stores each farm's low-stock warning threshold in days.
-- Apply manually in Supabase SQL Editor; this file is not run by the app.

alter table public.farms
    add column if not exists low_stock_threshold_days integer not null default 3;

do $$
begin
    if not exists (
        select 1
        from pg_constraint
        where conname = 'farms_low_stock_threshold_days_range'
          and conrelid = 'public.farms'::regclass
    ) then
        alter table public.farms
            add constraint farms_low_stock_threshold_days_range
            check (low_stock_threshold_days between 1 and 14);
    end if;
end $$;
