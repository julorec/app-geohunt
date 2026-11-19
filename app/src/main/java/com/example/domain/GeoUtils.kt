package com.example.domain

import kotlin.math.*

data class GeoPoint(
    val latitude: Double,
    val longitude: Double
)

object GeoUtils {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)

        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon
        val c = 2.0 * atan2(sqrt(h), sqrt(max(0.0, 1.0 - h)))
        return EARTH_RADIUS_METERS * c
    }

    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val brng = Math.toDegrees(atan2(y, x))
        return (brng + 360.0) % 360.0
    }

    fun offsetPoint(origin: GeoPoint, distanceMeters: Double, bearingDegrees: Double): GeoPoint {
        if (distanceMeters == 0.0) return origin
        val angDist = distanceMeters / EARTH_RADIUS_METERS
        val brng = Math.toRadians(bearingDegrees)
        val lat1 = Math.toRadians(origin.latitude)
        val lon1 = Math.toRadians(origin.longitude)

        val lat2 = asin(
            sin(lat1) * cos(angDist) +
                cos(lat1) * sin(angDist) * cos(brng)
        )
        val lon2 = lon1 + atan2(
            sin(brng) * sin(angDist) * cos(lat1),
            cos(angDist) - sin(lat1) * sin(lat2)
        )
        return GeoPoint(
            latitude = Math.toDegrees(lat2),
            longitude = Math.toDegrees(lon2)
        )
    }

    fun moveTowards(
        current: GeoPoint,
        target: GeoPoint,
        stepMeters: Double
    ): GeoPoint {
        val dist = distanceMeters(current, target)
        if (dist <= stepMeters || dist < 0.5) return target
        val bearing = bearingDegrees(current, target)
        return offsetPoint(current, stepMeters, bearing)
    }

    fun metersPerPixel(latitude: Double, zoom: Double, tileSize: Double = 256.0): Double {
        return (40_075_016.68557849 * cos(Math.toRadians(latitude))) / (tileSize * 2.0.pow(zoom))
    }

    fun latLonToWorldPixel(point: GeoPoint, zoom: Double, tileSize: Double = 256.0): Pair<Double, Double> {
        val scale = tileSize * 2.0.pow(zoom)
        val x = (point.longitude + 180.0) / 360.0 * scale
        val latRad = Math.toRadians(point.latitude.coerceIn(-85.0511, 85.0511))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * scale
        return x to y
    }

    fun worldPixelToLatLon(worldX: Double, worldY: Double, zoom: Double, tileSize: Double = 256.0): GeoPoint {
        val scale = tileSize * 2.0.pow(zoom)
        val lon = worldX / scale * 360.0 - 180.0
        val n = PI - 2.0 * PI * worldY / scale
        val lat = Math.toDegrees(atan(0.5 * (exp(n) - exp(-n))))
        return GeoPoint(lat.coerceIn(-85.0511, 85.0511), ((lon + 540.0) % 360.0) - 180.0)
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.roundToInt()} m"
        } else {
            String.format("%.2f km", meters / 1000.0)
        }
    }

    fun formatDuration(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val mins = clamped / 60
        val secs = clamped % 60
        return String.format("%02d:%02d", mins, secs)
    }

    fun formatCardinal(degrees: Double): String {
        val norm = ((degrees % 360.0) + 360.0) % 360.0
        val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val idx = ((norm + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    fun isPointInPolygon(point: GeoPoint, vertices: List<GeoPoint>): Boolean {
        if (vertices.size < 3) return false
        var inside = false
        var j = vertices.lastIndex
        for (i in vertices.indices) {
            val xi = vertices[i].longitude
            val yi = vertices[i].latitude
            val xj = vertices[j].longitude
            val yj = vertices[j].latitude
            val intersect = ((yi > point.latitude) != (yj > point.latitude)) &&
                (point.longitude < (xj - xi) * (point.latitude - yi) / ((yj - yi).takeIf { abs(it) > 1e-12 } ?: 1e-12) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun createRectangleVertices(center: GeoPoint, halfWidthMeters: Double, halfHeightMeters: Double): List<GeoPoint> {
        val north = offsetPoint(center, halfHeightMeters, 0.0)
        val south = offsetPoint(center, halfHeightMeters, 180.0)
        val nw = offsetPoint(north, halfWidthMeters, 270.0)
        val ne = offsetPoint(north, halfWidthMeters, 90.0)
        val se = offsetPoint(south, halfWidthMeters, 90.0)
        val sw = offsetPoint(south, halfWidthMeters, 270.0)
        return listOf(nw, ne, se, sw)
    }

    fun polygonCentroid(vertices: List<GeoPoint>): GeoPoint {
        if (vertices.isEmpty()) return GeoPoint(0.0, 0.0)
        val avgLat = vertices.sumOf { it.latitude } / vertices.size
        val avgLon = vertices.sumOf { it.longitude } / vertices.size
        return GeoPoint(avgLat, avgLon)
    }

    fun lerpPoint(from: GeoPoint, to: GeoPoint, fraction: Double): GeoPoint {
        val t = fraction.coerceIn(0.0, 1.0)
        return GeoPoint(
            latitude = from.latitude + (to.latitude - from.latitude) * t,
            longitude = from.longitude + (to.longitude - from.longitude) * t
        )
    }

    fun distanceToPolygonBoundaryMeters(point: GeoPoint, vertices: List<GeoPoint>): Double {
        if (vertices.size < 3) return Double.MAX_VALUE
        val refLatRad = Math.toRadians(point.latitude)
        val metersPerLat = 111_132.92
        val metersPerLon = (111_412.84 * cos(refLatRad)).coerceAtLeast(1.0)

        fun toLocalMeters(gp: GeoPoint): Pair<Double, Double> {
            val x = (gp.longitude - point.longitude) * metersPerLon
            val y = (gp.latitude - point.latitude) * metersPerLat
            return x to y
        }

        var minDist = Double.MAX_VALUE
        var j = vertices.lastIndex
        for (i in vertices.indices) {
            val (ax, ay) = toLocalMeters(vertices[j])
            val (bx, by) = toLocalMeters(vertices[i])
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val proj = if (lenSq < 1e-9) 0.0 else ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)
            val cx = ax + proj * dx
            val cy = ay + proj * dy
            val dist = hypot(cx, cy)
            if (dist < minDist) minDist = dist
            j = i
        }
        return minDist
    }
}
