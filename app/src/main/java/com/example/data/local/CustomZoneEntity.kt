package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.GeoPoint
import com.example.domain.PlayBoundaryMode
import com.example.domain.SavedPlayZone

@Entity(tableName = "custom_zones")
data class CustomZoneEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val boundaryMode: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusMeters: Double,
    val verticesSerialized: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): SavedPlayZone {
        val parsedMode = PlayBoundaryMode.entries.firstOrNull { it.name == boundaryMode } ?: PlayBoundaryMode.CIRCLE
        val parsedVertices = verticesSerialized
            .split(";")
            .mapNotNull { token ->
                val parts = token.split(",")
                if (parts.size == 2) {
                    val lat = parts[0].toDoubleOrNull()
                    val lon = parts[1].toDoubleOrNull()
                    if (lat != null && lon != null) GeoPoint(lat, lon) else null
                } else null
            }
        return SavedPlayZone(
            id = id,
            name = name,
            boundaryMode = parsedMode,
            center = GeoPoint(centerLat, centerLon),
            radiusMeters = radiusMeters,
            vertices = parsedVertices
        )
    }

    companion object {
        fun fromDomain(zone: SavedPlayZone): CustomZoneEntity {
            val serialized = zone.vertices.joinToString(";") { "${it.latitude},${it.longitude}" }
            return CustomZoneEntity(
                id = zone.id,
                name = zone.name,
                boundaryMode = zone.boundaryMode.name,
                centerLat = zone.center.latitude,
                centerLon = zone.center.longitude,
                radiusMeters = zone.radiusMeters,
                verticesSerialized = serialized
            )
        }
    }
}
