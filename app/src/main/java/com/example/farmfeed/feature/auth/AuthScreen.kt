package com.example.farmfeed.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.farmfeed.presentation.AuthUiState

@Composable
fun AuthScreen(
    state: AuthUiState,
    onGoogleSignIn: (Boolean) -> Unit,
    onEmailSignUp: (String, String, String, Boolean) -> Unit,
    onEmailSignIn: (String, String) -> Unit,
    onSendPasswordReset: (String) -> Unit,
    onUpdatePassword: (String) -> Unit,
    recoveryMode: Boolean = false
) {
    var mode by remember(recoveryMode) {
        mutableStateOf(if (recoveryMode) AuthMode.RECOVERY else AuthMode.CREATE_ACCOUNT)
    }
    var showWelcome by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }
    var showTerms by remember { mutableStateOf(false) }

    if (recoveryMode || mode == AuthMode.RECOVERY || mode == AuthMode.RESET_REQUEST) {
        PasswordRecoveryScreen(
            state = state,
            setNewPassword = recoveryMode || mode == AuthMode.RECOVERY,
            email = email,
            onEmailChange = { email = it },
            password = password,
            onPasswordChange = { password = it },
            confirmPassword = confirmPassword,
            onConfirmPasswordChange = { confirmPassword = it },
            passwordVisible = passwordVisible,
            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
            confirmVisible = confirmVisible,
            onToggleConfirmVisibility = { confirmVisible = !confirmVisible },
            onSendReset = onSendPasswordReset,
            onUpdatePassword = onUpdatePassword,
            onBackToSignIn = { mode = AuthMode.SIGN_IN; showWelcome = false }
        )
        return
    }

    if (showWelcome) {
        WelcomeScreen(
            onCreateAccount = { mode = AuthMode.CREATE_ACCOUNT; showWelcome = false },
            onSignIn = { mode = AuthMode.SIGN_IN; showWelcome = false }
        )
        return
    }

    if (showTerms) {
        TermsAndConditionsDialog(
            onAccept = { termsAccepted = true; showTerms = false },
            onDismiss = { showTerms = false }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = { showWelcome = true }) { Text("←  Back") }
        Surface(modifier = Modifier.size(64.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Image(
                painter = painterResource(com.example.farmfeed.R.drawable.farmfeed_mark),
                contentDescription = "Farmfeed logo",
                modifier = Modifier.padding(6.dp).fillMaxSize()
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("Farmfeed", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(if (mode == AuthMode.CREATE_ACCOUNT) "Create your farm account" else "Welcome back", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (mode == AuthMode.CREATE_ACCOUNT) "Create account" else "Sign in", style = MaterialTheme.typography.titleLarge)
                if (mode == AuthMode.CREATE_ACCOUNT) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Your name") }, modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email") }, placeholder = { Text("name@example.com") },
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true
                )
                PasswordInput(
                    value = password, onValueChange = { password = it },
                    label = "Password", visible = passwordVisible,
                    onToggleVisibility = { passwordVisible = !passwordVisible },
                    supportingText = if (mode == AuthMode.CREATE_ACCOUNT) "Use at least 8 characters" else null
                )
                if (mode == AuthMode.CREATE_ACCOUNT) {
                    PasswordInput(
                        value = confirmPassword, onValueChange = { confirmPassword = it },
                        label = "Confirm password", visible = confirmVisible,
                        onToggleVisibility = { confirmVisible = !confirmVisible }
                    )
                    if (confirmPassword.isNotEmpty() && confirmPassword != password) {
                        Text("Passwords do not match.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (mode == AuthMode.SIGN_IN) {
                    TextButton(
                        onClick = { mode = AuthMode.RESET_REQUEST },
                        modifier = Modifier.align(Alignment.End),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) { Text("Forgot password?") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = termsAccepted, onCheckedChange = { termsAccepted = it })
                    Column {
                        Text("I have read and agree to", style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = { showTerms = true },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                        ) { Text("Terms & Conditions") }
                    }
                }
                Button(
                    onClick = {
                        if (mode == AuthMode.CREATE_ACCOUNT) onEmailSignUp(name.trim(), email, password, termsAccepted)
                        else onEmailSignIn(email, password)
                    },
                    enabled = !state.busy && isValidEmail(email) &&
                        (if (mode == AuthMode.CREATE_ACCOUNT) {
                            name.isNotBlank() && password.length >= 8 && password == confirmPassword && termsAccepted
                        } else password.isNotBlank()),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = CircleShape
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(if (mode == AuthMode.CREATE_ACCOUNT) "Create my account" else "Sign in")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Text(if (mode == AuthMode.CREATE_ACCOUNT) "Already have an account?" else "New to Farmfeed?")
                    TextButton(onClick = {
                        mode = if (mode == AuthMode.CREATE_ACCOUNT) AuthMode.SIGN_IN else AuthMode.CREATE_ACCOUNT
                        password = ""; confirmPassword = ""
                    }) { Text(if (mode == AuthMode.CREATE_ACCOUNT) "Sign in" else "Create account") }
                    Spacer(Modifier.weight(1f))
                }
                HorizontalDivider()
                Text("Or continue with Google", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(
                    onClick = { onGoogleSignIn(termsAccepted) },
                    enabled = !state.busy && termsAccepted,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("Continue with Google")
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                state.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

            }
        }
    }
}

private enum class AuthMode { CREATE_ACCOUNT, SIGN_IN, RESET_REQUEST, RECOVERY }

@Composable
private fun PasswordInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = if (supportingText == null) null else ({ Text(supportingText) }),
        trailingIcon = {
            TextButton(onClick = onToggleVisibility, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                Text(if (visible) "Hide" else "Show")
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true
    )
}

@Composable
private fun PasswordRecoveryScreen(
    state: AuthUiState,
    setNewPassword: Boolean,
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
    passwordVisible: Boolean,
    onTogglePasswordVisibility: () -> Unit,
    confirmVisible: Boolean,
    onToggleConfirmVisibility: () -> Unit,
    onSendReset: (String) -> Unit,
    onUpdatePassword: (String) -> Unit,
    onBackToSignIn: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(modifier = Modifier.size(64.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Image(painterResource(com.example.farmfeed.R.drawable.farmfeed_mark), contentDescription = "Farmfeed logo", modifier = Modifier.padding(6.dp).fillMaxSize())
        }
        Spacer(Modifier.height(12.dp))
        Text("Farmfeed", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(20.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (setNewPassword) "Set a new password" else "Reset your password", style = MaterialTheme.typography.titleLarge)
                if (setNewPassword) {
                    Text("Choose a new password for your account.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PasswordInput(password, onPasswordChange, "New password", passwordVisible, onTogglePasswordVisibility, "Use at least 8 characters")
                    PasswordInput(confirmPassword, onConfirmPasswordChange, "Confirm new password", confirmVisible, onToggleConfirmVisibility)
                    if (confirmPassword.isNotEmpty() && password != confirmPassword) {
                        Text("Passwords do not match.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Enter your account email. If it is registered, Supabase will send a reset link.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(email, onEmailChange, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                state.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                Button(
                    onClick = {
                        if (setNewPassword) onUpdatePassword(password) else onSendReset(email)
                    },
                    enabled = !state.busy && (if (setNewPassword) {
                        password.length >= 8 && password == confirmPassword
                    } else isValidEmail(email)),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = CircleShape
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(if (setNewPassword) "Save new password" else "Send reset link")
                }
                if (!setNewPassword) {
                    TextButton(onClick = onBackToSignIn, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back to sign in") }
                }
            }
        }
    }
}

private fun isValidEmail(value: String): Boolean =
    value.trim().matches(Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))

@Composable
private fun TermsAndConditionsDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terms & Conditions") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Farmfeed helps you record livestock, dairy production and feed nutrient estimates.")
                Text("1. Your account", fontWeight = FontWeight.SemiBold)
                Text("Provide accurate account details and keep your sign-in information secure. You are responsible for activity carried out through your account.")
                Text("2. Your farm and feed information", fontWeight = FontWeight.SemiBold)
                Text("You are responsible for the animal details, production records, ingredient quantities and feed values. Check them and update them when they change.")
                Text("3. Estimates and feeding decisions", fontWeight = FontWeight.SemiBold)
                Text("Nutrient values shown in Farmfeed are estimates based on the information entered or supplied in the app. They may not reflect the actual feed or the needs of a particular animal. Farmfeed does not automatically balance or certify rations and is not a substitute for laboratory analysis or advice from a qualified animal-nutrition or veterinary professional.")
                Text("4. Use of results", fontWeight = FontWeight.SemiBold)
                Text("Review results before using a feed mix. You remain responsible for feeding decisions and should seek qualified local advice when needed. Farmfeed does not guarantee animal-health or production outcomes.")
                Text("5. Data and availability", fontWeight = FontWeight.SemiBold)
                Text("Farm profiles, pantry details and saved mixes may be stored in the Supabase service connected to your account. The app’s features and availability may change over time. Keep any records you need independently.")
                Text("By selecting ‘I Agree’ before continuing, you confirm that you have read and agree to these terms.")
            }
        },
        confirmButton = { TextButton(onClick = onAccept) { Text("I Agree") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun WelcomeScreen(onCreateAccount: () -> Unit, onSignIn: () -> Unit) {
    var page by remember { mutableStateOf(0) }
    val pageTitle = when (page) {
        1 -> "Know your livestock."
        2 -> "Build a better mix."
        else -> "Better Feed. Healthier Farms."
    }
    val pageMessage = when (page) {
        1 -> "Keep breeds, growth stages\nand production in view."
        2 -> "Browse feed ingredients\nand estimate mix nutrients."
        else -> "Plan with confidence.\nFeed with care.\nGrow together."
    }
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        FarmBackdrop(Modifier.fillMaxSize())
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 390.dp).fillMaxWidth().height(490.dp),
                shape = RoundedCornerShape(30.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.34f)),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.075f))
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.weight(1f))
                    Image(
                        painter = painterResource(com.example.farmfeed.R.drawable.farmfeed_mark),
                        contentDescription = "Farmfeed logo",
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Farmfeed",
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif),
                        color = Color(0xFFF1F5EC)
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(pageTitle, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFD4E3D1))
                    Spacer(Modifier.height(24.dp))
                    Text(pageMessage, color = Color(0xFFE1EAE0), style = MaterialTheme.typography.bodyLarge, lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.25f)
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { if (page < 2) page++ else onCreateAccount() },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDDEBCF),
                            contentColor = Color(0xFF233D2D)
                        )
                    ) {
                        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            Text(when (page) { 0 -> "Get Started"; 1 -> "Continue"; else -> "Create Account" }, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.weight(1f))
                            Text("→", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { index ->
                    Surface(
                        modifier = Modifier.size(if (index == 0) 9.dp else 7.dp),
                        shape = CircleShape,
                    color = if (index == page) Color(0xFFDDEBCF) else Color.White.copy(alpha = 0.42f)
                    ) {}
                }
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onSignIn) {
                Text("Already have an account? Sign in", color = Color(0xFFD4E3D1))
            }
        }
    }
}

