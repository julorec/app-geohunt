package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthSession
import com.example.data.auth.AuthValidator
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

@Composable
fun AccountManagerScreen(
    session: AuthSession,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onBack: () -> Unit,
    onLinkEmailAndPassword: (email: String, password: String) -> Unit,
    onRefreshAccountStatus: () -> Unit,
    onChangePassword: (currentPassword: String, newPassword: String) -> Unit,
    onSendRecoveryEmail: (email: String) -> Unit,
    onChangeEmail: (currentPassword: String, newEmail: String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: (currentPassword: String?) -> Unit,
    onClearMessages: () -> Unit
) {
    BackHandler(onBack = onBack)

    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var showPasswords by rememberSaveable { mutableStateOf(false) }

    var linkEmail by rememberSaveable { mutableStateOf(session.pendingEmail.orEmpty()) }
    var linkPassword by rememberSaveable { mutableStateOf("") }
    var linkConfirmPassword by rememberSaveable { mutableStateOf("") }

    var newEmail by rememberSaveable { mutableStateOf("") }
    var emailConfirmPassword by rememberSaveable { mutableStateOf("") }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showGuestSignOutDialog by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val strength = remember(newPassword) { AuthValidator.evaluatePassword(newPassword) }
    val linkStrength = remember(linkPassword) { AuthValidator.evaluatePassword(linkPassword) }
    val effectiveError = localError ?: errorMessage
    val isGuestAccount = !session.hasLinkedEmail

    LaunchedEffect(infoMessage) {
        val msg = infoMessage.orEmpty()
        if (msg.contains("Mot de passe mis à jour", ignoreCase = true)) {
            currentPassword = ""
            newPassword = ""
            confirmPassword = ""
        }
        if (msg.contains("Demande envoyée", ignoreCase = true)) {
            newEmail = ""
            emailConfirmPassword = ""
        }
    }

    LaunchedEffect(infoMessage) {
        val msg = infoMessage.orEmpty()
        if (msg.contains("Mot de passe mis à jour", ignoreCase = true)) {
            currentPassword = ""
            newPassword = ""
            confirmPassword = ""
        }
        if (msg.contains("Demande envoyée", ignoreCase = true)) {
            newEmail = ""
            emailConfirmPassword = ""
        }
    }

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
                .widthIn(max = 600.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("account_manager_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gestion du compte",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Sécurité, email de récupération et mot de passe",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = SurfaceBorder)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AuthFeedbackBanner(errorMessage = effectiveError, infoMessage = infoMessage)

                // 1. Résumé du compte connecté
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RadarSlate,
                    border = BorderStroke(1.dp, SurfaceBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IDENTITÉ DU COMPTE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    letterSpacing = 0.9.sp
                                ),
                                color = TextMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (session.hasLinkedEmail && session.emailConfirmed) RunnerEmeraldContainer else ElevatedSlate,
                                border = BorderStroke(
                                    1.dp,
                                    if (session.hasLinkedEmail && session.emailConfirmed) {
                                        RunnerEmerald.copy(alpha = 0.5f)
                                    } else {
                                        TacticalAmber.copy(alpha = 0.45f)
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (session.hasLinkedEmail) Icons.Default.VerifiedUser else Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = if (session.hasLinkedEmail && session.emailConfirmed) RunnerEmerald else TacticalAmber,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = when {
                                            session.hasLinkedEmail && session.emailConfirmed -> "EMAIL VÉRIFIÉ"
                                            session.hasLinkedEmail -> "ACTIF"
                                            !session.pendingEmail.isNullOrBlank() -> "EN ATTENTE"
                                            else -> "COMPTE INVITÉ"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (session.hasLinkedEmail && session.emailConfirmed) RunnerEmerald else TacticalAmber
                                    )
                                }
                            }
                        }

                        Text(
                            text = when {
                                session.hasLinkedEmail -> session.email
                                !session.pendingEmail.isNullOrBlank() -> "En attente : ${session.pendingEmail}"
                                else -> "Compte invité (non sauvegardé)"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ID : ${session.userId.take(8).uppercase()} · Session chiffrée Keystore AES-256",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = TextMuted
                        )

                        if (isGuestAccount && !session.pendingEmail.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    localError = null
                                    onClearMessages()
                                    onRefreshAccountStatus()
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = RunnerEmeraldContainer.copy(alpha = 0.5f),
                                    contentColor = RunnerEmerald
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("account_refresh_confirmation_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "J'ai cliqué sur le mail · Vérifier",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                    }
                }

                if (isGuestAccount) {
                    // Sauvegarde d'un compte invité avec email + mot de passe
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RadarSlate,
                        border = BorderStroke(1.dp, RunnerEmerald.copy(alpha = 0.4f))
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
                                Icon(Icons.Default.Shield, contentDescription = null, tint = RunnerEmerald, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Sauvegarder & sécuriser mon compte",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary
                                )
                            }

                            Text(
                                text = "Ajoutez un email et un mot de passe pour conserver votre niveau, votre historique et votre classement sur n'importe quel appareil. Votre email reste strictement privé.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                lineHeight = 18.sp
                            )

                            OutlinedTextField(
                                value = linkEmail,
                                onValueChange = {
                                    linkEmail = it
                                    localError = null
                                    onClearMessages()
                                },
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
                                    .testTag("account_link_email_input")
                            )

                            OutlinedTextField(
                                value = linkPassword,
                                onValueChange = {
                                    linkPassword = it
                                    localError = null
                                    onClearMessages()
                                },
                                label = { Text("Choisir un mot de passe") },
                                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                                trailingIcon = {
                                    IconButton(onClick = { showPasswords = !showPasswords }) {
                                        Icon(
                                            imageVector = if (showPasswords) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (showPasswords) "Masquer" else "Afficher",
                                            tint = TextSecondary
                                        )
                                    }
                                },
                                visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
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
                                    .testTag("account_link_password_input")
                            )

                            AnimatedVisibility(visible = linkPassword.isNotEmpty()) {
                                PasswordStrengthMeter(strength = linkStrength)
                            }

                            OutlinedTextField(
                                value = linkConfirmPassword,
                                onValueChange = {
                                    linkConfirmPassword = it
                                    localError = null
                                    onClearMessages()
                                },
                                label = { Text("Confirmer le mot de passe") },
                                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                                visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                enabled = !isBusy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                colors = authFieldColors(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("account_link_confirm_password_input")
                            )

                            Button(
                                onClick = {
                                    val pwdErr = AuthValidator.passwordValidationErrorFr(linkPassword)
                                    when {
                                        !AuthValidator.isValidEmail(linkEmail) ->
                                            localError = "Saisissez une adresse email valide."
                                        pwdErr != null ->
                                            localError = pwdErr
                                        linkPassword != linkConfirmPassword ->
                                            localError = "Les deux mots de passe ne correspondent pas."
                                        else -> {
                                            localError = null
                                            onLinkEmailAndPassword(linkEmail, linkPassword)
                                        }
                                    }
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RunnerEmerald,
                                    contentColor = Color(0xFF06150C),
                                    disabledContainerColor = ElevatedSlate,
                                    disabledContentColor = TextMuted
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("account_link_submit_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        color = Color(0xFF06150C),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = "Sauvegarder mon compte",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                } else {
                // 2. Modifier le mot de passe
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
                            Icon(Icons.Default.Key, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Modifier le mot de passe",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                        }

                        OutlinedTextField(
                            value = currentPassword,
                            onValueChange = {
                                currentPassword = it
                                localError = null
                                onClearMessages()
                            },
                            label = { Text("Mot de passe actuel") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                            trailingIcon = {
                                IconButton(onClick = { showPasswords = !showPasswords }) {
                                    Icon(
                                        imageVector = if (showPasswords) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showPasswords) "Masquer" else "Afficher",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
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
                                .testTag("account_current_password_input")
                        )

                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = {
                                newPassword = it
                                localError = null
                                onClearMessages()
                            },
                            label = { Text("Nouveau mot de passe") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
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
                                .testTag("account_new_password_input")
                        )

                        AnimatedVisibility(visible = newPassword.isNotEmpty()) {
                            PasswordStrengthMeter(strength = strength)
                        }

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                localError = null
                                onClearMessages()
                            },
                            label = { Text("Confirmer le nouveau mot de passe") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !isBusy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            colors = authFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_confirm_password_input")
                        )

                        Button(
                            onClick = {
                                val pwdErr = AuthValidator.passwordValidationErrorFr(newPassword)
                                when {
                                    currentPassword.isBlank() ->
                                        localError = "Saisissez votre mot de passe actuel pour confirmer."
                                    pwdErr != null ->
                                        localError = pwdErr
                                    newPassword != confirmPassword ->
                                        localError = "Les deux nouveaux mots de passe ne correspondent pas."
                                    currentPassword == newPassword ->
                                        localError = "Le nouveau mot de passe doit être différent de l'actuel."
                                    else -> {
                                        localError = null
                                        onChangePassword(currentPassword, newPassword)
                                    }
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RunnerEmerald,
                                contentColor = Color(0xFF06150C)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("account_update_password_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    color = Color(0xFF06150C),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = "Mettre à jour le mot de passe",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                localError = null
                                onSendRecoveryEmail(session.email)
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SurfaceBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ElevatedSlate,
                                contentColor = TelemetryCyan
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("account_send_recovery_button")
                        ) {
                            Icon(Icons.Default.MarkEmailUnread, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Envoyer un lien de réinitialisation par email",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 3. Changer l'email de récupération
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
                            Icon(Icons.Default.Email, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Email de récupération",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                        }

                        OutlinedTextField(
                            value = newEmail,
                            onValueChange = {
                                newEmail = it
                                localError = null
                                onClearMessages()
                            },
                            label = { Text("Nouvelle adresse email") },
                            placeholder = { Text(session.email) },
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
                                .testTag("account_new_email_input")
                        )

                        OutlinedTextField(
                            value = emailConfirmPassword,
                            onValueChange = {
                                emailConfirmPassword = it
                                localError = null
                                onClearMessages()
                            },
                            label = { Text("Mot de passe actuel (vérification)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !isBusy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            colors = authFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_email_password_input")
                        )

                        OutlinedButton(
                            onClick = {
                                val normalized = AuthValidator.normalizeEmail(newEmail)
                                when {
                                    !AuthValidator.isValidEmail(normalized) ->
                                        localError = "Saisissez une nouvelle adresse email valide."
                                    normalized == session.email.lowercase() ->
                                        localError = "Cette adresse email est déjà associée à votre compte."
                                    emailConfirmPassword.isBlank() ->
                                        localError = "Confirmez avec votre mot de passe actuel."
                                    else -> {
                                        localError = null
                                        onChangeEmail(emailConfirmPassword, normalized)
                                    }
                                }
                            },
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
                                .testTag("account_update_email_button")
                        ) {
                            Text(
                                text = "Changer l'adresse email",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }
                }

                // 4. Session & Zone sensible
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RadarSlate,
                    border = BorderStroke(1.dp, SurfaceBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "SESSION & COMPTE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                letterSpacing = 0.9.sp
                            ),
                            color = TextMuted
                        )

                        OutlinedButton(
                            onClick = {
                                if (isGuestAccount) {
                                    showGuestSignOutDialog = true
                                } else {
                                    onSignOut()
                                }
                            },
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
                                .testTag("account_sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = if (isGuestAccount) "Changer de compte / Se connecter" else "Se déconnecter",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                deletePassword = ""
                                showDeleteDialog = true
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HunterCrimson.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = HunterCrimsonContainer,
                                contentColor = HunterCrimson
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("account_delete_button")
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = if (isGuestAccount) "Supprimer ce compte invité" else "Supprimer définitivement mon compte",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showGuestSignOutDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showGuestSignOutDialog = false },
            containerColor = RadarSlate,
            title = {
                Text(
                    text = "Quitter le compte invité ?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TacticalAmber
                )
            },
            text = {
                Text(
                    text = "Aucun email n'est encore lié à ce compte. Si vous quittez maintenant sans l'avoir sauvegardé, vous ne pourrez plus retrouver cette progression.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showGuestSignOutDialog = false
                        onSignOut()
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalAmber,
                        contentColor = Color(0xFF140D02)
                    )
                ) {
                    Text("Quitter quand même")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGuestSignOutDialog = false }) {
                    Text("Rester", color = TextSecondary)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showDeleteDialog = false },
            containerColor = RadarSlate,
            title = {
                Text(
                    text = "Supprimer le compte ?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = HunterCrimson
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Cette action est irréversible. Votre profil, vos statistiques serveur et vos accès seront supprimés.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (!isGuestAccount) {
                        OutlinedTextField(
                            value = deletePassword,
                            onValueChange = { deletePassword = it },
                            label = { Text("Mot de passe actuel") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            colors = authFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isGuestAccount || deletePassword.isNotBlank()) {
                            showDeleteDialog = false
                            onDeleteAccount(if (isGuestAccount) null else deletePassword)
                            deletePassword = ""
                        }
                    },
                    enabled = (isGuestAccount || deletePassword.isNotBlank()) && !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HunterCrimson,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }
}
