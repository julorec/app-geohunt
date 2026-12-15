package com.example.data.remote

import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.MatchHistoryEntity
import com.example.domain.AgentState
import com.example.domain.GeoPoint
import com.example.domain.LobbyPlayer
import com.example.domain.MatchConfig
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.StormShrinkMode
import org.json.JSONArray
import org.json.JSONObject

object SupabaseCodec {

    fun encodePlayerUpsert(
        playerId: String,
        callsign: String,
        favoriteRole: String,
        avatarData: String? = null
    ): JSONObject {
        return JSONObject().apply {
            put("id", playerId)
            put("callsign", callsign.trim().take(24).ifBlank { "Agent" })
            put("favorite_role", favoriteRole.ifBlank { "Fuyard" })
            put("avatar_data", avatarData ?: JSONObject.NULL)
        }
    }

    fun encodeRegisterOrSyncPlayerRpc(
        playerId: String,
        callsign: String,
        avatarData: String? = null,
        isDefaultCallsign: Boolean = false
    ): JSONObject {
        return JSONObject().apply {
            put("p_player_id", playerId)
            put("p_callsign", callsign.trim().take(24).ifBlank { "Agent" })
            put("p_avatar_data", avatarData ?: JSONObject.NULL)
            put("p_is_default_callsign", isDefaultCallsign)
        }
    }

