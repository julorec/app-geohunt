package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "arenas")
data class ArenaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusMeters: Double,
    val durationSeconds: Int,
    val pingIntervalSeconds: Int,
    val headStartSeconds: Int,
    val captureRadiusMeters: Double,
    val shrinkingZoneEnabled: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)
