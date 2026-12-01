# Farmfeed

Farmer-facing Android application built with Kotlin and Jetpack Compose. The app focuses on livestock records, dairy milk production, feed nutrient estimates, and saved feed plans.

## Current functionality

- Supabase email sign-up/sign-in and Google OAuth
- Farm livestock groups and production stages
- Dated milk production records for lactating dairy groups, including total litres, cows milked, and average litres per cow
- Feed library grouped for dairy cows, beef cows, calves, and general use
- Ingredient-level protein, energy, and fibre estimates
- Nutrient-focused feed mix analysis and saved feed plans

Feed values are starter estimates. Replace them with product-label or lab results when available. The mix calculator estimates nutrients from values entered in the app; it does not certify or automatically balance rations.

## Supabase setup

Apply the migrations in `supabase/migrations` in order. The Android app reads the project URL and publishable key from the ignored `local.properties` file. Never put a service-role key in the Android app.
