package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.auth.AuthValidator
import com.example.data.remote.AdminUserRecord
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.StormViolet
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AdminCreateUserDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (email: String, password: String, callsign: String, autoConfirm: Boolean) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var callsign by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var autoConfirm by remember { mutableStateOf(true) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = RadarSlate,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = "Ajouter un utilisateur",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; localError = null },
                    label = { Text("Adresse email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_create_email_input")
                )

                OutlinedTextField(
                    value = callsign,
                    onValueChange = { callsign = it.take(24) },
                    label = { Text("Pseudo en jeu (optionnel)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_create_callsign_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; localError = null },
                    label = { Text("Mot de passe (8+ car.)") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Masquer le mot de passe" else "Afficher le mot de passe",
                                tint = TextSecondary
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_create_password_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Activer immédiatement", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "Confirme l'email automatiquement",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = autoConfirm,
                        onCheckedChange = { autoConfirm = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = RunnerEmerald
                        )
                    )
                }

                if (localError != null) {
                    Text(
                        text = localError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = HunterCrimson
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedEmail = AuthValidator.normalizeEmail(email)
                    val pwdErr = AuthValidator.passwordValidationErrorFr(password)
                    when {
                        !AuthValidator.isValidEmail(trimmedEmail) ->
                            localError = "Adresse email invalide."
                        pwdErr != null ->
                            localError = pwdErr
                        else ->
                            onCreate(trimmedEmail, password, callsign.trim(), autoConfirm)
                    }
                },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("admin_create_confirm_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ObsidianBg)
                    Spacer(Modifier.width(6.dp))
                }
                Text("Créer", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}

@Composable
fun AdminEditUserDialog(
    user: AdminUserRecord,
    currentUserId: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        callsign: String,
        totalPoints: Int,
        matchesPlayed: Int,
        wins: Int,
        totalCaptures: Int,
        totalEscapes: Int,
        newPassword: String?,
        isAdmin: Boolean?
    ) -> Unit
) {
    val isSelf = user.id == currentUserId
    var callsign by remember(user.id) { mutableStateOf(user.callsign) }
    var pointsText by remember(user.id) { mutableStateOf(user.totalPoints.toString()) }
    var matchesText by remember(user.id) { mutableStateOf(user.matchesPlayed.toString()) }
    var winsText by remember(user.id) { mutableStateOf(user.wins.toString()) }
    var capturesText by remember(user.id) { mutableStateOf(user.totalCaptures.toString()) }
    var escapesText by remember(user.id) { mutableStateOf(user.totalEscapes.toString()) }
    var newPassword by remember(user.id) { mutableStateOf("") }
    var isAdminFlag by remember(user.id) { mutableStateOf(user.isAdmin) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = RadarSlate,
        shape = RoundedCornerShape(18.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Modifier l'utilisateur",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = user.email.ifBlank { "Compte invité (${user.id.take(8)}…)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = callsign,
                    onValueChange = { callsign = it.take(24) },
                    label = { Text("Pseudo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pointsText,
                        onValueChange = { pointsText = it.filter(Char::isDigit).take(7) },
                        label = { Text("Points") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = matchesText,
                        onValueChange = { matchesText = it.filter(Char::isDigit).take(6) },
                        label = { Text("Parties") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = winsText,
                        onValueChange = { winsText = it.filter(Char::isDigit).take(6) },
                        label = { Text("Victoires") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = capturesText,
                        onValueChange = { capturesText = it.filter(Char::isDigit).take(6) },
                        label = { Text("Captures") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = escapesText,
                        onValueChange = { escapesText = it.filter(Char::isDigit).take(6) },
                        label = { Text("Évasions") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!user.isAnonymous && user.email.isNotBlank()) {
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; localError = null },
                        label = { Text("Nouveau mot de passe (optionnel)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Droits administrateur", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                text = if (isSelf) "Votre propre rôle admin est protégé" else "Autoriser l'accès à la console admin",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = isAdminFlag,
                            enabled = !isSelf,
                            onCheckedChange = { isAdminFlag = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = StormViolet
                            )
                        )
                    }
                }

                if (localError != null) {
                    Text(localError!!, style = MaterialTheme.typography.bodySmall, color = HunterCrimson)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanPwd = newPassword.trim()
                    if (cleanPwd.isNotEmpty()) {
                        val pwdErr = AuthValidator.passwordValidationErrorFr(cleanPwd)
                        if (pwdErr != null) {
                            localError = pwdErr
                            return@Button
                        }
                    }
                    onSave(
                        callsign.trim().ifBlank { "Joueur" },
                        pointsText.toIntOrNull() ?: 0,
                        matchesText.toIntOrNull() ?: 0,
                        winsText.toIntOrNull() ?: 0,
                        capturesText.toIntOrNull() ?: 0,
                        escapesText.toIntOrNull() ?: 0,
                        cleanPwd.ifEmpty { null },
                        if (!user.isAnonymous && user.email.isNotBlank() && !isSelf) isAdminFlag else null
                    )
                },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("admin_edit_save_button")
            ) {
                Text("Enregistrer", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}

@Composable
fun AdminConfirmDeleteUserDialog(
    user: AdminUserRecord,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = RadarSlate,
        shape = RoundedCornerShape(18.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteForever,
                contentDescription = null,
                tint = HunterCrimson,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = "Supprimer ${user.callsign} ?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = user.email.ifBlank { "Compte invité (${user.id.take(8)}…)" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TacticalAmber
                )
                Text(
                    text = "Cette action supprime définitivement son compte Auth Supabase, son profil, ses statistiques (${user.totalPoints} pts) et ses participations actives. Action irréversible.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = HunterCrimson, contentColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("admin_delete_confirm_button")
            ) {
                Text("Supprimer", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isBusy,
                border = BorderStroke(1.dp, SurfaceBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}
