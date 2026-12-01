package com.example.farmfeed

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.farmfeed.navigation.FarmfeedRoot
import com.example.farmfeed.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.handleDeeplinks
import com.example.farmfeed.ui.theme.FarmFeedTheme

class MainActivity : ComponentActivity() {
    private var isPasswordRecovery by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPasswordRecovery = intent.isPasswordRecoveryLink()
        SupabaseClientProvider.client.handleDeeplinks(intent)
        setContent {
            FarmFeedTheme {
                FarmfeedRoot(
                    isPasswordRecovery = isPasswordRecovery,
                    onPasswordRecoveryComplete = { isPasswordRecovery = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isPasswordRecovery = intent.isPasswordRecoveryLink()
        SupabaseClientProvider.client.handleDeeplinks(intent)
    }

    private fun android.content.Intent.isPasswordRecoveryLink(): Boolean {
        val uri = data ?: return false
        val fragmentType = uri.fragment.orEmpty().split('&').any { it == "type=recovery" }
        return uri.getQueryParameter("type") == "recovery" || fragmentType
    }
}
