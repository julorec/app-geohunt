package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ManhuntDao {

    @Query("SELECT * FROM arenas ORDER BY createdAt DESC")
    fun observeArenas(): Flow<List<ArenaEntity>>

    @Query("SELECT COUNT(*) FROM arenas")
    suspend fun getArenaCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArena(arena: ArenaEntity): Long

    @Query("DELETE FROM arenas WHERE id = :id")
    suspend fun deleteArenaById(id: Long)

    @Query("DELETE FROM arenas")
    suspend fun clearArenas()

    @Query("SELECT * FROM custom_zones ORDER BY createdAt DESC")
    fun observeCustomZones(): Flow<List<CustomZoneEntity>>

    @Query("SELECT COUNT(*) FROM custom_zones")
    suspend fun getCustomZoneCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomZone(zone: CustomZoneEntity): Long

    @Query("DELETE FROM custom_zones WHERE id = :id")
    suspend fun deleteCustomZoneById(id: Long)

    @Query("DELETE FROM custom_zones WHERE name IN ('Périmètre Champ de Mars', 'Polygone Tête d''Or')")
    suspend fun deleteSeededPresetZones()

    @Query("SELECT * FROM match_history ORDER BY playedAtEpochMs DESC, id DESC LIMIT 10")
    fun observeMatchHistory(): Flow<List<MatchHistoryEntity>>

    @Query("SELECT * FROM match_history ORDER BY playedAtEpochMs DESC, id DESC")
    suspend fun getAllMatchHistoryOnce(): List<MatchHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchHistory(entry: MatchHistoryEntity): Long

    @Query(
        """
        DELETE FROM match_history
        WHERE id NOT IN (
            SELECT id FROM match_history
            ORDER BY playedAtEpochMs DESC, id DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun trimMatchHistoryToLimit(maxEntries: Int = 10)

    @Query("DELETE FROM match_history")
    suspend fun clearMatchHistory()

    @Query("SELECT * FROM leaderboard ORDER BY totalPoints DESC, wins DESC")
    fun observeLeaderboard(): Flow<List<LeaderboardEntryEntity>>

    @Query("SELECT * FROM leaderboard WHERE playerId = :playerId LIMIT 1")
    suspend fun getLeaderboardEntry(playerId: String): LeaderboardEntryEntity?

    @Query("SELECT * FROM leaderboard WHERE isCurrentUser = 1 LIMIT 1")
    suspend fun getCurrentUserLeaderboardEntry(): LeaderboardEntryEntity?

    @Query("SELECT COUNT(*) FROM leaderboard")
    suspend fun getLeaderboardCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLeaderboardEntry(entry: LeaderboardEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllLeaderboardEntries(entries: List<LeaderboardEntryEntity>)

    @Query("DELETE FROM leaderboard WHERE playerId = :playerId")
    suspend fun deleteLeaderboardEntry(playerId: String)

    @Query("DELETE FROM leaderboard")
    suspend fun clearLeaderboard()

    @Transaction
    suspend fun replaceLeaderboard(entries: List<LeaderboardEntryEntity>) {
        clearLeaderboard()
        upsertAllLeaderboardEntries(entries)
    }
}
