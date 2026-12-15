package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CallsignGenerator
import com.example.data.local.ManhuntDatabase
import com.example.data.local.ManhuntRepository
import com.example.data.local.MatchHistoryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.remote.RemoteMatchPlayer
import com.example.data.remote.SupabaseCodec
import com.example.data.remote.SupabaseCredentials
import com.example.domain.GeoPoint
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.MatchConfig
import com.example.domain.MatchOutcome
import com.example.domain.MatchPhase
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.RemoteAgentSync
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SupabaseCodecAndSyncTest {

    @Test
    fun credentialsValidationRejectsPlaceholdersAndBuildsUrls() {
        assertFalse(
            SupabaseCredentials.isValidPair(
                "https://YOUR_PROJECT_REF.supabase.co",
                "YOUR_SUPABASE_ANON_KEY"
            )
        )
        assertFalse(SupabaseCredentials.isValidPair("", "abc"))

        val creds = SupabaseCredentials(
            url = "https://xyzcompany.supabase.co/",
            anonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key"
        )
        assertTrue(creds.isConfigured)
        assertEquals("https://xyzcompany.supabase.co/rest/v1", creds.restBaseUrl)
        assertEquals(
            "wss://xyzcompany.supabase.co/realtime/v1/websocket?apikey=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.valid_key&vsn=1.0.0",
            creds.realtimeWebSocketUrl
        )
    }

    @Test
    fun matchAndRosterCodecRoundTripsPolygonAndRoles() {
        val center = GeoPoint(48.8566, 2.3522)
        val poly = listOf(
            GeoPoint(48.8570, 2.3520),
            GeoPoint(48.8570, 2.3540),
            GeoPoint(48.8550, 2.3530)
        )
        val config = MatchConfig(
            sessionCode = "778899",
            arenaName = "Parc Supabase",
            center = center,
            isHost = true,
            hostCallsign = "Hôte-1",
            playerRole = PlayerRole.HUNTER,
            playerCallsign = "Hôte-1",
            boundaryMode = PlayBoundaryMode.POLYGON,
            initialRadiusMeters = 600.0,
            boundaryPolygon = poly,
            durationSeconds = 900,
            headStartSeconds = 20,
            pingIntervalSeconds = 30,
            capturedBecomesHunter = true
        )

        val encodedMatch = SupabaseCodec.encodeMatchUpsert("uuid-host", config, status = "LOBBY")
        val remotePlayersJson = """
            [
              {"player_id":"uuid-host","callsign":"Hôte-1","role":"HUNTER","is_human":true,"is_host":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":48.8566,"lon":2.3522,"bearing_deg":0.0,"accuracy_meters":10.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null},
              {"player_id":"uuid-guest","callsign":"Invité-2","role":"RUNNER","is_human":true,"is_host":false,"secret_code":"4242","captured":false,"out_of_zone":false,"lat":48.8571,"lon":2.3531,"bearing_deg":90.0,"accuracy_meters":12.0,"last_ping_lat":48.8570,"last_ping_lon":2.3530,"last_ping_at_sec":30}
            ]
        """.trimIndent()
        val players = SupabaseCodec.decodeRemoteMatchPlayers(remotePlayersJson)
        val decodedForGuest = SupabaseCodec.decodeMatchConfigFromRow(
            row = encodedMatch,
            players = players,
            localPlayerId = "uuid-guest",
            localCallsign = "Invité-2"
        )

        assertFalse(decodedForGuest.isHost)
        assertEquals("778899", decodedForGuest.sessionCode)
        assertEquals(PlayBoundaryMode.POLYGON, decodedForGuest.boundaryMode)
        assertEquals(3, decodedForGuest.boundaryPolygon.size)
        assertEquals(PlayerRole.RUNNER, decodedForGuest.playerRole)
        assertTrue(decodedForGuest.capturedBecomesHunter)
        assertEquals(30, decodedForGuest.pingIntervalSeconds)
    }

    @Test
    fun visibilityFilterHidesHuntersFromRunnersAndSecretCodesFromHunters() {
        val players = listOf(
            RemoteMatchPlayer(
                playerId = "hunter-1",
                callsign = "Chasseur",
                role = PlayerRole.HUNTER,
                isHuman = true,
                isHost = true,
                secretCode = "",
                captured = false,
                outOfZone = false,
                lat = 48.85,
                lon = 2.35,
                bearingDeg = 0.0,
                accuracyMeters = 8f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            ),
            RemoteMatchPlayer(
                playerId = "runner-in",
                callsign = "FuyardInZone",
                role = PlayerRole.RUNNER,
                isHuman = true,
                isHost = false,
                secretCode = "8192",
                captured = false,
                outOfZone = false,
                lat = 48.86,
                lon = 2.36,
                bearingDeg = 45.0,
                accuracyMeters = 12f,
                lastPingLat = 48.859,
                lastPingLon = 2.359,
                lastPingAtSec = 30
            ),
            RemoteMatchPlayer(
                playerId = "runner-oob",
                callsign = "FuyardHorsZone",
                role = PlayerRole.RUNNER,
                isHuman = true,
                isHost = false,
                secretCode = "7731",
                captured = false,
                outOfZone = true,
                lat = 48.89,
                lon = 2.39,
                bearingDeg = 90.0,
                accuracyMeters = 12f,
                lastPingLat = 48.88,
                lastPingLon = 2.38,
                lastPingAtSec = 30
            )
        )

        // Runner view: must NOT include hunter-1, and must strip other runners' secret codes
        val runnerView = SupabaseCodec.filterVisiblePlayersForViewer("runner-in", players)
        assertFalse(runnerView.any { it.playerId == "hunter-1" })
        assertEquals("8192", runnerView.first { it.playerId == "runner-in" }.secretCode)
        assertEquals("", runnerView.first { it.playerId == "runner-oob" }.secretCode)

        // Hunter view: must NEVER see runner secret codes, and must NOT receive live coords of in-zone runner
        val hunterView = SupabaseCodec.filterVisiblePlayersForViewer("hunter-1", players)
        val inZoneRunnerSeenByHunter = hunterView.first { it.playerId == "runner-in" }
        assertEquals("", inZoneRunnerSeenByHunter.secretCode)
        assertEquals(0.0, inZoneRunnerSeenByHunter.lat, 0.0001)
        assertEquals(48.859, inZoneRunnerSeenByHunter.lastPingLat!!, 0.0001)

        val oobRunnerSeenByHunter = hunterView.first { it.playerId == "runner-oob" }
        assertEquals("", oobRunnerSeenByHunter.secretCode)
        assertEquals(48.89, oobRunnerSeenByHunter.lat, 0.0001)
    }

    @Test
    fun mergeRemotePlayersReplacesOldPingsAndEndsMatchOnRemoteCapture() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            isHost = false,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "MoiChasseur", role = PlayerRole.HUNTER, isHuman = true, isHost = false),
                LobbyPlayer(id = "remote-runner", callsign = "FuyardDist", role = PlayerRole.RUNNER, isHuman = true, isHost = true)
            ),
            headStartSeconds = 0,
            pingIntervalSeconds = 30
        )
        var state = engine.createInitialMatch(config, random = Random(5))

        // First 30s ping wave from server
        state = engine.mergeRemotePlayers(
            state = state,
            localPlayerId = "my-uuid",
            remotePlayers = listOf(
                RemoteAgentSync(
                    id = "my-uuid",
                    callsign = "MoiChasseur",
                    role = PlayerRole.HUNTER,
                    position = center,
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false
                ),
                RemoteAgentSync(
                    id = "remote-runner",
                    callsign = "FuyardDist",
                    role = PlayerRole.RUNNER,
                    position = GeoPoint(0.0, 0.0),
                    bearingDeg = 12.0,
                    captured = false,
                    outOfZone = false,
                    lastPingPosition = GeoPoint(48.8580, 2.3530),
                    lastPingAtSec = 30
                )
            )
        )
        assertEquals(1, state.pings.size)
        assertEquals(30, state.pings.first().emittedAtSecond)

        // Second 30s ping wave at t=60 replaces old t=30 ping completely
        state = engine.mergeRemotePlayers(
            state = state,
            localPlayerId = "my-uuid",
            remotePlayers = listOf(
                RemoteAgentSync(
                    id = "my-uuid",
                    callsign = "MoiChasseur",
                    role = PlayerRole.HUNTER,
                    position = center,
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false
                ),
                RemoteAgentSync(
                    id = "remote-runner",
                    callsign = "FuyardDist",
                    role = PlayerRole.RUNNER,
                    position = GeoPoint(0.0, 0.0),
                    bearingDeg = 12.0,
                    captured = false,
                    outOfZone = false,
                    lastPingPosition = GeoPoint(48.8595, 2.3545),
                    lastPingAtSec = 60
                )
            )
        )
        assertEquals(1, state.pings.size)
        assertEquals(60, state.pings.first().emittedAtSecond)

        // Remote capture finishes the match
        state = engine.mergeRemotePlayers(
            state = state,
            localPlayerId = "my-uuid",
            remotePlayers = listOf(
                RemoteAgentSync(
                    id = "my-uuid",
                    callsign = "MoiChasseur",
                    role = PlayerRole.HUNTER,
                    position = center,
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false
                ),
                RemoteAgentSync(
                    id = "remote-runner",
                    callsign = "FuyardDist",
                    role = PlayerRole.RUNNER,
                    position = GeoPoint(0.0, 0.0),
                    bearingDeg = 12.0,
                    captured = true,
                    outOfZone = false
                )
            )
        )
        assertEquals(MatchPhase.FINISHED, state.phase)
        assertEquals(MatchOutcome.HUNTERS_WIN, state.outcome)
        assertTrue(state.pings.isEmpty())
    }

    @Test
    fun captureAndRecordMatchCodecsParseServerResponses() {
        val captureJson = """
            {"ok":true,"error":null,"target_player_id":"r1","target_callsign":"Spectre","converted_to_hunter":true,"match_finished":false}
        """.trimIndent()
        val parsedCapture = SupabaseCodec.decodeCaptureResult(captureJson)
        assertTrue(parsedCapture.ok)
        assertNull(parsedCapture.error)
        assertEquals("Spectre", parsedCapture.targetCallsign)
        assertTrue(parsedCapture.convertedToHunter)
        assertFalse(parsedCapture.matchFinished)

        val rpcJson = SupabaseCodec.encodeRecordMatchRpc(
            playerId = "11111111-1111-1111-1111-111111111111",
            callsign = "Faucon-482",
            entry = MatchHistoryEntity(
                arenaName = "Secteur libre",
                playerRole = "Fuyard",
                outcome = "Victoire des Fuyards",
                playerWon = true,
                durationElapsedSeconds = 420,
                distanceMeters = 1850.0,
                capturesCount = 0,
                evasionsCount = 2,
                scoreEarned = 760,
                pingIntervalSeconds = 30,
                zoneRadiusMeters = 500.0
            )
        )
        assertEquals("Faucon-482", rpcJson.getString("p_callsign"))
        assertEquals(760, rpcJson.getInt("p_score_earned"))
        assertFalse("Server RPC must not carry match history details", rpcJson.has("p_arena_name"))
        assertFalse("Server RPC must not carry match_id history link", rpcJson.has("p_match_id"))
    }

    @Test
    fun avatarDataRoundTripsAcrossPlayerMatchLobbyAndFixedPing() {
        val sampleAvatar = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val upsertJson = SupabaseCodec.encodePlayerUpsert(
            playerId = "uuid-host",
            callsign = "Ombre",
            favoriteRole = "Chasseur",
            avatarData = sampleAvatar
        )
        assertEquals(sampleAvatar, upsertJson.getString("avatar_data"))

        val remotePlayersJson = """
            [
              {"player_id":"uuid-host","callsign":"Hôte","avatar_data":"$sampleAvatar","role":"HUNTER","is_human":true,"is_host":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":48.85,"lon":2.35,"bearing_deg":0.0,"accuracy_meters":10.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null},
              {"player_id":"uuid-runner","callsign":"FuyardPhoto","avatar_data":null,"role":"RUNNER","is_human":true,"is_host":false,"secret_code":"1234","captured":false,"out_of_zone":false,"lat":48.86,"lon":2.36,"bearing_deg":0.0,"accuracy_meters":10.0,"last_ping_lat":48.86,"lon_unused":0,"last_ping_lon":2.36,"last_ping_at_sec":30}
            ]
        """.trimIndent()
        val decodedPlayers = SupabaseCodec.decodeRemoteMatchPlayers(remotePlayersJson)
        assertEquals(sampleAvatar, decodedPlayers[0].avatarData)
        assertNull(decodedPlayers[1].avatarData)

        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Hôte", role = PlayerRole.HUNTER, isHuman = true, isHost = true, avatarData = sampleAvatar),
                LobbyPlayer(id = "uuid-runner", callsign = "FuyardPhoto", role = PlayerRole.RUNNER, isHuman = true, isHost = false, avatarData = sampleAvatar)
            ),
            headStartSeconds = 0
        )
        val initial = engine.createInitialMatch(config, random = Random(1))
        val synced = engine.mergeRemotePlayers(
            state = initial,
            localPlayerId = "uuid-host",
            remotePlayers = listOf(
                RemoteAgentSync(
                    id = "uuid-host",
                    callsign = "Hôte",
                    role = PlayerRole.HUNTER,
                    position = center,
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false,
                    avatarData = sampleAvatar
                ),
                RemoteAgentSync(
                    id = "uuid-runner",
                    callsign = "FuyardPhoto",
                    role = PlayerRole.RUNNER,
                    position = GeoPoint(0.0, 0.0),
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false,
                    lastPingPosition = GeoPoint(48.86, 2.36),
                    lastPingAtSec = 30,
                    avatarData = sampleAvatar
                )
            )
        )
        assertEquals(sampleAvatar, synced.agents.first { it.id == "uuid-runner" }.avatarData)
        assertEquals(sampleAvatar, synced.pings.first().avatarData)
        assertEquals("FuyardPhoto", synced.pings.first().callsign)
    }

    @Test
    fun lobbyVisibilityKeepsHostVisibleToRunnerAndHostTransferSwitchesIsHost() {
        val players = listOf(
            RemoteMatchPlayer(
                playerId = "uuid-host",
                callsign = "HôteAlpha",
                role = PlayerRole.HUNTER,
                isHuman = true,
                isHost = true,
                secretCode = "",
                captured = false,
                outOfZone = false,
                lat = 48.8566,
                lon = 2.3522,
                bearingDeg = 0.0,
                accuracyMeters = 8f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            ),
            RemoteMatchPlayer(
                playerId = "uuid-guest",
                callsign = "InvitéFuyard",
                role = PlayerRole.RUNNER,
                isHuman = true,
                isHost = false,
                secretCode = "4821",
                captured = false,
                outOfZone = false,
                lat = 48.8570,
                lon = 2.3530,
                bearingDeg = 0.0,
                accuracyMeters = 8f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            )
        )

        // In LOBBY, Runner guest MUST see the Hunter host (with masked coordinates) so teams are valid
        val lobbyForGuest = SupabaseCodec.filterVisiblePlayersForViewer(
            viewerPlayerId = "uuid-guest",
            players = players,
            isLobby = true
        )
        assertEquals(2, lobbyForGuest.size)
        assertTrue(lobbyForGuest.any { it.playerId == "uuid-host" && it.role == PlayerRole.HUNTER })
        assertEquals(0.0, lobbyForGuest.first { it.playerId == "uuid-host" }.lat, 0.0001)

        // Host transfer RPC response & promoted MatchConfig
        val leaveJson = """
            {"left":true,"transferred":true,"new_host_id":"uuid-guest","new_host_callsign":"InvitéFuyard","aborted":false}
        """.trimIndent()
        val parsedLeave = SupabaseCodec.decodeLeaveLobbyResult(leaveJson)
        assertTrue(parsedLeave.transferred)
        assertEquals("uuid-guest", parsedLeave.newHostId)
        assertEquals("InvitéFuyard", parsedLeave.newHostCallsign)

        val promotedMatchRow = org.json.JSONObject().apply {
            put("session_code", "433454")
            put("host_player_id", "uuid-guest")
            put("host_callsign", "InvitéFuyard")
            put("arena_name", "Salon")
            put("center_lat", 48.8566)
            put("center_lon", 2.3522)
        }
        val promotedPlayers = listOf(players[1].copy(isHost = true))
        val promotedConfig = SupabaseCodec.decodeMatchConfigFromRow(
            row = promotedMatchRow,
            players = promotedPlayers,
            localPlayerId = "uuid-guest",
            localCallsign = "InvitéFuyard"
        )
        assertTrue(promotedConfig.isHost)
        assertEquals("InvitéFuyard", promotedConfig.hostCallsign)
    }

    @Test
    fun readyGatingAndServerMatchStateSnapshotDecodeWork() {
        val notReadyConfig = MatchConfig(
            isHost = true,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Hôte", role = PlayerRole.HUNTER, isHuman = true, isHost = true, isReady = true),
                LobbyPlayer(id = "guest-1", callsign = "Invité1", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = false)
            )
        )
        assertFalse(notReadyConfig.allGuestsReady)

        val readyConfig = notReadyConfig.copy(
            lobbyPlayers = notReadyConfig.lobbyPlayers.map { it.copy(isReady = true) }
        )
        assertTrue(readyConfig.allGuestsReady)

        val rpcJson = """
            {
              "found": true,
              "match_id": "match-uuid-1",
              "status": "HUNTING",
              "outcome": null,
              "server_elapsed_sec": 48,
              "match_row": {
                "id": "match-uuid-1",
                "session_code": "123456",
                "host_player_id": "uuid-host",
                "host_callsign": "HôteAlpha",
                "arena_name": "Parc Test",
                "status": "HUNTING",
                "outcome": null,
                "boundary_mode": "CIRCLE",
                "center_lat": 48.8566,
                "center_lon": 2.3522,
                "initial_radius_meters": 500.0,
                "boundary_polygon": [],
                "duration_seconds": 600,
                "head_start_seconds": 30,
                "ping_interval_seconds": 30,
                "shrinking_zone_enabled": false,
                "captured_becomes_hunter": true
              },
              "players": [
                {"player_id":"uuid-host","callsign":"HôteAlpha","role":"HUNTER","is_human":true,"is_host":true,"is_ready":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":48.8566,"lon":2.3522,"bearing_deg":0.0,"accuracy_meters":8.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null},
                {"player_id":"uuid-guest","callsign":"FuyardPrêt","role":"RUNNER","is_human":true,"is_host":false,"is_ready":true,"secret_code":"5678","captured":false,"out_of_zone":false,"lat":48.8570,"lon":2.3530,"bearing_deg":90.0,"accuracy_meters":10.0,"last_ping_lat":48.8569,"last_ping_lon":2.3529,"last_ping_at_sec":30}
              ]
            }
        """.trimIndent()

        val snapshot = SupabaseCodec.decodeMatchStateSnapshot(
            json = rpcJson,
            viewerPlayerId = "uuid-guest",
            viewerCallsign = "FuyardPrêt"
        )
        assertTrue(snapshot != null)
        assertEquals("match-uuid-1", snapshot?.matchId)
        assertEquals("HUNTING", snapshot?.status)
        assertEquals(48, snapshot?.serverElapsedSec)
        assertTrue(snapshot?.config?.allGuestsReady == true)
        assertTrue(snapshot?.config?.amIReady == true)
        assertEquals(PlayerRole.RUNNER, snapshot?.config?.playerRole)
        assertEquals(1, snapshot?.players?.size) // Runner viewer only sees Runner player
        assertEquals("5678", snapshot?.players?.first()?.secretCode)
    }

    @Test
    fun randomCallsignAndStableDeviceUuidPreventDuplicates() {
        val generatedSet = (1..20).map { CallsignGenerator.generate(Random(it * 1337)) }.toSet()
        assertTrue("Generated callsigns should vary across installs", generatedSet.size > 15)
        assertTrue(generatedSet.all { it.isNotBlank() && it.length <= 20 && it.contains("-") })

        val idA1 = CallsignGenerator.stableUuidForDevice("device_abc_123456")
        val idA2 = CallsignGenerator.stableUuidForDevice("device_abc_123456")
        val idB = CallsignGenerator.stableUuidForDevice("device_xyz_999999")
        assertEquals("Same device must derive same unique server UUID", idA1, idA2)
        assertNotEquals("Different devices must derive distinct UUIDs", idA1, idB)

        val syncPayload = SupabaseCodec.encodeRegisterOrSyncPlayerRpc(
            playerId = idA1,
            callsign = "Lynx-321",
            avatarData = null,
            isDefaultCallsign = true
        )
        assertEquals(idA1, syncPayload.getString("p_player_id"))
        assertTrue(syncPayload.getBoolean("p_is_default_callsign"))

        val decodedProfile = SupabaseCodec.decodeRemotePlayerProfile(
            """{"id":"$idA1","callsign":"MonVraiPseudo","avatar_data":null,"favorite_role":"Fuyard","total_points":1250,"wins":4,"matches_played":7,"captures":3,"evasions":2}"""
        )
        assertEquals("MonVraiPseudo", decodedProfile?.callsign)
        assertEquals(1250, decodedProfile?.totalPoints)
    }

    @Test
    fun localMatchHistoryIsCappedToTenAndDeletesOldestMatches() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ManhuntDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.manhuntDao()
            val repo = ManhuntRepository(dao, PreferencesRepository(context))

            for (i in 1..13) {
                repo.recordMatch(
                    playerId = "uuid-local-test",
                    callsign = "Lynx-404",
                    entry = MatchHistoryEntity(
                        arenaName = "Partie #$i",
                        playerRole = if (i % 2 == 0) "Chasseur" else "Fuyard",
                        outcome = "Victoire",
                        playerWon = true,
                        durationElapsedSeconds = 120 + i,
                        distanceMeters = 500.0 + i,
                        capturesCount = 1,
                        evasionsCount = 0,
                        scoreEarned = 250,
                        pingIntervalSeconds = 30,
                        zoneRadiusMeters = 500.0,
                        playedAtEpochMs = 1_700_000_000_000L + (i * 60_000L)
                    )
                )
            }

            val stored = dao.getAllMatchHistoryOnce()
            assertEquals("Local match history must strictly retain 10 matches", 10, stored.size)
            assertEquals("Partie #13", stored.first().arenaName)
            assertEquals("Partie #4", stored.last().arenaName)
            assertFalse(stored.any { it.arenaName == "Partie #1" || it.arenaName == "Partie #2" || it.arenaName == "Partie #3" })
        } finally {
            db.close()
        }
    }

    @Test
    fun appReleaseStorageUrlResolutionAndUpdateEvaluationWork() {
        val baseUrl = "https://xyzcompany.supabase.co/"
        val storageReleaseJson = """
            [
              {
                "latest_version_code": 4,
                "min_supported_version_code": 2,
                "latest_version_name": "1.3",
                "release_notes": "Nouveau radar + corrections synchro",
                "storage_bucket": "app-releases",
                "storage_path": "android/manhunt v1.3.apk",
                "download_url": null
              }
            ]
        """.trimIndent()

        val release = SupabaseCodec.decodeAppReleaseInfo(storageReleaseJson, baseUrl)
        assertTrue(release != null)
        assertEquals(
            "https://xyzcompany.supabase.co/storage/v1/object/public/app-releases/android/manhunt%20v1.3.apk",
            release?.downloadUrl
        )
        assertEquals("1.3", release?.latestVersionName)

        // Version 1 < minSupported (2) -> RequiredBlocked
        assertTrue(
            SupabaseCodec.evaluateAppUpdateStatus(1, release) is com.example.data.remote.AppUpdateStatus.RequiredBlocked
        )
        // Version 2 >= minSupported (2) and < latest (4) -> OptionalAvailable
        assertTrue(
            SupabaseCodec.evaluateAppUpdateStatus(2, release) is com.example.data.remote.AppUpdateStatus.OptionalAvailable
        )
        // Version 4 >= latest (4) -> UpToDate
        assertEquals(
            com.example.data.remote.AppUpdateStatus.UpToDate,
            SupabaseCodec.evaluateAppUpdateStatus(4, release)
        )

        // Explicit download_url overrides storage_path when provided
        val directUrlJson = """
            {"latest_version_code":5,"min_supported_version_code":1,"latest_version_name":"1.4","release_notes":"","storage_bucket":"app-releases","storage_path":"ignored.apk","download_url":"https://example.com/manhunt-1.4.apk"}
        """.trimIndent()
        val directRelease = SupabaseCodec.decodeAppReleaseInfo(directUrlJson, baseUrl)
        assertEquals("https://example.com/manhunt-1.4.apk", directRelease?.downloadUrl)
    }

    @Test
    fun hunterOutOfZoneIsClearedAndEmptyCloseAndLastCapturedDecodeWork() {
        val rawPlayers = listOf(
            RemoteMatchPlayer(
                playerId = "hunter-oob",
                callsign = "ChasseurDehors",
                role = PlayerRole.HUNTER,
                isHuman = true,
                isHost = true,
                secretCode = "",
                captured = false,
                outOfZone = true,
                lat = 48.90,
                lon = 2.40,
                bearingDeg = 0.0,
                accuracyMeters = 8f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            ),
            RemoteMatchPlayer(
                playerId = "runner-1",
                callsign = "Fuyard",
                role = PlayerRole.RUNNER,
                isHuman = true,
                isHost = false,
                secretCode = "4321",
                captured = false,
                outOfZone = true,
                lat = 48.91,
                lon = 2.41,
                bearingDeg = 0.0,
                accuracyMeters = 8f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            )
        )

        val hunterView = SupabaseCodec.filterVisiblePlayersForViewer("hunter-oob", rawPlayers)
        assertFalse(
            "Hunter must never have outOfZone=true even if raw row set it",
            hunterView.first { it.playerId == "hunter-oob" }.outOfZone
        )
        assertTrue(
            "Uncaptured Runner outside zone must still be marked outOfZone",
            hunterView.first { it.playerId == "runner-1" }.outOfZone
        )

        val runnerView = SupabaseCodec.filterVisiblePlayersForViewer("runner-1", rawPlayers)
        assertFalse("Runner must never see hunter even if hunter had outOfZone=true", runnerView.any { it.playerId == "hunter-oob" })

        val finishedStateJson = """
            {
              "found": true,
              "match_id": "match-uuid-99",
              "status": "FINISHED",
              "outcome": "HUNTERS_WIN",
              "last_captured_player_id": "runner-1",
              "server_elapsed_sec": 240,
              "match_row": {
                "id": "match-uuid-99",
                "session_code": "654321",
                "host_player_id": "hunter-oob",
                "host_callsign": "ChasseurDehors",
                "arena_name": "Parc Final",
                "status": "FINISHED",
                "outcome": "HUNTERS_WIN",
                "last_captured_player_id": "runner-1",
                "boundary_mode": "CIRCLE",
                "center_lat": 48.8566,
                "center_lon": 2.3522,
                "initial_radius_meters": 500.0,
                "boundary_polygon": [],
                "duration_seconds": 600,
                "head_start_seconds": 180,
                "ping_interval_seconds": 30,
                "shrinking_zone_enabled": false,
                "captured_becomes_hunter": true
              },
              "players": [
                {"player_id":"hunter-oob","callsign":"ChasseurDehors","role":"HUNTER","is_human":true,"is_host":true,"is_ready":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":48.8566,"lon":2.3522,"bearing_deg":0.0,"accuracy_meters":8.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null},
                {"player_id":"runner-1","callsign":"Fuyard","role":"HUNTER","is_human":true,"is_host":false,"is_ready":true,"secret_code":"4321","captured":false,"out_of_zone":false,"lat":48.8570,"lon":2.3530,"bearing_deg":0.0,"accuracy_meters":8.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null}
              ]
            }
        """.trimIndent()
        val snapshot = SupabaseCodec.decodeMatchStateSnapshot(finishedStateJson, "runner-1", "Fuyard")
        assertEquals("runner-1", snapshot?.lastCapturedPlayerId)
        assertEquals(180, snapshot?.config?.headStartSeconds)

        val closedLeaveJson = """
            {"left":true,"transferred":false,"new_host_id":null,"new_host_callsign":null,"aborted":true,"closed":true}
        """.trimIndent()
        val parsedClosed = SupabaseCodec.decodeLeaveLobbyResult(closedLeaveJson)
        assertTrue(parsedClosed.aborted)
        assertTrue(parsedClosed.closed)
    }

    @Test
    fun versionResetToZeroAndEmulatorTimestampEvaluationWork() {
        val baseUrl = "https://xyzcompany.supabase.co"
        val tOld = "2026-11-19T12:00:00Z"
        val tBuild5 = "2026-11-19T14:00:00Z"
        val tResetZero = "2026-11-19T16:00:00.123456+00:00"

        val build5Sec = SupabaseCodec.parseIsoTimestampToEpochSec(tBuild5)
        val resetZeroSec = SupabaseCodec.parseIsoTimestampToEpochSec(tResetZero)
        assertTrue(build5Sec > SupabaseCodec.parseIsoTimestampToEpochSec(tOld))
        assertTrue(resetZeroSec > build5Sec)

        // 1. Emulateur compilé plus récemment (tBuild5) alors que le serveur est encore sur une vieille release (tOld, v99)
        val oldServerReleaseJson = """
            {"latest_version_code":99,"min_supported_version_code":2,"latest_version_name":"1.99","release_notes":"Old","storage_bucket":"app-releases","storage_path":"android/old.apk","download_url":null,"updated_at":"$tOld"}
        """.trimIndent()
        val oldServerRelease = SupabaseCodec.decodeAppReleaseInfo(oldServerReleaseJson, baseUrl)
        assertEquals(
            com.example.data.remote.AppUpdateStatus.UpToDate,
            SupabaseCodec.evaluateAppUpdateStatus(
                currentVersionCode = 5,
                release = oldServerRelease,
                currentReleaseTimestampSec = build5Sec
            )
        )

        // 2. Réinitialisation côté serveur vers build 0 (facultative: min_supported = -1) -> une app en build 5 détecte OptionalAvailable
        val optionalResetJson = """
            {"latest_version_code":0,"min_supported_version_code":-1,"latest_version_name":"0.0","release_notes":"Reset à 0","storage_bucket":"app-releases","storage_path":"android/manhunt-v0.0-c0.apk","download_url":null,"updated_at":"$tResetZero"}
        """.trimIndent()
        val optionalResetRelease = SupabaseCodec.decodeAppReleaseInfo(optionalResetJson, baseUrl)
        assertTrue(optionalResetRelease != null)
        assertEquals(0, optionalResetRelease?.latestVersionCode)
        assertTrue(
            SupabaseCodec.evaluateAppUpdateStatus(
                currentVersionCode = 5,
                release = optionalResetRelease,
                currentReleaseTimestampSec = build5Sec
            ) is com.example.data.remote.AppUpdateStatus.OptionalAvailable
        )

        // 3. Réinitialisation côté serveur forcée (min_supported = latest = 0) -> RequiredBlocked pour l'ancienne app en build 5
        val forcedResetJson = """
            {"latest_version_code":0,"min_supported_version_code":0,"latest_version_name":"0.0","release_notes":"Reset forcé","storage_bucket":"app-releases","storage_path":"android/manhunt-v0.0-c0.apk","download_url":null,"updated_at":"$tResetZero"}
        """.trimIndent()
        val forcedResetRelease = SupabaseCodec.decodeAppReleaseInfo(forcedResetJson, baseUrl)
        assertTrue(
            SupabaseCodec.evaluateAppUpdateStatus(
                currentVersionCode = 5,
                release = forcedResetRelease,
                currentReleaseTimestampSec = build5Sec
            ) is com.example.data.remote.AppUpdateStatus.RequiredBlocked
        )

        // 4. L'app qui vient d'installer cette nouvelle version 0 (même timestamp) est bien UpToDate
        assertEquals(
            com.example.data.remote.AppUpdateStatus.UpToDate,
            SupabaseCodec.evaluateAppUpdateStatus(
                currentVersionCode = 0,
                release = forcedResetRelease,
                currentReleaseTimestampSec = resetZeroSec
            )
        )
    }

    @Test
    fun cleanLowContrastOsmTileUrlsAndHiDpiScalingWork() {
        val urls = com.example.hardware.OsmTileManager.buildTileCandidateUrls(16, 33194, 22548)
        assertEquals(4, urls.size)
        assertEquals(
            "https://services.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/16/22548/33194",
            urls[0]
        )
        assertTrue(
            "Secondary fallback should be keyless OSM Humanitarian (HOT)",
            urls[1].contains("tile.openstreetmap.fr/hot/16/33194/22548.png")
        )
        assertEquals(
            "https://tile.openstreetmap.org/16/33194/22548.png",
            urls[2]
        )
        assertTrue(
            "Fourth fallback should be OSM France",
            urls[3].contains("tile.openstreetmap.fr/osmfr/16/33194/22548.png")
        )
        assertTrue("No CARTO URLs should remain", urls.none { it.contains("cartocdn") })

        // At z=19, HOT (max z=18) is omitted automatically
        val z19Urls = com.example.hardware.OsmTileManager.buildTileCandidateUrls(19, 265552, 180384)
        assertTrue(z19Urls.none { it.contains("/hot/") })
        assertEquals(
            "https://services.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/19/180384/265552",
            z19Urls[0]
        )

        // HiDPI metersPerPixel scaling consistency
        val mpp256 = com.example.domain.GeoUtils.metersPerPixel(48.8566, 15.0, 256.0)
        val mpp512 = com.example.domain.GeoUtils.metersPerPixel(48.8566, 15.0, 512.0)
        assertEquals(mpp256 / 2.0, mpp512, 0.0001)
    }

    @Test
    fun placeholderTileGuardAndAutomaticDayNightMapThemeWork() {
        val sampleImageBytes = ByteArray(1024) { it.toByte() }

        // Rejects empty, non-image API-key JSON/HTML errors, CARTO watermark ETags, and Esri no-data tiles
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/png", null, ByteArray(0)))
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("application/json; charset=utf-8", null, sampleImageBytes))
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("text/html", null, sampleImageBytes))
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/png", "\"wm-apikey-123\"", sampleImageBytes))
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/jpeg", "\"1s4u7l9lo7u68\"", sampleImageBytes))
        assertTrue(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/jpeg", "W/\"1s4u7l9lo7u68\"", sampleImageBytes))

        // Accepts valid map tiles
        assertFalse(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/jpeg", "\"2p1k1n9l01r78\"", sampleImageBytes))
        assertFalse(com.example.hardware.OsmTileManager.isBlockedPlaceholderTile("image/png", "\"47affeabab264c2b6f3bca6a6549eee0\"", sampleImageBytes))

        // Automatic local-hour Day/Night schedule: Night = 20:00..06:59, Day = 07:00..19:59
        assertTrue(com.example.ui.components.MapColorThemes.isNightHour(20))
        assertTrue(com.example.ui.components.MapColorThemes.isNightHour(23))
        assertTrue(com.example.ui.components.MapColorThemes.isNightHour(0))
        assertTrue(com.example.ui.components.MapColorThemes.isNightHour(6))
        assertFalse(com.example.ui.components.MapColorThemes.isNightHour(7))
        assertFalse(com.example.ui.components.MapColorThemes.isNightHour(13))
        assertFalse(com.example.ui.components.MapColorThemes.isNightHour(19))

        // Manual override cycling immediately flips from current auto theme and cleanly returns to AUTO
        val nextFromAutoDay = com.example.ui.components.MapColorThemes.nextOverride(
            com.example.ui.components.MapThemeOverride.AUTO,
            isAutoNight = false
        )
        assertEquals(com.example.ui.components.MapThemeOverride.NIGHT, nextFromAutoDay)
        val nextFromNightInDay = com.example.ui.components.MapColorThemes.nextOverride(nextFromAutoDay, isAutoNight = false)
        assertEquals(com.example.ui.components.MapThemeOverride.DAY, nextFromNightInDay)
        assertEquals(
            com.example.ui.components.MapThemeOverride.AUTO,
            com.example.ui.components.MapColorThemes.nextOverride(nextFromNightInDay, isAutoNight = false)
        )

        // Day filter softens harsh white glare into warm low-contrast paper
        val (dayWhiteR, dayWhiteG, dayWhiteB) = com.example.ui.components.MapColorThemes.applyMatrixToRgb(
            com.example.ui.components.MapColorThemes.dayColorMatrixValues,
            255, 255, 255
        )
        assertTrue("Day white should soften glare below 246", dayWhiteR in 232..246 && dayWhiteG in 232..246)
        assertTrue("Day paper tone should be slightly warm", dayWhiteB <= dayWhiteR)

        // Night filter preserves hue while inverting luminance (dark slate ground, green parks, blue water, crisp light labels)
        val nightMatrix = com.example.ui.components.MapColorThemes.nightColorMatrixValues
        val (groundR, groundG, groundB) = com.example.ui.components.MapColorThemes.applyMatrixToRgb(nightMatrix, 238, 238, 234)
        assertTrue("Night ground should be matte dark slate ($groundR,$groundG,$groundB)", groundR in 24..64 && groundG in 28..68 && groundB in 30..72)

        val (parkR, parkG, parkB) = com.example.ui.components.MapColorThemes.applyMatrixToRgb(nightMatrix, 206, 232, 194)
        assertTrue("Night parks should stay deep forest green ($parkR,$parkG,$parkB)", parkG > parkR && parkG > parkB && parkG < 100)

        val (waterR, waterG, waterB) = com.example.ui.components.MapColorThemes.applyMatrixToRgb(nightMatrix, 170, 214, 240)
        assertTrue("Night water should stay deep midnight blue ($waterR,$waterG,$waterB)", waterB > waterG && waterB > waterR && waterB < 140)

        val (labelR, labelG, labelB) = com.example.ui.components.MapColorThemes.applyMatrixToRgb(nightMatrix, 40, 40, 40)
        assertTrue("Night street labels should be soft bright off-white ($labelR,$labelG,$labelB)", labelR in 185..240 && labelG in 190..242 && labelB in 195..248)
    }

    @Test
    fun malformedJsonNeverThrowsAndUpdateRejectsNonHttpsDownloadUrls() {
        val htmlErrorBody = "<html><body>502 Bad Gateway</body></html>"
        assertTrue(SupabaseCodec.decodeRemoteMatchPlayers(htmlErrorBody).isEmpty())
        assertNull(SupabaseCodec.decodeMatchStateSnapshot(htmlErrorBody, "p1", "Tester"))
        assertFalse(SupabaseCodec.decodeCaptureResult(htmlErrorBody).ok)
        assertFalse(SupabaseCodec.decodeLeaveLobbyResult(htmlErrorBody).left)
        assertNull(SupabaseCodec.decodeAppReleaseInfo(htmlErrorBody, "https://xyz.supabase.co"))
        assertTrue(SupabaseCodec.decodeLeaderboardList(htmlErrorBody, "p1").isEmpty())
        assertNull(SupabaseCodec.decodeRemotePlayerProfile(htmlErrorBody))

        // Reject insecure http:// or javascript: download_url values (stripped to empty so download button is disabled)
        val httpOnlyJson = """
            {"latest_version_code":9,"min_supported_version_code":1,"latest_version_name":"1.9","release_notes":"","storage_bucket":"app-releases","storage_path":"","download_url":"http://insecure.example.com/app.apk"}
        """.trimIndent()
        assertEquals(
            "Non-HTTPS download_url without valid storage fallback must be stripped",
            "",
            SupabaseCodec.decodeAppReleaseInfo(httpOnlyJson, "https://xyz.supabase.co")?.downloadUrl
        )

        val jsSchemeJson = """
            {"latest_version_code":9,"min_supported_version_code":1,"latest_version_name":"1.9","release_notes":"","storage_bucket":"app-releases","storage_path":"","download_url":"javascript:alert(1)"}
        """.trimIndent()
        assertEquals(
            "",
            SupabaseCodec.decodeAppReleaseInfo(jsSchemeJson, "https://xyz.supabase.co")?.downloadUrl
        )
    }

    @Test
    fun visibilityFilterMasksHiddenTelemetryAndSupportsFinishedRoster() {
        val players = listOf(
            RemoteMatchPlayer(
                playerId = "hunter-1",
                callsign = "Chasseur",
                role = PlayerRole.HUNTER,
                isHuman = true,
                isHost = true,
                secretCode = "",
                captured = false,
                outOfZone = false,
                lat = 48.85,
                lon = 2.35,
                bearingDeg = 125.0,
                accuracyMeters = 6f,
                lastPingLat = null,
                lastPingLon = null,
                lastPingAtSec = null
            ),
            RemoteMatchPlayer(
                playerId = "runner-1",
                callsign = "Fuyard",
                role = PlayerRole.RUNNER,
                isHuman = true,
                isHost = false,
                secretCode = "9182",
                captured = false,
                outOfZone = false,
                lat = 48.86,
                lon = 2.36,
                bearingDeg = 270.0,
                accuracyMeters = 14f,
                lastPingLat = 48.859,
                lastPingLon = 2.359,
                lastPingAtSec = 30
            )
        )

        // Unknown outsider outside lobby/finished receives empty list (no leak)
        assertTrue(SupabaseCodec.filterVisiblePlayersForViewer("outsider", players).isEmpty())

        // In-zone runner seen by hunter must have lat, lon, bearingDeg, and accuracyMeters zeroed
        val hunterView = SupabaseCodec.filterVisiblePlayersForViewer("hunter-1", players)
        val hiddenRunner = hunterView.first { it.playerId == "runner-1" }
        assertEquals(0.0, hiddenRunner.lat, 0.0001)
        assertEquals(0.0, hiddenRunner.lon, 0.0001)
        assertEquals(0.0, hiddenRunner.bearingDeg, 0.0001)
        assertEquals(0f, hiddenRunner.accuracyMeters, 0.0001f)
        assertEquals("", hiddenRunner.secretCode)

        // Finished match exposes full roster for scoreboard, while stripping live coordinates & secret codes
        val finishedView = SupabaseCodec.filterVisiblePlayersForViewer("runner-1", players, isFinished = true)
        assertEquals(2, finishedView.size)
        assertTrue(finishedView.all { it.lat == 0.0 && it.lon == 0.0 && it.bearingDeg == 0.0 && it.accuracyMeters == 0f && it.secretCode.isEmpty() })
    }

    @Test
    fun compactActiveMatchTickDecodesWithoutMatchRowOrAvatars() {
        val compactTickJson = """
            {
              "found": true,
              "match_id": "match-compact-1",
              "status": "HUNTING",
              "outcome": null,
              "last_captured_player_id": "runner-2",
              "server_elapsed_sec": 125,
              "match_row": null,
              "players": [
                {"player_id":"hunter-1","callsign":"Chasseur","avatar_data":null,"role":"HUNTER","is_human":true,"is_host":true,"is_ready":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":48.8566,"lon":2.3522,"bearing_deg":45.0,"accuracy_meters":8.0,"last_ping_lat":null,"last_ping_lon":null,"last_ping_at_sec":null},
                {"player_id":"runner-1","callsign":"Fuyard","avatar_data":null,"role":"RUNNER","is_human":true,"is_host":false,"is_ready":true,"secret_code":"","captured":false,"out_of_zone":false,"lat":0.0,"lon":0.0,"bearing_deg":0.0,"accuracy_meters":0.0,"last_ping_lat":48.8580,"last_ping_lon":2.3530,"last_ping_at_sec":120}
              ]
            }
        """.trimIndent()

        val tick = SupabaseCodec.decodeActiveMatchTick(
            json = compactTickJson,
            viewerPlayerId = "hunter-1",
            viewerCallsign = "Chasseur"
        )
        assertTrue(tick != null)
        assertEquals("match-compact-1", tick?.matchId)
        assertEquals("HUNTING", tick?.status)
        assertEquals(125, tick?.serverElapsedSec)
        assertEquals("runner-2", tick?.lastCapturedPlayerId)
        assertNull(tick?.fullLobbySnapshot)
        assertEquals(2, tick?.players?.size)
        assertNull(tick?.players?.first()?.avatarData)
        assertEquals(120, tick?.players?.first { it.playerId == "runner-1" }?.lastPingAtSec)
    }
}



