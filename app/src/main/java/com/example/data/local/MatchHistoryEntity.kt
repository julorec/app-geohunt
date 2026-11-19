package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "match_history")
data class MatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val arenaName: String,
    val playerRole: String,
    val outcome: String,
    val playerWon: Boolean,
    val durationElapsedSeconds: Int,
    val distanceMeters: Double,
    val capturesCount: Int,
    val evasionsCount: Int = 0,
    val scoreEarned: Int,
    val pingIntervalSeconds: Int,
    val zoneRadiusMeters: Double,
    val playedAtEpochMs: Long = System.currentTimeMillis()
)
