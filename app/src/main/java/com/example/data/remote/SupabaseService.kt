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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SupabaseService(
    private val credentials: SupabaseCredentials = SupabaseCredentials.fromBuildConfig(),
    private val accessTokenProvider: () -> String? = { null },
    private val refreshAccessToken: (suspend () -> String?)? = null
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
        val userToken = accessTokenProvider()?.trim().orEmpty()
        if (userToken.isNotBlank()) {
            builder.header("Authorization", "Bearer $userToken")
        } else if (credentials.anonKey.count { it == '.' } == 2) {
            builder.header("Authorization", "Bearer ${credentials.anonKey}")
        }
        return builder
    }

    private suspend fun execute(request: Request, allowAuthRetry: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(IllegalStateException("Supabase non configuré"))
        }
        runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 && allowAuthRetry && refreshAccessToken != null) {
                    val freshToken = runCatching { refreshAccessToken.invoke() }.getOrNull()?.trim().orEmpty()
                    if (freshToken.isNotBlank()) {
                        val retried = request.newBuilder()
                            .header("Authorization", "Bearer $freshToken")
                            .build()
                        return@withContext execute(retried, allowAuthRetry = false)
                    }
                }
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
            msg.contains("storm_", ignoreCase = true) ||
            msg.contains("game_mode", ignoreCase = true) ||
            msg.contains("mode_options", ignoreCase = true)
    }

    @Volatile
    private var compactMatchStateRpcSupported: Boolean = true

    @Volatile
    private var extendedHostMatchRpcSupported: Boolean = true

    private fun isRpcMissingError(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("HTTP 404", ignoreCase = true) ||
            msg.contains("PGRST202", ignoreCase = true)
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
        if (rpcRes.isFailure && !isRpcMissingError(rpcRes.exceptionOrNull())) {
            return Result.failure(rpcRes.exceptionOrNull()!!)
        }

        // Fallback REST uniquement si la RPC n'est pas encore déployée côté SQL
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
        val rpcPayload = SupabaseCodec.encodeRegisterOrSyncPlayerRpc(
            playerId = playerId,
            callsign = callsign,
            avatarData = avatarData,
            isDefaultCallsign = false
        ).toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/register_or_sync_player")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }

        val payload = SupabaseCodec.encodePlayerUpsert(playerId, callsign, favoriteRole, avatarData).toString()
        val request = baseRequestBuilder("${credentials.restBaseUrl}/players?on_conflict=id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(request).map { }
    }

    suspend fun fetchLeaderboard(currentUserId: String, limit: Int = 50): Result<List<LeaderboardEntryEntity>> {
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
            val remArr = runCatching { JSONArray(execute(remReq).getOrThrow()) }.getOrNull() ?: JSONArray()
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
        val useExtended = extendedHostMatchRpcSupported
        val rpcPayload = SupabaseCodec.encodeUpsertHostMatchRpc(
            hostPlayerId = hostPlayerId,
            config = config,
            hostAvatarData = hostAvatarData,
            includeExtendedModes = useExtended
        ).toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/upsert_host_match")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        var rpcRes = execute(rpcReq)
        if (useExtended && rpcRes.isFailure && isRpcMissingError(rpcRes.exceptionOrNull())) {
            extendedHostMatchRpcSupported = false
            val legacyRpcPayload = SupabaseCodec.encodeUpsertHostMatchRpc(
                hostPlayerId = hostPlayerId,
                config = config,
                hostAvatarData = hostAvatarData,
                includeExtendedModes = false
            ).toString()
            val legacyRpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/upsert_host_match")
                .post(legacyRpcPayload.toRequestBody(jsonMediaType))
                .build()
            rpcRes = execute(legacyRpcReq)
        }
        if (rpcRes.isSuccess) {
            val snapshot = SupabaseCodec.decodeMatchStateSnapshot(
                json = rpcRes.getOrThrow(),
                viewerPlayerId = hostPlayerId,
                viewerCallsign = config.playerCallsign
            )
            if (snapshot != null) return Result.success(snapshot)
        } else if (!isRpcMissingError(rpcRes.exceptionOrNull())) {
            return Result.failure(rpcRes.exceptionOrNull()!!)
        }

        // Fallback legacy REST si upsert_host_match n'est pas encore déployée côté SQL
        upsertPlayerProfile(hostPlayerId, config.playerCallsign, config.playerRole.labelFr, hostAvatarData)
        cleanupStaleMatches()

        val matchPayload = SupabaseCodec.encodeMatchUpsert(
            hostPlayerId = hostPlayerId,
            config = config,
            status = "LOBBY",
            includeStormDetails = true,
            includeExtendedModes = true
        ).toString()
        val matchRequest = baseRequestBuilder("${credentials.restBaseUrl}/matches?on_conflict=session_code")
            .header("Prefer", "resolution=merge-duplicates,return=representation")
            .post(matchPayload.toRequestBody(jsonMediaType))
            .build()

        var matchRes = execute(matchRequest)
        if (matchRes.isFailure && isUnknownStormColumnError(matchRes.exceptionOrNull())) {
            val legacyPayload = SupabaseCodec.encodeMatchUpsert(
                hostPlayerId = hostPlayerId,
                config = config,
                status = "LOBBY",
                includeStormDetails = false,
                includeExtendedModes = false
            ).toString()
            val legacyRequest = baseRequestBuilder("${credentials.restBaseUrl}/matches?on_conflict=session_code")
                .header("Prefer", "resolution=merge-duplicates,return=representation")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            matchRes = execute(legacyRequest)
        }
        if (matchRes.isFailure) return Result.failure(matchRes.exceptionOrNull()!!)
        val matchArr = runCatching { JSONArray(matchRes.getOrThrow()) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Réponse match invalide"))
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Réponse match vide"))
        val matchId = matchRow.optString("id", "").ifBlank {
            return Result.failure(IllegalStateException("ID match manquant"))
        }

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

        return fetchMatchSnapshot(matchId, hostPlayerId, config.playerCallsign)
    }

    suspend fun updateRosterPlayerRole(
        matchId: String,
        playerId: String,
        role: PlayerRole,
        actorPlayerId: String = playerId
    ): Result<Unit> {
        val rpcBody = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_actor_player_id", actorPlayerId)
            put("p_target_player_id", playerId)
            put("p_role", role.name)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/update_lobby_player_role")
            .post(rpcBody.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }

        val body = JSONObject().apply { put("role", role.name) }.toString()
        val url = "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId"
        val req = baseRequestBuilder(url)
            .header("Prefer", "return=minimal")
            .patch(body.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun updatePlayerReady(matchId: String, playerId: String, isReady: Boolean): Result<Unit> {
        val rpcBody = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
            put("p_is_ready", isReady)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/update_player_ready")
            .post(rpcBody.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }

        val body = JSONObject().apply { put("is_ready", isReady) }.toString()
        val url = "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId"
        val req = baseRequestBuilder(url)
            .header("Prefer", "return=minimal")
            .patch(body.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    suspend fun removeMatchPlayer(
        matchId: String,
        playerId: String,
        actorPlayerId: String = playerId
    ): Result<Unit> {
        val rpcBody = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_actor_player_id", actorPlayerId)
            put("p_target_player_id", playerId)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/remove_lobby_player")
            .post(rpcBody.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }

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

        // Fallback REST uniquement si la RPC n'est pas encore déployée côté SQL
        return runCatching {
            removeMatchPlayer(matchId, playerId, actorPlayerId = playerId).getOrThrow()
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
        val rpcBody = JSONObject().apply {
            put("p_session_code", sessionCode.trim().uppercase())
            put("p_player_id", playerId)
            put("p_callsign", callsign)
            put("p_avatar_data", avatarData ?: JSONObject.NULL)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/join_match_by_code")
            .post(rpcBody.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) {
            val snapshot = SupabaseCodec.decodeMatchStateSnapshot(rpcRes.getOrThrow(), playerId, callsign)
            if (snapshot != null) return Result.success(snapshot)
        } else if (!isRpcMissingError(rpcRes.exceptionOrNull())) {
            return Result.failure(rpcRes.exceptionOrNull()!!)
        }

        // Fallback legacy REST si join_match_by_code n'est pas encore déployée côté SQL
        upsertPlayerProfile(playerId, callsign, "Fuyard", avatarData)
        val cleanCode = URLEncoder.encode(sessionCode.trim().uppercase(), "UTF-8")
        val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?session_code=eq.$cleanCode&select=*&limit=1")
            .get()
            .build()
        val matchBody = execute(matchReq).getOrElse { return Result.failure(it) }
        val matchArr = runCatching { JSONArray(matchBody) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Réponse serveur invalide."))
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Aucun salon trouvé pour ce code ($sessionCode)."))
        val matchId = matchRow.optString("id", "").ifBlank {
            return Result.failure(IllegalStateException("Salon invalide."))
        }
        val matchStatus = matchRow.optString("status", "LOBBY")
        if (matchStatus == "FINISHED" || matchStatus == "ABORTED") {
            return Result.failure(IllegalStateException("Cette partie est déjà terminée."))
        }

        val existingReq = baseRequestBuilder(
            "${credentials.restBaseUrl}/match_players?match_id=eq.$matchId&player_id=eq.$playerId&select=role,is_ready,is_host&limit=1"
        ).get().build()
        val existingBody = execute(existingReq).getOrNull()
        val existingObj = existingBody?.let {
            runCatching {
                val a = JSONArray(it)
                if (a.length() > 0) a.optJSONObject(0) else null
            }.getOrNull()
        }
        if (matchStatus != "LOBBY" && existingObj == null) {
            return Result.failure(IllegalStateException("La partie a déjà commencé."))
        }
        val existingRole = existingObj?.optString("role")?.ifBlank { null }
        val isPlayerHost = matchRow.optString("host_player_id", "") == playerId ||
            (existingObj?.optBoolean("is_host", false) == true)
        val existingReady = isPlayerHost || (existingObj?.optBoolean("is_ready", false) ?: false)

        val joinPayload = JSONObject().apply {
            put("match_id", matchId)
            put("player_id", playerId)
            put("callsign", callsign)
            put("avatar_data", avatarData ?: JSONObject.NULL)
            put("role", existingRole ?: PlayerRole.RUNNER.name)
            put("is_human", true)
            put("is_host", isPlayerHost)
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
        viewerCallsign: String,
        includeAvatars: Boolean = true
    ): Result<RemoteMatchSnapshot> {
        val useCompactParams = !includeAvatars && compactMatchStateRpcSupported
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_viewer_player_id", viewerPlayerId)
            if (useCompactParams) {
                put("p_include_avatars", false)
                put("p_include_match_row", true)
            }
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_match_state")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        var rpcRes = execute(rpcReq)
        if (useCompactParams && rpcRes.isFailure && isRpcMissingError(rpcRes.exceptionOrNull())) {
            compactMatchStateRpcSupported = false
            val legacyPayload = JSONObject().apply {
                put("p_match_id", matchId)
                put("p_viewer_player_id", viewerPlayerId)
            }.toString()
            val legacyReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_match_state")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            rpcRes = execute(legacyReq)
        }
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
        val matchArr = runCatching { JSONArray(matchBody) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Réponse salon invalide."))
        val matchRow = matchArr.optJSONObject(0)
            ?: return Result.failure(IllegalStateException("Salon introuvable."))

        val status = matchRow.optString("status", "LOBBY")
        val isLobby = status == "LOBBY"
        val isFinished = status == "FINISHED" || status == "ABORTED"

        val rawPlayers = fetchVisibleMatchPlayers(
            matchId = matchId,
            viewerPlayerId = viewerPlayerId,
            isLobby = isLobby,
            isFinished = isFinished,
            includeAvatars = includeAvatars
        ).getOrElse {
            return Result.failure(it)
        }
        val safePlayers = SupabaseCodec.filterVisiblePlayersForViewer(
            viewerPlayerId = viewerPlayerId,
            players = rawPlayers,
            isLobby = isLobby,
            isFinished = isFinished
        )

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

    suspend fun fetchActiveMatchTick(
        matchId: String,
        viewerPlayerId: String,
        viewerCallsign: String
    ): Result<RemoteActiveMatchTick> {
        val useCompactParams = compactMatchStateRpcSupported
        val compactPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_viewer_player_id", viewerPlayerId)
            if (useCompactParams) {
                put("p_include_avatars", false)
                put("p_include_match_row", false)
            }
        }.toString()
        val compactReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_match_state")
            .post(compactPayload.toRequestBody(jsonMediaType))
            .build()
        var rpcRes = execute(compactReq)
        if (useCompactParams && rpcRes.isFailure && isRpcMissingError(rpcRes.exceptionOrNull())) {
            compactMatchStateRpcSupported = false
            val legacyPayload = JSONObject().apply {
                put("p_match_id", matchId)
                put("p_viewer_player_id", viewerPlayerId)
            }.toString()
            val legacyReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_match_state")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            rpcRes = execute(legacyReq)
        }
        if (rpcRes.isSuccess) {
            val decoded = runCatching {
                SupabaseCodec.decodeActiveMatchTick(rpcRes.getOrThrow(), viewerPlayerId, viewerCallsign)
            }.getOrNull()
            if (decoded != null) {
                return Result.success(decoded)
            }
        }
        return fetchMatchSnapshot(
            matchId = matchId,
            viewerPlayerId = viewerPlayerId,
            viewerCallsign = viewerCallsign,
            includeAvatars = false
        ).map { snap ->
            RemoteActiveMatchTick(
                matchId = snap.matchId,
                status = snap.status,
                outcome = snap.outcome,
                serverElapsedSec = snap.serverElapsedSec,
                lastCapturedPlayerId = snap.lastCapturedPlayerId,
                players = snap.players,
                fullLobbySnapshot = if (snap.status == "LOBBY") snap else null
            )
        }
    }

    suspend fun fetchVisibleMatchPlayers(
        matchId: String,
        viewerPlayerId: String,
        isLobby: Boolean = false,
        isFinished: Boolean = false,
        includeAvatars: Boolean = true
    ): Result<List<RemoteMatchPlayer>> {
        val useCompactParams = !includeAvatars && compactMatchStateRpcSupported
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_viewer_player_id", viewerPlayerId)
            if (useCompactParams) {
                put("p_include_avatars", false)
            }
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_visible_match_players")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        var res = execute(req)
        if (useCompactParams && res.isFailure && isRpcMissingError(res.exceptionOrNull())) {
            compactMatchStateRpcSupported = false
            val legacyPayload = JSONObject().apply {
                put("p_match_id", matchId)
                put("p_viewer_player_id", viewerPlayerId)
            }.toString()
            val legacyReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/get_visible_match_players")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            res = execute(legacyReq)
        }
        return res.map { body ->
            val decoded = SupabaseCodec.decodeRemoteMatchPlayers(body)
            SupabaseCodec.filterVisiblePlayersForViewer(
                viewerPlayerId = viewerPlayerId,
                players = decoded,
                isLobby = isLobby,
                isFinished = isFinished
            )
        }
    }

    suspend fun fetchMatchStatusAndOutcome(matchId: String): Result<Pair<String, MatchOutcome?>> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId&select=status,outcome&limit=1")
            .get()
            .build()
        return execute(req).map { body ->
            val arr = runCatching { JSONArray(body) }.getOrNull()
                ?: throw IllegalStateException("Réponse statut invalide.")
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
        val status = if (hasHeadStart) "PREPARATION" else "HUNTING"
        val agentsJson = SupabaseCodec.encodeAgentsStartUpsert(matchId, hostPlayerId, agents)
        val matchConfigJson = SupabaseCodec.encodeMatchUpsert(hostPlayerId, config, status = status, includeStormDetails = true)

        val fullRpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_status", status)
            put("p_host_player_id", hostPlayerId)
            put("p_match_config", matchConfigJson)
            put("p_agents", agentsJson)
        }.toString()
        val fullRpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/start_match_on_server")
            .post(fullRpcPayload.toRequestBody(jsonMediaType))
            .build()
        val fullRpcRes = execute(fullRpcReq)
        if (fullRpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(fullRpcRes.exceptionOrNull())) {
            return Result.failure(fullRpcRes.exceptionOrNull()!!)
        }

        // Fallback legacy pour anciens schémas SQL (start_match_on_server 2 paramètres)
        val agentsReq = baseRequestBuilder("${credentials.restBaseUrl}/match_players?on_conflict=match_id,player_id")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(agentsJson.toString().toRequestBody(jsonMediaType))
            .build()
        execute(agentsReq).getOrElse { return Result.failure(it) }

        val matchReq = baseRequestBuilder("${credentials.restBaseUrl}/matches?id=eq.$matchId")
            .header("Prefer", "return=minimal")
            .patch(matchConfigJson.toString().toRequestBody(jsonMediaType))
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

        val legacyRpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_status", status)
        }.toString()
        val legacyRpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/start_match_on_server")
            .post(legacyRpcPayload.toRequestBody(jsonMediaType))
            .build()
        val legacyRpcRes = execute(legacyRpcReq)
        if (legacyRpcRes.isSuccess) return Result.success(Unit)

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

    suspend fun reopenMatchLobby(matchId: String, actorPlayerId: String? = null): Result<Unit> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            if (!actorPlayerId.isNullOrBlank()) {
                put("p_actor_player_id", actorPlayerId)
            }
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/reopen_match_lobby")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)

        if (!actorPlayerId.isNullOrBlank() && isRpcMissingError(rpcRes.exceptionOrNull())) {
            val legacyRpc = baseRequestBuilder("${credentials.restBaseUrl}/rpc/reopen_match_lobby")
                .post(JSONObject().apply { put("p_match_id", matchId) }.toString().toRequestBody(jsonMediaType))
                .build()
            if (execute(legacyRpc).isSuccess) return Result.success(Unit)
        }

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
        val removeRes = removeMatchPlayer(matchId, playerId, actorPlayerId = playerId)
        closeMatchIfEmpty(matchId)
        return removeRes
    }

    suspend fun updateMatchPhaseOnServer(
        matchId: String,
        status: String,
        actorPlayerId: String? = null
    ): Result<Unit> {
        if (!actorPlayerId.isNullOrBlank()) {
            val rpcPayload = JSONObject().apply {
                put("p_match_id", matchId)
                put("p_actor_player_id", actorPlayerId)
                put("p_status", status)
            }.toString()
            val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/update_match_phase")
                .post(rpcPayload.toRequestBody(jsonMediaType))
                .build()
            val rpcRes = execute(rpcReq)
            if (rpcRes.isSuccess) return Result.success(Unit)
            if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }
        }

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
        if (!position.latitude.isFinite() || !position.longitude.isFinite()) {
            return Result.failure(IllegalArgumentException("Coordonnées GPS non finies"))
        }
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
            put("p_lat", position.latitude)
            put("p_lon", position.longitude)
            put("p_bearing_deg", if (bearingDeg.isFinite()) bearingDeg else 0.0)
            put("p_accuracy_meters", if (accuracyMeters.isFinite()) accuracyMeters.toDouble() else 0.0)
            put("p_out_of_zone", outOfZone)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/push_player_position")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        val rpcRes = execute(rpcReq)
        if (rpcRes.isSuccess) return Result.success(Unit)
        if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }

        val patch = JSONObject().apply {
            put("lat", position.latitude)
            put("lon", position.longitude)
            put("bearing_deg", if (bearingDeg.isFinite()) bearingDeg else 0.0)
            put("accuracy_meters", if (accuracyMeters.isFinite()) accuracyMeters.toDouble() else 0.0)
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

    suspend fun completeRunnerExtraction(
        matchId: String,
        playerId: String
    ): Result<Boolean> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/complete_runner_extraction")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { body ->
            runCatching { JSONObject(body).optBoolean("match_finished", false) }.getOrDefault(false)
        }
    }

    suspend fun applyExtractionPhasePenalty(
        matchId: String,
        playerId: String
    ): Result<Boolean> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/apply_extraction_phase_penalty")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { body ->
            runCatching { JSONObject(body).optBoolean("match_finished", false) }.getOrDefault(false)
        }
    }

    suspend fun finishMatchOnServer(
        matchId: String,
        outcome: MatchOutcome,
        actorPlayerId: String? = null
    ): Result<Unit> {
        if (!actorPlayerId.isNullOrBlank()) {
            val rpcPayload = JSONObject().apply {
                put("p_match_id", matchId)
                put("p_actor_player_id", actorPlayerId)
                put("p_outcome", outcome.name)
            }.toString()
            val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/finish_match_on_server")
                .post(rpcPayload.toRequestBody(jsonMediaType))
                .build()
            val rpcRes = execute(rpcReq)
            if (rpcRes.isSuccess) return Result.success(Unit)
            if (!isRpcMissingError(rpcRes.exceptionOrNull())) return rpcRes.map { }
        }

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

    suspend fun deleteMyAccount(): Result<Unit> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/delete_my_account")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }
    }

    // ==================== ADMIN CONSOLE RPCs ====================

    private fun extractFriendlyAdminError(err: Throwable?): String {
        val raw = err?.message.orEmpty()
        if (raw.contains("PGRST202", ignoreCase = true) || raw.contains("HTTP 404", ignoreCase = true)) {
            return "Fonctions admin absentes : exécutez supabase/schema.sql dans Supabase SQL Editor."
        }
        val jsonStart = raw.indexOf('{')
        if (jsonStart >= 0) {
            val extracted = runCatching {
                val obj = JSONObject(raw.substring(jsonStart))
                obj.optString("message", "").ifBlank { obj.optString("error_description", "") }
            }.getOrNull()
            if (!extracted.isNullOrBlank()) return extracted
        }
        return raw.ifBlank { "Erreur serveur lors de l'opération administrateur." }
    }

    private fun <T> Result<T>.mapAdminError(): Result<T> {
        return fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(IllegalStateException(extractFriendlyAdminError(it))) }
        )
    }

    suspend fun adminCheckStatus(): Result<Boolean> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_check_status")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { body ->
            body.trim().equals("true", ignoreCase = true)
        }
    }

    suspend fun adminGetOverview(): Result<AdminOverview> {
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_get_overview")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { SupabaseCodec.decodeAdminOverview(it, credentials.url) }
            .mapAdminError()
    }

    suspend fun adminListUsers(search: String = "", limit: Int = 150): Result<List<AdminUserRecord>> {
        val payload = JSONObject().apply {
            put("p_search", search.trim())
            put("p_limit", limit.coerceIn(1, 300))
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_list_users")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { SupabaseCodec.decodeAdminUsers(it) }
            .mapAdminError()
    }

    suspend fun adminCreateUser(
        email: String,
        password: String,
        callsign: String,
        autoConfirm: Boolean = true
    ): Result<String> {
        val payload = JSONObject().apply {
            put("p_email", email.trim().lowercase())
            put("p_password", password)
            put("p_callsign", callsign.trim())
            put("p_auto_confirm", autoConfirm)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_create_user")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { body ->
                JSONObject(body).optString("id", "")
            }
            .mapAdminError()
    }

    suspend fun adminUpdateUser(
        targetUserId: String,
        callsign: String,
        totalPoints: Int,
        matchesPlayed: Int,
        wins: Int,
        totalCaptures: Int,
        totalEscapes: Int,
        newPassword: String? = null,
        isAdmin: Boolean? = null
    ): Result<Unit> {
        val payload = JSONObject().apply {
            put("p_target_user_id", targetUserId)
            put("p_callsign", callsign.trim())
            put("p_total_points", totalPoints.coerceAtLeast(0))
            put("p_matches_played", matchesPlayed.coerceAtLeast(0))
            put("p_wins", wins.coerceAtLeast(0))
            put("p_total_captures", totalCaptures.coerceAtLeast(0))
            put("p_total_escapes", totalEscapes.coerceAtLeast(0))
            if (!newPassword.isNullOrBlank()) {
                put("p_new_password", newPassword)
            } else {
                put("p_new_password", JSONObject.NULL)
            }
            if (isAdmin != null) {
                put("p_is_admin", isAdmin)
            } else {
                put("p_is_admin", JSONObject.NULL)
            }
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_update_user")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }.mapAdminError()
    }

    suspend fun adminDeleteUser(targetUserId: String): Result<Unit> {
        val payload = JSONObject().apply {
            put("p_target_user_id", targetUserId)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_delete_user")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }.mapAdminError()
    }

    suspend fun adminListMatches(limit: Int = 50): Result<List<AdminMatchRecord>> {
        val payload = JSONObject().apply {
            put("p_limit", limit.coerceIn(1, 150))
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_list_matches")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { SupabaseCodec.decodeAdminMatches(it) }
            .mapAdminError()
    }

    suspend fun adminCloseMatch(matchId: String, deleteRow: Boolean = false): Result<Unit> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_delete_row", deleteRow)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_close_match")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }.mapAdminError()
    }

    suspend fun adminKickMatchPlayer(matchId: String, playerId: String): Result<Unit> {
        val payload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_kick_match_player")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req).map { }.mapAdminError()
    }

    suspend fun adminCleanupDatabase(
        deleteStaleMatches: Boolean = true,
        deleteOrphanGuests: Boolean = false
    ): Result<AdminCleanupSummary> {
        val payload = JSONObject().apply {
            put("p_delete_stale_matches", deleteStaleMatches)
            put("p_delete_orphan_guests", deleteOrphanGuests)
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_cleanup_database")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { SupabaseCodec.decodeAdminCleanupSummary(it) }
            .mapAdminError()
    }

    suspend fun adminUpdateAppRelease(
        latestVersionCode: Int,
        minSupportedVersionCode: Int,
        latestVersionName: String,
        releaseNotes: String,
        downloadUrl: String?
    ): Result<AppReleaseInfo?> {
        val payload = JSONObject().apply {
            put("p_latest_version_code", latestVersionCode.coerceAtLeast(0))
            put("p_min_supported_version_code", minSupportedVersionCode.coerceAtLeast(-1))
            put("p_latest_version_name", latestVersionName.trim())
            put("p_release_notes", releaseNotes.trim())
            val cleanUrl = downloadUrl?.trim().orEmpty()
            if (cleanUrl.isNotEmpty()) {
                put("p_download_url", cleanUrl)
            } else {
                put("p_download_url", JSONObject.NULL)
            }
        }.toString()
        val req = baseRequestBuilder("${credentials.restBaseUrl}/rpc/admin_update_app_release")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return execute(req)
            .mapCatching { SupabaseCodec.decodeAppReleaseInfo(it, credentials.url) }
            .mapAdminError()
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
            matchId = matchId,
            accessTokenProvider = accessTokenProvider
        ).also { it.connect() }
    }
}

class SupabaseRealtimeSocket(
    private val client: OkHttpClient,
    private val credentials: SupabaseCredentials,
    private val scope: CoroutineScope,
    private val sessionCode: String,
    private val matchId: String?,
    private val accessTokenProvider: () -> String? = { null }
) {
    private val topic = "realtime:manhunt:$sessionCode"
    private val refCounter = AtomicInteger(1)
    private val reconnectAttempts = AtomicInteger(0)
    private val isClosed = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var heartbeatJob: Job? = null
    @Volatile
    private var reconnectJob: Job? = null

    private val _events = MutableSharedFlow<RealtimeMatchEvent>(extraBufferCapacity = 32)
    val events: Flow<RealtimeMatchEvent> = _events.asSharedFlow()

    fun connect() {
        if (!credentials.isConfigured || isClosed.get()) return
        reconnectJob?.cancel()
        val request = Request.Builder()
            .url(credentials.realtimeWebSocketUrl)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (isClosed.get()) {
                    webSocket.close(1000, "Fermé")
                    return
                }
                reconnectAttempts.set(0)
                sendJoin(webSocket)
                startHeartbeat(webSocket)
                _events.tryEmit(RealtimeMatchEvent.Connected(sessionCode))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                if (!isClosed.get()) {
                    _events.tryEmit(RealtimeMatchEvent.Disconnected)
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                heartbeatJob?.cancel()
                if (!isClosed.get()) {
                    _events.tryEmit(RealtimeMatchEvent.Disconnected)
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (isClosed.get()) return
        reconnectJob?.cancel()
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = when (attempt) {
            1 -> 2_000L
            2 -> 4_000L
            3 -> 8_000L
            else -> 15_000L
        }
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (!isClosed.get() && isActive) {
                connect()
            }
        }
    }

    private fun sendJoin(ws: WebSocket) {
        val pgChanges = JSONArray()
        if (!matchId.isNullOrBlank()) {
            // Abonnement uniquement à public.matches (jamais public.match_players pour protéger GPS & codes secrets)
            pgChanges.put(JSONObject().apply {
                put("event", "*")
                put("schema", "public")
                put("table", "matches")
                put("filter", "id=eq.$matchId")
            })
        }
        val userToken = accessTokenProvider()?.trim().orEmpty()
        val joinMsg = JSONObject().apply {
            put("topic", topic)
            put("event", "phx_join")
            put("ref", refCounter.getAndIncrement().toString())
            put("payload", JSONObject().apply {
                if (userToken.isNotBlank()) {
                    put("access_token", userToken)
                }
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
            while (isActive && !isClosed.get()) {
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
        isClosed.set(true)
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.close(1000, "Fermeture du salon")
        webSocket = null
    }
}
