package com.example.farmfeed.data.remote

import com.example.farmfeed.BuildConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest

/** Shared client initialized from local build configuration. Never use a service-role key in Android. */
object SupabaseClientProvider {
    private val projectUrl = BuildConfig.SUPABASE_URL
    private val publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    val client by lazy {
        require(projectUrl.isNotBlank()) { "Set supabase.url in local.properties" }
        require(publishableKey.isNotBlank()) { "Set supabase.publishable_key in local.properties" }

        createSupabaseClient(
            supabaseUrl = projectUrl,
            supabaseKey = publishableKey
        ) {
            install(Auth) {
                scheme = "farmfeed"
                host = "auth"
            }
            install(Postgrest)
        }
    }
}
