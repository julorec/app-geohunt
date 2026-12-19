package com.example.domain

import java.util.Locale
import kotlin.math.*

data class GeoPoint(
    val latitude: Double,
    val longitude: Double
)

object GeoUtils {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val MAX_MERCATOR_LAT = 85.0511

    fun isValidPoint(point: GeoPoint): Boolean {
        return point.latitude.isFinite() &&
            point.longitude.isFinite() &&
            point.latitude in -90.0..90.0 &&
            point.longitude in -180.0..180.0
    }

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        if (!isValidPoint(a) || !isValidPoint(b)) return 0.0
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)

        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val h = (sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon).coerceIn(0.0, 1.0)
        val c = 2.0 * atan2(sqrt(h), sqrt(1.0 - h))
        return EARTH_RADIUS_METERS * c
    }

    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Double {
        if (!isValidPoint(from) || !isValidPoint(to)) return 0.0
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val brng = Math.toDegrees(atan2(y, x))
        return (brng + 360.0) % 360.0
    }

    fun offsetPoint(origin: GeoPoint, distanceMeters: Double, bearingDegrees: Double): GeoPoint {
        if (!isValidPoint(origin) || !distanceMeters.isFinite() || !bearingDegrees.isFinite() || distanceMeters == 0.0) {
            return origin
        }
        val angDist = distanceMeters / EARTH_RADIUS_METERS
        val brng = Math.toRadians(bearingDegrees)
        val lat1 = Math.toRadians(origin.latitude)
        val lon1 = Math.toRadians(origin.longitude)

        val sinLat2 = (sin(lat1) * cos(angDist) + cos(lat1) * sin(angDist) * cos(brng)).coerceIn(-1.0, 1.0)
        val lat2 = asin(sinLat2)
        val lon2 = lon1 + atan2(
            sin(brng) * sin(angDist) * cos(lat1),
            cos(angDist) - sin(lat1) * sin(lat2)
        )
        val normLon = ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        return GeoPoint(
            latitude = Math.toDegrees(lat2).coerceIn(-90.0, 90.0),
            longitude = normLon
        )
    }

    fun moveTowards(
        current: GeoPoint,
        target: GeoPoint,
        stepMeters: Double
    ): GeoPoint {
        if (!isValidPoint(current) || !isValidPoint(target) || !stepMeters.isFinite()) return current
        val dist = distanceMeters(current, target)
        if (dist <= stepMeters || dist < 0.5) return target
        val bearing = bearingDegrees(current, target)
        return offsetPoint(current, stepMeters, bearing)
    }

    fun metersPerPixel(latitude: Double, zoom: Double, tileSize: Double = 256.0): Double {
        val safeLat = if (latitude.isFinite()) latitude.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT) else 0.0
        val safeZoom = if (zoom.isFinite()) zoom.coerceIn(0.0, 24.0) else 15.0
        val safeTileSize = if (tileSize.isFinite() && tileSize > 0.0) tileSize else 256.0
        return ((40_075_016.68557849 * cos(Math.toRadians(safeLat))) / (safeTileSize * 2.0.pow(safeZoom)))
            .coerceAtLeast(1e-6)
    }

    fun latLonToWorldPixel(point: GeoPoint, zoom: Double, tileSize: Double = 256.0): Pair<Double, Double> {
        val safeLat = if (point.latitude.isFinite()) point.latitude.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT) else 0.0
        val safeLon = if (point.longitude.isFinite()) point.longitude.coerceIn(-180.0, 180.0) else 0.0
        val scale = tileSize * 2.0.pow(zoom)
        val x = (safeLon + 180.0) / 360.0 * scale
        val latRad = Math.toRadians(safeLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * scale
        return x to y
    }

    fun worldPixelToLatLon(worldX: Double, worldY: Double, zoom: Double, tileSize: Double = 256.0): GeoPoint {
        val scale = (tileSize * 2.0.pow(zoom)).coerceAtLeast(1e-6)
        val lon = worldX / scale * 360.0 - 180.0
        val n = PI - 2.0 * PI * worldY / scale
        val lat = Math.toDegrees(atan(0.5 * (exp(n) - exp(-n))))
        return GeoPoint(lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT), ((lon + 540.0) % 360.0) - 180.0)
    }

    fun formatDistance(meters: Double): String {
        val safe = if (meters.isFinite() && meters >= 0.0) meters else 0.0
        return if (safe < 1000.0) {
            "${safe.roundToInt()} m"
        } else {
            String.format(Locale.US, "%.2f km", safe / 1000.0)
        }
    }

    fun formatDuration(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val hours = clamped / 3600
        val mins = (clamped % 3600) / 60
        val secs = clamped % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatCardinal(degrees: Double): String {
        val safe = if (degrees.isFinite()) degrees else 0.0
        val norm = ((safe % 360.0) + 360.0) % 360.0
        val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val idx = ((norm + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    fun isPointInPolygon(point: GeoPoint, vertices: List<GeoPoint>): Boolean {
        if (!isValidPoint(point) || vertices.size < 3) return false
        var inside = false
        var j = vertices.lastIndex
        for (i in vertices.indices) {
            val vi = vertices[i]
            val vj = vertices[j]
            if (!isValidPoint(vi) || !isValidPoint(vj)) {
                j = i
                continue
            }
            val xi = vi.longitude
            val yi = vi.latitude
            val xj = vj.longitude
            val yj = vj.latitude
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
        val valid = vertices.filter { isValidPoint(it) }
        if (valid.isEmpty()) return GeoPoint(0.0, 0.0)
        val avgLat = valid.sumOf { it.latitude } / valid.size
        val avgLon = valid.sumOf { it.longitude } / valid.size
        return GeoPoint(avgLat, avgLon)
    }

    fun lerpPoint(from: GeoPoint, to: GeoPoint, fraction: Double): GeoPoint {
        val t = if (fraction.isFinite()) fraction.coerceIn(0.0, 1.0) else 0.0
        return GeoPoint(
            latitude = from.latitude + (to.latitude - from.latitude) * t,
            longitude = from.longitude + (to.longitude - from.longitude) * t
        )
    }

    fun distanceToPolygonBoundaryMeters(point: GeoPoint, vertices: List<GeoPoint>): Double {
        if (!isValidPoint(point) || vertices.size < 3) return Double.MAX_VALUE
        val refLatRad = Math.toRadians(point.latitude.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT))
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
            val vj = vertices[j]
            val vi = vertices[i]
            if (!isValidPoint(vj) || !isValidPoint(vi)) {
                j = i
                continue
            }
            val (ax, ay) = toLocalMeters(vj)
            val (bx, by) = toLocalMeters(vi)
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val proj = if (lenSq < 1e-9) 0.0 else ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)
            val cx = ax + proj * dx
            val cy = ay + proj * dy
            val dist = hypot(cx, cy)
            if (dist.isFinite() && dist < minDist) minDist = dist
            j = i
        }
        return minDist
    }
}
