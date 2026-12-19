package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthState
import com.example.data.auth.AuthValidator
import com.example.data.auth.PasswordStrength
import com.example.data.local.CallsignGenerator
import com.example.ui.components.TopographicHomeBanner
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class AuthScreenTab {
    WELCOME,
    SIGN_IN,
    SIGN_UP,
    FORGOT_PASSWORD,
    CONFIRM_EMAIL_SENT
}

@Composable
fun AuthScreen(
    authState: AuthState,
    isSupabaseConfigured: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    pendingConfirmationEmail: String?,
    onQuickStart: (callsign: String) -> Unit,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (email: String, password: String, callsign: String) -> Unit,
    onSendRecoveryEmail: (email: String) -> Unit,
    onVerifyRecoveryCode: (email: String, code: String) -> Unit,
    onCompletePasswordRecovery: (newPassword: String) -> Unit,
    onCancelRecovery: () -> Unit,
    onResendConfirmation: (email: String) -> Unit,
    onClearMessages: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(AuthScreenTab.WELCOME) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var callsign by rememberSaveable { mutableStateOf(CallsignGenerator.generate()) }
    var recoveryCode by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val isRecoveryMode = authState is AuthState.RecoveryPending
    val recoveryEmail = (authState as? AuthState.RecoveryPending)?.email

    LaunchedEffect(pendingConfirmationEmail) {
        if (!pendingConfirmationEmail.isNullOrBlank()) {
            email = pendingConfirmationEmail
            activeTab = AuthScreenTab.CONFIRM_EMAIL_SENT
        }
    }

    val effectiveError = localError ?: errorMessage

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TopographicHomeBanner(
                appTitle = "GeoHunt",
                subtitle = when {
                    isRecoveryMode -> "Réinitialisation sécurisée du mot de passe"
                    activeTab == AuthScreenTab.WELCOME -> "Traque GPS en plein air · Prêt en 5 secondes"
                    else -> "Compte joueur sécurisé · Email uniquement pour la récupération"
                },
                statusLabel = when {
                    !isSupabaseConfigured -> "NON CONFIGURÉ"
                    activeTab == AuthScreenTab.WELCOME && !isRecoveryMode -> "ACCÈS DIRECT"
                    else -> "AUTH CHIFFRÉE"
                },
                statusColor = if (isSupabaseConfigured) RunnerEmerald else TacticalAmber,
                modifier = Modifier.fillMaxWidth()
            )

            if (!isSupabaseConfigured) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = HunterCrimsonContainer,
                    border = BorderStroke(1.dp, HunterCrimson.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = HunterCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Serveur Supabase non configuré. Renseignez SUPABASE_URL et SUPABASE_ANON_KEY dans les secrets du projet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (isRecoveryMode) {
                RecoveryNewPasswordCard(
                    email = recoveryEmail,
                    newPassword = password,
                    confirmPassword = confirmPassword,
                    showPassword = showPassword,
                    isBusy = isBusy,
                    errorMessage = effectiveError,
                    infoMessage = infoMessage,
                    onPasswordChange = {
                        password = it
                        localError = null
                        onClearMessages()
                    },
                    onConfirmPasswordChange = {
                        confirmPassword = it
                        localError = null
                        onClearMessages()
                    },
                    onTogglePasswordVisibility = { showPassword = !showPassword },
                    onSubmit = {
                        val pwdErr = AuthValidator.passwordValidationErrorFr(password)
                        when {
                            pwdErr != null -> localError = pwdErr
                            password != confirmPassword -> localError = "Les deux mots de passe ne correspondent pas."
                            else -> {
                                localError = null
                                onCompletePasswordRecovery(password)
                            }
                        }
                    },
                    onCancel = {
                        password = ""
                        confirmPassword = ""
                        localError = null
                        onClearMessages()
                        onCancelRecovery()
                    }
                )
            } else {
                // Retour rapide vers le démarrage sans email depuis Connexion / Inscription
                if (activeTab == AuthScreenTab.SIGN_IN || activeTab == AuthScreenTab.SIGN_UP) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        TextButton(
                            onClick = {
                                activeTab = AuthScreenTab.WELCOME
                                localError = null
                                onClearMessages()
                            },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("auth_back_to_welcome")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = RunnerEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Jouer directement sans email",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = RunnerEmerald
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = RadarSlate,
                        border = BorderStroke(1.dp, SurfaceBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AuthSegmentButton(
                                label = "Connexion",
                                selected = activeTab == AuthScreenTab.SIGN_IN,
                                onClick = {
                                    activeTab = AuthScreenTab.SIGN_IN
                                    localError = null
                                    onClearMessages()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("auth_mode_signin")
                            )
                            AuthSegmentButton(
                                label = "Créer avec email",
                                selected = activeTab == AuthScreenTab.SIGN_UP,
                                onClick = {
                                    activeTab = AuthScreenTab.SIGN_UP
                                    localError = null
                                    onClearMessages()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("auth_mode_signup")
                            )
                        }
                    }
                }

                when (activeTab) {
                    AuthScreenTab.WELCOME -> {
                        QuickStartWelcomeCard(
                            callsign = callsign,
                            isBusy = isBusy,
                            isSupabaseConfigured = isSupabaseConfigured,
                            errorMessage = effectiveError,
                            infoMessage = infoMessage,
                            onCallsignChange = {
                                callsign = it.take(AuthValidator.MAX_CALLSIGN_LENGTH)
                                localError = null
                                onClearMessages()
                            },
                            onRollRandomCallsign = {
                                callsign = CallsignGenerator.generate()
                                localError = null
                                onClearMessages()
                            },
                            onStartPlaying = {
                                val clean = AuthValidator.sanitizeCallsign(callsign)
                                if (clean.length < 2) {
                                    localError = "Choisissez un nom d'agent d'au moins 2 caractères."
                                } else {
                                    localError = null
                                    onQuickStart(clean)
                                }
                            },
                            onOpenExistingSignIn = {
                                activeTab = AuthScreenTab.SIGN_IN
                                localError = null
                                onClearMessages()
                            }
                        )
                    }

                    AuthScreenTab.SIGN_IN -> {
                        SignInCard(
                            email = email,
                            password = password,
                            showPassword = showPassword,
                            isBusy = isBusy,
                            isSupabaseConfigured = isSupabaseConfigured,
                            errorMessage = effectiveError,
                            infoMessage = infoMessage,
                            onEmailChange = {
                                email = it
                                localError = null
                                onClearMessages()
                            },
                            onPasswordChange = {
                                password = it
                                localError = null
                                onClearMessages()
                            },
                            onTogglePassword = { showPassword = !showPassword },
                            onSubmit = {
                                when {
                                    !AuthValidator.isValidEmail(email) ->
                                        localError = "Saisissez une adresse email valide."
                                    password.isBlank() ->
                                        localError = "Saisissez votre mot de passe."
                                    else -> {
                                        localError = null
                                        onSignIn(email, password)
                                    }
                                }
                            },
                            onForgotPassword = {
                                activeTab = AuthScreenTab.FORGOT_PASSWORD
                                localError = null
                                onClearMessages()
                            }
                        )
                    }

                    AuthScreenTab.SIGN_UP -> {
                        SignUpCard(
                            callsign = callsign,
                            email = email,
                            password = password,
                            confirmPassword = confirmPassword,
                            showPassword = showPassword,
                            isBusy = isBusy,
                            isSupabaseConfigured = isSupabaseConfigured,
                            errorMessage = effectiveError,
                            infoMessage = infoMessage,
                            onCallsignChange = {
                                callsign = it.take(AuthValidator.MAX_CALLSIGN_LENGTH)
                                localError = null
                                onClearMessages()
                            },
                            onEmailChange = {
                                email = it
                                localError = null
                                onClearMessages()
                            },
                            onPasswordChange = {
                                password = it
                                localError = null
                                onClearMessages()
                            },
                            onConfirmPasswordChange = {
                                confirmPassword = it
                                localError = null
                                onClearMessages()
                            },
                            onTogglePassword = { showPassword = !showPassword },
                            onSubmit = {
                                val cleanCallsign = AuthValidator.sanitizeCallsign(callsign)
                                val pwdErr = AuthValidator.passwordValidationErrorFr(password)
                                when {
                                    cleanCallsign.length < 2 ->
                                        localError = "Choisissez un pseudo d'au moins 2 caractères."
                                    !AuthValidator.isValidEmail(email) ->
                                        localError = "Saisissez une adresse email valide."
                                    pwdErr != null ->
                                        localError = pwdErr
                                    password != confirmPassword ->
                                        localError = "Les deux mots de passe ne correspondent pas."
                                    else -> {
                                        localError = null
                                        onSignUp(email, password, cleanCallsign)
                                    }
                                }
                            }
                        )
                    }

                    AuthScreenTab.FORGOT_PASSWORD -> {
                        ForgotPasswordCard(
                            email = email,
                            recoveryCode = recoveryCode,
                            isBusy = isBusy,
                            errorMessage = effectiveError,
                            infoMessage = infoMessage,
                            onEmailChange = {
                                email = it
                                localError = null
                                onClearMessages()
                            },
                            onRecoveryCodeChange = {
                                recoveryCode = it.filter { ch -> ch.isDigit() }.take(8)
                                localError = null
                                onClearMessages()
                            },
                            onSendRecoveryEmail = {
                                if (!AuthValidator.isValidEmail(email)) {
                                    localError = "Saisissez l'adresse email de votre compte."
                                } else {
                                    localError = null
                                    onSendRecoveryEmail(email)
                                }
                            },
                            onVerifyCode = {
                                when {
                                    !AuthValidator.isValidEmail(email) ->
                                        localError = "Saisissez l'adresse email de votre compte."
                                    recoveryCode.length < 6 ->
                                        localError = "Saisissez le code reçu par email (6 chiffres)."
                                    else -> {
                                        localError = null
                                        onVerifyRecoveryCode(email, recoveryCode)
                                    }
                                }
                            },
                            onBackToSignIn = {
                                activeTab = AuthScreenTab.SIGN_IN
                                localError = null
                                onClearMessages()
                            }
                        )
                    }

                    AuthScreenTab.CONFIRM_EMAIL_SENT -> {
                        EmailConfirmationCard(
                            email = pendingConfirmationEmail ?: email,
                            isBusy = isBusy,
                            errorMessage = effectiveError,
                            infoMessage = infoMessage,
                            onResend = {
                                val target = pendingConfirmationEmail ?: email
                                if (AuthValidator.isValidEmail(target)) {
                                    onResendConfirmation(target)
                                }
                            },
                            onBackToSignIn = {
                                activeTab = AuthScreenTab.SIGN_IN
                                localError = null
                                onClearMessages()
                            }
                        )
                    }
                }
            }

            // Note transparente sur la vie privée & sécurité
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RadarSlate,
                border = BorderStroke(1.dp, SurfaceBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (activeTab == AuthScreenTab.WELCOME && !isRecoveryMode) {
                            "Commencez sans email ni mot de passe. Vous pourrez ajouter un email plus tard dans Profil pour sauvegarder votre compte et vos scores."
                        } else {
                            "Votre email n'est jamais affiché aux autres joueurs : il sert uniquement à sauvegarder votre compte et réinitialiser votre mot de passe."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        lineHeight = 17.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun QuickStartWelcomeCard(
    callsign: String,
    isBusy: Boolean,
    isSupabaseConfigured: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onCallsignChange: (String) -> Unit,
    onRollRandomCallsign: () -> Unit,
    onStartPlaying: () -> Unit,
    onOpenExistingSignIn: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Points forts compacts
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WelcomeFeatureChip(label = "GPS LIVE", modifier = Modifier.weight(1f))
            WelcomeFeatureChip(label = "2 MODES", modifier = Modifier.weight(1f))
            WelcomeFeatureChip(label = "SANS EMAIL", modifier = Modifier.weight(1f))
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = RadarSlate,
            border = BorderStroke(1.dp, SurfaceBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "DÉMARRAGE RAPIDE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            letterSpacing = 1.sp
                        ),
                        color = RunnerEmerald
                    )
                    Text(
                        text = "Choisissez votre nom d'agent",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Entrez directement sur le terrain. Vous pourrez lier un email plus tard pour conserver votre compte.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        lineHeight = 18.sp
                    )
                }

                AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

                OutlinedTextField(
                    value = callsign,
                    onValueChange = onCallsignChange,
                    label = { Text("Nom d'agent") },
                    placeholder = { Text("Ex. Faucon-42") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = RunnerEmerald) },
                    trailingIcon = {
                        IconButton(
                            onClick = onRollRandomCallsign,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("auth_random_callsign_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Casino,
                                contentDescription = "Générer un nom d'agent",
                                tint = TextSecondary
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (!isBusy) onStartPlaying() }),
                    colors = authFieldColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_quickstart_callsign_input")
                )

                Button(
                    onClick = onStartPlaying,
                    enabled = !isBusy && isSupabaseConfigured,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RunnerEmerald,
                        contentColor = Color(0xFF06150C),
                        disabledContainerColor = ElevatedSlate,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("auth_quick_start_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = Color(0xFF06150C),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            text = "C'est parti — Jouer maintenant",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onOpenExistingSignIn,
            enabled = !isBusy,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, SurfaceBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = RadarSlate,
                contentColor = TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("auth_switch_to_signin")
        ) {
            Text(
                text = "Déjà un compte ? Se connecter",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun WelcomeFeatureChip(
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, SurfaceBorder),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    fontSize = 10.sp
                ),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SignInCard(
    email: String,
    password: String,
    showPassword: Boolean,
    isBusy: Boolean,
    isSupabaseConfigured: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePassword: () -> Unit,
    onSubmit: () -> Unit,
    onForgotPassword: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, SurfaceBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "IDENTIFICATION",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    letterSpacing = 1.sp
                ),
                color = TextMuted
            )

            AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text("Adresse email") },
                placeholder = { Text("agent@exemple.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_email_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text("Mot de passe") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    IconButton(onClick = onTogglePassword) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Masquer" else "Afficher",
                            tint = TextSecondary
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (!isBusy) onSubmit() }),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_password_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onForgotPassword,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("auth_forgot_password_button")
                ) {
                    Text(
                        text = "Mot de passe oublié ?",
                        style = MaterialTheme.typography.labelLarge,
                        color = TelemetryCyan
                    )
                }
            }

            Button(
                onClick = onSubmit,
                enabled = !isBusy && isSupabaseConfigured,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RunnerEmerald,
                    contentColor = Color(0xFF06150C),
                    disabledContainerColor = ElevatedSlate,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("auth_submit_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = Color(0xFF06150C),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "Se connecter",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun SignUpCard(
    callsign: String,
    email: String,
    password: String,
    confirmPassword: String,
    showPassword: Boolean,
    isBusy: Boolean,
    isSupabaseConfigured: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onCallsignChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onTogglePassword: () -> Unit,
    onSubmit: () -> Unit
) {
    val strength = remember(password) { AuthValidator.evaluatePassword(password) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, SurfaceBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "NOUVEL AGENT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    letterSpacing = 1.sp
                ),
                color = TextMuted
            )

            AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

            OutlinedTextField(
                value = callsign,
                onValueChange = onCallsignChange,
                label = { Text("Pseudo en jeu") },
                placeholder = { Text("Ex. Faucon-42") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_callsign_input")
            )

            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text("Email de récupération") },
                placeholder = { Text("agent@exemple.com") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_email_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                label = { Text("Mot de passe") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    IconButton(onClick = onTogglePassword) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Masquer" else "Afficher",
                            tint = TextSecondary
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_password_input")
            )

            AnimatedVisibility(visible = password.isNotEmpty()) {
                PasswordStrengthMeter(strength = strength)
            }

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = onConfirmPasswordChange,
                label = { Text("Confirmer le mot de passe") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (!isBusy) onSubmit() }),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_confirm_password_input")
            )

            Button(
                onClick = onSubmit,
                enabled = !isBusy && isSupabaseConfigured,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RunnerEmerald,
                    contentColor = Color(0xFF06150C),
                    disabledContainerColor = ElevatedSlate,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("auth_submit_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = Color(0xFF06150C),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "Créer mon compte",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun ForgotPasswordCard(
    email: String,
    recoveryCode: String,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onEmailChange: (String) -> Unit,
    onRecoveryCodeChange: (String) -> Unit,
    onSendRecoveryEmail: () -> Unit,
    onVerifyCode: () -> Unit,
    onBackToSignIn: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, SurfaceBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBackToSignIn,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = TextPrimary
                    )
                }
                Column {
                    Text(
                        text = "Récupération du compte",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Recevez un lien ou un code par email",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

            OutlinedTextField(
                value = email,
                onValueChange = onEmailChange,
                label = { Text("Adresse email du compte") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = TextSecondary) },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_recovery_email_input")
            )

            Button(
                onClick = onSendRecoveryEmail,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TelemetryCyan,
                    contentColor = Color(0xFF061620)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("auth_send_recovery_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = Color(0xFF061620),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "Envoyer l'email de récupération",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            HorizontalDivider(color = SurfaceBorder)

            Text(
                text = "VOUS AVEZ REÇU UN CODE À 6 CHIFFRES ?",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    letterSpacing = 0.8.sp
                ),
                color = TextMuted
            )

            OutlinedTextField(
                value = recoveryCode,
                onValueChange = onRecoveryCodeChange,
                label = { Text("Code de récupération") },
                placeholder = { Text("000000") },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_recovery_code_input")
            )

            OutlinedButton(
                onClick = onVerifyCode,
                enabled = !isBusy && recoveryCode.length >= 6,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SurfaceBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ElevatedSlate,
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("auth_verify_code_button")
            ) {
                Text(
                    text = "Valider le code",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun RecoveryNewPasswordCard(
    email: String?,
    newPassword: String,
    confirmPassword: String,
    showPassword: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit
) {
    val strength = remember(newPassword) { AuthValidator.evaluatePassword(newPassword) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "NOUVEAU MOT DE PASSE",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    letterSpacing = 1.sp
                ),
                color = RunnerEmerald
            )
            if (!email.isNullOrBlank()) {
                Text(
                    text = "Compte : $email",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = TextSecondary
                )
            }

            AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

            OutlinedTextField(
                value = newPassword,
                onValueChange = onPasswordChange,
                label = { Text("Nouveau mot de passe") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                trailingIcon = {
                    IconButton(onClick = onTogglePasswordVisibility) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Masquer" else "Afficher",
                            tint = TextSecondary
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_new_password_input")
            )

            AnimatedVisibility(visible = newPassword.isNotEmpty()) {
                PasswordStrengthMeter(strength = strength)
            }

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = onConfirmPasswordChange,
                label = { Text("Confirmer le nouveau mot de passe") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (!isBusy) onSubmit() }),
                colors = authFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_confirm_new_password_input")
            )

            Button(
                onClick = onSubmit,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RunnerEmerald,
                    contentColor = Color(0xFF06150C)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("auth_save_new_password_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = Color(0xFF06150C),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "Enregistrer le mot de passe",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            TextButton(
                onClick = onCancel,
                enabled = !isBusy,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    }
}

@Composable
private fun EmailConfirmationCard(
    email: String,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onResend: () -> Unit,
    onBackToSignIn: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RadarSlate,
        border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RunnerEmeraldContainer,
                border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.45f)),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.MarkEmailRead,
                        contentDescription = null,
                        tint = RunnerEmerald,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Text(
                text = "Vérifiez votre boîte mail",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
            Text(
                text = "Un lien de confirmation a été envoyé à $email. Cliquez dessus pour activer votre compte, puis connectez-vous.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            AuthFeedbackBanner(errorMessage = errorMessage, infoMessage = infoMessage)

            OutlinedButton(
                onClick = onResend,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SurfaceBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ElevatedSlate,
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text("Renvoyer l'email de confirmation")
            }

            Button(
                onClick = onBackToSignIn,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RunnerEmerald,
                    contentColor = Color(0xFF06150C)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = "Retour à la connexion",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
internal fun PasswordStrengthMeter(
    strength: PasswordStrength,
    modifier: Modifier = Modifier
) {
    val activeColor = when (strength.score) {
        0, 1 -> HunterCrimson
        2 -> TacticalAmber
        3 -> TelemetryCyan
        else -> RunnerEmerald
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(4) { index ->
                val filled = index < strength.score
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (filled) activeColor else ElevatedSlate)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "8+ caractères, lettres & chiffres requis",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = strength.labelFr.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = activeColor
            )
        }
    }
}

@Composable
internal fun AuthFeedbackBanner(
    errorMessage: String?,
    infoMessage: String?
) {
    if (!errorMessage.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = HunterCrimsonContainer,
            border = BorderStroke(1.dp, HunterCrimson.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = HunterCrimson,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
            }
        }
    } else if (!infoMessage.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = RunnerEmeraldContainer,
            border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = RunnerEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = infoMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun AuthSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) ElevatedSlate else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, SurfaceBorder) else null,
        modifier = modifier.height(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = RunnerEmerald,
    unfocusedBorderColor = SurfaceBorder,
    focusedContainerColor = ObsidianBg,
    unfocusedContainerColor = ObsidianBg,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = RunnerEmerald,
    unfocusedLabelColor = TextSecondary,
    cursorColor = RunnerEmerald
)
