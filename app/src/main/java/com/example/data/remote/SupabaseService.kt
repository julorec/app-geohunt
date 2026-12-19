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
    private val refreshAccessToken: (suspend (Boolean) -> String?)? = null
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
                    val freshToken = runCatching { refreshAccessToken.invoke(true) }.getOrNull()?.trim().orEmpty()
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

    internal fun formatFriendlyRpcError(err: Throwable?, rpcName: String): String {
        val raw = err?.message.orEmpty()
        if (raw.contains("PGRST202", ignoreCase = true) || raw.contains("HTTP 404", ignoreCase = true)) {
            return "Fonction serveur $rpcName absente sur Supabase : exécutez supabase/schema.sql dans SQL Editor puis réessayez."
        }
        if (raw.contains("PGRST203", ignoreCase = true)) {
            return "Conflit de surcharge SQL pour $rpcName : réexécutez supabase/schema.sql dans SQL Editor."
        }
        val jsonStart = raw.indexOf('{')
        if (jsonStart >= 0) {
            val extracted = runCatching {
                val obj = JSONObject(raw.substring(jsonStart))
                obj.optString("message", "").ifBlank { obj.optString("error_description", "") }
            }.getOrNull()
            if (!extracted.isNullOrBlank()) return extracted
        }
        return raw.ifBlank { "Erreur serveur lors de l'appel à $rpcName." }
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
            return Result.failure(IllegalStateException("Réponse profil invalide."))
        }
        return Result.failure(rpcRes.exceptionOrNull() ?: IllegalStateException("Synchronisation profil échouée."))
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
        return execute(rpcReq).map { }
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
        entry: MatchHistoryEntity,
        matchId: String? = null
    ): Result<Unit> {
        val payload = SupabaseCodec.encodeRecordMatchRpc(playerId, callsign, entry, matchId = matchId).toString()
        val request = baseRequestBuilder("${credentials.restBaseUrl}/rpc/record_match_result")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        val res = execute(request)
        if (res.isFailure && !matchId.isNullOrBlank() && isRpcMissingError(res.exceptionOrNull())) {
            val legacyPayload = SupabaseCodec.encodeRecordMatchRpc(playerId, callsign, entry, matchId = null).toString()
            val legacyReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/record_match_result")
                .post(legacyPayload.toRequestBody(jsonMediaType))
                .build()
            return execute(legacyReq).map { }
        }
        return res.map { }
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
        return execute(rpcReq).map { it.trim().equals("true", ignoreCase = true) }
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
            val legacyRpcPayload = SupabaseCodec.encodeUpsertHostMatchRpc(
                hostPlayerId = hostPlayerId,
                config = config,
                hostAvatarData = hostAvatarData,
                includeExtendedModes = false
            ).toString()
            val legacyRpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/upsert_host_match")
                .post(legacyRpcPayload.toRequestBody(jsonMediaType))
                .build()
            val legacyRes = execute(legacyRpcReq)
            if (legacyRes.isSuccess) {
                extendedHostMatchRpcSupported = false
                rpcRes = legacyRes
            } else {
                rpcRes = legacyRes
            }
        }
        if (rpcRes.isSuccess) {
            val snapshot = SupabaseCodec.decodeMatchStateSnapshot(
                json = rpcRes.getOrThrow(),
                viewerPlayerId = hostPlayerId,
                viewerCallsign = config.playerCallsign
            )
            if (snapshot != null) return Result.success(snapshot)
            return Result.failure(IllegalStateException("Réponse salon invalide."))
        }
        val friendly = formatFriendlyRpcError(rpcRes.exceptionOrNull(), "upsert_host_match")
        return Result.failure(IllegalStateException(friendly, rpcRes.exceptionOrNull()))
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
        return execute(rpcReq).map { }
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
        return execute(rpcReq).map { }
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
        return execute(rpcReq).map { }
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
        return execute(rpcReq).mapCatching { SupabaseCodec.decodeLeaveLobbyResult(it) }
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
            return Result.failure(IllegalStateException("Réponse salon invalide."))
        }
        val friendly = formatFriendlyRpcError(rpcRes.exceptionOrNull(), "join_match_by_code")
        return Result.failure(IllegalStateException(friendly, rpcRes.exceptionOrNull()))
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
        if (rpcRes.isFailure) {
            return Result.failure(rpcRes.exceptionOrNull() ?: IllegalStateException("Salon introuvable."))
        }
        val decoded = runCatching {
            SupabaseCodec.decodeMatchStateSnapshot(rpcRes.getOrThrow(), viewerPlayerId, viewerCallsign)
        }.getOrNull() ?: return Result.failure(IllegalStateException("Salon introuvable ou réponse invalide."))
        return Result.success(decoded)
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
        return execute(fullRpcReq).map { }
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
        return execute(rpcReq).map { }
    }

    suspend fun leaveActiveMatch(matchId: String, playerId: String): Result<Unit> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            put("p_player_id", playerId)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/leave_active_match")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        return execute(rpcReq).map { }
    }

    suspend fun updateMatchPhaseOnServer(
        matchId: String,
        status: String,
        actorPlayerId: String? = null
    ): Result<Unit> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            if (!actorPlayerId.isNullOrBlank()) {
                put("p_actor_player_id", actorPlayerId)
            }
            put("p_status", status)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/update_match_phase")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        return execute(rpcReq).map { }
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
        return execute(rpcReq).map { }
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
        return execute(req).mapCatching { body ->
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null && json.has("ok") && !json.optBoolean("ok", true)) {
                throw IllegalStateException(json.optString("error", "Extraction refusée par le serveur."))
            }
            json?.optBoolean("match_finished", false) ?: false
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
        return execute(req).mapCatching { body ->
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null && json.has("ok") && !json.optBoolean("ok", true)) {
                throw IllegalStateException(json.optString("error", "Extraction refusée par le serveur."))
            }
            json?.optBoolean("match_finished", false) ?: false
        }
    }

    suspend fun finishMatchOnServer(
        matchId: String,
        outcome: MatchOutcome,
        actorPlayerId: String? = null
    ): Result<Unit> {
        val rpcPayload = JSONObject().apply {
            put("p_match_id", matchId)
            if (!actorPlayerId.isNullOrBlank()) {
                put("p_actor_player_id", actorPlayerId)
            }
            put("p_outcome", outcome.name)
        }.toString()
        val rpcReq = baseRequestBuilder("${credentials.restBaseUrl}/rpc/finish_match_on_server")
            .post(rpcPayload.toRequestBody(jsonMediaType))
            .build()
        return execute(rpcReq).map { }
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

    fun sendAccessToken(token: String) {
        val clean = token.trim()
        val ws = webSocket ?: return
        if (clean.isBlank()) return
        val msg = JSONObject().apply {
            put("topic", topic)
            put("event", "access_token")
            put("ref", refCounter.getAndIncrement().toString())
            put("payload", JSONObject().apply {
                put("access_token", clean)
            })
        }
        ws.send(msg.toString())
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
