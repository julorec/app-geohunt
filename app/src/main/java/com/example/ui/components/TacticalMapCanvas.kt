package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt

private val NightOpsTileMatrix = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.55f, -0.35f, -0.25f, 0f, 235f,
            -0.30f, -0.50f, -0.25f, 0f, 240f,
            -0.20f, -0.30f, -0.45f, 0f, 250f,
            0f, 0f, 0f, 0.92f, 0f
        )
    )
)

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

    LaunchedEffect(human?.position, followPlayer) {
        if (followPlayer && human != null) {
            cameraCenter = human.position
        }
    }

    val latestCenter by rememberUpdatedState(cameraCenter)
    val latestZoom by rememberUpdatedState(zoom)
    val density = LocalDensity.current

    fun toScreen(point: GeoPoint): Offset {
        if (mapSize.width == 0 || mapSize.height == 0) return Offset(-1000f, -1000f)
        val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom)
        val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom)
        return Offset(
            x = (mapSize.width / 2f + (wx - centerWorldX)).toFloat(),
            y = (mapSize.height / 2f + (wy - centerWorldY)).toFloat()
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .clipToBounds()
            .onSizeChanged { mapSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    if (pan != Offset.Zero) {
                        followPlayer = false
                        val (cx, cy) = GeoUtils.latLonToWorldPixel(latestCenter, latestZoom)
                        cameraCenter = GeoUtils.worldPixelToLatLon(
                            cx - pan.x.toDouble(),
                            cy - pan.y.toDouble(),
                            latestZoom
                        )
                    }
                    if (gestureZoom != 1f) {
                        val delta = ln(gestureZoom.toDouble()) / ln(2.0)
                        zoom = (latestZoom + delta).coerceIn(11.5, 18.5)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val _tickTrigger = tileTick

            val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom)
            fun toCanvasScreen(point: GeoPoint): Offset {
                val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom)
                return Offset(
                    x = (size.width / 2f + (wx - centerWorldX)).toFloat(),
                    y = (size.height / 2f + (wy - centerWorldY)).toFloat()
                )
            }

            fun metersToPx(meters: Double): Float {
                val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom)
                return (meters / mpp).toFloat().coerceAtLeast(1f)
            }

            // 1. Fond de carte OSM ou grille sobre
            drawBaseMap(
                size = size,
                cameraCenter = cameraCenter,
                zoom = zoom,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled
            )

            // 2. Limite de zone (si définie)
            when (matchState.config.boundaryMode) {
                PlayBoundaryMode.NONE -> Unit
                PlayBoundaryMode.CIRCLE -> {
                    val zoneCenterPx = toCanvasScreen(matchState.config.center)
                    val zoneRadiusPx = metersToPx(matchState.currentZoneRadiusMeters)

                    drawCircle(
                        color = RunnerEmerald.copy(alpha = 0.06f),
                        radius = zoneRadiusPx,
                        center = zoneCenterPx
                    )
                    drawCircle(
                        color = RunnerEmerald.copy(alpha = 0.85f),
                        radius = zoneRadiusPx,
                        center = zoneCenterPx,
                        style = Stroke(width = 3.dp.toPx())
                    )

                    if (matchState.config.shrinkingZoneEnabled && matchState.nextZoneRadiusMeters < matchState.currentZoneRadiusMeters - 5.0) {
                        val nextPx = metersToPx(matchState.nextZoneRadiusMeters)
                        drawCircle(
                            color = TacticalAmber.copy(alpha = 0.65f),
                            radius = nextPx,
                            center = zoneCenterPx,
                            style = Stroke(
                                width = 1.8.dp.toPx(),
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
                        drawPath(path = path, color = RunnerEmerald.copy(alpha = 0.08f), style = Fill)
                        drawPath(
                            path = path,
                            color = RunnerEmerald.copy(alpha = 0.88f),
                            style = Stroke(width = 3.dp.toPx())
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

            // 5. Position du joueur local : rond bleu façon Google Maps (sans photo ni prénom)
            if (human != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom)
                    val (wx, wy) = GeoUtils.latLonToWorldPixel(human.position, zoom)
                    val humanPx = Offset(
                        x = (size.width / 2f + (wx - centerWorldX)).toFloat(),
                        y = (size.height / 2f + (wy - centerWorldY)).toFloat()
                    )
                    val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom)
                    val accuracyPx = if (gpsAccuracyMeters != null && gpsAccuracyMeters > 0f) {
                        (gpsAccuracyMeters.toDouble() / mpp).toFloat().coerceIn(18.dp.toPx(), 110.dp.toPx())
                    } else {
                        22.dp.toPx()
                    }
                    drawGoogleMapsBlueDot(
                        center = humanPx,
                        accuracyRadiusPx = accuracyPx,
                        headingDeg = compassHeadingDeg
                    )
                }
            }
        }

        // Bouton unique "Recentrer" sobre en bas à droite
        FilledIconButton(
            onClick = {
                followPlayer = true
                if (human != null) cameraCenter = human.position
            },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (followPlayer) RunnerEmeraldContainerColor else RadarSlate.copy(alpha = 0.94f),
                contentColor = if (followPlayer) RunnerEmerald else TextPrimary
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 104.dp)
                .size(48.dp)
                .testTag("map_recenter")
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Recentrer sur ma position")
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
    val badgeWidthDp = 112.dp
    val avatarSizeDp = 38.dp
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
            color = ObsidianBg.copy(alpha = 0.88f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.border(1.dp, borderColor.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
        ) {
            Text(
                text = callsign,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
        color = googleBlue.copy(alpha = 0.14f),
        radius = accuracyRadiusPx,
        center = center
    )
    drawCircle(
        color = googleBlue.copy(alpha = 0.30f),
        radius = accuracyRadiusPx,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Cône d'orientation façon Google Maps
    val coneRadius = 30.dp.toPx()
    val sweepAngle = 52f
    val startAngle = (headingDeg.toFloat() - 90f) - (sweepAngle / 2f)
    drawArc(
        brush = Brush.radialGradient(
            colors = listOf(googleBlue.copy(alpha = 0.45f), Color.Transparent),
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

private val RunnerEmeraldContainerColor = Color(0xFF063B2C)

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

    LaunchedEffect(center, boundaryMode) {
        if (boundaryMode != PlayBoundaryMode.POLYGON || polygonVertices.isEmpty()) {
            cameraCenter = center
        }
    }

    val latestCenter by rememberUpdatedState(cameraCenter)
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnTap by rememberUpdatedState(onMapTap)
    var canvasSize by remember { mutableStateOf(Size.Zero) }

    Box(modifier = modifier.background(ObsidianBg)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        if (pan != Offset.Zero) {
                            val (cx, cy) = GeoUtils.latLonToWorldPixel(latestCenter, latestZoom)
                            cameraCenter = GeoUtils.worldPixelToLatLon(
                                cx - pan.x.toDouble(),
                                cy - pan.y.toDouble(),
                                latestZoom
                            )
                        }
                        if (gestureZoom != 1f) {
                            val delta = ln(gestureZoom.toDouble()) / ln(2.0)
                            zoom = (latestZoom + delta).coerceIn(11.0, 18.5)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (canvasSize.width > 0f && canvasSize.height > 0f) {
                            val (cx, cy) = GeoUtils.latLonToWorldPixel(latestCenter, latestZoom)
                            val worldX = cx + (offset.x - canvasSize.width / 2.0)
                            val worldY = cy + (offset.y - canvasSize.height / 2.0)
                            latestOnTap(GeoUtils.worldPixelToLatLon(worldX, worldY, latestZoom))
                        }
                    }
                }
        ) {
            canvasSize = size
            val _tick = tileTick

            val (centerWorldX, centerWorldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom)
            fun toScreen(point: GeoPoint): Offset {
                val (wx, wy) = GeoUtils.latLonToWorldPixel(point, zoom)
                return Offset(
                    x = (size.width / 2f + (wx - centerWorldX)).toFloat(),
                    y = (size.height / 2f + (wy - centerWorldY)).toFloat()
                )
            }

            fun metersToPx(meters: Double): Float {
                val mpp = GeoUtils.metersPerPixel(cameraCenter.latitude, zoom)
                return (meters / mpp).toFloat().coerceAtLeast(1f)
            }

            drawBaseMap(size, cameraCenter, zoom, tileManager, osmTilesEnabled)

            when (boundaryMode) {
                PlayBoundaryMode.NONE -> {
                    val pt = toScreen(center)
                    drawCircle(color = TextPrimary.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = pt)
                    drawCircle(color = TextPrimary, radius = 5.dp.toPx(), center = pt)
                }
                PlayBoundaryMode.CIRCLE -> {
                    val centerPt = toScreen(center)
                    val radPx = metersToPx(radiusMeters)
                    drawCircle(
                        color = RunnerEmerald.copy(alpha = 0.16f),
                        radius = radPx,
                        center = centerPt,
                        style = Fill
                    )
                    drawCircle(
                        color = RunnerEmerald,
                        radius = radPx,
                        center = centerPt,
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                    drawCircle(color = ObsidianBg, radius = 7.dp.toPx(), center = centerPt)
                    drawCircle(color = RunnerEmerald, radius = 4.5.dp.toPx(), center = centerPt)
                }
                PlayBoundaryMode.POLYGON -> {
                    if (polygonVertices.size >= 3) {
                        val path = Path()
                        polygonVertices.forEachIndexed { idx, gp ->
                            val pt = toScreen(gp)
                            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        path.close()
                        drawPath(path = path, color = RunnerEmerald.copy(alpha = 0.18f), style = Fill)
                        drawPath(path = path, color = RunnerEmerald, style = Stroke(width = 2.6.dp.toPx()))
                    } else if (polygonVertices.size == 2) {
                        drawLine(
                            color = RunnerEmerald,
                            start = toScreen(polygonVertices[0]),
                            end = toScreen(polygonVertices[1]),
                            strokeWidth = 2.6.dp.toPx()
                        )
                    }
                    polygonVertices.forEachIndexed { idx, v ->
                        val pt = toScreen(v)
                        drawCircle(color = ObsidianBg, radius = 8.dp.toPx(), center = pt)
                        drawCircle(
                            color = if (idx == 0) TacticalAmber else RunnerEmerald,
                            radius = 5.5.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledIconButton(
                onClick = { zoom = (zoom + 0.6).coerceAtMost(18.5) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = ElevatedSlate.copy(alpha = 0.92f),
                    contentColor = TextPrimary
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Zoom avant")
            }
            FilledIconButton(
                onClick = { zoom = (zoom - 0.6).coerceAtLeast(11.0) },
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
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean
) {
    val tileZ = floor(zoom).toInt().coerceIn(2, 18)
    val scaleFactor = Math.pow(2.0, zoom - tileZ).toFloat()
    val tileDrawSize = (256.0 * scaleFactor).toFloat()
    val (worldX, worldY) = GeoUtils.latLonToWorldPixel(cameraCenter, zoom)
    val topLeftWorldX = worldX - size.width / 2.0
    val topLeftWorldY = worldY - size.height / 2.0

    val gridStep = 56.dp.toPx()
    var gx = -(topLeftWorldX % gridStep).toFloat()
    while (gx < size.width) {
        drawLine(
            color = SurfaceBorder.copy(alpha = 0.35f),
            start = Offset(gx, 0f),
            end = Offset(gx, size.height),
            strokeWidth = 1f
        )
        gx += gridStep
    }
    var gy = -(topLeftWorldY % gridStep).toFloat()
    while (gy < size.height) {
        drawLine(
            color = SurfaceBorder.copy(alpha = 0.35f),
            start = Offset(0f, gy),
            end = Offset(size.width, gy),
            strokeWidth = 1f
        )
        gy += gridStep
    }

    if (!osmTilesEnabled) return

    val minTileX = floor(topLeftWorldX / tileDrawSize).toInt()
    val maxTileX = floor((topLeftWorldX + size.width) / tileDrawSize).toInt()
    val minTileY = floor(topLeftWorldY / tileDrawSize).toInt()
    val maxTileY = floor((topLeftWorldY + size.height) / tileDrawSize).toInt()

    for (tx in minTileX..maxTileX) {
        for (ty in minTileY..maxTileY) {
            val bmp = tileManager.getOrRequestTile(tileZ, tx, ty)
            if (bmp != null) {
                val dx = (tx * tileDrawSize - topLeftWorldX).roundToInt()
                val dy = (ty * tileDrawSize - topLeftWorldY).roundToInt()
                val dw = tileDrawSize.roundToInt() + 1
                drawImage(
                    image = bmp,
                    dstOffset = IntOffset(dx, dy),
                    dstSize = IntSize(dw, dw),
                    colorFilter = NightOpsTileMatrix
                )
            }
        }
    }
}
