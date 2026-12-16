package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ExtractionPlacementMode
import com.example.domain.ExtractionSolver
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.MatchQrCodec
import com.example.domain.PlayBoundaryMode
import com.example.domain.SavedPlayZone
import com.example.hardware.GpsReading
import com.example.hardware.OsmTileManager
import com.example.hardware.QrCodeUtils
import com.example.ui.components.PlayBoundaryEditorMap
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.StormViolet
import com.example.ui.theme.StormVioletContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TelemetryCyanContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun SalonQrFullScreen(
    config: MatchConfig,
    copiedFeedback: Boolean,
    onCopyCode: () -> Unit,
    onClose: () -> Unit
) {
    val qrPayload = remember(config) { MatchQrCodec.encode(config) }
    val qrBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = qrPayload) {
        value = withContext(Dispatchers.Default) {
            QrCodeUtils.generateQrBitmap(qrPayload, 540)
        }
    }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Fermer", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "QR Code du salon",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    val bitmap = qrBitmap
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.size(240.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = "QR Code du salon ${config.sessionCode}",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(14.dp)
                                )
                            } else {
                                CircularProgressIndicator(
                                    color = RunnerEmerald,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = config.sessionCode.toCharArray().joinToString(" "),
                        fontFamily = MonoFontFamily,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RunnerEmerald,
                        letterSpacing = 3.sp
                    )
                    Text(
                        text = "Un ami qui scanne ce QR code ou saisit le code rejoint immédiatement ce salon.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = onCopyCode,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (copiedFeedback) "Code copié !" else "Copier le code",
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Surface(
            color = ObsidianBg,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
            ) {
                Text("Fermer", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
internal fun FullScreenPlayBoundaryEditor(
    config: MatchConfig,
    savedPlayZones: List<SavedPlayZone>,
    liveGps: GpsReading?,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    isGeneratingExtractionZones: Boolean = false,
    extractionZoneGenStatus: String? = null,
    onModeSelected: (PlayBoundaryMode) -> Unit,
    onCenterSelected: (GeoPoint) -> Unit,
    onRadiusChanged: (Double) -> Unit,
    onAddPolygonVertex: (GeoPoint) -> Unit,
    onUndoPolygonVertex: () -> Unit,
    onClearPolygon: () -> Unit,
    onApplySavedZone: (SavedPlayZone) -> Unit,
    onExtractionZoneRadiusChanged: (Double) -> Unit = {},
    onExtractionPlacementModeChanged: (ExtractionPlacementMode) -> Unit = {},
    onAddManualExtractionZone: (GeoPoint) -> Unit = {},
    onUndoManualExtractionZone: () -> Unit = {},
    onClearManualExtractionZones: () -> Unit = {},
    onGenerateRandomizedExtractionZones: () -> Unit = {},
    onDone: () -> Unit
) {
    BackHandler(onBack = onDone)

    val isStormMode = config.gameMode == GameMode.STORM
    val isExtractionMode = config.gameMode == GameMode.EXTRACTION
    val isGrandHuntMode = config.gameMode == GameMode.GRAND_HUNT

    val displayedExtractionZones = remember(
        isExtractionMode,
        config.extractionPlacementMode,
        config.extractionZones,
        config.extractionPhaseCount,
        config.extractionInterZoneDistanceMeters,
        config.center,
        config.modeSeed
    ) {
        if (!isExtractionMode) {
            emptyList()
        } else if (config.extractionPlacementMode == ExtractionPlacementMode.MANUAL) {
            config.extractionZones
        } else {
            ExtractionSolver.resolveZones(config)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .testTag("fullscreen_boundary_editor")
    ) {
        Surface(
            color = RadarSlate,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDone, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Fermer", tint = TextPrimary)
                        }
                        Text(
                            text = if (isExtractionMode) "Zones d'extraction" else "Zone de jeu",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    if (liveGps != null && (isExtractionMode || config.boundaryMode != PlayBoundaryMode.NONE)) {
                        OutlinedButton(
                            onClick = { onCenterSelected(liveGps.point) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp), tint = TelemetryCyan)
                            Spacer(Modifier.width(6.dp))
                            Text("Mon GPS", style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (isExtractionMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExtractionPlacementMode.entries.forEach { placement ->
                            FilterChip(
                                selected = config.extractionPlacementMode == placement,
                                onClick = { onExtractionPlacementModeChanged(placement) },
                                label = {
                                    Text(
                                        text = if (placement == ExtractionPlacementMode.MANUAL) {
                                            "Manuel (${config.extractionZones.size}/${config.extractionPhaseCount})"
                                        } else {
                                            "Randomisé (OSM)"
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TelemetryCyanContainer,
                                    selectedLabelColor = TelemetryCyan
                                ),
                                modifier = Modifier.testTag("editor_extraction_${placement.name.lowercase()}")
                            )
                        }
                    }
                } else {
                    val availableBoundaryModes = remember(isStormMode) {
                        if (isStormMode) listOf(PlayBoundaryMode.CIRCLE) else PlayBoundaryMode.entries
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        availableBoundaryModes.forEach { mode ->
                            FilterChip(
                                selected = config.boundaryMode == mode,
                                onClick = { onModeSelected(mode) },
                                label = {
                                    Text(
                                        text = if (isStormMode) "Rond (Tempête)" else mode.labelFr,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when {
                                        isStormMode -> StormVioletContainer
                                        isGrandHuntMode -> TacticalAmberContainer
                                        else -> RunnerEmeraldContainer
                                    },
                                    selectedLabelColor = when {
                                        isStormMode -> StormViolet
                                        isGrandHuntMode -> TacticalAmber
                                        else -> RunnerEmerald
                                    }
                                ),
                                modifier = Modifier.testTag("boundary_mode_${mode.name.lowercase()}")
                            )
                        }
                        if (isStormMode) {
                            Text(
                                text = "Zone circulaire obligatoire · rayon réglable",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val filteredSavedZones = remember(savedPlayZones, isStormMode) {
                        if (isStormMode) {
                            savedPlayZones.filter { it.boundaryMode == PlayBoundaryMode.CIRCLE }
                        } else {
                            savedPlayZones
                        }
                    }
                    if (filteredSavedZones.isNotEmpty() && config.boundaryMode != PlayBoundaryMode.NONE) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            items(filteredSavedZones, key = { it.id }) { zone ->
                                FilterChip(
                                    selected = config.arenaName == zone.name,
                                    onClick = { onApplySavedZone(zone) },
                                    label = { Text(zone.name, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            PlayBoundaryEditorMap(
                boundaryMode = config.boundaryMode,
                center = config.center,
                radiusMeters = if (isExtractionMode) config.extractionZoneRadiusMeters else config.initialRadiusMeters,
                polygonVertices = config.boundaryPolygon,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                isExtractionMode = isExtractionMode,
                extractionZones = displayedExtractionZones,
                extractionZoneRadiusMeters = config.extractionZoneRadiusMeters,
                onMapTap = { pt ->
                    when {
                        isExtractionMode && config.extractionPlacementMode == ExtractionPlacementMode.MANUAL -> {
                            onAddManualExtractionZone(pt)
                        }
                        isExtractionMode -> {
                            onCenterSelected(pt)
                        }
                        config.boundaryMode == PlayBoundaryMode.CIRCLE -> {
                            onCenterSelected(pt)
                        }
                        config.boundaryMode == PlayBoundaryMode.POLYGON -> {
                            onAddPolygonVertex(pt)
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            Surface(
                color = ObsidianBg.copy(alpha = 0.88f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
            ) {
                val hint = when {
                    isExtractionMode && config.extractionPlacementMode == ExtractionPlacementMode.MANUAL -> {
                        if (config.extractionZones.size >= config.extractionPhaseCount) {
                            "${config.extractionZones.size}/${config.extractionPhaseCount} zones placées (dernière = extraction finale)."
                        } else {
                            "Tapez pour placer la zone ${config.extractionZones.size + 1}/${config.extractionPhaseCount} (même taille)."
                        }
                    }
                    isExtractionMode -> {
                        extractionZoneGenStatus
                            ?: "Tapez pour déplacer le point de départ, puis générez les zones accessibles (OSM)."
                    }
                    config.boundaryMode == PlayBoundaryMode.NONE -> "Mode libre : aucune zone définie sur la carte."
                    config.boundaryMode == PlayBoundaryMode.CIRCLE -> "Tapez sur la carte pour placer le centre du rond."
                    else -> "Tapez pour ajouter les sommets (${config.boundaryPolygon.size}/3 min)."
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!isExtractionMode && config.boundaryMode == PlayBoundaryMode.NONE) TextSecondary else TelemetryCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        Surface(
            color = RadarSlate,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isExtractionMode) {
                    val radiusStops = MatchLimits.EXTRACTION_ZONE_RADIUS_STOPS_METERS
                    val stopIdx = MatchLimits.nearestDoubleStopIndex(radiusStops, config.extractionZoneRadiusMeters)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Rayon uniforme (toutes zones + finale)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = GeoUtils.formatDistance(radiusStops[stopIdx]),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            color = TelemetryCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = stopIdx.toFloat(),
                        onValueChange = { rawIdx ->
                            val idx = rawIdx.roundToInt().coerceIn(0, radiusStops.lastIndex)
                            onExtractionZoneRadiusChanged(radiusStops[idx])
                        },
                        valueRange = 0f..radiusStops.lastIndex.toFloat(),
                        steps = (radiusStops.size - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = TelemetryCyan,
                            activeTrackColor = TelemetryCyan
                        ),
                        modifier = Modifier.testTag("extraction_radius_editor_slider")
                    )

                    if (config.extractionPlacementMode == ExtractionPlacementMode.MANUAL) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onUndoManualExtractionZone,
                                enabled = config.extractionZones.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Annuler zone", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onClearManualExtractionZones,
                                enabled = config.extractionZones.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tout effacer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onGenerateRandomizedExtractionZones,
                            enabled = !isGeneratingExtractionZones,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("editor_extraction_generate_osm_button")
                        ) {
                            if (isGeneratingExtractionZones) {
                                CircularProgressIndicator(
                                    color = TelemetryCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Recherche d'espaces libres (OSM)...", color = TelemetryCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                Icon(Icons.Default.Explore, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Générer zones accessibles (OSM)", color = TelemetryCyan, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else if (config.boundaryMode == PlayBoundaryMode.CIRCLE) {
                    val radiusStops = if (isGrandHuntMode) {
                        MatchLimits.GRAND_HUNT_ZONE_RADIUS_STOPS_METERS
                    } else {
                        MatchLimits.ZONE_RADIUS_STOPS_METERS
                    }
                    val stopIdx = MatchLimits.nearestDoubleStopIndex(radiusStops, config.initialRadiusMeters)
                    val sliderAccent = if (isGrandHuntMode) TacticalAmber else RunnerEmerald
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isGrandHuntMode) "Rayon de la zone (max 50 km)" else "Rayon de la zone (max 20 km)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = GeoUtils.formatDistance(config.initialRadiusMeters),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            color = sliderAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = stopIdx.toFloat(),
                        onValueChange = { rawIdx ->
                            val idx = rawIdx.roundToInt().coerceIn(0, radiusStops.lastIndex)
                            onRadiusChanged(radiusStops[idx])
                        },
                        valueRange = 0f..radiusStops.lastIndex.toFloat(),
                        steps = (radiusStops.size - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = sliderAccent,
                            activeTrackColor = sliderAccent
                        ),
                        modifier = Modifier.testTag("custom_circle_radius_slider")
                    )
                } else if (config.boundaryMode == PlayBoundaryMode.POLYGON) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onUndoPolygonVertex,
                            enabled = config.boundaryPolygon.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Annuler point", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onClearPolygon,
                            enabled = config.boundaryPolygon.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Effacer tracé", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isExtractionMode) TelemetryCyan else RunnerEmerald,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 58.dp)
                        .testTag("confirm_boundary_button")
                ) {
                    Text(
                        text = if (isExtractionMode) "Valider les zones" else "Valider la limite",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
