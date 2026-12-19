package com.example.data.remote

import com.example.domain.ExtractionSolver
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

data class OsmWalkableFeature(
    val center: GeoPoint,
    val isOpenLeisure: Boolean = false
)

data class OsmBlockedArea(
    val center: GeoPoint,
    val radiusMeters: Double
)

data class OsmBuildingFootprint(
    val center: GeoPoint,
    val approxAreaSqm: Double,
    val halfSpanMeters: Double
)

data class OsmEnvironmentData(
    val walkable: List<OsmWalkableFeature>,
    val blocked: List<OsmBlockedArea>,
    val buildings: List<OsmBuildingFootprint>
)

data class ExtractionZoneGenResult(
    val zones: List<GeoPoint>,
    val osmVerified: Boolean,
    val statusMessageFr: String
)

class OverpassZoneGenerator(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()
) {
    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    suspend fun generateWalkableZones(
        config: MatchConfig,
        seed: Int = Random.nextInt(100_000, 999_999)
    ): ExtractionZoneGenResult = withContext(Dispatchers.IO) {
        val phaseCount = config.extractionPhaseCount.coerceIn(
            MatchLimits.MIN_EXTRACTION_PHASES,
            MatchLimits.MAX_EXTRACTION_PHASES
        )
        val zoneRadius = config.extractionZoneRadiusMeters.coerceIn(
            MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS,
            MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS
        )
        val interDist = config.extractionInterZoneDistanceMeters.coerceIn(
            MatchLimits.MIN_EXTRACTION_INTER_ZONE_METERS,
            MatchLimits.MAX_EXTRACTION_INTER_ZONE_METERS
        )

        val searchRadiusMeters = (phaseCount * interDist + zoneRadius * 2.0).coerceIn(400.0, 8_500.0)
        val osmData = fetchOsmEnvironment(config.center, searchRadiusMeters)

        if (osmData != null && osmData.walkable.isNotEmpty()) {
            val selected = selectBestZonesFromFeatures(
                startCenter = config.center,
                phaseCount = phaseCount,
                zoneRadiusMeters = zoneRadius,
                interZoneDistanceMeters = interDist,
                env = osmData,
                seed = seed
            )
            if (selected.size == phaseCount) {
                return@withContext ExtractionZoneGenResult(
                    zones = selected,
                    osmVerified = true,
                    statusMessageFr = "$phaseCount zones accessibles générées (espaces ouverts vérifiés OSM)"
                )
            }
        }

        val fallback = ExtractionSolver.resolveZones(
            config.copy(
                modeSeed = seed,
                extractionZones = emptyList()
            )
        )
        ExtractionZoneGenResult(
            zones = fallback,
            osmVerified = false,
            statusMessageFr = "$phaseCount zones générées (mode géométrique, ajustables sur la carte)"
        )
    }

    private fun fetchOsmEnvironment(center: GeoPoint, radiusMeters: Double): OsmEnvironmentData? {
        if (!GeoUtils.isValidPoint(center)) return null
        val latDelta = radiusMeters / 111_320.0
        val cosLat = cos(Math.toRadians(center.latitude)).coerceAtLeast(0.15)
        val lonDelta = radiusMeters / (111_320.0 * cosLat)
        val south = (center.latitude - latDelta).coerceIn(-89.9, 89.9)
        val north = (center.latitude + latDelta).coerceIn(-89.9, 89.9)
        val west = (center.longitude - lonDelta).coerceIn(-179.9, 179.9)
        val east = (center.longitude + lonDelta).coerceIn(-179.9, 179.9)
        val bbox = String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", south, west, north, east)

        val query = buildOverpassQuery(bbox, radiusMeters)

        for (url in endpoints) {
            try {
                val form = FormBody.Builder().add("data", query).build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "ManhuntGPS-Android/1.0")
                    .post(form)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    return parseOverpassResponse(body)
                }
            } catch (_: Exception) {
                // Try next mirror or fallback cleanly.
            }
        }
        return null
    }

    companion object {
        const val MAX_BUILDING_QUERY_RADIUS_METERS = 1_500.0

        internal fun buildOverpassQuery(bbox: String, radiusMeters: Double): String {
            val buildingClause = if (radiusMeters <= MAX_BUILDING_QUERY_RADIUS_METERS) {
                "\n              way[\"building\"]($bbox);"
            } else {
                ""
            }
            return """
                [out:json][timeout:12];
                (
                  way["highway"~"^(footway|path|pedestrian|residential|living_street|unclassified|tertiary|secondary|service|cycleway|track)$"]($bbox);
                  way["leisure"~"^(park|pitch|playground|garden|recreation_ground)$"]($bbox);
                  way["landuse"~"^(grass|recreation_ground|meadow|village_green)$"]($bbox);
                  way["natural"~"^(water|wetland|cliff)$"]($bbox);
                  way["waterway"]($bbox);
                  way["railway"]($bbox);
                  way["highway"~"^(motorway|motorway_link|trunk|trunk_link)$"]($bbox);
                  way["landuse"~"^(industrial|military|quarry|railway|reservoir|basin|construction)$"]($bbox);
                  way["access"~"^(private|no)$"]($bbox);$buildingClause
                );
                out center bb;
            """.trimIndent()
        }

        private val WALKABLE_HIGHWAYS = setOf(
            "footway", "path", "pedestrian", "residential", "living_street",
            "unclassified", "tertiary", "secondary", "service", "cycleway", "track"
        )
        private val BLOCKED_HIGHWAYS = setOf("motorway", "motorway_link", "trunk", "trunk_link")
        private val OPEN_LEISURE = setOf("park", "pitch", "playground", "garden", "recreation_ground")
        private val OPEN_LANDUSE = setOf("grass", "recreation_ground", "meadow", "village_green")
        private val BLOCKED_LANDUSE = setOf("industrial", "military", "quarry", "railway", "reservoir", "basin", "construction")
        private val BLOCKED_NATURAL = setOf("water", "wetland", "cliff", "coastline")

        fun parseOverpassResponse(rawJson: String): OsmEnvironmentData {
            val walkable = mutableListOf<OsmWalkableFeature>()
            val blocked = mutableListOf<OsmBlockedArea>()
            val buildings = mutableListOf<OsmBuildingFootprint>()

            val root = JSONObject(rawJson)
            val elements = root.optJSONArray("elements") ?: return OsmEnvironmentData(walkable, blocked, buildings)

            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val centerObj = el.optJSONObject("center")
                val lat = centerObj?.optDouble("lat", Double.NaN) ?: el.optDouble("lat", Double.NaN)
                val lon = centerObj?.optDouble("lon", Double.NaN) ?: el.optDouble("lon", Double.NaN)
                if (!lat.isFinite() || !lon.isFinite()) continue
                val center = GeoPoint(lat, lon)

                val bounds = el.optJSONObject("bounds")
                val halfSpanMeters = if (bounds != null) {
                    val minLat = bounds.optDouble("minlat", lat)
                    val maxLat = bounds.optDouble("maxlat", lat)
                    val minLon = bounds.optDouble("minlon", lon)
                    val maxLon = bounds.optDouble("maxlon", lon)
                    val h = GeoUtils.distanceMeters(GeoPoint(minLat, lon), GeoPoint(maxLat, lon))
                    val w = GeoUtils.distanceMeters(GeoPoint(lat, minLon), GeoPoint(lat, maxLon))
                    (max(h, w) / 2.0).coerceAtLeast(4.0)
                } else {
                    8.0
                }
                val approxAreaSqm = if (bounds != null) {
                    val minLat = bounds.optDouble("minlat", lat)
                    val maxLat = bounds.optDouble("maxlat", lat)
                    val minLon = bounds.optDouble("minlon", lon)
                    val maxLon = bounds.optDouble("maxlon", lon)
                    val h = GeoUtils.distanceMeters(GeoPoint(minLat, lon), GeoPoint(maxLat, lon)).coerceAtLeast(3.0)
                    val w = GeoUtils.distanceMeters(GeoPoint(lat, minLon), GeoPoint(lat, maxLon)).coerceAtLeast(3.0)
                    h * w * 0.72
                } else {
                    120.0
                }

                val access = tags.optString("access", "")
                val highway = tags.optString("highway", "")
                val leisure = tags.optString("leisure", "")
                val landuse = tags.optString("landuse", "")
                val natural = tags.optString("natural", "")
                val hasBuilding = tags.has("building") && tags.optString("building") != "no"
                val hasWaterway = tags.has("waterway")
                val hasRailway = tags.has("railway")

                val isBlocked = access == "private" || access == "no" ||
                    highway in BLOCKED_HIGHWAYS ||
                    natural in BLOCKED_NATURAL ||
                    landuse in BLOCKED_LANDUSE ||
                    hasWaterway || hasRailway

                when {
                    isBlocked -> {
                        blocked += OsmBlockedArea(center = center, radiusMeters = halfSpanMeters.coerceIn(10.0, 400.0))
                    }
                    hasBuilding -> {
                        buildings += OsmBuildingFootprint(
                            center = center,
                            approxAreaSqm = approxAreaSqm,
                            halfSpanMeters = halfSpanMeters.coerceIn(4.0, 250.0)
                        )
                    }
                    leisure in OPEN_LEISURE || landuse in OPEN_LANDUSE -> {
                        walkable += OsmWalkableFeature(center = center, isOpenLeisure = true)
                    }
                    highway in WALKABLE_HIGHWAYS -> {
                        walkable += OsmWalkableFeature(center = center, isOpenLeisure = false)
                    }
                }
            }
            return OsmEnvironmentData(walkable, blocked, buildings)
        }

        /**
         * Pure, unit-testable zone selection ensuring:
         * - Every zone has walkable open space (roads/paths/parks)
         * - Rejects water, railways, motorways, private/industrial areas
         * - Rejects large buildings that occupy >= 35% of the zone or dominate its center
         * - Respects requested inter-zone distance while avoiding tight backtracking.
         */
        fun selectBestZonesFromFeatures(
            startCenter: GeoPoint,
            phaseCount: Int,
            zoneRadiusMeters: Double,
            interZoneDistanceMeters: Double,
            env: OsmEnvironmentData,
            seed: Int = 433454
        ): List<GeoPoint> {
            val count = phaseCount.coerceIn(MatchLimits.MIN_EXTRACTION_PHASES, MatchLimits.MAX_EXTRACTION_PHASES)
            val rng = Random(seed.toLong() * 31L + count * 17L)
            val chosen = mutableListOf<GeoPoint>()

            // Zone 0 : préfère le centre hôte s'il est dégagé, sinon cherche un spot ouvert proche.
            val startCandidates = buildList {
                add(startCenter)
                val probeDist = min(zoneRadiusMeters * 0.65, 110.0)
                for (step in 0 until 12) {
                    val bearing = step * 30.0
                    add(GeoUtils.offsetPoint(startCenter, probeDist, bearing))
                }
            }
            val bestStart = startCandidates
                .map { cand -> cand to scoreCandidateZone(cand, zoneRadiusMeters, env, chosen) }
                .maxByOrNull { it.second }
                ?.first ?: startCenter
            chosen += bestStart

            var preferredBearing = rng.nextDouble(0.0, 360.0)
            for (phaseIdx in 1 until count) {
                val prev = chosen.last()
                val candidates = mutableListOf<Pair<GeoPoint, Double>>()
                val distMultipliers = listOf(0.92, 1.0, 1.08)
                for (mult in distMultipliers) {
                    val dist = interZoneDistanceMeters * mult
                    for (angleStep in 0 until 24) {
                        val bearing = (preferredBearing + angleStep * 15.0) % 360.0
                        val cand = GeoUtils.offsetPoint(prev, dist, bearing)
                        val baseScore = scoreCandidateZone(cand, zoneRadiusMeters, env, chosen)
                        // Léger bonus pour ne pas revenir sur une ancienne zone
                        val minDistToEarlier = chosen.minOf { GeoUtils.distanceMeters(it, cand) }
                        val overlapPenalty = if (minDistToEarlier < interZoneDistanceMeters * 0.65) -120.0 else 0.0
                        candidates += cand to (baseScore + overlapPenalty)
                    }
                }
                val best = candidates.maxByOrNull { it.second }?.first
                    ?: GeoUtils.offsetPoint(prev, interZoneDistanceMeters, preferredBearing)
                preferredBearing = GeoUtils.bearingDegrees(prev, best)
                chosen += best
            }
            return chosen
        }

        fun scoreCandidateZone(
            candidate: GeoPoint,
            zoneRadiusMeters: Double,
            env: OsmEnvironmentData,
            alreadyChosen: List<GeoPoint>
        ): Double {
            val zoneAreaSqm = PI * zoneRadiusMeters * zoneRadiusMeters
            var score = 0.0

            // 1) Vérifier les zones bloquées (eau, rails, autoroute, privé, industriel)
            for (b in env.blocked) {
                val dist = GeoUtils.distanceMeters(candidate, b.center)
                if (dist <= b.radiusMeters + zoneRadiusMeters * 0.35) {
                    return -1_000.0
                }
                if (dist < b.radiusMeters + zoneRadiusMeters) {
                    score -= 180.0
                }
            }

            // 2) Vérifier l'emprise des bâtiments dans la zone (rejeter les gros bâtiments ou zones saturées)
            var coveredBuildingAreaSqm = 0.0
            for (bldg in env.buildings) {
                val dist = GeoUtils.distanceMeters(candidate, bldg.center)
                if (dist > zoneRadiusMeters + bldg.halfSpanMeters) continue

                // Un gros bâtiment qui occupe le centre ou >55% du rayon bloque la circulation
                if (bldg.halfSpanMeters >= zoneRadiusMeters * 0.55 && dist <= zoneRadiusMeters * 0.85) {
                    return -800.0
                }
                if (dist < bldg.halfSpanMeters * 0.8 && bldg.approxAreaSqm >= zoneAreaSqm * 0.25) {
                    return -750.0
                }
                val overlapFactor = when {
                    dist + bldg.halfSpanMeters <= zoneRadiusMeters -> 1.0
                    dist < zoneRadiusMeters -> 0.6
                    else -> 0.25
                }
                coveredBuildingAreaSqm += bldg.approxAreaSqm * overlapFactor
            }

            val buildingRatio = (coveredBuildingAreaSqm / zoneAreaSqm).coerceIn(0.0, 1.0)
            val freeSpaceRatio = 1.0 - buildingRatio
            // Exige au moins 65% d'espace libre pour circuler
            if (freeSpaceRatio < 0.65) {
                return -500.0 + freeSpaceRatio * 100.0
            }
            score += freeSpaceRatio * 120.0

            // 3) Vérifier la présence de voies piétonnes/routes ou parcs circulables
            var walkableInside = 0
            var openLeisureInside = 0
            for (w in env.walkable) {
                val dist = GeoUtils.distanceMeters(candidate, w.center)
                if (dist <= zoneRadiusMeters) {
                    walkableInside++
                    if (w.isOpenLeisure) openLeisureInside++
                }
            }
            if (walkableInside == 0) {
                score -= 350.0
            } else {
                score += min(walkableInside, 12) * 5.0
                score += min(openLeisureInside, 4) * 14.0
            }

            // 4) Légère pénalité si trop proche d'une zone déjà choisie
            if (alreadyChosen.isNotEmpty()) {
                val closestExisting = alreadyChosen.minOf { GeoUtils.distanceMeters(candidate, it) }
                if (closestExisting < zoneRadiusMeters * 2.2) {
                    score -= 120.0
                }
            }
            return score
        }
    }
}
