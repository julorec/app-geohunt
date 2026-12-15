package com.example.data.local

import com.example.domain.SavedPlayZone
import com.example.ui.theme.OledThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ManhuntRepository(
    private val dao: ManhuntDao,
    private val prefsRepo: PreferencesRepository
) {
    companion object {
        const val MAX_LOCAL_MATCH_HISTORY = 10
    }

    val arenas: Flow<List<ArenaEntity>> = dao.observeArenas()
    val savedPlayZones: Flow<List<SavedPlayZone>> = dao.observeCustomZones().map { list ->
        list.map { it.toDomain() }
    }
    val matchHistory: Flow<List<MatchHistoryEntity>> = dao.observeMatchHistory()
    val leaderboard: Flow<List<LeaderboardEntryEntity>> = dao.observeLeaderboard()
    val playerPreferences: Flow<PlayerPreferences> = prefsRepo.preferences

    suspend fun getOrCreatePlayerId(): String = prefsRepo.getOrCreatePlayerId()

    suspend fun setAuthenticatedPlayerId(userId: String) = prefsRepo.setAuthenticatedPlayerId(userId)

    suspend fun clearAuthenticatedPlayerId() = prefsRepo.clearAuthenticatedPlayerId()

    suspend fun getOrCreateCallsign(): String = prefsRepo.getOrCreateCallsign()

    suspend fun isCallsignCustomized(): Boolean = prefsRepo.isCallsignCustomized()

    suspend fun ensureDefaultsSeeded(playerId: String, playerCallsign: String) {
        dao.clearArenas()
        dao.deleteSeededPresetZones()
        dao.trimMatchHistoryToLimit(MAX_LOCAL_MATCH_HISTORY)

        val existingUser = dao.getLeaderboardEntry(playerId) ?: dao.getCurrentUserLeaderboardEntry()
        if (existingUser == null) {
            dao.upsertLeaderboardEntry(
                LeaderboardEntryEntity(
                    playerId = playerId,
                    callsign = playerCallsign,
                    favoriteRole = "Fuyard",
                    totalPoints = 0,
                    wins = 0,
                    matchesPlayed = 0,
                    captures = 0,
                    evasions = 0,
                    isCurrentUser = true
                )
            )
        } else if (existingUser.playerId != playerId || existingUser.callsign != playerCallsign) {
            if (existingUser.playerId != playerId) {
                dao.deleteLeaderboardEntry(existingUser.playerId)
            }
            dao.upsertLeaderboardEntry(
                existingUser.copy(
                    playerId = playerId,
                    callsign = playerCallsign,
                    isCurrentUser = true
                )
            )
        }
    }

    suspend fun replaceLeaderboardFromServer(entries: List<LeaderboardEntryEntity>) {
        if (entries.isEmpty()) return
        dao.replaceLeaderboard(entries)
    }

    suspend fun saveArena(arena: ArenaEntity): Long = dao.insertArena(arena)

    suspend fun deleteArena(id: Long) = dao.deleteArenaById(id)

    suspend fun savePlayZone(zone: SavedPlayZone): Long =
        dao.insertCustomZone(CustomZoneEntity.fromDomain(zone))

    suspend fun deletePlayZone(id: Long) = dao.deleteCustomZoneById(id)

    suspend fun recordMatch(playerId: String, entry: MatchHistoryEntity, callsign: String): Long {
        val insertedId = dao.insertMatchHistory(entry)
        dao.trimMatchHistoryToLimit(MAX_LOCAL_MATCH_HISTORY)
        val existing = dao.getLeaderboardEntry(playerId) ?: dao.getCurrentUserLeaderboardEntry()
        val updated = LeaderboardEntryEntity(
            playerId = playerId,
            callsign = callsign,
            favoriteRole = entry.playerRole,
            totalPoints = (existing?.totalPoints ?: 0) + entry.scoreEarned,
            wins = (existing?.wins ?: 0) + if (entry.playerWon) 1 else 0,
            matchesPlayed = (existing?.matchesPlayed ?: 0) + 1,
            captures = (existing?.captures ?: 0) + entry.capturesCount,
            evasions = (existing?.evasions ?: 0) + entry.evasionsCount,
            isCurrentUser = true,
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertLeaderboardEntry(updated)
        return insertedId
    }

    suspend fun clearHistory() = dao.clearMatchHistory()

    suspend fun updateCallsign(playerId: String, callsign: String, customized: Boolean = true) {
        val cleaned = callsign.trim().take(20).ifBlank { CallsignGenerator.generate() }
        prefsRepo.setCallsign(cleaned, customized = customized)
        val existing = dao.getLeaderboardEntry(playerId) ?: dao.getCurrentUserLeaderboardEntry()
        if (existing != null) {
            dao.upsertLeaderboardEntry(existing.copy(playerId = playerId, callsign = cleaned, isCurrentUser = true))
        }
    }

    suspend fun updateAvatarData(avatarData: String?) = prefsRepo.setAvatarData(avatarData)

    suspend fun updateHaptics(enabled: Boolean) = prefsRepo.setHapticsEnabled(enabled)

    suspend fun updateOsmTiles(enabled: Boolean) = prefsRepo.setOsmTilesEnabled(enabled)

    suspend fun updateOledThemeMode(mode: OledThemeMode) = prefsRepo.setOledThemeMode(mode)
}
