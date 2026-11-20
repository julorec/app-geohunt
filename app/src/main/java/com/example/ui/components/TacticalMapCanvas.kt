package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.LiveMatchState
import com.example.domain.MapVisibilityPolicy
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.hardware.OsmTileManager
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Fond papier mat assorti aux tuiles OpenStreetMap épurées à faible contraste
private val MapPaperFallback = Color(0xFFECEBE6)
private val MapZoneEmerald = Color(0xFF16A34A)
private val MapStormAmber = Color(0xFFD97706)

// Filtre GPU non-destructif : adoucit légèrement le contraste et la saturation tout en
// conservant 100 % de la netteté Retina @2x des rues, parcs, bâtiments et noms de voies.
private val LowContrastOsmColorFilter: ColorFilter = run {
    val desat = ColorMatrix().apply { setToSaturation(0.76f) }
    val contrast = 0.91f
    val translate = 10f
    val softTone = ColorMatrix(
        floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast * 0.985f, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    softTone.timesAssign(desat)
    ColorFilter.colorMatrix(softTone)
}

private const val MIN_MAP_ZOOM = 2.0
private const val MAX_MAP_ZOOM = 19.5
private val SCALE_BAR_STEPS_METERS = doubleArrayOf(
    10.0, 20.0, 50.0, 100.0, 200.0, 500.0,
    1_000.0, 2_000.0, 5_000.0, 10_000.0, 20_000.0, 50_000.0,
    100_000.0, 200_000.0, 500_000.0, 1_000_000.0, 2_000_000.0, 5_000_000.0
)

private fun computeDpiTileBasePx(density: Float): Double {
    // Dimensionnement natif pour tuiles HD @2x (512px) : rues nettes et noms lisibles en courant
    return (240f * density).coerceIn(384f, 640f).toDouble()
}

private fun normalizeAngleSigned(deg: Float): Float {
    var a = deg % 360f
    if (a > 180f) a -= 360f
    if (a < -180f) a += 360f
    return a
}

private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
    return normalizeAngleSigned(toDeg - fromDeg)
}

/**
 * Projects a geographic point to screen pixels accounting for map rotation around screen center.
 */
private fun worldOffsetToRotatedScreen(
    worldDx: Double,
    worldDy: Double,
    screenWidth: Float,
    screenHeight: Float,
    rotationDeg: Float
): Offset {
    if (rotationDeg == 0f) {
        return Offset(
            x = (screenWidth / 2f + worldDx).toFloat(),
            y = (screenHeight / 2f + worldDy).toFloat()
        )
    }
    val rad = Math.toRadians(rotationDeg.toDouble())
    val c = cos(rad)
    val s = sin(rad)
    val rx = worldDx * c - worldDy * s
    val ry = worldDx * s + worldDy * c
    return Offset(
        x = (screenWidth / 2f + rx).toFloat(),
        y = (screenHeight / 2f + ry).toFloat()
    )
}

/**
 * Converts a screen-space vector (delta or offset from screen center) back into unrotated world pixels.
 */
private fun screenDeltaToWorldDelta(
    screenDx: Double,
    screenDy: Double,
    rotationDeg: Float
): Pair<Double, Double> {
    if (rotationDeg == 0f) return screenDx to screenDy
    val rad = Math.toRadians(rotationDeg.toDouble())
    val c = cos(rad)
    val s = sin(rad)
    val wx = screenDx * c + screenDy * s
    val wy = -screenDx * s + screenDy * c
    return wx to wy
}

