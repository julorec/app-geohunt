package com.example.data.auth

import com.example.data.remote.SupabaseCredentials
import java.net.URLDecoder

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String = "",
    val emailConfirmed: Boolean = false,
    val callsign: String? = null,
    val isAnonymous: Boolean = false,
    val pendingEmail: String? = null
) {
    val hasLinkedEmail: Boolean
        get() = !isAnonymous && email.isNotBlank()

    fun isExpired(nowEpochSec: Long = System.currentTimeMillis() / 1000L, leewaySec: Long = 60L): Boolean {
        return expiresAtEpochSec <= nowEpochSec + leewaySec
    }
}

data class AuthUserInfo(
    val userId: String,
    val email: String,
    val emailConfirmed: Boolean,
    val callsign: String? = null,
    val isAnonymous: Boolean = false,
    val pendingEmail: String? = null
)

sealed interface AuthSignUpOutcome {
    data class SignedIn(val session: AuthSession) : AuthSignUpOutcome
    data class ConfirmationRequired(val email: String) : AuthSignUpOutcome
}

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data class Authenticated(val session: AuthSession) : AuthState
    data class RecoveryPending(
        val accessToken: String,
        val refreshToken: String?,
        val email: String?
    ) : AuthState
}

data class PasswordStrength(
    val score: Int, // 0..4
    val labelFr: String,
    val isValid: Boolean,
    val hasMinLength: Boolean,
    val hasLetter: Boolean,
    val hasDigit: Boolean,
    val hasUpperAndLower: Boolean,
    val hasSymbol: Boolean
)

sealed interface AuthCallbackResult {
    data class RecoverySession(
        val accessToken: String,
        val refreshToken: String?,
        val expiresInSec: Long
    ) : AuthCallbackResult

    data class SignedInSession(
        val accessToken: String,
        val refreshToken: String,
        val expiresInSec: Long
    ) : AuthCallbackResult

    data class TokenHashFlow(
        val tokenHash: String,
        val type: String
    ) : AuthCallbackResult

    data class Error(val messageFr: String) : AuthCallbackResult
}

object AuthValidator {
    private const val MAX_EMAIL_LENGTH = 254
    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_PASSWORD_LENGTH = 128
    const val MAX_CALLSIGN_LENGTH = 20

