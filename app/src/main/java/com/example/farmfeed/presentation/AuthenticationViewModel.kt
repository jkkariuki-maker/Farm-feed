package com.example.farmfeed.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmfeed.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

data class AuthUiState(
    val checkingSession: Boolean = true,
    val userId: String? = null,
    val email: String? = null,
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
    val passwordUpdated: Boolean = false
)

class AuthenticationViewModel : ViewModel() {
    private val client = SupabaseClientProvider.client
    private val _state = MutableStateFlow(AuthUiState())
    val state = _state.asStateFlow()

    private var pendingTermsAcceptedAt: String? = null
    private var savingTerms = false

    init {
        viewModelScope.launch {
            try {
                client.auth.sessionStatus.collect { session ->
                    when (session) {
                        SessionStatus.Initializing -> _state.value = _state.value.copy(checkingSession = true)
                        is SessionStatus.Authenticated -> {
                            val user = session.session.user
                            _state.value = _state.value.copy(
                                checkingSession = false,
                                userId = user?.id,
                                email = user?.email,
                                error = null
                            )
                            saveAcceptedTermsForAuthenticatedUser()
                        }
                        is SessionStatus.NotAuthenticated -> _state.value = _state.value.copy(
                            checkingSession = false, userId = null, email = null
                        )
                        is SessionStatus.RefreshFailure -> _state.value = _state.value.copy(
                            checkingSession = false, userId = null, email = null,
                            error = "Your saved session expired. Please sign in again."
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                _state.value = _state.value.copy(
                    checkingSession = false,
                    error = failure.message ?: "Could not connect to Supabase."
                )
            }
        }
    }

    fun signInWithGoogle(termsAccepted: Boolean) {
        if (!requireTermsAccepted(termsAccepted)) return
        pendingTermsAcceptedAt = Instant.now().toString()
        runAuthRequest {
            client.auth.signInWith(Google, redirectUrl = "farmfeed://auth")
            _state.value = _state.value.copy(notice = "Continue sign-in in the Google window.")
        }
    }

    fun signUpWithEmail(name: String, email: String, password: String, termsAccepted: Boolean) {
        if (!requireTermsAccepted(termsAccepted)) return
        val cleanEmail = email.trim()
        if (name.isBlank() || !isValidEmail(cleanEmail) || password.length < 8) {
            _state.value = _state.value.copy(error = "Enter your name, a valid email and a password with at least 8 characters.")
            return
        }
        pendingTermsAcceptedAt = Instant.now().toString()
        runAuthRequest {
            client.auth.signUpWith(Email, redirectUrl = "farmfeed://auth") {
                this.email = cleanEmail
                this.password = password
                data = buildJsonObject { put("full_name", name.trim()) }
            }
            _state.value = _state.value.copy(
                notice = "Account created. If email confirmation is enabled, check your inbox, then sign in."
            )
        }
    }

    fun signInWithEmail(email: String, password: String) {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail) || password.isBlank()) {
            _state.value = _state.value.copy(error = "Enter your email address and password.")
            return
        }
        runAuthRequest {
            client.auth.signInWith(Email) {
                this.email = cleanEmail
                this.password = password
            }
        }
    }

    fun sendPasswordReset(email: String) {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail)) {
            _state.value = _state.value.copy(error = "Enter a valid email address to reset your password.")
            return
        }
        _state.value = _state.value.copy(passwordUpdated = false)
        runAuthRequest {
            client.auth.resetPasswordForEmail(
                email = cleanEmail,
                redirectUrl = "farmfeed://auth/reset-password"
            )
            _state.value = _state.value.copy(
                notice = "If an account uses that email, a password reset link has been sent. Check your inbox."
            )
        }
    }

    fun updateRecoveredPassword(password: String) {
        if (password.length < 8) {
            _state.value = _state.value.copy(error = "Use a password with at least 8 characters.")
            return
        }
        runAuthRequest {
            client.auth.updateUser { this.password = password }
            _state.value = _state.value.copy(
                passwordUpdated = true,
                notice = "Your password has been updated."
            )
        }
    }

    fun signOut() {
        pendingTermsAcceptedAt = null
        runAuthRequest {
            client.auth.signOut()
            _state.value = _state.value.copy(notice = null)
        }
    }

    private fun requireTermsAccepted(accepted: Boolean): Boolean {
        if (accepted) return true
        _state.value = _state.value.copy(error = "Read and accept the Terms & Conditions to continue.")
        return false
    }

    private fun isValidEmail(value: String): Boolean = value.matches(Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))

    private fun saveAcceptedTermsForAuthenticatedUser() {
        val acceptedAt = pendingTermsAcceptedAt ?: return
        if (savingTerms) return
        savingTerms = true
        viewModelScope.launch {
            try {
                client.auth.updateUser {
                    data = buildJsonObject {
                        put("terms_version", "1.0")
                        put("terms_accepted_at", acceptedAt)
                    }
                }
                if (pendingTermsAcceptedAt == acceptedAt) pendingTermsAcceptedAt = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(notice = "Signed in, but the terms acceptance record could not be saved.")
            } finally {
                savingTerms = false
            }
        }
    }

    private fun runAuthRequest(request: suspend () -> Unit) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, error = null, notice = null)
            try {
                request()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                _state.value = _state.value.copy(error = failure.message ?: "Authentication failed.")
            } finally {
                _state.value = _state.value.copy(busy = false)
            }
        }
    }
}