@Composable
fun TacticalMatchMap(
    matchState: LiveMatchState,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    compassHeadingDeg: Double,
    gpsAccuracyMeters: Float?,
    modifier: Modifier = Modifier
) {
    val tileTick by tileManager.tileUpdateTick.collectAsStateWithLifecycle()
    val human = matchState.humanAgent
    var cameraCenter by remember { mutableStateOf(human?.position ?: matchState.config.center) }
    var followPlayer by remember { mutableStateOf(true) }
    var zoom by remember { mutableDoubleStateOf(15.6) }
    var mapSize by remember { mutableStateOf(IntSize.Zero) }

    // Map orientation: supports free 2-finger rotation + automatic Compass (Heading-Up) mode
    var autoRotateWithCompass by remember { mutableStateOf(false) }
    var targetRotationDeg by remember { mutableFloatStateOf(0f) }
    var isGesturingRotation by remember { mutableStateOf(false) }

    LaunchedEffect(human?.position, followPlayer) {
        if (followPlayer && human != null) {
            cameraCenter = human.position
        }
    }

    LaunchedEffect(compassHeadingDeg, autoRotateWithCompass) {
        if (autoRotateWithCompass) {
            val desired = -compassHeadingDeg.toFloat()
            val delta = shortestAngleDelta(targetRotationDeg, desired)
            if (abs(delta) > 0.6f) {
                targetRotationDeg += delta
            }
        }
    }

    val animatedRotationDeg by animateFloatAsState(
        targetValue = targetRotationDeg,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "match_map_rotation"
    )
    val activeRotationDeg = if (isGesturingRotation) targetRotationDeg else animatedRotationDeg

    val latestCenter by rememberUpdatedState(cameraCenter)
    val latestZoom by rememberUpdatedState(zoom)
    val latestRotation by rememberUpdatedState(targetRotationDeg)
    val latestMapSize by rememberUpdatedState(mapSize)
    val density = LocalDensity.current
    val tileBasePx = remember(density.density) { computeDpiTileBasePx(density.density) }

    fun toScreen(point: GeoPoint): Offset {
        if (mapSize.width == 0 || mapSize.height == 0) return Offset(-1000f, -1000f)
        val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom, tileBasePx)
        val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom, tileBasePx)
        return worldOffsetToRotatedScreen(
            worldDx = wx - centerWorldX,
            worldDy = wy - centerWorldY,
            screenWidth = mapSize.width.toFloat(),
            screenHeight = mapSize.height.toFloat(),
            rotationDeg = activeRotationDeg
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (osmTilesEnabled) MapPaperFallback else ObsidianBg)
            .clipToBounds()
            .onSizeChanged { mapSize = it }
            .pointerInput(tileBasePx) {
                detectTransformGestures { centroid, pan, gestureZoom, gestureRotation ->
                    val oldZoom = latestZoom
                    val oldRot = latestRotation
                    var newRot = oldRot
                    if (abs(gestureRotation) > 0.01f) {
                        autoRotateWithCompass = false
                        isGesturingRotation = true
                        newRot = oldRot + gestureRotation
                        targetRotationDeg = newRot
                    }
                    val newZoom = if (gestureZoom != 1f) {
                        val delta = ln(gestureZoom.toDouble()) / ln(2.0)
                        (oldZoom + delta).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
                    } else {
                        oldZoom
                    }
                    if (newZoom != oldZoom) {
                        zoom = newZoom
                    }

                    val w = latestMapSize.width.toDouble()
                    val h = latestMapSize.height.toDouble()
                    if (pan != Offset.Zero) {
                        followPlayer = false
                    }
                    if (w > 0.0 && h > 0.0 && (pan != Offset.Zero || newZoom != oldZoom || newRot != oldRot)) {
                        val ox = centroid.x.toDouble() - w / 2.0
                        val oy = centroid.y.toDouble() - h / 2.0
                        val (oldCx, oldCy) = GeoUtils.latLonToWorldPixel(latestCenter, oldZoom, tileBasePx)
                        val (wOx, wOy) = screenDeltaToWorldDelta(ox, oy, oldRot)
                        val anchor = GeoUtils.worldPixelToLatLon(oldCx + wOx, oldCy + wOy, oldZoom, tileBasePx)
                        val (anchorNewX, anchorNewY) = GeoUtils.latLonToWorldPixel(anchor, newZoom, tileBasePx)
                        val (newWOx, newWOy) = screenDeltaToWorldDelta(ox + pan.x.toDouble(), oy + pan.y.toDouble(), newRot)
                        val updated = GeoUtils.worldPixelToLatLon(
                            anchorNewX - newWOx,
                            anchorNewY - newWOy,
                            newZoom,
                            tileBasePx
                        )
                        cameraCenter = updated.copy(latitude = updated.latitude.coerceIn(-82.0, 82.0))
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _tickTrigger = tileTick

            val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom, tileBasePx)
            fun toCanvasScreen(point: GeoPoint): Offset {
                val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom, tileBasePx)
                return worldOffsetToRotatedScreen(
                    worldDx = wx - centerWorldX,
                    worldDy = wy - centerWorldY,
                    screenWidth = size.width,
                    screenHeight = size.height,
                    rotationDeg = activeRotationDeg
                )
            }

            fun metersToPx(meters: Double): Float {
                val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom, tileBasePx)
                return (meters / mpp).toFloat().coerceAtLeast(1f)
            }

            // 1. Fond de carte HD @2x style tactique sombre (espaces verts, bâtiments, routes, eau)
            drawBaseMap(
                size = size,
                cameraCenter = cameraCenter,
                zoom = zoom,
                tileBasePx = tileBasePx,
                rotationDeg = activeRotationDeg,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled
            )

            // 2. Limite de zone (halo blanc discret + contour net sur carte OSM épurée)
            when (matchState.config.boundaryMode) {
                PlayBoundaryMode.NONE -> Unit
                PlayBoundaryMode.CIRCLE -> {
                    val zoneCenterPx = toCanvasScreen(matchState.config.center)
                    val zoneRadiusPx = metersToPx(matchState.currentZoneRadiusMeters)

                    drawCircle(
                        color = MapZoneEmerald.copy(alpha = 0.08f),
                        radius = zoneRadiusPx,
                        center = zoneCenterPx
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.78f),
                        radius = zoneRadiusPx,
                        center = zoneCenterPx,
                        style = Stroke(width = 6.dp.toPx())
                    )
                    drawCircle(
                        color = MapZoneEmerald,
                        radius = zoneRadiusPx,
                        center = zoneCenterPx,
                        style = Stroke(width = 3.2.dp.toPx())
                    )

                    if (matchState.config.shrinkingZoneEnabled && matchState.nextZoneRadiusMeters < matchState.currentZoneRadiusMeters - 5.0) {
                        val nextPx = metersToPx(matchState.nextZoneRadiusMeters)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.75f),
                            radius = nextPx,
                            center = zoneCenterPx,
                            style = Stroke(
                                width = 4.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                            )
                        )
                        drawCircle(
                            color = MapStormAmber,
                            radius = nextPx,
                            center = zoneCenterPx,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                            )
                        )
                    }
                }
                PlayBoundaryMode.POLYGON -> {
                    val poly = matchState.config.boundaryPolygon
                    if (poly.size >= 3) {
                        val path = Path()
                        poly.forEachIndexed { idx, gp ->
                            val pt = toCanvasScreen(gp)
                            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        path.close()
                        drawPath(path = path, color = MapZoneEmerald.copy(alpha = 0.09f), style = Fill)
                        drawPath(
                            path = path,
                            color = Color.White.copy(alpha = 0.78f),
                            style = Stroke(width = 6.dp.toPx())
                        )
                        drawPath(
                            path = path,
                            color = MapZoneEmerald,
                            style = Stroke(width = 3.2.dp.toPx())
                        )
                    }
                }
            }
        }

        // 3. Pings fixes des fuyards (pour les chasseurs uniquement — AUCUN effacement progressif)
        if (mapSize.width > 0 && MapVisibilityPolicy.areRunnerPingsVisible(human?.role)) {
            val latestPings = matchState.pings
                .filter { ping ->
                    val runner = matchState.agents.firstOrNull { it.id == ping.agentId }
                    runner != null && runner.role == PlayerRole.RUNNER && !runner.captured
                }
                .sortedByDescending { it.emittedAtSecond }
                .distinctBy { it.agentId }

            latestPings.forEach { ping ->
                val runner = matchState.agents.firstOrNull { it.id == ping.agentId }
                val pt = toScreen(ping.position)
                val borderColor = if (ping.isOutOfZoneAlert) HunterCrimson else TacticalAmber
                MapPlayerPin(
                    screenOffset = pt,
                    callsign = ping.callsign,
                    avatarData = ping.avatarData ?: runner?.avatarData,
                    borderColor = borderColor,
                    isFixedPing = true,
                    density = density
                )
            }
        }

        // 4. Joueurs visibles en direct (photo de profil + pseudo fixe)
        if (mapSize.width > 0) {
            matchState.agents.filter {
                MapVisibilityPolicy.isAgentVisibleToViewer(viewer = human, target = it)
            }.forEach { agent ->
                if (agent.position.latitude != 0.0 || agent.position.longitude != 0.0) {
                    val agentColor = if (agent.role == PlayerRole.HUNTER) HunterCrimson else RunnerEmerald
                    MapPlayerPin(
                        screenOffset = toScreen(agent.position),
                        callsign = agent.callsign,
                        avatarData = agent.avatarData,
                        borderColor = agentColor,
                        isFixedPing = false,
                        density = density
                    )
                }
            }

            // 5. Position du joueur local : rond bleu façon Google Maps orienté avec la carte
            if (human != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom, tileBasePx)
                    val (wx, wy) = GeoUtils.latLonToWorldPixel(human.position, zoom, tileBasePx)
                    val humanPx = worldOffsetToRotatedScreen(
                        worldDx = wx - centerWorldX,
                        worldDy = wy - centerWorldY,
                        screenWidth = size.width,
                        screenHeight = size.height,
                        rotationDeg = activeRotationDeg
                    )
                    val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom, tileBasePx)
                    val accuracyPx = if (gpsAccuracyMeters != null && gpsAccuracyMeters > 0f) {
                        (gpsAccuracyMeters.toDouble() / mpp).toFloat().coerceIn(18.dp.toPx(), 110.dp.toPx())
                    } else {
                        22.dp.toPx()
                    }
                    drawGoogleMapsBlueDot(
                        center = humanPx,
                        accuracyRadiusPx = accuracyPx,
                        headingDeg = compassHeadingDeg + activeRotationDeg.toDouble()
                    )
                }
            }
        }

        // Barre d'échelle métrique en bas à gauche pour une lecture rapide des distances
        MapScaleBar(
            metersPerPixel = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom, tileBasePx),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 122.dp)
                .testTag("map_scale_bar")
        )

        // Contrôles de carte en bas à droite : Zoom +/-, Orientation Boussole/Nord + Recentrer
        val isOffNorth = abs(normalizeAngleSigned(activeRotationDeg)) > 3f
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 118.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FilledIconButton(
                onClick = { zoom = (zoom + 0.9).coerceAtMost(MAX_MAP_ZOOM) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = RadarSlate.copy(alpha = 0.95f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .size(54.dp)
                    .border(1.2.dp, SurfaceBorder, CircleShape)
                    .testTag("map_zoom_in")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Zoom avant", modifier = Modifier.size(26.dp))
            }

            FilledIconButton(
                onClick = { zoom = (zoom - 0.9).coerceAtLeast(MIN_MAP_ZOOM) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = RadarSlate.copy(alpha = 0.95f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .size(54.dp)
                    .border(1.2.dp, SurfaceBorder, CircleShape)
                    .testTag("map_zoom_out")
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom arrière", modifier = Modifier.size(26.dp))
            }

            MapCompassOrientationButton(
                mapRotationDeg = activeRotationDeg,
                autoCompassEnabled = autoRotateWithCompass,
                onClick = {
                    isGesturingRotation = false
                    when {
                        autoRotateWithCompass -> {
                            autoRotateWithCompass = false
                            targetRotationDeg += shortestAngleDelta(targetRotationDeg, 0f)
                        }
                        isOffNorth -> {
                            targetRotationDeg += shortestAngleDelta(targetRotationDeg, 0f)
                        }
                        else -> {
                            autoRotateWithCompass = true
                            val desired = -compassHeadingDeg.toFloat()
                            targetRotationDeg += shortestAngleDelta(targetRotationDeg, desired)
                        }
                    }
                },
                modifier = Modifier.testTag("map_compass_orientation")
            )

            FilledIconButton(
                onClick = {
                    followPlayer = true
                    if (human != null) cameraCenter = human.position
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (followPlayer) RunnerEmeraldContainer else RadarSlate.copy(alpha = 0.95f),
                    contentColor = if (followPlayer) RunnerEmerald else TextPrimary
                ),
                modifier = Modifier
                    .size(54.dp)
                    .border(
                        width = 1.2.dp,
                        color = if (followPlayer) RunnerEmerald.copy(alpha = 0.65f) else SurfaceBorder,
                        shape = CircleShape
                    )
                    .testTag("map_recenter")
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Recentrer sur ma position", modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun MapScaleBar(
    metersPerPixel: Double,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val maxWidthPx = with(density) { 104.dp.toPx() }.toDouble()
    val chosenMeters = SCALE_BAR_STEPS_METERS.lastOrNull { meters ->
        meters / metersPerPixel <= maxWidthPx
    } ?: SCALE_BAR_STEPS_METERS.first()
    val barWidthDp = with(density) {
        (chosenMeters / metersPerPixel).toFloat().coerceIn(28f, maxWidthPx.toFloat()).toDp()
    }
    val label = if (chosenMeters >= 1000.0) {
        val km = chosenMeters / 1000.0
        if (km >= 10.0 || km % 1.0 == 0.0) "${km.roundToInt()} km" else "${"%.1f".format(km)} km"
    } else {
        "${chosenMeters.roundToInt()} m"
    }

    Surface(
        color = ObsidianBg.copy(alpha = 0.84f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.border(1.dp, SurfaceBorder.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Canvas(modifier = Modifier.width(barWidthDp).height(7.dp)) {
                val strokePx = 2.dp.toPx()
                val yBottom = size.height - strokePx / 2f
                drawLine(
                    color = TextPrimary,
                    start = Offset(0f, yBottom),
                    end = Offset(size.width, yBottom),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Square
                )
                drawLine(
                    color = TextPrimary,
                    start = Offset(strokePx / 2f, 0f),
                    end = Offset(strokePx / 2f, yBottom),
                    strokeWidth = strokePx
                )
                drawLine(
                    color = TextPrimary,
                    start = Offset(size.width - strokePx / 2f, 0f),
                    end = Offset(size.width - strokePx / 2f, yBottom),
                    strokeWidth = strokePx
                )
            }
        }
    }
}

/**
 * Interactive compass button showing true North orientation at all times.
 * Tap cycles between North-Up and Compass (Heading-Up), or snaps back to North when manually rotated.
 */
@Composable
private fun MapCompassOrientationButton(
    mapRotationDeg: Float,
    autoCompassEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (autoCompassEnabled) RunnerEmeraldContainer else RadarSlate.copy(alpha = 0.94f)
    val borderColor = if (autoCompassEnabled) RunnerEmerald.copy(alpha = 0.6f) else SurfaceBorder
    val contentDesc = when {
        autoCompassEnabled -> "Orientation boussole active, appuyer pour revenir au Nord"
        abs(normalizeAngleSigned(mapRotationDeg)) > 3f -> "Réinitialiser l'orientation au Nord"
        else -> "Activer l'orientation automatique selon la boussole"
    }

    Surface(
        color = containerColor,
        shape = CircleShape,
        shadowElevation = 4.dp,
        modifier = modifier
            .size(54.dp)
            .border(1.2.dp, borderColor, CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(30.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val ringR = size.minDimension * 0.46f
                drawCircle(
                    color = if (autoCompassEnabled) RunnerEmerald.copy(alpha = 0.35f) else TextSecondary.copy(alpha = 0.35f),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = 1.3.dp.toPx())
                )

                rotate(degrees = mapRotationDeg, pivot = c) {
                    val needleLen = size.minDimension * 0.38f
                    val halfW = size.minDimension * 0.13f

                    // Red North pointer
                    val northPath = Path().apply {
                        moveTo(c.x, c.y - needleLen)
                        lineTo(c.x + halfW, c.y)
                        lineTo(c.x - halfW, c.y)
                        close()
                    }
                    drawPath(path = northPath, color = HunterCrimson, style = Fill)

                    // White/Slate South pointer
                    val southPath = Path().apply {
                        moveTo(c.x, c.y + needleLen)
                        lineTo(c.x + halfW, c.y)
                        lineTo(c.x - halfW, c.y)
                        close()
                    }
                    drawPath(path = southPath, color = TextPrimary.copy(alpha = 0.85f), style = Fill)

                    // Center pivot dot
                    drawCircle(color = ObsidianBg, radius = 2.dp.toPx(), center = c)
                }
            }
        }
    }
}

@Composable
private fun MapPlayerPin(
    screenOffset: Offset,
    callsign: String,
    avatarData: String?,
    borderColor: Color,
    isFixedPing: Boolean,
    density: androidx.compose.ui.unit.Density
) {
    val badgeWidthDp = 126.dp
    val avatarSizeDp = 42.dp
    val halfWidthPx = with(density) { (badgeWidthDp / 2f).toPx() }
    val halfAvatarPx = with(density) { (avatarSizeDp / 2f).toPx() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(badgeWidthDp)
            .offset {
                IntOffset(
                    x = (screenOffset.x - halfWidthPx).roundToInt(),
                    y = (screenOffset.y - halfAvatarPx).roundToInt()
                )
            }
    ) {
        PlayerAvatarCircle(
            callsign = callsign,
            avatarData = avatarData,
            borderColor = borderColor,
            size = avatarSizeDp,
            borderWidth = if (isFixedPing) 2.5.dp else 2.dp
        )
        Spacer(Modifier.height(3.dp))
        Surface(
            color = ObsidianBg.copy(alpha = 0.92f),
            shape = RoundedCornerShape(9.dp),
            modifier = Modifier.border(1.2.dp, borderColor.copy(alpha = 0.85f), RoundedCornerShape(9.dp))
        ) {
            Text(
                text = callsign,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

private fun DrawScope.drawGoogleMapsBlueDot(
    center: Offset,
    accuracyRadiusPx: Float,
    headingDeg: Double
) {
    val googleBlue = Color(0xFF4285F4)
    val googleBlueDeep = Color(0xFF1A73E8)

    // Halo de précision GPS
    drawCircle(
        color = googleBlue.copy(alpha = 0.18f),
        radius = accuracyRadiusPx,
        center = center
    )
    drawCircle(
        color = googleBlue.copy(alpha = 0.42f),
        radius = accuracyRadiusPx,
        center = center,
        style = Stroke(width = 1.2.dp.toPx())
    )

    // Cône d'orientation façon Google Maps
    val coneRadius = 32.dp.toPx()
    val sweepAngle = 52f
    val startAngle = (headingDeg.toFloat() - 90f) - (sweepAngle / 2f)
    drawArc(
        brush = Brush.radialGradient(
            colors = listOf(googleBlue.copy(alpha = 0.55f), Color.Transparent),
            center = center,
            radius = coneRadius
        ),
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = true,
        topLeft = Offset(center.x - coneRadius, center.y - coneRadius),
        size = Size(coneRadius * 2f, coneRadius * 2f)
    )

    // Ombre légère + bordure blanche + point bleu central
    drawCircle(
        color = Color.Black.copy(alpha = 0.35f),
        radius = 12.dp.toPx(),
        center = Offset(center.x, center.y + 1.dp.toPx())
    )
    drawCircle(
        color = Color.White,
        radius = 10.5.dp.toPx(),
        center = center
    )
    drawCircle(
        color = googleBlueDeep,
        radius = 7.5.dp.toPx(),
        center = center
    )
}

@Composable
fun PlayBoundaryEditorMap(
    boundaryMode: PlayBoundaryMode,
    center: GeoPoint,
    radiusMeters: Double,
    polygonVertices: List<GeoPoint>,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    onMapTap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val tileTick by tileManager.tileUpdateTick.collectAsStateWithLifecycle()
    var cameraCenter by remember { mutableStateOf(center) }
    var zoom by remember { mutableDoubleStateOf(14.8) }
    var targetRotationDeg by remember { mutableFloatStateOf(0f) }
    var isGesturingRotation by remember { mutableStateOf(false) }

    val animatedRotationDeg by animateFloatAsState(
        targetValue = targetRotationDeg,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "editor_map_rotation"
    )
    val activeRotationDeg = if (isGesturingRotation) targetRotationDeg else animatedRotationDeg

    LaunchedEffect(center, boundaryMode) {
        if (boundaryMode != PlayBoundaryMode.POLYGON || polygonVertices.isEmpty()) {
            cameraCenter = center
        }
    }

    val latestCenter by rememberUpdatedState(cameraCenter)
    val latestZoom by rememberUpdatedState(zoom)
    val latestRotation by rememberUpdatedState(targetRotationDeg)
    val latestOnTap by rememberUpdatedState(onMapTap)
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val density = LocalDensity.current
    val tileBasePx = remember(density.density) { computeDpiTileBasePx(density.density) }

    Box(modifier = modifier.background(if (osmTilesEnabled) MapPaperFallback else ObsidianBg)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(tileBasePx) {
                    detectTransformGestures { centroid, pan, gestureZoom, gestureRotation ->
                        val oldZoom = latestZoom
                        val oldRot = latestRotation
                        var newRot = oldRot
                        if (abs(gestureRotation) > 0.01f) {
                            isGesturingRotation = true
                            newRot = oldRot + gestureRotation
                            targetRotationDeg = newRot
                        }
                        val newZoom = if (gestureZoom != 1f) {
                            val delta = ln(gestureZoom.toDouble()) / ln(2.0)
                            (oldZoom + delta).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
                        } else {
                            oldZoom
                        }
                        if (newZoom != oldZoom) {
                            zoom = newZoom
                        }
                        val w = canvasSize.width.toDouble()
                        val h = canvasSize.height.toDouble()
                        if (w > 0.0 && h > 0.0 && (pan != Offset.Zero || newZoom != oldZoom || newRot != oldRot)) {
                            val ox = centroid.x.toDouble() - w / 2.0
                            val oy = centroid.y.toDouble() - h / 2.0
                            val (oldCx, oldCy) = GeoUtils.latLonToWorldPixel(latestCenter, oldZoom, tileBasePx)
                            val (wOx, wOy) = screenDeltaToWorldDelta(ox, oy, oldRot)
                            val anchor = GeoUtils.worldPixelToLatLon(oldCx + wOx, oldCy + wOy, oldZoom, tileBasePx)
                            val (anchorNewX, anchorNewY) = GeoUtils.latLonToWorldPixel(anchor, newZoom, tileBasePx)
                            val (newWOx, newWOy) = screenDeltaToWorldDelta(ox + pan.x.toDouble(), oy + pan.y.toDouble(), newRot)
                            val updated = GeoUtils.worldPixelToLatLon(
                                anchorNewX - newWOx,
                                anchorNewY - newWOy,
                                newZoom,
                                tileBasePx
                            )
                            cameraCenter = updated.copy(latitude = updated.latitude.coerceIn(-82.0, 82.0))
                        }
                    }
                }
                .pointerInput(tileBasePx) {
                    detectTapGestures { offset ->
                        if (canvasSize.width > 0f && canvasSize.height > 0f) {
                            val (cx, cy) = GeoUtils.latLonToWorldPixel(latestCenter, latestZoom, tileBasePx)
                            val (worldDx, worldDy) = screenDeltaToWorldDelta(
                                screenDx = (offset.x - canvasSize.width / 2.0),
                                screenDy = (offset.y - canvasSize.height / 2.0),
                                rotationDeg = latestRotation
                            )
                            latestOnTap(
                                GeoUtils.worldPixelToLatLon(
                                    cx + worldDx,
                                    cy + worldDy,
                                    latestZoom,
                                    tileBasePx
                                )
                            )
                        }
                    }
                }
        ) {
            canvasSize = size
            val _tick = tileTick

            val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom, tileBasePx)
            fun toScreen(point: GeoPoint): Offset {
                val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom, tileBasePx)
                return worldOffsetToRotatedScreen(
                    worldDx = wx - centerWorldX,
                    worldDy = wy - centerWorldY,
                    screenWidth = size.width,
                    screenHeight = size.height,
                    rotationDeg = activeRotationDeg
                )
            }

            fun metersToPx(meters: Double): Float {
                val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom, tileBasePx)
                return (meters / mpp).toFloat().coerceAtLeast(1f)
            }

            drawBaseMap(size, cameraCenter, zoom, tileBasePx, activeRotationDeg, tileManager, osmTilesEnabled)

            when (boundaryMode) {
                PlayBoundaryMode.NONE -> {
                    val pt = toScreen(center)
                    drawCircle(color = MapZoneEmerald.copy(alpha = 0.22f), radius = 15.dp.toPx(), center = pt)
                    drawCircle(color = Color.White, radius = 7.dp.toPx(), center = pt)
                    drawCircle(color = MapZoneEmerald, radius = 4.5.dp.toPx(), center = pt)
                }
                PlayBoundaryMode.CIRCLE -> {
                    val centerPt = toScreen(center)
                    val radPx = metersToPx(radiusMeters)
                    drawCircle(
                        color = MapZoneEmerald.copy(alpha = 0.12f),
                        radius = radPx,
                        center = centerPt,
                        style = Fill
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.78f),
                        radius = radPx,
                        center = centerPt,
                        style = Stroke(width = 5.5.dp.toPx())
                    )
                    drawCircle(
                        color = MapZoneEmerald,
                        radius = radPx,
                        center = centerPt,
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(color = Color.White, radius = 7.5.dp.toPx(), center = centerPt)
                    drawCircle(color = MapZoneEmerald, radius = 5.dp.toPx(), center = centerPt)
                }
                PlayBoundaryMode.POLYGON -> {
                    if (polygonVertices.size >= 3) {
                        val path = Path()
                        polygonVertices.forEachIndexed { idx, gp ->
                            val pt = toScreen(gp)
                            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        path.close()
                        drawPath(path = path, color = MapZoneEmerald.copy(alpha = 0.14f), style = Fill)
                        drawPath(path = path, color = Color.White.copy(alpha = 0.78f), style = Stroke(width = 5.5.dp.toPx()))
                        drawPath(path = path, color = MapZoneEmerald, style = Stroke(width = 3.dp.toPx()))
                    } else if (polygonVertices.size == 2) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.78f),
                            start = toScreen(polygonVertices[0]),
                            end = toScreen(polygonVertices[1]),
                            strokeWidth = 5.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = MapZoneEmerald,
                            start = toScreen(polygonVertices[0]),
                            end = toScreen(polygonVertices[1]),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    polygonVertices.forEachIndexed { idx, v ->
                        val pt = toScreen(v)
                        drawCircle(color = Color.White, radius = 8.5.dp.toPx(), center = pt)
                        drawCircle(
                            color = if (idx == 0) MapStormAmber else MapZoneEmerald,
                            radius = 5.8.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }

        MapScaleBar(
            metersPerPixel = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom, tileBasePx),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (abs(normalizeAngleSigned(activeRotationDeg)) > 2f) {
                MapCompassOrientationButton(
                    mapRotationDeg = activeRotationDeg,
                    autoCompassEnabled = false,
                    onClick = {
                        isGesturingRotation = false
                        targetRotationDeg += shortestAngleDelta(targetRotationDeg, 0f)
                    },
                    modifier = Modifier.testTag("editor_map_reset_north")
                )
            }
            FilledIconButton(
                onClick = { zoom = (zoom + 0.85).coerceAtMost(MAX_MAP_ZOOM) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = ElevatedSlate.copy(alpha = 0.92f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Zoom avant")
            }
            FilledIconButton(
                onClick = { zoom = (zoom - 0.85).coerceAtLeast(MIN_MAP_ZOOM) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = ElevatedSlate.copy(alpha = 0.92f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom arrière")
            }
        }
    }
}

private fun DrawScope.drawBaseMap(
    size: Size,
    cameraCenter: GeoPoint,
    zoom: Double,
    tileBasePx: Double,
    rotationDeg: Float,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean
) {
    // Niveau de tuile optimal pour des tuiles HD @2x (512x512) à densité quasi 1:1
    val tileZ = floor(zoom + 0.20).toInt().coerceIn(2, 19)
    val scaleFactor = 2.0.pow(zoom - tileZ)
    val tileDrawSize = tileBasePx * scaleFactor
    val (worldX, worldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom, tileBasePx)
    val topLeftWorldX = worldX - size.width / 2.0
    val topLeftWorldY = worldY - size.height / 2.0
    val centerPivot = Offset(size.width / 2f, size.height / 2f)

    rotate(degrees = rotationDeg, pivot = centerPivot) {
        if (!osmTilesEnabled) {
            val halfDiag = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() / 2f
            val gridStep = 56.dp.toPx()
            val startX = centerPivot.x - halfDiag
            val endX = centerPivot.x + halfDiag
            val startY = centerPivot.y - halfDiag
            val endY = centerPivot.y + halfDiag

            var gx = startX - ((worldX % gridStep).toFloat())
            while (gx < endX) {
                drawLine(
                    color = Color(0xFF233242),
                    start = Offset(gx, startY),
                    end = Offset(gx, endY),
                    strokeWidth = 1f
                )
                gx += gridStep
            }
            var gy = startY - ((worldY % gridStep).toFloat())
            while (gy < endY) {
                drawLine(
                    color = Color(0xFF233242),
                    start = Offset(startX, gy),
                    end = Offset(endX, gy),
                    strokeWidth = 1f
                )
                gy += gridStep
            }
            return@rotate
        }

        // Compute bounding box using screen half-diagonal so corners stay filled at any rotation angle
        val halfDiag = hypot(size.width.toDouble(), size.height.toDouble()) / 2.0
        val minTileX = floor((worldX - halfDiag) / tileDrawSize).toInt()
        val maxTileX = floor((worldX + halfDiag) / tileDrawSize).toInt()
        val minTileY = floor((worldY - halfDiag) / tileDrawSize).toInt()
        val maxTileY = floor((worldY + halfDiag) / tileDrawSize).toInt()

        for (tx in minTileX..maxTileX) {
            val x0 = floor(tx * tileDrawSize - topLeftWorldX).toInt()
            val x1 = ceil((tx + 1) * tileDrawSize - topLeftWorldX).toInt()
            val dw = (x1 - x0).coerceAtLeast(1)
            for (ty in minTileY..maxTileY) {
                val lookup = tileManager.getOrRequestTileLookup(tileZ, tx, ty) ?: continue
                val y0 = floor(ty * tileDrawSize - topLeftWorldY).toInt()
                val y1 = ceil((ty + 1) * tileDrawSize - topLeftWorldY).toInt()
                val dh = (y1 - y0).coerceAtLeast(1)
                drawImage(
                    image = lookup.bitmap,
                    srcOffset = lookup.srcOffset,
                    srcSize = lookup.srcSize,
                    dstOffset = IntOffset(x0, y0),
                    dstSize = IntSize(dw, dh),
                    colorFilter = LowContrastOsmColorFilter,
                    filterQuality = FilterQuality.High
                )
            }
        }
    }
}