    fun decodeRemotePlayerProfile(json: String): RemotePlayerProfile? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val id = obj.optString("id", "").ifBlank { return null }
        val avatar = if (obj.isNull("avatar_data")) null else obj.optString("avatar_data", "").ifBlank { null }
        return RemotePlayerProfile(
            id = id,
            callsign = obj.optString("callsign", "Agent"),
            avatarData = avatar,
            favoriteRole = obj.optString("favorite_role", "Fuyard"),
            totalPoints = obj.optInt("total_points", 0),
            wins = obj.optInt("wins", 0),
            matchesPlayed = obj.optInt("matches_played", 0),
            captures = obj.optInt("captures", 0),
            evasions = obj.optInt("evasions", 0)
        )
    }

    fun decodeLeaderboardList(json: String, currentUserId: String): List<LeaderboardEntryEntity> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<LeaderboardEntryEntity>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").ifBlank { continue }
            result += LeaderboardEntryEntity(
                playerId = id,
                callsign = obj.optString("callsign", "Agent"),
                favoriteRole = obj.optString("favorite_role", "Fuyard"),
                totalPoints = obj.optInt("total_points", 0),
                wins = obj.optInt("wins", 0),
                matchesPlayed = obj.optInt("matches_played", 0),
                captures = obj.optInt("captures", 0),
                evasions = obj.optInt("evasions", 0),
                isCurrentUser = id == currentUserId,
                updatedAt = System.currentTimeMillis()
            )
        }
        return result
    }

    fun encodeRecordMatchRpc(
        playerId: String,
        callsign: String,
        entry: MatchHistoryEntity
    ): JSONObject {
        return JSONObject().apply {
            put("p_player_id", playerId)
            put("p_callsign", callsign.trim().take(24).ifBlank { "Agent" })
            put("p_player_won", entry.playerWon)
            put("p_captures_count", entry.capturesCount)
            put("p_evasions_count", entry.evasionsCount)
            put("p_score_earned", entry.scoreEarned)
        }
    }

    fun encodeBoundaryPolygon(points: List<GeoPoint>): JSONArray {
        return JSONArray().apply {
            points.forEach { pt ->
                put(JSONObject().apply {
                    put("lat", pt.latitude)
                    put("lon", pt.longitude)
                })
            }
        }
    }

    fun encodeMatchUpsert(
        hostPlayerId: String,
        config: MatchConfig,
        status: String = "LOBBY",
        includeStormDetails: Boolean = true
    ): JSONObject {
        val polyArray = encodeBoundaryPolygon(config.boundaryPolygon)
        return JSONObject().apply {
            put("session_code", config.sessionCode)
            put("host_player_id", hostPlayerId)
            put("host_callsign", config.hostCallsign.ifBlank { config.playerCallsign })
            put("arena_name", config.arenaName)
            put("status", status)
            put("center_lat", config.center.latitude)
            put("center_lon", config.center.longitude)
            put("boundary_mode", config.boundaryMode.name)
            put("initial_radius_meters", config.initialRadiusMeters)
            put("boundary_polygon", polyArray)
            put("duration_seconds", config.durationSeconds)
            put("head_start_seconds", config.headStartSeconds)
            put("ping_interval_seconds", config.pingIntervalSeconds)
            put("shrinking_zone_enabled", config.shrinkingZoneEnabled)
            put("captured_becomes_hunter", config.capturedBecomesHunter)
            if (includeStormDetails) {
                put("storm_shrink_mode", config.stormShrinkMode.name)
                put("storm_wave_interval_seconds", config.stormWaveIntervalSeconds)
                put("storm_shrink_percent", config.stormShrinkPercentPerWave)
                put("storm_min_radius_meters", config.stormMinRadiusMeters)
            }
        }
    }

    fun encodeUpsertHostMatchRpc(
        hostPlayerId: String,
        config: MatchConfig,
        hostAvatarData: String? = null
    ): JSONObject {
        return JSONObject().apply {
            put("p_host_player_id", hostPlayerId)
            put("p_session_code", config.sessionCode)
            put("p_host_callsign", config.hostCallsign.ifBlank { config.playerCallsign })
            put("p_host_avatar_data", hostAvatarData ?: JSONObject.NULL)
            put("p_host_role", config.playerRole.name)
            put("p_arena_name", config.arenaName)
            put("p_center_lat", config.center.latitude)
            put("p_center_lon", config.center.longitude)
            put("p_boundary_mode", config.boundaryMode.name)
            put("p_initial_radius_meters", config.initialRadiusMeters)
            put("p_boundary_polygon", encodeBoundaryPolygon(config.boundaryPolygon))
            put("p_duration_seconds", config.durationSeconds)
            put("p_head_start_seconds", config.headStartSeconds)
            put("p_ping_interval_seconds", config.pingIntervalSeconds)
            put("p_shrinking_zone_enabled", config.shrinkingZoneEnabled)
            put("p_storm_shrink_mode", config.stormShrinkMode.name)
            put("p_storm_wave_interval_seconds", config.stormWaveIntervalSeconds)
            put("p_storm_shrink_percent", config.stormShrinkPercentPerWave)
            put("p_storm_min_radius_meters", config.stormMinRadiusMeters)
            put("p_captured_becomes_hunter", config.capturedBecomesHunter)
        }
    }

    fun encodeLobbyPlayersUpsert(
        matchId: String,
        hostPlayerId: String,
        lobbyPlayers: List<LobbyPlayer>,
        defaultCenter: GeoPoint
    ): JSONArray {
        val array = JSONArray()
        lobbyPlayers.forEach { lp ->
            val remoteId = if (lp.isHuman && lp.isHost) hostPlayerId else lp.id
            array.put(JSONObject().apply {
                put("match_id", matchId)
                put("player_id", remoteId)
                put("callsign", lp.callsign)
                put("avatar_data", lp.avatarData ?: JSONObject.NULL)
                put("role", lp.role.name)
                put("is_human", true)
                put("is_host", lp.isHost)
                put("is_ready", lp.isHost || lp.isReady)
                put("lat", defaultCenter.latitude)
                put("lon", defaultCenter.longitude)
            })
        }
        return array
    }

    fun encodeAgentsStartUpsert(matchId: String, hostPlayerId: String, agents: List<AgentState>): JSONArray {
        val array = JSONArray()
        agents.forEach { agent ->
            val remoteId = if (agent.isHuman) hostPlayerId else agent.id
            array.put(JSONObject().apply {
                put("match_id", matchId)
                put("player_id", remoteId)
                put("callsign", agent.callsign)
                put("avatar_data", agent.avatarData ?: JSONObject.NULL)
                put("role", agent.role.name)
                put("is_human", true)
                put("is_host", agent.isHuman)
                put("secret_code", agent.secretCode)
                put("captured", agent.captured)
                put("out_of_zone", agent.outOfZone)
                put("lat", agent.position.latitude)
                put("lon", agent.position.longitude)
                put("bearing_deg", agent.bearingDeg)
            })
        }
        return array
    }

    fun decodeRemoteMatchPlayers(json: String): List<RemoteMatchPlayer> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<RemoteMatchPlayer>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pid = obj.optString("player_id", "").ifBlank { continue }
            val roleName = obj.optString("role", PlayerRole.RUNNER.name)
            val role = PlayerRole.entries.firstOrNull { it.name == roleName } ?: PlayerRole.RUNNER
            val pingLat = if (obj.isNull("last_ping_lat")) null else obj.optDouble("last_ping_lat").takeIf { it.isFinite() }
            val pingLon = if (obj.isNull("last_ping_lon")) null else obj.optDouble("last_ping_lon").takeIf { it.isFinite() }
            val pingSec = if (obj.isNull("last_ping_at_sec")) null else obj.optInt("last_ping_at_sec")
            val avatar = if (obj.isNull("avatar_data")) null else obj.optString("avatar_data", "").ifBlank { null }
            val lat = obj.optDouble("lat", 0.0).takeIf { it.isFinite() } ?: 0.0
            val lon = obj.optDouble("lon", 0.0).takeIf { it.isFinite() } ?: 0.0
            val bearing = obj.optDouble("bearing_deg", 0.0).takeIf { it.isFinite() } ?: 0.0
            val accuracy = obj.optDouble("accuracy_meters", 0.0).takeIf { it.isFinite() }?.toFloat() ?: 0f
            result += RemoteMatchPlayer(
                playerId = pid,
                callsign = obj.optString("callsign", "Agent"),
                avatarData = avatar,
                role = role,
                isHuman = obj.optBoolean("is_human", true),
                isHost = obj.optBoolean("is_host", false),
                isReady = obj.optBoolean("is_ready", false),
                secretCode = obj.optString("secret_code", ""),
                captured = obj.optBoolean("captured", false),
                outOfZone = obj.optBoolean("out_of_zone", false),
                lat = lat,
                lon = lon,
                bearingDeg = bearing,
                accuracyMeters = accuracy,
                lastPingLat = pingLat,
                lastPingLon = pingLon,
                lastPingAtSec = pingSec
            )
        }
        return result
    }

    fun decodeMatchConfigFromRow(
        row: JSONObject,
        players: List<RemoteMatchPlayer>,
        localPlayerId: String,
        localCallsign: String
    ): MatchConfig {
        val mode = PlayBoundaryMode.entries.firstOrNull {
            it.name == row.optString("boundary_mode", PlayBoundaryMode.NONE.name)
        } ?: PlayBoundaryMode.NONE
        val polyArray = row.optJSONArray("boundary_polygon") ?: JSONArray()
        val poly = mutableListOf<GeoPoint>()
        for (i in 0 until polyArray.length()) {
            val pt = polyArray.optJSONObject(i) ?: continue
            val lat = pt.optDouble("lat", Double.NaN)
            val lon = pt.optDouble("lon", Double.NaN)
            if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
                poly += GeoPoint(lat, lon)
            }
        }

        val hostPlayerId = row.optString("host_player_id", "")
        val isLocalHost = hostPlayerId == localPlayerId
        val roster = players.map { rp ->
            val isMe = rp.playerId == localPlayerId
            val isRowHost = rp.isHost || rp.playerId == hostPlayerId
            LobbyPlayer(
                id = if (isMe) "human" else rp.playerId,
                callsign = if (isMe) localCallsign else rp.callsign,
                role = rp.role,
                isHuman = true,
                isHost = isRowHost,
                isReady = rp.isReady || isRowHost,
                avatarData = rp.avatarData
            )
        }
        val myRole = players.firstOrNull { it.playerId == localPlayerId }?.role ?: PlayerRole.RUNNER
        val guestRole = players.firstOrNull { !it.isHost && it.playerId != hostPlayerId }?.role ?: PlayerRole.RUNNER
        val initialRadius = row.optDouble("initial_radius_meters", 500.0)
            .takeIf { it.isFinite() }?.coerceIn(50.0, 20_000.0) ?: 500.0
        val stormMode = StormShrinkMode.entries.firstOrNull {
            it.name == row.optString("storm_shrink_mode", StormShrinkMode.WAVES.name)
        } ?: StormShrinkMode.WAVES
        val stormWaveInterval = row.optInt("storm_wave_interval_seconds", 120).coerceIn(30, 900)
        val stormShrinkPercent = row.optInt("storm_shrink_percent", 15).coerceIn(5, 30)
        val stormMinRadius = row.optDouble("storm_min_radius_meters", 100.0)
            .takeIf { it.isFinite() }
            ?.coerceIn(30.0, (initialRadius - 25.0).coerceAtLeast(30.0)) ?: 100.0
        val centerLat = row.optDouble("center_lat", 48.8566)
            .takeIf { it.isFinite() && it in -90.0..90.0 } ?: 48.8566
        val centerLon = row.optDouble("center_lon", 2.3522)
            .takeIf { it.isFinite() && it in -180.0..180.0 } ?: 2.3522

        return MatchConfig(
            sessionCode = row.optString("session_code", "433454"),
            arenaName = row.optString("arena_name", "Salon en ligne"),
            center = GeoPoint(centerLat, centerLon),
            isHost = isLocalHost,
            hostCallsign = row.optString("host_callsign", "Hôte"),
            guestAssignedRole = guestRole,
            playerRole = myRole,
            playerCallsign = localCallsign,
            lobbyPlayers = roster,
            durationSeconds = row.optInt("duration_seconds", 600).coerceIn(60, 7200),
            headStartSeconds = row.optInt("head_start_seconds", 20).coerceIn(0, 900),
            pingIntervalSeconds = row.optInt("ping_interval_seconds", 30).coerceIn(10, 900),
            boundaryMode = mode,
            initialRadiusMeters = initialRadius,
            boundaryPolygon = poly,
            shrinkingZoneEnabled = row.optBoolean("shrinking_zone_enabled", false),
            stormShrinkMode = stormMode,
            stormWaveIntervalSeconds = stormWaveInterval,
            stormShrinkPercentPerWave = stormShrinkPercent,
            stormMinRadiusMeters = stormMinRadius,
            capturedBecomesHunter = row.optBoolean("captured_becomes_hunter", false),
            hunterCount = roster.count { it.role == PlayerRole.HUNTER },
            runnerCount = roster.count { it.role == PlayerRole.RUNNER }
        )
    }

    fun decodeCaptureResult(json: String): RemoteCaptureResult {
        val obj = runCatching { JSONObject(json) }.getOrNull()
            ?: return RemoteCaptureResult(
                ok = false,
                error = "Réponse serveur invalide.",
                targetPlayerId = null,
                targetCallsign = null,
                convertedToHunter = false,
                matchFinished = false
            )
        return RemoteCaptureResult(
            ok = obj.optBoolean("ok", false),
            error = if (obj.isNull("error")) null else obj.optString("error"),
            targetPlayerId = if (obj.isNull("target_player_id")) null else obj.optString("target_player_id"),
            targetCallsign = if (obj.isNull("target_callsign")) null else obj.optString("target_callsign"),
            convertedToHunter = obj.optBoolean("converted_to_hunter", false),
            matchFinished = obj.optBoolean("match_finished", false)
        )
    }

    fun decodeLeaveLobbyResult(json: String): RemoteLeaveLobbyResult {
        val obj = runCatching { JSONObject(json) }.getOrNull()
            ?: return RemoteLeaveLobbyResult(
                left = false,
                transferred = false,
                newHostId = null,
                newHostCallsign = null,
                aborted = false,
                closed = false
            )
        return RemoteLeaveLobbyResult(
            left = obj.optBoolean("left", true),
            transferred = obj.optBoolean("transferred", false),
            newHostId = if (obj.isNull("new_host_id")) null else obj.optString("new_host_id").ifBlank { null },
            newHostCallsign = if (obj.isNull("new_host_callsign")) null else obj.optString("new_host_callsign").ifBlank { null },
            aborted = obj.optBoolean("aborted", false),
            closed = obj.optBoolean("closed", false)
        )
    }

    fun decodeMatchStateSnapshot(
        json: String,
        viewerPlayerId: String,
        viewerCallsign: String
    ): RemoteMatchSnapshot? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (!obj.optBoolean("found", false)) return null
        val matchRow = obj.optJSONObject("match_row") ?: return null
        val matchId = obj.optString("match_id", matchRow.optString("id", ""))
        if (matchId.isBlank()) return null

        val status = obj.optString("status", matchRow.optString("status", "LOBBY"))
        val outcome = if (obj.isNull("outcome")) null else obj.optString("outcome", "").ifBlank { null }
        val serverElapsedSec = obj.optInt("server_elapsed_sec", 0).coerceAtLeast(0)
        val lastCapturedPlayerId = when {
            !obj.isNull("last_captured_player_id") ->
                obj.optString("last_captured_player_id", "").ifBlank { null }
            !matchRow.isNull("last_captured_player_id") ->
                matchRow.optString("last_captured_player_id", "").ifBlank { null }
            else -> null
        }
        val playersArr = obj.optJSONArray("players") ?: JSONArray()
        val rawPlayers = decodeRemoteMatchPlayers(playersArr.toString())
        val isLobby = status == "LOBBY"
        val isFinished = status == "FINISHED" || status == "ABORTED"
        val safePlayers = filterVisiblePlayersForViewer(
            viewerPlayerId = viewerPlayerId,
            players = rawPlayers,
            isLobby = isLobby,
            isFinished = isFinished
        )
        val config = decodeMatchConfigFromRow(
            row = matchRow,
            players = safePlayers,
            localPlayerId = viewerPlayerId,
            localCallsign = viewerCallsign
        )
        return RemoteMatchSnapshot(
            matchId = matchId,
            sessionCode = config.sessionCode,
            status = status,
            outcome = outcome,
            serverElapsedSec = serverElapsedSec,
            lastCapturedPlayerId = lastCapturedPlayerId,
            config = config,
            players = safePlayers
        )
    }

    fun decodeActiveMatchTick(
        json: String,
        viewerPlayerId: String,
        viewerCallsign: String
    ): RemoteActiveMatchTick? {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (!obj.optBoolean("found", false)) return null
        val matchRow = obj.optJSONObject("match_row")
        val matchId = obj.optString("match_id", matchRow?.optString("id", "").orEmpty())
        if (matchId.isBlank()) return null

        val status = obj.optString("status", matchRow?.optString("status", "HUNTING") ?: "HUNTING")
        val outcome = if (obj.isNull("outcome")) null else obj.optString("outcome", "").ifBlank { null }
        val serverElapsedSec = obj.optInt("server_elapsed_sec", 0).coerceAtLeast(0)
        val lastCapturedPlayerId = when {
            !obj.isNull("last_captured_player_id") ->
                obj.optString("last_captured_player_id", "").ifBlank { null }
            matchRow != null && !matchRow.isNull("last_captured_player_id") ->
                matchRow.optString("last_captured_player_id", "").ifBlank { null }
            else -> null
        }
        val playersArr = obj.optJSONArray("players") ?: JSONArray()
        val rawPlayers = decodeRemoteMatchPlayers(playersArr.toString())
        val isLobby = status == "LOBBY"
        val isFinished = status == "FINISHED" || status == "ABORTED"
        val safePlayers = filterVisiblePlayersForViewer(
            viewerPlayerId = viewerPlayerId,
            players = rawPlayers,
            isLobby = isLobby,
            isFinished = isFinished
        )
        val fullLobbySnap = if (isLobby && matchRow != null) {
            val config = decodeMatchConfigFromRow(
                row = matchRow,
                players = safePlayers,
                localPlayerId = viewerPlayerId,
                localCallsign = viewerCallsign
            )
            RemoteMatchSnapshot(
                matchId = matchId,
                sessionCode = config.sessionCode,
                status = status,
                outcome = outcome,
                serverElapsedSec = serverElapsedSec,
                lastCapturedPlayerId = lastCapturedPlayerId,
                config = config,
                players = safePlayers
            )
        } else {
            null
        }
        return RemoteActiveMatchTick(
            matchId = matchId,
            status = status,
            outcome = outcome,
            serverElapsedSec = serverElapsedSec,
            lastCapturedPlayerId = lastCapturedPlayerId,
            players = safePlayers,
            fullLobbySnapshot = fullLobbySnap
        )
    }

    /**
     * Defense-in-depth visibility filter matching MapVisibilityPolicy & SQL RPC get_visible_match_players:
     * - In LOBBY or FINISHED/ABORTED, all participants see the full roster (without coordinates, bearing, accuracy, or secret codes).
     * - During an active match:
     *   - Runners NEVER receive hunter coordinates or other runners' secret codes.
     *   - Hunters NEVER receive runner secret codes, and only see live runner coordinates/bearing/accuracy when out_of_zone = true.
     */
    fun filterVisiblePlayersForViewer(
        viewerPlayerId: String,
        players: List<RemoteMatchPlayer>,
        isLobby: Boolean = false,
        isFinished: Boolean = false
    ): List<RemoteMatchPlayer> {
        if (isLobby || isFinished) {
            return players.map { target ->
                if (isLobby && target.playerId == viewerPlayerId) {
                    target.copy(secretCode = "", lat = 0.0, lon = 0.0, bearingDeg = 0.0, accuracyMeters = 0f)
                } else {
                    target.copy(
                        secretCode = "",
                        outOfZone = false,
                        lat = 0.0,
                        lon = 0.0,
                        bearingDeg = 0.0,
                        accuracyMeters = 0f,
                        lastPingLat = null,
                        lastPingLon = null,
                        lastPingAtSec = null
                    )
                }
            }
        }
        val viewer = players.firstOrNull { it.playerId == viewerPlayerId } ?: return emptyList()
        return players.mapNotNull { target ->
            val sanitizedTarget = if (target.role == PlayerRole.HUNTER || target.captured) {
                target.copy(outOfZone = false)
            } else {
                target
            }
            if (sanitizedTarget.playerId == viewerPlayerId) return@mapNotNull sanitizedTarget
            when (viewer.role) {
                PlayerRole.RUNNER -> {
                    if (sanitizedTarget.role == PlayerRole.RUNNER) {
                        sanitizedTarget.copy(secretCode = "")
                    } else {
                        null
                    }
                }
                PlayerRole.HUNTER -> {
                    if (sanitizedTarget.role == PlayerRole.HUNTER) {
                        sanitizedTarget.copy(secretCode = "", outOfZone = false)
                    } else {
                        val exposeLive = !sanitizedTarget.captured && sanitizedTarget.outOfZone
                        sanitizedTarget.copy(
                            secretCode = "",
                            lat = if (exposeLive) sanitizedTarget.lat else 0.0,
                            lon = if (exposeLive) sanitizedTarget.lon else 0.0,
                            bearingDeg = if (exposeLive) sanitizedTarget.bearingDeg else 0.0,
                            accuracyMeters = if (exposeLive) sanitizedTarget.accuracyMeters else 0f
                        )
                    }
                }
            }
        }
    }

    fun buildStoragePublicUrl(baseUrl: String, bucket: String, storagePath: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val cleanBucket = bucket.trim().trim('/')
        val cleanPath = storagePath.trim().trimStart('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true) || cleanBucket.isBlank() || cleanPath.isBlank()) {
            return ""
        }
        val encodedPath = cleanPath.split("/").joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        return "$cleanBase/storage/v1/object/public/$cleanBucket/$encodedPath"
    }

    private val isoTimestampRegex = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.\d+)?(?:Z|([+-])(\d{2}):?(\d{2}))?$"""
    )

    fun parseIsoTimestampToEpochSec(raw: String?): Long {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return 0L
        val match = isoTimestampRegex.matchEntire(trimmed) ?: return 0L
        return runCatching {
            val year = match.groupValues[1].toInt()
            val month = match.groupValues[2].toInt() - 1
            val day = match.groupValues[3].toInt()
            val hour = match.groupValues[4].toInt()
            val minute = match.groupValues[5].toInt()
            val second = match.groupValues[6].toInt()
            val sign = match.groupValues[7]
            val offsetH = match.groupValues[8].toIntOrNull() ?: 0
            val offsetM = match.groupValues[9].toIntOrNull() ?: 0

            val cal = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC")).apply {
                isLenient = false
                set(year, month, day, hour, minute, second)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            var epochSec = cal.timeInMillis / 1000L
            if (sign == "+" || sign == "-") {
                val offsetSec = (offsetH * 3600L) + (offsetM * 60L)
                epochSec = if (sign == "+") epochSec - offsetSec else epochSec + offsetSec
            }
            epochSec.coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun decodeAppReleaseInfo(json: String, supabaseBaseUrl: String): AppReleaseInfo? {
        val trimmed = json.trim()
        if (trimmed.isBlank()) return null
        val obj = runCatching {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed).optJSONObject(0)
            } else {
                JSONObject(trimmed)
            }
        }.getOrNull() ?: return null

        val hasLatest = obj.has("latest_version_code") && !obj.isNull("latest_version_code")
        val hasMin = obj.has("min_supported_version_code") && !obj.isNull("min_supported_version_code")
        if (!hasLatest && !hasMin) return null

        val latestCode = obj.optInt("latest_version_code", 0)
        val minCode = obj.optInt("min_supported_version_code", -1)
        if (latestCode < 0) return null

        val versionName = obj.optString("latest_version_name", "").ifBlank {
            if (latestCode == 0) "0.0" else "1.$latestCode"
        }
        val notes = obj.optString("release_notes", "").trim()
        val explicitUrl = if (obj.isNull("download_url")) "" else obj.optString("download_url", "").trim()
        val bucket = obj.optString("storage_bucket", "app-releases").ifBlank { "app-releases" }
        val storagePath = if (obj.isNull("storage_path")) "" else obj.optString("storage_path", "").trim()
        val updatedAtRaw = if (obj.isNull("updated_at")) "" else obj.optString("updated_at", "").trim()
        val updatedAtEpochSec = parseIsoTimestampToEpochSec(updatedAtRaw)

        // Sécurité : seul HTTPS est accepté pour télécharger un APK (aucun lien http:// en clair)
        val resolvedUrl = when {
            explicitUrl.startsWith("https://", ignoreCase = true) -> explicitUrl
            storagePath.isNotBlank() -> buildStoragePublicUrl(supabaseBaseUrl, bucket, storagePath)
            else -> ""
        }

        return AppReleaseInfo(
            latestVersionCode = maxOf(latestCode, minCode),
            minSupportedVersionCode = minCode.coerceAtLeast(-1),
            latestVersionName = versionName,
            releaseNotes = notes,
            downloadUrl = resolvedUrl,
            updatedAtEpochSec = updatedAtEpochSec
        )
    }

    fun evaluateAppUpdateStatus(
        currentVersionCode: Int,
        release: AppReleaseInfo?,
        currentReleaseTimestampSec: Long = 0L
    ): AppUpdateStatus {
        if (release == null) return AppUpdateStatus.UpToDate
        val hasTimestamps = currentReleaseTimestampSec > 0L && release.updatedAtEpochSec > 0L

        if (hasTimestamps) {
            // L'application locale (ex. émulateur compilé après la dernière release serveur) est plus récente
            if (release.updatedAtEpochSec < currentReleaseTimestampSec - 30L) {
                return AppUpdateStatus.UpToDate
            }

            // Une nouvelle publication serveur a eu lieu après ce build (même si version_code a été réinitialisé à 0)
            if (release.updatedAtEpochSec > currentReleaseTimestampSec + 5L) {
                val forceBlocked = currentVersionCode < release.minSupportedVersionCode ||
                    (release.minSupportedVersionCode >= release.latestVersionCode &&
                        currentVersionCode > release.latestVersionCode)
                return if (forceBlocked) {
                    AppUpdateStatus.RequiredBlocked(release)
                } else {
                    AppUpdateStatus.OptionalAvailable(release)
                }
            }
        }

        return when {
            currentVersionCode < release.minSupportedVersionCode -> AppUpdateStatus.RequiredBlocked(release)
            currentVersionCode < release.latestVersionCode -> AppUpdateStatus.OptionalAvailable(release)
            else -> AppUpdateStatus.UpToDate
        }
    }
}
