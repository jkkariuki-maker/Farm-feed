package com.example.farmfeed.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.farmfeed.data.remote.SupabaseClientProvider
import com.example.farmfeed.data.background.DailyFeedDeductionSchedule
import com.example.farmfeed.data.background.LowStockAlertSchedule
import com.example.farmfeed.data.background.LowStockAlertState
import com.example.farmfeed.data.repository.SupabaseFarmfeedRepository
import com.example.farmfeed.feature.auth.AuthScreen
import com.example.farmfeed.presentation.AuthenticationViewModel
import com.example.farmfeed.presentation.FarmfeedViewModel

@Composable
fun FarmfeedRoot(
    isPasswordRecovery: Boolean = false,
    onPasswordRecoveryComplete: () -> Unit = {}
) {
    val authModel: AuthenticationViewModel = viewModel()
    val authState by authModel.state.collectAsState()

    LaunchedEffect(authState.passwordUpdated) {
        if (authState.passwordUpdated) onPasswordRecoveryComplete()
    }

    when {
        isPasswordRecovery && authState.checkingSession -> CenterStatus("Opening password reset…")
        isPasswordRecovery -> AuthScreen(
            state = authState,
            recoveryMode = true,
            onGoogleSignIn = authModel::signInWithGoogle,
            onEmailSignUp = authModel::signUpWithEmail,
            onEmailSignIn = authModel::signInWithEmail,
            onSendPasswordReset = authModel::sendPasswordReset,
            onUpdatePassword = authModel::updateRecoveredPassword
        )
        authState.checkingSession -> CenterStatus("Checking sign-in…")
        authState.userId == null -> AuthScreen(
            state = authState,
            onGoogleSignIn = authModel::signInWithGoogle,
            onEmailSignUp = authModel::signUpWithEmail,
            onEmailSignIn = authModel::signInWithEmail,
            onSendPasswordReset = authModel::sendPasswordReset,
            onUpdatePassword = authModel::updateRecoveredPassword
        )
        else -> {
            val userId = requireNotNull(authState.userId)
            val context = LocalContext.current
            LaunchedEffect(userId) {
                DailyFeedDeductionSchedule.enable(context)
                LowStockAlertSchedule.enable(context, userId)
            }
            val repository = remember(userId) {
                SupabaseFarmfeedRepository(SupabaseClientProvider.client, userId)
            }
            val factory = remember(repository) {
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return FarmfeedViewModel(repository, userId) as T
                    }
                }
            }
            val farmModel: FarmfeedViewModel =
                viewModel(key = "farmfeed-" + userId, factory = factory)

            if (farmModel.busy) CenterStatus("Loading your farm profile…")
            else FarmfeedApp(model = farmModel, onSignOut = {
                DailyFeedDeductionSchedule.disable(context)
                LowStockAlertSchedule.disable(context)
                LowStockAlertState.clear(context)
                authModel.signOut()
            })
        }
    }
}

@Composable
private fun CenterStatus(label: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.padding(horizontal = 30.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
                Spacer(Modifier.height(18.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
