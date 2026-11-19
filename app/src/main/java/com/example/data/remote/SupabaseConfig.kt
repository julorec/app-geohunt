package com.example.data.remote

import com.example.BuildConfig

data class SupabaseCredentials(
    val url: String,
    val anonKey: String
) {
    val isConfigured: Boolean
        get() = isValidPair(url, anonKey)

    val restBaseUrl: String
        get() = "${url.trimEnd('/')}/rest/v1"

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
                anonKey = BuildConfig.SUPABASE_ANON_KEY
            )
        }
    }
}
