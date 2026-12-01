# Farmfeed Supabase setup

The app signs in with Supabase Auth and stores the owner's farm data through the PostgREST client. On the first signed-in launch, it creates a farm row if the account has none, then loads the farm's livestock, ingredients, nutrient targets, feed plans, and dairy production records.

## Database

The initial schema is in migrations/202609230001_initial_schema.sql. Run its contents once in your Supabase project under SQL Editor. It creates profiles, farms, livestock groups, ingredients, nutrient targets, saved formulations, and formulation lines, with Row Level Security limiting farm data to its owner.

For an existing installation, apply migrations in order. Migration `202609230002_livestock_breeds_goals_and_regions.sql` adds animal breed, daily growth goal, current/target milk yield, and pig category support. Migration `202609230003_feed_reference_notes.sql` adds provenance notes for feed estimates. Farm county is stored in the existing `farms.location` column. Catalogue values are rough estimates; use product-label or lab analysis where available.

Apply `202611110001_pantry_units_and_kenya_feed_catalog.sql` after those migrations for liquid units and the shared starter catalogue. Then apply `202611180001_cost_free_dairy_production_and_feed_groups.sql` to remove ingredient, formulation, and line cost columns; add feed audience groups; and add dated dairy milk-production records. This migration permanently removes stored cost values. The shared feed database is grouped for dairy cows, beef cows, calves, and general use. Starter nutrient values are rough estimates; replace them with product-label or laboratory data where available.

If Supabase returns a table-not-found or permission error, check that the migration ran successfully and that the tables are exposed through the project's Data API settings.

## Android connection

The app reads the project URL and publishable key from the ignored root `local.properties` file. Never place a service-role or provider secret in the Android app.

## Authentication providers

The Android sign-in screen supports Google OAuth and email/password accounts. Email signup confirmation returns to `farmfeed://auth`; password recovery returns to `farmfeed://auth/reset-password`. Add both URLs under Supabase Authentication URL Configuration / allowed redirect URLs. Enable the Email provider in Supabase. A working SMTP provider is needed to reliably deliver signup confirmation and password reset messages.

For Google, enable the Google provider in Supabase Authentication and configure its OAuth client ID and secret from a Google Cloud OAuth client. Add the callback URL shown by Supabase to the Google OAuth client's authorized redirect URIs. Keep the Google client secret in Supabase, not in Android source or `local.properties`.


The sign-up screen requires acceptance of the Terms & Conditions. On successful authentication, the app stores the accepted terms version and timestamp in the user's Supabase Auth metadata.