    private val EMAIL_REGEX = Regex(
        pattern = "^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,24}$"
    )

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        val email = normalizeEmail(raw)
        if (email.isBlank() || email.length > MAX_EMAIL_LENGTH) return false
        if (email.contains("..") || email.startsWith(".") || email.endsWith(".")) return false
        return EMAIL_REGEX.matches(email)
    }

    fun sanitizeCallsign(raw: String): String {
        return raw.trim()
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .take(MAX_CALLSIGN_LENGTH)
    }

    fun evaluatePassword(password: String): PasswordStrength {
        val hasMinLength = password.length in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH
        val hasLetter = password.any { it.isLetter() }
        val hasDigit = password.any { it.isDigit() }
        val hasUpper = password.any { it.isUpperCase() }
        val hasLower = password.any { it.isLowerCase() }
        val hasUpperAndLower = hasUpper && hasLower
        val hasSymbol = password.any { !it.isLetterOrDigit() && !it.isWhitespace() }

        val isValid = hasMinLength && hasLetter && hasDigit
        val score = when {
            password.isEmpty() -> 0
            !isValid -> 1
            password.length >= 12 && hasUpperAndLower && hasSymbol -> 4
            password.length >= 10 && (hasUpperAndLower || hasSymbol) -> 3
            else -> 2
        }
        val label = when (score) {
            0 -> "Vide"
            1 -> "Trop faible"
            2 -> "Correct"
            3 -> "Solide"
            else -> "Très solide"
        }
        return PasswordStrength(
            score = score,
            labelFr = label,
            isValid = isValid,
            hasMinLength = hasMinLength,
            hasLetter = hasLetter,
            hasDigit = hasDigit,
            hasUpperAndLower = hasUpperAndLower,
            hasSymbol = hasSymbol
        )
    }

    fun passwordValidationErrorFr(password: String): String? {
        if (password.length < MIN_PASSWORD_LENGTH) {
            return "Le mot de passe doit contenir au moins $MIN_PASSWORD_LENGTH caractères."
        }
        if (password.length > MAX_PASSWORD_LENGTH) {
            return "Le mot de passe dépasse la limite de $MAX_PASSWORD_LENGTH caractères."
        }
        if (!password.any { it.isLetter() } || !password.any { it.isDigit() }) {
            return "Le mot de passe doit inclure au moins une lettre et un chiffre."
        }
        return null
    }

    fun parseAuthCallbackUri(uriString: String?): AuthCallbackResult? {
        val raw = uriString?.trim().orEmpty()
        if (raw.isBlank()) return null

        val schemeSep = raw.indexOf("://")
        if (schemeSep <= 0) return null
        val scheme = raw.substring(0, schemeSep).lowercase()
        if (scheme != SupabaseCredentials.AUTH_REDIRECT_SCHEME) return null

        val afterScheme = raw.substring(schemeSep + 3)
        val hostEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) afterScheme.length else it }
        val host = afterScheme.substring(0, hostEnd).lowercase()
        if (host != SupabaseCredentials.AUTH_REDIRECT_HOST) return null

        val hashIdx = raw.indexOf('#')
        val queryIdx = raw.indexOf('?')
        val queryPart = when {
            queryIdx >= 0 && (hashIdx < 0 || queryIdx < hashIdx) -> {
                val end = if (hashIdx > queryIdx) hashIdx else raw.length
                raw.substring(queryIdx + 1, end)
            }
            else -> ""
        }
        val fragmentPart = if (hashIdx >= 0 && hashIdx + 1 < raw.length) {
            raw.substring(hashIdx + 1)
        } else {
            ""
        }

        val params = LinkedHashMap<String, String>()
        parseQueryParams(queryPart, params)
        parseQueryParams(fragmentPart, params)

        val errorDesc = params["error_description"] ?: params["error"]
        if (!errorDesc.isNullOrBlank()) {
            return AuthCallbackResult.Error(mapServerErrorToFrench(errorDesc, 400))
        }

        val type = params["type"]?.lowercase().orEmpty()
        val accessToken = params["access_token"].orEmpty()
        val refreshToken = params["refresh_token"].orEmpty()
        val expiresIn = params["expires_in"]?.toLongOrNull()?.coerceIn(60L, 604_800L) ?: 3600L

        if (accessToken.isNotBlank()) {
            return if (type == "recovery") {
                AuthCallbackResult.RecoverySession(
                    accessToken = accessToken,
                    refreshToken = refreshToken.ifBlank { null },
                    expiresInSec = expiresIn
                )
            } else if (refreshToken.isNotBlank()) {
                AuthCallbackResult.SignedInSession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresInSec = expiresIn
                )
            } else {
                AuthCallbackResult.Error("Lien de connexion incomplet. Réessayez.")
            }
        }

        val tokenHash = params["token_hash"].orEmpty()
        if (tokenHash.isNotBlank() && type.isNotBlank()) {
            return AuthCallbackResult.TokenHashFlow(tokenHash = tokenHash, type = type)
        }

        return null
    }

    private fun parseQueryParams(raw: String, out: MutableMap<String, String>) {
        if (raw.isBlank()) return
        raw.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eqIdx = pair.indexOf('=')
            val key = decodePart(if (eqIdx >= 0) pair.substring(0, eqIdx) else pair)
            val value = if (eqIdx >= 0) decodePart(pair.substring(eqIdx + 1)) else ""
            if (key.isNotBlank()) {
                out[key] = value
            }
        }
    }

    private fun decodePart(value: String): String {
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    fun mapServerErrorToFrench(rawMessage: String, httpCode: Int): String {
        val m = rawMessage.lowercase()
        return when {
            m.contains("invalid login credentials") || m.contains("invalid_credentials") ->
                "Email ou mot de passe incorrect."
            m.contains("email not confirmed") || m.contains("email_not_confirmed") ->
                "Votre adresse email n'est pas encore confirmée. Vérifiez votre boîte mail."
            m.contains("user already registered") || m.contains("user_already_exists") || m.contains("email_exists") ->
                "Un compte existe déjà avec cette adresse email."
            m.contains("same_password") || m.contains("different from the old password") ->
                "Le nouveau mot de passe doit être différent de l'ancien."
            m.contains("weak_password") || m.contains("password should be at least") ->
                "Mot de passe trop faible. Utilisez au moins 8 caractères avec lettres et chiffres."
            m.contains("over_email_send_rate_limit") || m.contains("rate limit") || httpCode == 429 ->
                "Trop de tentatives. Patientez une minute avant de réessayer."
            m.contains("otp_expired") || m.contains("token has expired") || m.contains("expired") ->
                "Ce code ou lien de récupération a expiré. Demandez-en un nouveau."
            m.contains("invalid otp") || m.contains("token is invalid") || m.contains("otp_disabled") ->
                "Code de récupération invalide."
            m.contains("email_address_invalid") || m.contains("unable to validate email") ->
                "Adresse email invalide."
            m.contains("anonymous_provider_disabled") || m.contains("anonymous sign-ins are disabled") ->
                "Activez « Anonymous Sign-Ins » dans Supabase Dashboard → Authentication → Providers pour le démarrage rapide."
            m.contains("signup_disabled") ->
                "Les inscriptions sont temporairement désactivées sur le serveur."
            httpCode == 401 ->
                "Session expirée. Veuillez vous reconnecter."
            httpCode in 500..599 ->
                "Serveur d'authentification momentanément indisponible. Réessayez."
            else -> "Opération impossible. Vérifiez votre connexion et réessayez."
        }
    }
}
