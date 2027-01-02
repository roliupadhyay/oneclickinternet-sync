package com.oneclick.adminsync.ui.dashboard

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.util.Locale
import kotlin.math.abs

private val ULHASNAGAR_CENTER = GeoPoint(19.2215, 73.1645)

private data class MappedDpBox(
    val box: SplitterBox,
    val point: GeoPoint,
    val usedPorts: Int,
    val freePorts: Int,
    val onlineCount: Int,
    val offlineCount: Int,
    val hasExplicitCoords: Boolean
) {
    val markerStateColor: Int
        get() = when {
            offlineCount > 0 -> AndroidColor.parseColor("#DC2626")
            freePorts == 0 -> AndroidColor.parseColor("#D97706")
            else -> AndroidColor.parseColor("#059669")
        }

    val statusLabel: String
        get() = when {
            offlineCount > 0 -> "$offlineCount ONU Offline"
            freePorts == 0 -> "Ports Full"
            else -> "Healthy • $freePorts Free"
        }
}

private fun parseCoordinatesFromMapsUrl(url: String): GeoPoint? {
    if (url.isBlank()) return null
    val patterns = listOf(
        Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
        Regex("""[?&]q=(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
        Regex("""[?&]ll=(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"""),
        Regex("""(-?\d{1,2}\.\d{4,}),\s*(-?\d{1,3}\.\d{4,})""")
    )
    for (p in patterns) {
        val m = p.find(url) ?: continue
        val lat = m.groupValues[1].toDoubleOrNull() ?: continue
        val lng = m.groupValues[2].toDoubleOrNull() ?: continue
        if (lat in -90.0..90.0 && lng in -180.0..180.0) {
            return GeoPoint(lat, lng)
        }
    }
    return null
}

private fun fallbackSectorPoint(box: SplitterBox, index: Int): GeoPoint {
    val areaLower = (box.area + " " + box.landmark).lowercase(Locale.ROOT)
    val baseLatLng = when {
        areaLower.contains("vitthalwadi") -> 19.2268 to 73.1538
        areaLower.contains("camp 5") || areaLower.contains("ulhasnagar 5") -> 19.2108 to 73.1682
        areaLower.contains("camp 4") || areaLower.contains("ulhasnagar 4") -> 19.2178 to 73.1735
        areaLower.contains("camp 3") || areaLower.contains("ulhasnagar 3") -> 19.2252 to 73.1660
        areaLower.contains("camp 2") || areaLower.contains("ulhasnagar 2") -> 19.2294 to 73.1592
        areaLower.contains("camp 1") || areaLower.contains("ulhasnagar 1") -> 19.2345 to 73.1558
        areaLower.contains("kalyan") -> 19.2320 to 73.1305
        else -> 19.2215 to 73.1645
    }
    val hash = abs((box.id + box.boxCode).hashCode())
    val row = (index % 5) - 2
    val col = ((hash + index) % 5) - 2
    return GeoPoint(
        baseLatLng.first + row * 0.0018,
        baseLatLng.second + col * 0.0021
    )
}

/**
 * Interactive offline-cached OSMDroid map for Ulhasnagar / Vitthalwadi DP Boxes & live ONU status.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DpBoxFiberMapScreen(
    boxes: List<SplitterBox>,
    allCustomers: List<UnifiedCustomerEntry>,
    allOnus: List<OltOnuItem>,
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onOpenBoxList: (boxId: String) -> Unit = { onBack() }
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedBox by remember { mutableStateOf<MappedDpBox?>(null) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    // Configure OSMDroid offline cache once
    DisposableEffect(context) {
        val osmdroidBase = File(context.cacheDir, "osmdroid").apply { mkdirs() }
        val osmdroidTiles = File(osmdroidBase, "tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = osmdroidBase
            osmdroidTileCache = osmdroidTiles
            tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        }
        onDispose {
            mapViewRef?.onDetach()
        }
    }

    val mappedBoxes = remember(boxes, allCustomers, allOnus) {
        boxes.mapIndexed { idx, box ->
            val linked = allCustomers.filter { box.matchesCustomer(it) }
            val matched = linked.mapNotNull { SplitterBox.matchLiveOnu(it, allOnus) }
            val online = matched.count { it.isOnline }
            val offline = matched.count { it.isOffline }
            val used = linked.size
            val free = (box.totalPorts - used).coerceAtLeast(0)
            val parsed = parseCoordinatesFromMapsUrl(box.safeMapsUrl)
            MappedDpBox(
                box = box,
                point = parsed ?: fallbackSectorPoint(box, idx),
                usedPorts = used,
                freePorts = free,
                onlineCount = online,
                offlineCount = offline,
                hasExplicitCoords = parsed != null
            )
        }
    }

    val filteredBoxes = remember(mappedBoxes, selectedFilter) {
        mappedBoxes.filter { item ->
            when (selectedFilter) {
                "Offline" -> item.offlineCount > 0
                "Healthy" -> item.offlineCount == 0 && item.freePorts > 0
                "Full" -> item.freePorts == 0
                "OLT-1" -> item.box.olt.equals("OLT-1", ignoreCase = true)
                "OLT-2" -> item.box.olt.equals("OLT-2", ignoreCase = true)
                else -> true
            }
        }
    }

    val totalOffline = remember(mappedBoxes) { mappedBoxes.sumOf { it.offlineCount } }
    val totalOnline = remember(mappedBoxes) { mappedBoxes.sumOf { it.onlineCount } }

    BackHandler { onBack() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "dp_map_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Ulhasnagar DP Box Map",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Offline-Cached OSM • ${mappedBoxes.size} Boxes • $totalOnline On / $totalOffline Off",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TopRightHomeButton(
                        onClick = onHome,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "dp_map_home_button"
                    )
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("osmdroid_dp_map_view"),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        setUseDataConnection(true)
                        controller.setZoom(14.5)
                        controller.setCenter(ULHASNAGAR_CENTER)
                        minZoomLevel = 11.0
                        maxZoomLevel = 19.0
                        mapViewRef = this
                    }
                },
                update = { mapView ->
                    mapView.overlays.removeAll { it is Marker }
                    filteredBoxes.forEach { mapped ->
                        val marker = Marker(mapView).apply {
                            position = mapped.point
                            title = mapped.box.displayCode
                            snippet = "${mapped.usedPorts}/${mapped.box.totalPorts} ports • ${mapped.statusLabel}"
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            val dot = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(mapped.markerStateColor)
                                setStroke(4, AndroidColor.WHITE)
                                setSize(42, 42)
                            }
                            icon = dot
                            setOnMarkerClickListener { _, _ ->
                                selectedBox = mapped
                                mapView.controller.animateTo(mapped.point)
                                true
                            }
                        }
                        mapView.overlays.add(marker)
                    }
                    mapView.invalidate()
                }
            )

            // Filter Chips Overlay
            LazyRow(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filters = listOf("All", "Offline", "Healthy", "Full", "OLT-1", "OLT-2")
                items(filters, key = { it }) { filter ->
                    val active = selectedFilter == filter
                    FilterChip(
                        selected = active,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("dp_map_filter_${filter.lowercase(Locale.ROOT)}")
                    )
                }
            }

            // Recenter FAB
            SmallFloatingActionButton(
                onClick = {
                    mapViewRef?.controller?.animateTo(ULHASNAGAR_CENTER, 14.5, 400L)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (selectedBox != null) 210.dp else 24.dp)
                    .size(48.dp)
                    .testTag("dp_map_recenter_button")
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Center on Ulhasnagar & Vitthalwadi")
            }

            // Legend Pill
            if (selectedBox == null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 14.dp, bottom = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MapLegendDot("Healthy", Color(0xFF059669))
                        MapLegendDot("Full", Color(0xFFD97706))
                        MapLegendDot("Offline", Color(0xFFDC2626))
                    }
                }
            }

            // Selected DP Box Info Card
            selectedBox?.let { mapped ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(14.dp)
                        .testTag("dp_map_selected_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mapped.box.displayCode,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${mapped.box.parentPortLabel} • ${mapped.box.displayRatio} • ${mapped.box.locationSummary.ifBlank { "Ulhasnagar / Vitthalwadi" }}",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { selectedBox = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss box card")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MapStatChip("Ports", "${mapped.usedPorts}/${mapped.box.totalPorts}", Color(0xFF0284C7), Modifier.weight(1f))
                            MapStatChip("Online", "${mapped.onlineCount}", Color(0xFF059669), Modifier.weight(1f))
                            MapStatChip("Offline", "${mapped.offlineCount}", if (mapped.offlineCount > 0) Color(0xFFDC2626) else Color(0xFF64748B), Modifier.weight(1f))
                        }

                        if (!mapped.hasExplicitCoords) {
                            Text(
                                text = "Estimated sector placement — add a Google Maps link in box settings for exact GPS pin.",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = { onOpenBoxList(mapped.box.id) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dp_map_open_box_details_button")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Box Ports & Subscribers", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, RoundedCornerShape(999.dp))
        )
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MapStatChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.12f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = color
            )
            Text(text = label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