@Composable
private fun FarmBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF163A2F), Color(0xFF0A251F), Color(0xFF041612))))
        drawCircle(Brush.radialGradient(listOf(Color(0xFFBDD8B8).copy(alpha = 0.18f), Color.Transparent), Offset(w * 0.32f, h * 0.28f), w * 0.55f), radius = w * 0.55f, center = Offset(w * 0.32f, h * 0.28f))

        val leftLeaf = Path().apply {
            moveTo(-w * 0.10f, h * 0.78f)
            cubicTo(w * 0.08f, h * 0.56f, w * 0.38f, h * 0.55f, w * 0.55f, h * 0.72f)
            cubicTo(w * 0.37f, h * 0.73f, w * 0.22f, h * 0.91f, w * 0.16f, h * 1.05f)
            lineTo(-w * 0.10f, h * 1.05f)
            close()
        }
        drawPath(leftLeaf, Color(0xFF315B42).copy(alpha = 0.34f))
        val rightLeaf = Path().apply {
            moveTo(w * 0.70f, h * 0.83f)
            cubicTo(w * 0.65f, h * 0.55f, w * 0.82f, h * 0.32f, w * 1.08f, h * 0.29f)
            lineTo(w * 1.08f, h * 0.99f)
            cubicTo(w * 0.91f, h * 0.94f, w * 0.82f, h * 0.87f, w * 0.70f, h * 0.83f)
            close()
        }
        drawPath(rightLeaf, Color(0xFF386447).copy(alpha = 0.34f))
        val bottomLeaf = Path().apply {
            moveTo(w * 0.03f, h * 1.03f)
            cubicTo(w * 0.14f, h * 0.82f, w * 0.43f, h * 0.84f, w * 0.62f, h * 1.04f)
            close()
        }
        drawPath(bottomLeaf, Color(0xFF244D38).copy(alpha = 0.44f))
        drawLine(Color(0xFF9BBE8B).copy(alpha = 0.22f), Offset(w * 0.77f, h * 0.92f), Offset(w * 0.97f, h * 0.43f), strokeWidth = 1.2.dp.toPx())
        drawLine(Color(0xFF9BBE8B).copy(alpha = 0.16f), Offset(w * 0.85f, h * 0.72f), Offset(w * 0.98f, h * 0.70f), strokeWidth = 1.dp.toPx())
        drawLine(Color(0xFF9BBE8B).copy(alpha = 0.16f), Offset(w * 0.81f, h * 0.82f), Offset(w * 0.95f, h * 0.83f), strokeWidth = 1.dp.toPx())
    }
}

