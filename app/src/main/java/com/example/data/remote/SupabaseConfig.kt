package com.example.data.remote

import com.example.BuildConfig

data class SupabaseCredentials(
    val url: String,
    val anonKey: String,
    val authRedirectUrl: String = ""
) {
    val isConfigured: Boolean
        get() = isValidPair(url, anonKey)

    val restBaseUrl: String
        get() = "${url.trimEnd('/')}/rest/v1"

    val authBaseUrl: String
        get() = "${url.trimEnd('/')}/auth/v1"

    val effectiveAuthRedirectUrl: String
        get() {
            val candidate = authRedirectUrl.trim()
            return if (isValidHttpsRedirectUrl(candidate)) candidate else AUTH_REDIRECT_URL
        }

    val realtimeWebSocketUrl: String
        get() {
            val trimmed = url.trimEnd('/')
            val wsSchemeUrl = when {
                trimmed.startsWith("https://") -> "wss://${trimmed.removePrefix("https://")}"
                trimmed.startsWith("http://") -> "ws://${trimmed.removePrefix("http://")}"
                else -> "wss://$trimmed"
            }
            return "$wsSchemeUrl/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
        }

    companion object {
        const val AUTH_REDIRECT_SCHEME = "manhuntgps"
        const val AUTH_REDIRECT_HOST = "auth-callback"
        const val AUTH_REDIRECT_URL = "$AUTH_REDIRECT_SCHEME://$AUTH_REDIRECT_HOST"

        fun isValidHttpsRedirectUrl(raw: String): Boolean {
            val clean = raw.trim()
            if (!clean.startsWith("https://")) return false
            if (clean.contains("YOUR_", ignoreCase = true) || clean.any { it.isWhitespace() }) return false
            val hostPart = clean.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
            return hostPart.contains('.') && hostPart.length >= 4
        }

        fun isValidPair(url: String, anonKey: String): Boolean {
            val cleanUrl = url.trim()
            val cleanKey = anonKey.trim()
            if (cleanUrl.isBlank() || cleanKey.isBlank()) return false
            if (cleanUrl.contains("YOUR_PROJECT_REF", ignoreCase = true)) return false
            if (cleanKey.contains("YOUR_SUPABASE_ANON_KEY", ignoreCase = true)) return false
            return (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) && cleanKey.length >= 16
        }

        fun fromBuildConfig(): SupabaseCredentials {
            return SupabaseCredentials(
                url = BuildConfig.SUPABASE_URL,
                anonKey = BuildConfig.SUPABASE_ANON_KEY,
                authRedirectUrl = BuildConfig.AUTH_REDIRECT_URL
            )
        }
    }
}
