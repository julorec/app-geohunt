package com.example

import com.example.data.remote.OverpassZoneGenerator
import com.example.data.remote.SupabaseCodec
import com.example.data.remote.SupabaseCredentials
import com.example.data.local.MatchHistoryEntity
import com.example.domain.AgentState
import com.example.domain.ExtractionPenaltyMode
import com.example.domain.ExtractionPlacementMode
import com.example.domain.ExtractionSolver
import com.example.domain.ExtractionSubPhase
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.MatchConfig
import com.example.domain.MatchPhase
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CriticalFixesRegressionTest {

    @Test
    fun hostAsHunterStillTriggersPingWaveCounterWhenRunnersAreMasked() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            isHost = true,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "HôteChasseur", role = PlayerRole.HUNTER, isHuman = true, isHost = true),
                LobbyPlayer(id = "runner_1", callsign = "FuyardDist", role = PlayerRole.RUNNER, isHuman = true, isHost = false)
            ),
            boundaryMode = PlayBoundaryMode.NONE,
            durationSeconds = 300,
            headStartSeconds = 0,
            pingIntervalSeconds = 10
        )

        var state = engine.createInitialMatch(config, random = Random(1)).copy(
            agents = listOf(
                AgentState(
                    id = "human",
                    callsign = "HôteChasseur",
                    role = PlayerRole.HUNTER,
                    isHuman = true,
                    position = center
                ),
                // Remote runner masked to (0.0, 0.0) by anti-cheat
                AgentState(
                    id = "runner_1",
                    callsign = "FuyardDist",
                    role = PlayerRole.RUNNER,
                    isHuman = true,
                    position = GeoPoint(0.0, 0.0)
                )
            )
        )

        assertEquals(0, state.lastPingWaveTriggeredAtSec)
        repeat(10) {
            state = engine.tick(state, Random(1), remoteGuestMode = false, multiplayerAuthoritative = true)
        }
        assertEquals(
            "Host-is-Hunter must still advance lastPingWaveTriggeredAtSec even when runners are masked at (0,0)",
            10,
            state.lastPingWaveTriggeredAtSec
        )
        assertTrue("Masked runner must not emit fake (0,0) local ping", state.pings.isEmpty())
    }

    @Test
    fun extractionMultiplayerAuthoritativeNeverEliminatesMaskedRunnersOrMutatesHumanPrematurely() {
        val engine = ManhuntEngine()
        val z1 = GeoPoint(48.8566, 2.3522)
        val z2 = GeoUtils.offsetPoint(z1, 500.0, 90.0)

        // Case 1: Host is Hunter, remote runner masked at (0.0, 0.0) -> transition lock MUST NOT eliminate runner
        val hunterConfig = MatchConfig(
            center = z1,
            isHost = true,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Chasseur", role = PlayerRole.HUNTER, isHuman = true, isHost = true),
                LobbyPlayer(id = "runner_1", callsign = "Fuyard", role = PlayerRole.RUNNER, isHuman = true, isHost = false)
            ),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 100.0,
            durationSeconds = 900,
            headStartSeconds = 0,
            pingIntervalSeconds = 15,
            explicitGameMode = GameMode.EXTRACTION,
            extractionPhaseCount = 2,
            extractionZoneRadiusMeters = 100.0,
            extractionTransitionSeconds = 60,
            extractionHoldSeconds = 10,
            extractionPenaltyMode = ExtractionPenaltyMode.ELIMINATE,
            extractionPlacementMode = ExtractionPlacementMode.MANUAL,
            extractionZones = listOf(z1, z2)
        )

        var hunterState = engine.createInitialMatch(hunterConfig, random = Random(2)).copy(
            agents = listOf(
                AgentState(id = "human", callsign = "Chasseur", role = PlayerRole.HUNTER, isHuman = true, position = z1),
                AgentState(id = "runner_1", callsign = "Fuyard", role = PlayerRole.RUNNER, isHuman = true, position = GeoPoint(0.0, 0.0))
            )
        )
        repeat(110) {
            hunterState = engine.tick(hunterState, Random(2), multiplayerAuthoritative = true)
        }
        val remoteRunner = hunterState.agents.first { it.id == "runner_1" }
        assertFalse("Masked runner must NOT be eliminated locally in multiplayer", remoteRunner.captured)
        assertEquals(MatchPhase.HUNTING, hunterState.phase)

        // Case 2: Host is Runner completing final hold -> engine.tick must NOT mark human extracted before RPC
        val runnerConfig = hunterConfig.copy(playerRole = PlayerRole.RUNNER)
        var runnerState = engine.createInitialMatch(runnerConfig, random = Random(3))
        runnerState = engine.updateHumanPosition(runnerState, z2)
        // Reach end of phase 0 (45s) + transition (60s) + phase 1 pings (45s) + hold (10s)
        repeat(162) {
            runnerState = engine.tick(runnerState, Random(3), multiplayerAuthoritative = true)
        }
        assertFalse(
            "multiplayerAuthoritative tick must not locally mark human extracted before server RPC",
            runnerState.humanAgent?.extracted == true
        )
    }

    @Test
    fun extractionFinalHoldHasFourSecondGraceBeforeReset() {
        val z1 = GeoPoint(48.8566, 2.3522)
        val z2 = GeoUtils.offsetPoint(z1, 400.0, 90.0)
        val config = MatchConfig(
            center = z1,
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 100.0,
            durationSeconds = 900,
            headStartSeconds = 0,
            pingIntervalSeconds = 15,
            explicitGameMode = GameMode.EXTRACTION,
            extractionPhaseCount = 2,
            extractionZoneRadiusMeters = 100.0,
            extractionTransitionSeconds = 60,
            extractionHoldSeconds = 10,
            extractionPlacementMode = ExtractionPlacementMode.MANUAL,
            extractionZones = listOf(z1, z2)
        )
        // FINAL_HOLD begins at t = 45 (z1) + 60 (trans) + 45 (z2) = 150
        var ext = ExtractionSolver.computeState(config, 150, null, isHumanInsideFinalZone = true, incrementFinalHold = false)
        assertEquals(ExtractionSubPhase.FINAL_HOLD, ext.subPhase)

        // Accumulate 5 seconds inside final zone
        repeat(5) { i ->
            ext = ExtractionSolver.computeState(config, 151 + i, ext, isHumanInsideFinalZone = true, incrementFinalHold = true)
        }
        assertEquals(5, ext.finalHoldProgressSeconds)
        assertEquals(0, ext.finalHoldGraceSeconds)

        // Leave zone briefly for 3 seconds (< 4s grace): progress must be preserved!
        repeat(3) { i ->
            ext = ExtractionSolver.computeState(config, 156 + i, ext, isHumanInsideFinalZone = false, incrementFinalHold = true)
        }
        assertEquals("Progress must survive 3s GPS drift", 5, ext.finalHoldProgressSeconds)
        assertEquals(3, ext.finalHoldGraceSeconds)

        // Return inside zone: grace resets and progress resumes
        ext = ExtractionSolver.computeState(config, 159, ext, isHumanInsideFinalZone = true, incrementFinalHold = true)
        assertEquals(6, ext.finalHoldProgressSeconds)
        assertEquals(0, ext.finalHoldGraceSeconds)

        // Stay outside for 4 full grace seconds: progress is preserved through second 4
        repeat(4) { i ->
            ext = ExtractionSolver.computeState(config, 160 + i, ext, isHumanInsideFinalZone = false, incrementFinalHold = true)
        }
        assertEquals("Progress must survive through the 4th grace second", 6, ext.finalHoldProgressSeconds)
        assertEquals(4, ext.finalHoldGraceSeconds)

        // On the 5th consecutive second outside (> 4s grace): progress resets to 0
        ext = ExtractionSolver.computeState(config, 164, ext, isHumanInsideFinalZone = false, incrementFinalHold = true)
        assertEquals("Progress must reset after 4s grace expires", 0, ext.finalHoldProgressSeconds)
        assertEquals(0, ext.finalHoldGraceSeconds)
    }

    @Test
    fun initialGpsSnapAddsZeroDistanceEvenUnder250Meters() {
        val engine = ManhuntEngine()
        val initialCenter = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = initialCenter,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Moi", role = PlayerRole.RUNNER, isHuman = true, isHost = true),
                LobbyPlayer(id = "h1", callsign = "Chasseur", role = PlayerRole.HUNTER, isHuman = true, isHost = false)
            ),
            boundaryMode = PlayBoundaryMode.NONE,
            headStartSeconds = 0
        )
        var state = engine.createInitialMatch(config, random = Random(9))
        assertEquals(0.0, state.humanDistanceMeters, 0.001)

        // First real GPS fix 120m away must snap without counting distance
        val firstFix = GeoUtils.offsetPoint(initialCenter, 120.0, 90.0)
        state = engine.updateHumanPosition(state, firstFix)
        assertEquals("First GPS snap (<250m) must add 0m distance", 0.0, state.humanDistanceMeters, 0.001)

        // Second fix 50m further DOES accumulate distance
        val secondFix = GeoUtils.offsetPoint(firstFix, 50.0, 90.0)
        state = engine.updateHumanPosition(state, secondFix)
        assertTrue("Subsequent movement must accumulate distance (${state.humanDistanceMeters})", state.humanDistanceMeters in 45.0..55.0)
    }

    @Test
    fun grandHuntClockSyncAvoidsModuloPingJump() {
        val engine = ManhuntEngine()
        val config = MatchConfig(
            durationSeconds = 3600,
            headStartSeconds = 0,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Moi", role = PlayerRole.RUNNER, isHuman = true, isHost = true),
                LobbyPlayer(id = "h1", callsign = "Chasseur", role = PlayerRole.HUNTER, isHuman = true, isHost = false)
            )
        ).withGameMode(GameMode.GRAND_HUNT)

        val initial = engine.createInitialMatch(config, random = Random(5))
        // Simulate countdown currently sitting at 45s
        val midState = initial.copy(elapsedSeconds = 600, nextPingInSeconds = 45)
        val synced = engine.syncClockWithServer(
            state = midState,
            serverStatus = "HUNTING",
            serverOutcome = null,
            serverElapsedSeconds = 605
        )
        assertEquals(
            "Grand Hunt syncClockWithServer should decrement coherently instead of jumping via modulo",
            40,
            synced.nextPingInSeconds
        )
    }

    @Test
    fun formatDurationUsesHoursMinutesSecondsAtOneHourAndAbove() {
        assertEquals("00:00", GeoUtils.formatDuration(0))
        assertEquals("59:59", GeoUtils.formatDuration(3599))
        assertEquals("01:00:00", GeoUtils.formatDuration(3600))
        assertEquals("02:05:09", GeoUtils.formatDuration(7509))
    }

    @Test
    fun overpassQueryOmitsBuildingsAbove1500Meters() {
        val smallQuery = OverpassZoneGenerator.buildOverpassQuery("48.8,2.3,48.9,2.4", 1200.0)
        assertTrue("Small radius query should inspect buildings", smallQuery.contains("way[\"building\"]"))

        val largeQuery = OverpassZoneGenerator.buildOverpassQuery("48.8,2.3,48.9,2.4", 5000.0)
        assertFalse("Large radius query must omit way[\"building\"] to prevent OOM/timeout", largeQuery.contains("way[\"building\"]"))
    }

    @Test
    fun supabaseCredentialsEnforceHttpsAndRejectHttp() {
        assertFalse(SupabaseCredentials.isValidPair("http://insecure.supabase.co", "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key"))
        assertTrue(SupabaseCredentials.isValidPair("https://secure.supabase.co", "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key"))

        val httpCreds = SupabaseCredentials(
            url = "http://insecure.supabase.co",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key"
        )
        try {
            @Suppress("UNUSED_VARIABLE")
            val ws = httpCreds.realtimeWebSocketUrl
            fail("realtimeWebSocketUrl must reject non-HTTPS URLs")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun encodeRecordMatchRpcIncludesMatchIdOnlyWhenProvided() {
        val entry = MatchHistoryEntity(
            arenaName = "Arène",
            playerRole = "Fuyard",
            outcome = "Victoire",
            playerWon = true,
            durationElapsedSeconds = 300,
            distanceMeters = 900.0,
            capturesCount = 0,
            evasionsCount = 1,
            scoreEarned = 325,
            pingIntervalSeconds = 30,
            zoneRadiusMeters = 500.0
        )
        val withoutId = SupabaseCodec.encodeRecordMatchRpc("p-1", "Lynx", entry)
        assertFalse(withoutId.has("p_match_id"))

        val withId = SupabaseCodec.encodeRecordMatchRpc("p-1", "Lynx", entry, matchId = "match-abc")
        assertEquals("match-abc", withId.getString("p_match_id"))
    }

    @Test
    fun gameModeTemporarilyDisabledFlagsMatchExpectedAvailability() {
        assertTrue(GameMode.CLASSIC.isEnabled)
        assertFalse(GameMode.CLASSIC.isTemporarilyDisabled)
        assertTrue(GameMode.ZOMBIE.isEnabled)
        assertFalse(GameMode.ZOMBIE.isTemporarilyDisabled)

        assertTrue(GameMode.STORM.isTemporarilyDisabled)
        assertFalse(GameMode.STORM.isEnabled)
        assertTrue(GameMode.EXTRACTION.isTemporarilyDisabled)
        assertFalse(GameMode.EXTRACTION.isEnabled)
        assertTrue(GameMode.GRAND_HUNT.isTemporarilyDisabled)
        assertFalse(GameMode.GRAND_HUNT.isEnabled)
    }

    @Test
    fun formatFriendlyRpcErrorTranslatesPostgrestSchemaCacheErrors() {
        val service = com.example.data.remote.SupabaseService(
            credentials = SupabaseCredentials(
                url = "https://example.supabase.co",
                anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key"
            )
        )
        val pgrst202 = IllegalStateException(
            """HTTP 404: {"code":"PGRST202","message":"Could not find the function public.upsert_host_match(...) in the schema cache"}"""
        )
        val friendly202 = service.formatFriendlyRpcError(pgrst202, "upsert_host_match")
        assertTrue(friendly202.contains("upsert_host_match"))
        assertTrue(friendly202.contains("schema.sql"))
        assertFalse(friendly202.contains("PGRST202"))

        val pgrst203 = IllegalStateException(
            """HTTP 300: {"code":"PGRST203","message":"Could not choose the best candidate function"}"""
        )
        val friendly203 = service.formatFriendlyRpcError(pgrst203, "upsert_host_match")
        assertTrue(friendly203.contains("surcharge", ignoreCase = true))

        val genericJson = IllegalStateException(
            """HTTP 400: {"message":"Code de salon invalide."}"""
        )
        assertEquals("Code de salon invalide.", service.formatFriendlyRpcError(genericJson, "upsert_host_match"))
    }

    @Test
    fun encodeUpsertHostMatchRpcMatchesExtendedAndLegacySignatures() {
        val config = MatchConfig(center = GeoPoint(48.8566, 2.3522))
        val extended = SupabaseCodec.encodeUpsertHostMatchRpc("00000000-0000-0000-0000-000000000001", config, includeExtendedModes = true)
        assertEquals(23, extended.length())
        assertTrue(extended.has("p_game_mode"))
        assertTrue(extended.has("p_mode_seed"))
        assertTrue(extended.has("p_mode_options"))

        val legacy = SupabaseCodec.encodeUpsertHostMatchRpc("00000000-0000-0000-0000-000000000001", config, includeExtendedModes = false)
        assertEquals(20, legacy.length())
        assertFalse(legacy.has("p_game_mode"))
        assertFalse(legacy.has("p_mode_seed"))
        assertFalse(legacy.has("p_mode_options"))
    }
}
