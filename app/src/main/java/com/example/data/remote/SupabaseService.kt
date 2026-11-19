package com.example.data.remote

import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.MatchHistoryEntity
import com.example.domain.AgentState
import com.example.domain.GeoPoint
import com.example.domain.MatchConfig
import com.example.domain.MatchOutcome
import com.example.domain.PlayerRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SupabaseService(
    private val credentials: SupabaseCredentials = SupabaseCredentials.fromBuildConfig()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() = credentials.isConfigured

    private fun baseRequestBuilder(url: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("apikey", credentials.anonKey)
            .header("Content-Type", "application/json")
        if (credentials.anonKey.count { it == '.' } == 2) {
            builder.header("Authorization", "Bearer ${credentials.anonKey}")
        }
        return builder
    }

    private suspend fun execute(request: Request): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(IllegalStateException("Supabase non configuré"))
        }
        runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}: $body")
                }
                body
            }
        }
    }

    private fun isUnknownStormColumnError(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("PGRST204", ignoreCase = true) ||
            msg.contains("storm_", ignoreCase = true)
    }

    suspend fun registerOrSyncPlayer(
        playerId: String,
        callsign: String,
        avatarData: String? = null,
        isDefaultCallsign: Boolean = false
    ): Result<RemotePlayerProfile> {
        val rpcPayload = SupabaseCodec.encodeRegisterOrSyncPlayerRpc(
            playerId = playerId,
            callsign = callsign,
            avatarData = avatarData,
            isDefaultCallsign = isDefaultCallsign
        ).toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/register_or_sync_player")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) {
            val decoded = SupabaseCodec.decodeRemotePlayerProfile(rpcRes.getOrThrow())
            if (decoded != null) {
                return Result.success(decoded)
            }
        }

        // Fallback REST si la RPC n'est pas encore déployée côté SQL
        val upsertRes = upsertPlayerProfile(playerId, callsign, avatarData = avatarData)
        return upsertRes.map {
            RemotePlayerProfile(
                id = playerId,
                callsign = callsign,
                avatarData = avatarData,
                favoriteRole = "Fuyard",
                totalPoints = 0,
                wins = 0,
                matchesPlayed = 0,
                captures = 0,
                evasions = 0
            )
        }
    }

    suspend fun upsertPlayerProfile(
        playerId: String,
        callsign: String,
        favoriteRole: String = "Fuyard",
        avatarData: String? = null
    ): Result<Unit> {
        val payload = SupabaseCodec.encodePlayerUpsert(playerId, callsign, favoriteRole, avatarData).toString()
        val request = baseRequestBuilder("${credentials.restBaseUrl}/players?on_conflict=id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(request).map { }
    }

    suspend fun fetchLeaderboard(currentUserId: String, limit: Int = 50): Result<List<LeaderboardEntryEntity>> {
        // Exclut volontairement avatar_data pour économiser la bande passante (egress) du Free Plan Supabase
        val selectCols = "id,callsign,favorite_role,total_points,wins,matches_played,captures,evasions"
        val url = "${credentials.restBaseUrl}/players?select=$selectCols&order=total_points.desc,wins.desc&limit=$limit"
        val request = baseRequestBuilder(url).get().build()
        return execute(request).map { body ->
            SupabaseCodec.decodeLeaderboardList(body, currentUserId)
        }
    }

    suspend fun fetchLatestAppRelease(): Result<AppReleaseInfo?> {
        val selectCols = "latest_version_code,min_supported_version_code,latest_version_name,release_notes,storage_bucket,storage_path,download_url,updated_at"
        val url = "${credentials.restBaseUrl}/app_releases?id=eq.android&select=$selectCols&limit=1"
        val request = baseRequestBuilder(url).get().build()
        return execute(request).map { body ->
            SupabaseCodec.decodeAppReleaseInfo(body, credentials.url)
        }
    }

    suspend fun recordMatchResult(
        playerId: String,
        callsign: String,
        entry: MatchHistoryEntity
    ): Result<Unit> {
        val payload = SupabaseCodec.encodeRecordMatchRpc(playerId, callsign, entry).toString()
        val request = baseRequestBuilder("${credentials.restBaseUrl}/rpc/record_match_result")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(request).map { }
    }

    suspend fun cleanupStaleMatches(): Result<Unit> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/cleanup_stale_matches")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun closeMatchIfEmpty(matchId: String): Result<Boolean> {
        val payload = JSONObject().apply { put("p_match_id", matchId) }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/close_match_if_empty")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) {
            return Result.success(rpcRes.getOrThrow().trim().equals("true", ignoreCase = true))
        }
        return runCatching {
            val remReq = baseRequestBuilder(
                "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&select=player_id&limit=1"
            ).get().build()
            val remArr = JSONArray(execute(remReq).getOrThrow())
            if (remArr.length() == 0) {
                execute(baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId").delete().build())
                true
            } else {
                false
            }
        }
    }

    suspend fun createOrUpdateHostMatch(
        hostPlayerId: String,
        config: MatchConfig,
        hostAvatarData: String? = null
    ): Result<RemoteMatchSnapshot> {
        upsertPlayerProfile(hostPlayerId, config.playerCallsign, config.playerRole.labelFr, hostAvatarData)
        cleanupStaleMatches()

        val matchPayload = SupabaseCodec.encodeMatchUpsert(hostPlayerId, config, status = "LOBBY", includeStormDetails = true).toString()
        val matchRequest = baseRequestBuilder("${credentials.restBaseUrl}/matches?on_conflict=session_code")
            .header("Prefer", "resolution=merge-duplicates,return=representation")
            .post(matchPayload.toRequestBody(jsonMediaType))
            .build()

        var matchRes = execute(matchRequest)
        if (matchRes.isFailure && isUnknownStormColumnError(matchRes.exceptionOrNull())) {
            val legacyPayload = SupabaseCodec.encodeMatchUpsert(hostPlayerId, config, status = "LOBBY", includeStormDetails = false).toString()
            val legacyRequest = baseRequestBuilder("${credentials.restBaseUrl}/matches?on_conflict=session_code")
                .header("Prefer", "resolution=merge-duplicates,return=representation")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            matchRes = execute(legacyRequest)
        }
        if (matchRes.isFailure) return Result.failure(matchRes.exceptionOrNull()!!)
        val matchArr = JSONArray(matchRes.getOrThrow())
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Réponse match vide"))
        val matchId = matchRow.optString("id", "").ifBlank {
            return Result.failure(IllegalStateException("ID match manquant"))
        }

        // Upsert current roster into match_players
        val playersPayload = SupabaseCodec.encodeLobbyPlayersUpsert(
            matchId = matchId,
            hostPlayerId = hostPlayerId,
            lobbyPlayers = config.lobbyPlayers,
            defaultCenter = config.center
        ).toString()
        val playersReq = baseRequestBuilder("${credentials.restBaseUrl}/match_players?on_conflict=match_id,player_id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(playersPayload.toRequestBody(jsonMediaType))
            .build()
        execute(playersReq)

        // Fetch full server roster (includes any remote human guests that joined)
        return fetchMatchSnapshot(matchId, hostPlayerId, config.playerCallsign)
    }

    suspend fun updateRosterPlayerRole(matchId: String, playerId: String, role: PlayerRole): Result<Unit> {
        val body = JSONObject().apply { put("role", role.name) }.toString()
        val url = "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId"
        val req = baseRequestBuilder(url)
            .header("Prefer", "return=minimal")
            .patch(body.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun updatePlayerReady(matchId: String, playerId: String, isReady: Boolean): Result<Unit> {
        val body = JSONObject().apply { put("is_ready", isReady) }.toString()
        val url = "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId"
        val req = baseRequestBuilder(url)
            .header("Prefer", "return=minimal")
            .patch(body.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun removeMatchPlayer(matchId: String, playerId: String): Result<Unit> {
        val url = "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId"
        val req = baseRequestBuilder(url).delete().build()
        return execute(req).map { }
    }

    suspend fun leaveLobbyAndTransferHost(
        matchId: String,
        playerId: String
    ): Result<RemoteLeaveLobbyResult> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/leave_lobby_and_transfer_host")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) {
            return runCatching { SupabaseCodec.decodeLeaveLobbyResult(rpcRes.getOrThrow()) }
        }

        // Fallback REST si la RPC n'a pas encore été déployée côté SQL
        return runCatching {
            removeMatchPlayer(matchId, playerId).getOrThrow()
            val remReq = baseRequestBuilder(
                "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&select=player_id,callsign&order=updated_at.asc&limit=1"
            ).get().build()
            val remArr = JSONArray(execute(remReq).getOrThrow())
            val nextHost = remArr.optJSONObject(0)
            if (nextHost == null) {
                execute(baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId").delete().build())
                return@runCatching RemoteLeaveLobbyResult(
                    left = true,
                    transferred = false,
                    newHostId = null,
                    newHostCallsign = null,
                    aborted = true,
                    closed = true
                )
            }

            val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId&select=id,status,host_player_id&limit=1")
                .get()
                .build()
            val matchArr = JSONArray(execute(matchReq).getOrThrow())
            val matchRow = matchArr.optJSONObject(0)
                ?: return@runCatching RemoteLeaveLobbyResult(
                    left = true,
                    transferred = false,
                    newHostId = null,
                    newHostCallsign = null,
                    aborted = false,
                    closed = true
                )
            val status = matchRow.optString("status", "LOBBY")
            val currentHostId = matchRow.optString("host_player_id", "")
            if (status == "LOBBY" && currentHostId == playerId) {
                val nextId = nextHost.optString("player_id", "")
                val nextCallsign = nextHost.optString("callsign", "Hôte")
                if (nextId.isNotBlank()) {
                    val matchPatch = JSONObject().apply {
                        put("host_player_id", nextId)
                        put("host_callsign", nextCallsign)
                    }.toString()
                    execute(
                        baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
                            .header("Prefer", "return=minimal")
                            .patch(matchPatch.toRequestBody(jsonMediaType))
                            .build()
                    ).getOrThrow()

                    val hostPatch = JSONObject().apply { put("is_host", true) }.toString()
                    execute(
                        baseRequestBuilder("${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$nextId")
                            .header("Prefer", "return=minimal")
                            .patch(hostPatch.toRequestBody(jsonMediaType))
                            .build()
                    )
                    return@runCatching RemoteLeaveLobbyResult(
                        left = true,
                        transferred = true,
                        newHostId = nextId,
                        newHostCallsign = nextCallsign,
                        aborted = false,
                        closed = false
                    )
                }
            }
            RemoteLeaveLobbyResult(
                left = true,
                transferred = false,
                newHostId = null,
                newHostCallsign = null,
                aborted = false,
                closed = false
            )
        }
    }

    suspend fun joinMatchBySessionCode(
        sessionCode: String,
        playerId: String,
        callsign: String,
        avatarData: String? = null
    ): Result<RemoteMatchSnapshot> {
        upsertPlayerProfile(playerId, callsign, "Fuyard", avatarData)
        val cleanCode = URLEncoder.encode(sessionCode.trim().uppercase(), "UTF-8")
        val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?session_code=eq.$cleanCode&select=*&limit=1")
            .get()
            .build()
        val matchBody = execute(matchReq).getOrElse { return Result.failure(it) }
        val matchArr = JSONArray(matchBody)
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Aucun salon trouvé pour ce code ($sessionCode)."))
        val matchId = matchRow.optString("id", "").ifBlank {
            return Result.failure(IllegalStateException("Salon invalide."))
        }
        val matchStatus = matchRow.optString("status", "LOBBY")
        if (matchStatus == "FINISHED" || matchStatus == "ABORTED") {
            return Result.failure(IllegalStateException("Cette partie est déjà terminée."))
        }

        // Check if this player is already in the salon (to preserve host-assigned role & ready state)
        val existingReq = baseRequestBuilder(
            "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId&select=role,is_ready&limit=1"
        ).get().build()
        val existingBody = execute(existingReq).getOrNull()
        val existingObj = existingBody?.let {
            val a = JSONArray(it)
            if (a.length() > 0) a.optJSONObject(0) else null
        }
        if (matchStatus != "LOBBY" && existingObj == null) {
            return Result.failure(IllegalStateException("La partie a déjà commencé."))
        }
        val existingRole = existingObj?.optString("role")?.ifBlank { null }
        val existingReady = existingObj?.optBoolean("is_ready", false) ?: false

        val joinPayload = JSONObject().apply {
            put("match_id", matchId)
            put("player_id", playerId)
            put("callsign", callsign)
            put("avatar_data", avatarData ?: JSONObject.NULL)
            put("role", existingRole ?: PlayerRole.RUNNER.name)
            put("is_human", true)
            put("is_host", false)
            put("is_ready", existingReady)
            put("lat", matchRow.optDouble("center_lat", 48.8566))
            put("lon", matchRow.optDouble("center_lon", 2.3522))
        }.toString()

        val upsertJoinReq = baseRequestBuilder("${credentials.restBaseUrl}/match_players?on_conflict=match_id,player_id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(joinPayload.toRequestBody(jsonMediaType))
            .build()
        execute(upsertJoinReq).getOrElse { return Result.failure(it) }

        return fetchMatchSnapshot(matchId, playerId, callsign)
    }

    suspend fun fetchMatchSnapshot(
        matchId: String,
        viewerPlayerId: String,
        viewerCallsign: String
    ): Result<RemoteMatchSnapshot> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_viewer_player_id", viewerPlayerId)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_match_state")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) {
            val decoded = runCatching {
                SupabaseCodec.decodeMatchStateSnapshot(rpcRes.getOrThrow(), viewerPlayerId, viewerCallsign)
            }.getOrNull()
            if (decoded != null) {
                return Result.success(decoded)
            }
        }

        val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId&select=*&limit=1")
            .get()
            .build()
        val matchBody = execute(matchReq).getOrElse { return Result.failure(it) }
        val matchArr = JSONArray(matchBody)
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Salon introuvable."))

        val status = matchRow.optString("status", "LOBBY")
        val isLobby = status == "LOBBY"

        val rawPlayers = if (isLobby) {
            fetchAllLobbyPlayers(matchId).getOrElse {
                fetchVisibleMatchPlayers(matchId, viewerPlayerId).getOrElse { err ->
                    return Result.failure(err)
                }
            }
        } else {
            fetchVisibleMatchPlayers(matchId, viewerPlayerId).getOrElse {
                return Result.failure(it)
            }
        }
        val safePlayers = SupabaseCodec.filterVisiblePlayersForViewer(
            viewerPlayerId = viewerPlayerId,
            players = rawPlayers,
            isLobby = isLobby
        ).ifEmpty { rawPlayers }

        val config = SupabaseCodec.decodeMatchConfigFromRow(
            row = matchRow,
            players = safePlayers,
            localPlayerId = viewerPlayerId,
            localCallsign = viewerCallsign
        )
        val lastCapturedId = if (matchRow.isNull("last_captured_player_id")) {
            null
        } else {
            matchRow.optString("last_captured_player_id", "").ifBlank { null }
        }
        return Result.success(
            RemoteMatchSnapshot(
                matchId = matchId,
                sessionCode = config.sessionCode,
                status = status,
                outcome = if (matchRow.isNull("outcome")) null else matchRow.optString("outcome"),
                serverElapsedSec = 0,
                lastCapturedPlayerId = lastCapturedId,
                config = config,
                players = safePlayers
            )
        )
    }

    private suspend fun fetchAllLobbyPlayers(matchId: String): Result<List<RemoteMatchPlayer>> {
        val req = baseRequestBuilder(
            "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&select=player_id,callsign,avatar_data,role,is_human,is_host,is_ready,captured,out_of_zone,lat,lon,bearing_deg,accuracy_meters,last_ping_lat,last_ping_lon,last_ping_at_sec&order=is_host.desc,updated_at.asc"
        ).get().build()
        return execute(req).map { body ->
            SupabaseCodec.decodeRemoteMatchPlayers(body)
        }
    }

    suspend fun fetchVisibleMatchPlayers(
        matchId: String,
        viewerPlayerId: String
    ): Result<List<RemoteMatchPlayer>> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_viewer_player_id", viewerPlayerId)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_visible_match_players")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { body ->
            val decoded = SupabaseCodec.decodeRemoteMatchPlayers(body)
            SupabaseCodec.filterVisiblePlayersForViewer(viewerPlayerId, decoded, isLobby = false).ifEmpty { decoded }
        }
    }

    suspend fun fetchMatchStatusAndOutcome(matchId: String): Result<Pair<String, MatchOutcome?>> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId&select=status,outcome&limit=1")
            .get()
            .build()
        return execute(req).map { body ->
            val arr = JSONArray(body)
            val row = arr.optJSONObject(0) ?: throw IllegalStateException("Partie introuvable.")
            val status = row.optString("status", "HUNTING")
            val outcomeName = if (row.isNull("outcome")) null else row.optString("outcome", "")
            val outcome = outcomeName?.let { name -> MatchOutcome.entries.firstOrNull { it.name == name } }
            status to outcome
        }
    }

    suspend fun startMatchOnServer(
        matchId: String,
        hostPlayerId: String,
        config: MatchConfig,
        hasHeadStart: Boolean,
        agents: List<AgentState>
    ): Result<Unit> {
        val agentsPayload = SupabaseCodec.encodeAgentsStartUpsert(matchId, hostPlayerId, agents).toString()
        val agentsReq = baseRequestBuilder("${credentials.restBaseUrl}/match_players?on_conflict=match_id,player_id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(agentsPayload.toRequestBody(jsonMediaType))
            .build()
        execute(agentsReq).getOrElse { return Result.failure(it) }

        val status = if (hasHeadStart) "PREPARATION" else "HUNTING"
        val matchPatch = SupabaseCodec.encodeMatchUpsert(hostPlayerId, config, status = status, includeStormDetails = true).toString()
        val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(matchPatch.toRequestBody(jsonMediaType))
            .build()
        var patchRes = execute(matchReq)
        if (patchRes.isFailure && isUnknownStormColumnError(patchRes.exceptionOrNull())) {
            val legacyPatch = SupabaseCodec.encodeMatchUpsert(hostPlayerId, config, status = status, includeStormDetails = false).toString()
            val legacyReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
                .header("Prefer", "return=minimal")
                .patch(legacyPatch.toRequestBody(jsonMediaType))
                .build()
            patchRes = execute(legacyReq)
        }
        patchRes.getOrElse { return Result.failure(it) }

        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_status", status)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/start_match_on_server")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)

        val fallbackPatch = JSONObject().apply {
            put("status", status)
            put("outcome", JSONObject.NULL)
            put("started_at", java.time.Instant.now().toString())
        }.toString()
        val fallbackReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(fallbackPatch.toRequestBody(jsonMediaType))
            .build()
        return execute(fallbackReq).map { }
    }

    suspend fun reopenMatchLobby(matchId: String): Result<Unit> {
        val rpcPayload = JSONObject().apply { put("p_match_id", matchId) }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/reopen_match_lobby")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)

        val fallbackPatch = JSONObject().apply {
            put("status", "LOBBY")
            put("outcome", JSONObject.NULL)
            put("started_at", JSONObject.NULL)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(fallbackPatch.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun leaveActiveMatch(matchId: String, playerId: String): Result<Unit> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/leave_active_match")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        val removeRes = removeMatchPlayer(matchId, playerId)
        closeMatchIfEmpty(matchId)
        return removeRes
    }

    suspend fun updateMatchPhaseOnServer(matchId: String, status: String): Result<Unit> {
        val patch = JSONObject().apply { put("status", status) }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(patch.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun pushHumanPosition(
        matchId: String,
        playerId: String,
        position: GeoPoint,
        bearingDeg: Double,
        accuracyMeters: Float,
        outOfZone: Boolean
    ): Result<Unit> {
        val patch = JSONObject().apply {
            put("lat", position.latitude)
            put("lon", position.longitude)
            put("bearing_deg", bearingDeg)
            put("accuracy_meters", accuracyMeters.toDouble())
            put("out_of_zone", outOfZone)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId")
            .header("Prefer", "return=minimal")
            .patch(patch.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun refreshRunnerPingsOnServer(matchId: String, elapsedSec: Int): Result<Unit> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_elapsed_sec", elapsedSec)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/refresh_runner_pings")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun submitCaptureByCode(
        matchId: String,
        hunterPlayerId: String,
        secretCode: String
    ): Result<RemoteCaptureResult> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_hunter_player_id", hunterPlayerId)
            put("p_secret_code", secretCode)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/submit_capture_by_code")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { SupabaseCodec.decodeCaptureResult(it) }
    }

    suspend fun finishMatchOnServer(matchId: String, outcome: MatchOutcome): Result<Unit> {
        val patch = JSONObject().apply {
            put("status", "FINISHED")
            put("outcome", outcome.name)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(patch.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    fun openRealtimeSession(
        scope: CoroutineScope,
        sessionCode: String,
        matchId: String?
    ): SupabaseRealtimeSocket {
        return SupabaseRealtimeSocket(
            client = client,
            credentials = credentials,
            scope = scope,
            sessionCode = sessionCode,
            matchId = matchId
        ).also { it.connect() }
    }
}

class SupabaseRealtimeSocket(
    private val client: OkHttpClient,
    private val credentials: SupabaseCredentials,
    private val scope: CoroutineScope,
    private val sessionCode: String,
    private val matchId: String?
) {
    private val topic = "realtime:manhunt:$sessionCode"
    private val refCounter = AtomicInteger(1)
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null

    private val _events = MutableSharedFlow<RealtimeMatchEvent>(extraBufferCapacity = 32)
    val events: Flow<RealtimeMatchEvent> = _events.asSharedFlow()

    fun connect() {
        if (!credentials.isConfigured) return
        val request = Request.Builder()
            .url(credentials.realtimeWebSocketUrl)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sendJoin(webSocket)
                startHeartbeat(webSocket)
                _events.tryEmit(RealtimeMatchEvent.Connected(sessionCode))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                _events.tryEmit(RealtimeMatchEvent.Disconnected)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                heartbeatJob?.cancel()
                _events.tryEmit(RealtimeMatchEvent.Disconnected)
            }
        })
    }

    private fun sendJoin(ws: WebSocket) {
        val pgChanges = JSONArray()
        if (!matchId.isNullOrBlank()) {
            pgChanges.put(JSONObject().apply {
                put("event", "*")
                put("schema", "public")
                put("table", "matches")
                put("filter", "id=eq.$matchId")
            })
            pgChanges.put(JSONObject().apply {
                put("event", "*")
                put("schema", "public")
                put("table", "match_players")
                put("filter", "match_id=eq.$matchId")
            })
        }
        val joinMsg = JSONObject().apply {
            put("topic", topic)
            put("event", "phx_join")
            put("ref", refCounter.getAndIncrement().toString())
            put("payload", JSONObject().apply {
                put("config", JSONObject().apply {
                    put("broadcast", JSONObject().apply { put("self", false) })
                    if (pgChanges.length() > 0) {
                        put("postgres_changes", pgChanges)
                    }
                })
            })
        }
        ws.send(joinMsg.toString())
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(25_000L)
                val hb = JSONObject().apply {
                    put("topic", "phoenix")
                    put("event", "heartbeat")
                    put("payload", JSONObject())
                    put("ref", refCounter.getAndIncrement().toString())
                }
                ws.send(hb.toString())
            }
        }
    }

    fun sendBroadcast(eventName: String, data: JSONObject = JSONObject()) {
        val ws = webSocket ?: return
        val msg = JSONObject().apply {
            put("topic", topic)
            put("event", "broadcast")
            put("ref", refCounter.getAndIncrement().toString())
            put("payload", JSONObject().apply {
                put("type", "broadcast")
                put("event", eventName)
                put("payload", data)
            })
        }
        ws.send(msg.toString())
    }

    private fun handleIncomingMessage(text: String) {
        runCatching {
            val msg = JSONObject(text)
            val event = msg.optString("event", "")
            val payload = msg.optJSONObject("payload") ?: return@runCatching
            when (event) {
                "postgres_changes" -> {
                    _events.tryEmit(RealtimeMatchEvent.MatchChanged("postgres_changes"))
                }
                "broadcast" -> {
                    val bEvent = payload.optString("event", "")
                    val bPayload = payload.optJSONObject("payload") ?: JSONObject()
                    when (bEvent) {
                        "match_started" -> _events.tryEmit(RealtimeMatchEvent.MatchStarted)
                        "ping_wave" -> _events.tryEmit(
                            RealtimeMatchEvent.PingWaveEmitted(bPayload.optInt("elapsed_sec", 0))
                        )
                        "capture" -> _events.tryEmit(
                            RealtimeMatchEvent.RunnerCaptured(
                                targetCallsign = bPayload.optString("target_callsign", "Fuyard"),
                                convertedToHunter = bPayload.optBoolean("converted_to_hunter", false)
                            )
                        )
                        "match_finished" -> _events.tryEmit(
                            RealtimeMatchEvent.MatchFinished(bPayload.optString("outcome", "ABORTED"))
                        )
                        else -> _events.tryEmit(RealtimeMatchEvent.MatchChanged(bEvent))
                    }
                }
            }
        }
    }

    fun close() {
        heartbeatJob?.cancel()
        webSocket?.close(1000, "Fermeture du salon")
        webSocket = null
    }
}
