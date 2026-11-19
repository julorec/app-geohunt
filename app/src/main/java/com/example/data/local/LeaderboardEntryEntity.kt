package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "leaderboard")
data class LeaderboardEntryEntity(
    @PrimaryKey val playerId: String,
    val callsign: String,
    val favoriteRole: String,
    val totalPoints: Int,
    val wins: Int,
    val matchesPlayed: Int,
    val captures: Int,
    val evasions: Int,
    val isCurrentUser: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
