package com.example.data.auth

import com.example.data.remote.SupabaseCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Client HTTP dédié à Supabase Auth (GoTrue v1).
 * Gère inscription, connexion email/mot de passe, rafraîchissement JWT,
 * récupération de compte par email (lien profond ou code OTP 6 chiffres),
 * changement de mot de passe, changement d'email et déconnexion serveur.
 */
class SupabaseAuthService(
    private val credentials: SupabaseCredentials = SupabaseCredentials.fromBuildConfig()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() = credentials.isConfigured

    private fun requestBuilder(url: String, bearerToken: String? = null): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", credentials.anonKey)
            .header("Content-Type", "application/json")
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        return builder
    }

    private suspend fun execute(request: Request): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Backend Supabase non configuré dans les secrets du projet.")
            )
        }
        runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMsg = extractErrorMessage(body)
                    throw IllegalStateException(
                        AuthValidator.mapServerErrorToFrench(serverMsg, response.code)
                    )
                }
                body
            }
        }
    }

    suspend fun signUp(
        email: String,
        password: String,
        callsign: String
    ): Result<AuthSignUpOutcome> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val cleanCallsign = AuthValidator.sanitizeCallsign(callsign)
        val redirect = URLEncoder.encode(credentials.effectiveAuthRedirectUrl, "UTF-8")
        val payload = JSONObject().apply {
            put("email", normalizedEmail)
            put("password", password)
            if (cleanCallsign.isNotBlank()) {
                put("data", JSONObject().apply { put("callsign", cleanCallsign) })
            }
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/signup?redirect_to=$redirect")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            val obj = JSONObject(body)
            val session = parseSessionFromJson(obj, fallbackEmail = normalizedEmail)
            if (session != null) {
                AuthSignUpOutcome.SignedIn(session)
            } else {
                // Supabase renvoie uniquement l'objet user quand la confirmation par email est active
                val returnedEmail = obj.optString("email", "").ifBlank {
                    obj.optJSONObject("user")?.optString("email", "").orEmpty()
                }.ifBlank { normalizedEmail }
                AuthSignUpOutcome.ConfirmationRequired(returnedEmail)
            }
        }
    }

    /**
     * Crée un compte authentifié rapide sans email (Supabase Anonymous Sign-In)
     * permettant de jouer immédiatement tout en conservant un vrai auth.uid() côté serveur.
     */
    suspend fun signInAnonymously(callsign: String): Result<AuthSession> {
        val cleanCallsign = AuthValidator.sanitizeCallsign(callsign)
        val payload = JSONObject().apply {
            if (cleanCallsign.isNotBlank()) {
                put("data", JSONObject().apply { put("callsign", cleanCallsign) })
            }
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/signup")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseSessionFromJson(JSONObject(body))
                ?: throw IllegalStateException("Impossible de créer la session rapide.")
        }
    }

    suspend fun signIn(email: String, password: String): Result<AuthSession> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val payload = JSONObject().apply {
            put("email", normalizedEmail)
            put("password", password)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/token?grant_type=password")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseSessionFromJson(JSONObject(body), fallbackEmail = normalizedEmail)
                ?: throw IllegalStateException("Session serveur incomplète.")
        }
    }

    suspend fun refreshSession(refreshToken: String): Result<AuthSession> {
        val payload = JSONObject().apply {
            put("refresh_token", refreshToken)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/token?grant_type=refresh_token")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseSessionFromJson(JSONObject(body))
                ?: throw IllegalStateException("Impossible de renouveler la session.")
        }
    }

    suspend fun fetchCurrentUser(accessToken: String): Result<AuthUserInfo> {
        val req = requestBuilder("${credentials.authBaseUrl}/user", bearerToken = accessToken)
            .get()
            .build()

        return execute(req).mapCatching { body ->
            parseUserInfo(JSONObject(body))
                ?: throw IllegalStateException("Profil de compte introuvable.")
        }
    }

    suspend fun sendPasswordRecoveryEmail(email: String): Result<Unit> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val redirect = URLEncoder.encode(credentials.effectiveAuthRedirectUrl, "UTF-8")
        val payload = JSONObject().apply {
            put("email", normalizedEmail)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/recover?redirect_to=$redirect")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).map { }
    }

    suspend fun verifyRecoveryOtp(email: String, code: String): Result<AuthSession> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val payload = JSONObject().apply {
            put("type", "recovery")
            put("email", normalizedEmail)
            put("token", code.trim())
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/verify")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseSessionFromJson(JSONObject(body), fallbackEmail = normalizedEmail)
                ?: throw IllegalStateException("Code de récupération invalide ou expiré.")
        }
    }

    suspend fun verifyTokenHash(tokenHash: String, type: String): Result<AuthSession> {
        val payload = JSONObject().apply {
            put("type", type)
            put("token_hash", tokenHash.trim())
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/verify")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseSessionFromJson(JSONObject(body))
                ?: throw IllegalStateException("Lien expiré ou déjà utilisé.")
        }
    }

    suspend fun resendSignupConfirmation(email: String): Result<Unit> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val redirect = URLEncoder.encode(credentials.effectiveAuthRedirectUrl, "UTF-8")
        val payload = JSONObject().apply {
            put("type", "signup")
            put("email", normalizedEmail)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/resend?redirect_to=$redirect")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).map { }
    }

    suspend fun updatePassword(accessToken: String, newPassword: String): Result<AuthUserInfo> {
        val payload = JSONObject().apply {
            put("password", newPassword)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/user", bearerToken = accessToken)
            .put(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseUserInfo(JSONObject(body))
                ?: throw IllegalStateException("Mise à jour du mot de passe incomplète.")
        }
    }

    suspend fun updateEmail(accessToken: String, newEmail: String): Result<AuthUserInfo> {
        val normalizedEmail = AuthValidator.normalizeEmail(newEmail)
        val redirect = URLEncoder.encode(credentials.effectiveAuthRedirectUrl, "UTF-8")
        val payload = JSONObject().apply {
            put("email", normalizedEmail)
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/user?redirect_to=$redirect", bearerToken = accessToken)
            .put(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).mapCatching { body ->
            parseUserInfo(JSONObject(body))
                ?: throw IllegalStateException("Mise à jour de l'email incomplète.")
        }
    }

    /**
     * Convertit un compte invité anonyme en compte permanent protégé par email + mot de passe,
     * en conservant exactement le même user_id (auth.uid()) et toute la progression existante.
     */
    suspend fun linkEmailAndPassword(
        accessToken: String,
        email: String,
        password: String
    ): Result<AuthUserInfo> {
        val normalizedEmail = AuthValidator.normalizeEmail(email)
        val redirect = URLEncoder.encode(credentials.effectiveAuthRedirectUrl, "UTF-8")
        val combinedPayload = JSONObject().apply {
            put("email", normalizedEmail)
            put("password", password)
        }.toString()

        val combinedReq = requestBuilder("${credentials.authBaseUrl}/user?redirect_to=$redirect", bearerToken = accessToken)
            .put(combinedPayload.toRequestBody(jsonMediaType))
            .build()

        val combinedResult = execute(combinedReq).mapCatching { body ->
            parseUserInfo(JSONObject(body))
                ?: throw IllegalStateException("Sauvegarde du compte incomplète.")
        }
        if (combinedResult.isSuccess) return combinedResult

        val errMsg = combinedResult.exceptionOrNull()?.message.orEmpty().lowercase()
        val requiresEmailFirst = errMsg.contains("confirm") ||
            errMsg.contains("verified") ||
            errMsg.contains("email") && errMsg.contains("mot de passe")
        if (!requiresEmailFirst) {
            return combinedResult
        }

        // Fallback uniquement si Supabase exige la confirmation d'email avant de définir le mot de passe
        val emailOnlyPayload = JSONObject().apply {
            put("email", normalizedEmail)
        }.toString()
        val emailOnlyReq = requestBuilder("${credentials.authBaseUrl}/user?redirect_to=$redirect", bearerToken = accessToken)
            .put(emailOnlyPayload.toRequestBody(jsonMediaType))
            .build()

        return execute(emailOnlyReq).mapCatching { body ->
            val info = parseUserInfo(JSONObject(body))
                ?: throw IllegalStateException("Envoi de l'email de confirmation incomplet.")
            info.copy(pendingEmail = info.pendingEmail ?: normalizedEmail)
        }
    }

    suspend fun updateUserCallsignMetadata(accessToken: String, callsign: String): Result<Unit> {
        val clean = AuthValidator.sanitizeCallsign(callsign)
        if (clean.isBlank()) return Result.success(Unit)
        val payload = JSONObject().apply {
            put("data", JSONObject().apply { put("callsign", clean) })
        }.toString()

        val req = requestBuilder("${credentials.authBaseUrl}/user", bearerToken = accessToken)
            .put(payload.toRequestBody(jsonMediaType))
            .build()

        return execute(req).map { }
    }

    suspend fun signOut(accessToken: String): Result<Unit> {
        val req = requestBuilder("${credentials.authBaseUrl}/logout", bearerToken = accessToken)
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    companion object {
        fun extractErrorMessage(body: String): String {
            return runCatching {
                val obj = JSONObject(body)
                listOf(
                    obj.optString("error_code", ""),
                    obj.optString("msg", ""),
                    obj.optString("message", ""),
                    obj.optString("error_description", ""),
                    obj.optString("error", "")
                ).firstOrNull { it.isNotBlank() }.orEmpty()
            }.getOrDefault(body)
        }

        fun parseSessionFromJson(obj: JSONObject, fallbackEmail: String = ""): AuthSession? {
            val accessToken = obj.optString("access_token", "").trim()
            val refreshToken = obj.optString("refresh_token", "").trim()
            if (accessToken.isBlank() || refreshToken.isBlank()) return null

            val nowSec = System.currentTimeMillis() / 1000L
            val expiresAt = obj.optLong("expires_at", 0L).takeIf { it > nowSec }
                ?: (nowSec + obj.optLong("expires_in", 3600L).coerceIn(60L, 604_800L))

            val userObj = obj.optJSONObject("user")
            val userInfo = userObj?.let { parseUserInfo(it) }
            val userId = userInfo?.userId.orEmpty()
            val email = userInfo?.email?.ifBlank { fallbackEmail } ?: fallbackEmail
            val isAnonymous = userInfo?.isAnonymous ?: email.isBlank()
            if (userId.isBlank()) return null
            if (!isAnonymous && email.isBlank()) return null

            return AuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochSec = expiresAt,
                userId = userId,
                email = email,
                emailConfirmed = userInfo?.emailConfirmed ?: false,
                callsign = userInfo?.callsign,
                isAnonymous = isAnonymous,
                pendingEmail = userInfo?.pendingEmail
            )
        }

        fun parseUserInfo(obj: JSONObject): AuthUserInfo? {
            val id = obj.optString("id", "").trim()
            if (id.isBlank()) return null
            val email = if (obj.isNull("email")) "" else obj.optString("email", "").trim().lowercase()
            val pendingEmail = if (obj.isNull("new_email")) {
                null
            } else {
                obj.optString("new_email", "").trim().lowercase().ifBlank { null }
            }
            val confirmedAt = if (obj.isNull("email_confirmed_at")) {
                ""
            } else {
                obj.optString("email_confirmed_at", "").trim()
            }
            val confirmedLegacy = if (obj.isNull("confirmed_at")) {
                ""
            } else {
                obj.optString("confirmed_at", "").trim()
            }
            val isAnonFlag = obj.optBoolean("is_anonymous", email.isBlank())
            val isAnonymous = isAnonFlag || email.isBlank()
            val metadata = obj.optJSONObject("user_metadata")
            val callsign = metadata?.optString("callsign", "")?.trim()?.ifBlank { null }
            return AuthUserInfo(
                userId = id,
                email = email,
                emailConfirmed = confirmedAt.isNotBlank() || confirmedLegacy.isNotBlank(),
                callsign = callsign,
                isAnonymous = isAnonymous,
                pendingEmail = pendingEmail
            )
        }
    }
}
