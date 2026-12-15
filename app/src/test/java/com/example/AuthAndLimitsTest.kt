package com.example

import com.example.data.auth.AuthCallbackResult
import com.example.data.auth.AuthSession
import com.example.data.auth.AuthValidator
import com.example.data.remote.SupabaseCredentials
import com.example.domain.GeoPoint
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.MatchQrCodec
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.StormShrinkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthAndLimitsTest {

    @Test
    fun matchLimitsExposeExpected15MinAnd20KmCeilings() {
        assertEquals(900, MatchLimits.MAX_PING_INTERVAL_SECONDS)
        assertEquals(900, MatchLimits.MAX_STORM_WAVE_INTERVAL_SECONDS)
        assertEquals(900, MatchLimits.MAX_HEAD_START_SECONDS)
        assertEquals(120, MatchLimits.MAX_DURATION_MINUTES)
        assertEquals(7200, MatchLimits.MAX_DURATION_SECONDS)
        assertEquals(20_000.0, MatchLimits.MAX_ZONE_RADIUS_METERS, 0.001)
        assertEquals(10_000.0, MatchLimits.MAX_STORM_MIN_RADIUS_METERS, 0.001)

        assertEquals(900, MatchLimits.PING_INTERVAL_STOPS.last())
        assertEquals(900, MatchLimits.STORM_WAVE_INTERVAL_STOPS.last())
        assertEquals(900, MatchLimits.HEAD_START_STOPS.last())
        assertEquals(120, MatchLimits.DURATION_MINUTES_STOPS.last())
        assertEquals(20_000.0, MatchLimits.ZONE_RADIUS_STOPS_METERS.last(), 0.001)
        assertEquals(10_000.0, MatchLimits.STORM_MIN_RADIUS_STOPS_METERS.last(), 0.001)

        assertEquals("0s", MatchLimits.formatIntervalShort(0))
        assertEquals("45s", MatchLimits.formatIntervalShort(45))
        assertEquals("15 min", MatchLimits.formatIntervalShort(900))
        assertEquals("2m 30s", MatchLimits.formatIntervalShort(150))

        assertEquals(
            MatchLimits.PING_INTERVAL_STOPS.lastIndex,
            MatchLimits.nearestIntStopIndex(MatchLimits.PING_INTERVAL_STOPS, 900)
        )
        assertEquals(
            MatchLimits.ZONE_RADIUS_STOPS_METERS.lastIndex,
            MatchLimits.nearestDoubleStopIndex(MatchLimits.ZONE_RADIUS_STOPS_METERS, 20_000.0)
        )
    }

    @Test
    fun matchQrCodecPreserves15MinIntervalsAnd20KmRadius() {
        val config = MatchConfig(
            sessionCode = "908172",
            arenaName = "Grande Zone 20km",
            center = GeoPoint(48.8566, 2.3522),
            isHost = true,
            hostCallsign = "Commandant",
            playerRole = PlayerRole.HUNTER,
            playerCallsign = "Commandant",
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 20_000.0,
            durationSeconds = 7200,
            headStartSeconds = 900,
            pingIntervalSeconds = 900,
            shrinkingZoneEnabled = true,
            stormShrinkMode = StormShrinkMode.WAVES,
            stormMinRadiusMeters = 5_000.0,
            stormWaveIntervalSeconds = 900
        )

        val qrPayload = MatchQrCodec.encode(config)
        val decodedQr = MatchQrCodec.decode(qrPayload, joinerCallsign = "Invité")
        assertNotNull(decodedQr)
        assertEquals(20_000.0, decodedQr!!.initialRadiusMeters, 0.5)
        assertEquals(900, decodedQr.pingIntervalSeconds)
        assertEquals(900, decodedQr.headStartSeconds)
        assertEquals(7200, decodedQr.durationSeconds)
        assertEquals(5_000.0, decodedQr.stormMinRadiusMeters, 0.5)
        assertEquals(900, decodedQr.stormWaveIntervalSeconds)
    }

    @Test
    fun authValidatorChecksEmailPasswordAndCallsign() {
        assertTrue(AuthValidator.isValidEmail("agent.tactique+1@geohunt.fr"))
        assertTrue(AuthValidator.isValidEmail("  USER@Example.COM "))
        assertFalse(AuthValidator.isValidEmail("pas-un-email"))
        assertFalse(AuthValidator.isValidEmail("double..dot@example.com"))
        assertFalse(AuthValidator.isValidEmail(".lead@example.com"))
        assertFalse(AuthValidator.isValidEmail(""))

        val weakShort = AuthValidator.evaluatePassword("abc12")
        assertFalse(weakShort.isValid)
        assertNotNull(AuthValidator.passwordValidationErrorFr("abc12"))

        val weakNoDigit = AuthValidator.evaluatePassword("motdepassesanschiffre")
        assertFalse(weakNoDigit.isValid)
        assertNotNull(AuthValidator.passwordValidationErrorFr("motdepassesanschiffre"))

        val validBasic = AuthValidator.evaluatePassword("geohunt2026")
        assertTrue(validBasic.isValid)
        assertNull(AuthValidator.passwordValidationErrorFr("geohunt2026"))

        val strong = AuthValidator.evaluatePassword("GeoHunt!2026#Alpha")
        assertTrue(strong.isValid)
        assertEquals(4, strong.score)

        assertEquals("Faucon 42", AuthValidator.sanitizeCallsign("  Faucon\n\t  42  "))
        assertEquals(20, AuthValidator.sanitizeCallsign("A".repeat(40)).length)
    }

    @Test
    fun authCallbackUriParserValidatesSchemeHostAndPayloads() {
        val recoveryUri = "${SupabaseCredentials.AUTH_REDIRECT_URL}#access_token=tok_rec_123&refresh_token=ref_456&expires_in=3600&type=recovery"
        val parsedRecovery = AuthValidator.parseAuthCallbackUri(recoveryUri)
        assertTrue(parsedRecovery is AuthCallbackResult.RecoverySession)
        val rec = parsedRecovery as AuthCallbackResult.RecoverySession
        assertEquals("tok_rec_123", rec.accessToken)
        assertEquals("ref_456", rec.refreshToken)
        assertEquals(3600L, rec.expiresInSec)

        val tokenHashUri = "${SupabaseCredentials.AUTH_REDIRECT_URL}?token_hash=hash_xyz&type=recovery"
        val parsedHash = AuthValidator.parseAuthCallbackUri(tokenHashUri)
        assertTrue(parsedHash is AuthCallbackResult.TokenHashFlow)
        assertEquals("hash_xyz", (parsedHash as AuthCallbackResult.TokenHashFlow).tokenHash)

        val errorUri = "${SupabaseCredentials.AUTH_REDIRECT_URL}#error=access_denied&error_description=otp_expired"
        val parsedErr = AuthValidator.parseAuthCallbackUri(errorUri)
        assertTrue(parsedErr is AuthCallbackResult.Error)

        // Rejects foreign schemes or wrong hosts
        assertNull(AuthValidator.parseAuthCallbackUri("https://evil.example/auth-callback#access_token=abc&type=recovery"))
        assertNull(AuthValidator.parseAuthCallbackUri("manhuntgps://wrong-host#access_token=abc&type=recovery"))
        assertNull(AuthValidator.parseAuthCallbackUri(""))
    }

    @Test
    fun authSessionExpiryRespectsLeeway() {
        val now = 1_750_000_000L
        val fresh = AuthSession(
            accessToken = "tok",
            refreshToken = "ref",
            expiresAtEpochSec = now + 3600L,
            userId = "00000000-0000-0000-0000-000000000042",
            email = "agent@geohunt.fr",
            emailConfirmed = true,
            callsign = "Faucon-7"
        )
        assertFalse(fresh.isExpired(nowEpochSec = now))
        assertTrue(fresh.copy(expiresAtEpochSec = now + 30L).isExpired(nowEpochSec = now, leewaySec = 60L))
        assertTrue(fresh.copy(expiresAtEpochSec = now - 5L).isExpired(nowEpochSec = now))
    }

    @Test
    fun supabaseCredentialsUsesHttpsConfirmationPageWhenConfigured() {
        val withPage = SupabaseCredentials(
            url = "https://proj.supabase.co",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key",
            authRedirectUrl = "https://jules.github.io/geohunt/auth-callback/"
        )
        assertEquals(
            "https://jules.github.io/geohunt/auth-callback/",
            withPage.effectiveAuthRedirectUrl
        )

        val fallbackEmpty = withPage.copy(authRedirectUrl = "")
        assertEquals(SupabaseCredentials.AUTH_REDIRECT_URL, fallbackEmpty.effectiveAuthRedirectUrl)

        val fallbackHttpRejected = withPage.copy(authRedirectUrl = "http://insecure.example/auth-callback")
        assertEquals(SupabaseCredentials.AUTH_REDIRECT_URL, fallbackHttpRejected.effectiveAuthRedirectUrl)

        val fallbackPlaceholder = withPage.copy(authRedirectUrl = "https://YOUR_GITHUB_USER.github.io/YOUR_REPO/auth-callback/")
        assertEquals(SupabaseCredentials.AUTH_REDIRECT_URL, fallbackPlaceholder.effectiveAuthRedirectUrl)

        val guestSession = AuthSession(
            accessToken = "tok",
            refreshToken = "ref",
            expiresAtEpochSec = 2_000_000_000L,
            userId = "00000000-0000-0000-0000-000000000099",
            email = "",
            isAnonymous = true,
            callsign = "Faucon-12"
        )
        assertFalse(guestSession.hasLinkedEmail)
        assertTrue(guestSession.copy(email = "agent@geohunt.fr", isAnonymous = false).hasLinkedEmail)
    }
}
