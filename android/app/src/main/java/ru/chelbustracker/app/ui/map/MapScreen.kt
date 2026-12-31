package ru.chelbustracker.app.ui.map

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.RectF
import android.view.animation.LinearInterpolator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import ru.chelbustracker.app.data.RouteSummary
import ru.chelbustracker.app.data.Stop
import ru.chelbustracker.app.data.TransportType
import ru.chelbustracker.app.data.Vehicle
import ru.chelbustracker.app.ui.MainUiState
import ru.chelbustracker.app.ui.theme.color
import ru.chelbustracker.app.ui.theme.colorInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CHELYABINSK_CENTER = LatLng(55.1644, 61.4368)

private data class MapStyleSpec(val label: String, val url: String, val isDark: Boolean)

private val MAP_STYLES = listOf(
    MapStyleSpec("Светлая 3D", "https://tiles.openfreemap.org/styles/liberty", false),
    MapStyleSpec("Яркая", "https://tiles.openfreemap.org/styles/bright", false),
    MapStyleSpec("Тёмная", "https://tiles.openfreemap.org/styles/dark", true)
)

private const val SRC_ROUTE = "route-source"
private const val SRC_ROUTE_STOPS = "route-stops-source"
private const val SRC_STOPS = "stops-source"
private const val SRC_FAV_STOPS = "fav-selected-stops-source"
private const val SRC_VEHICLES = "vehicles-source"

private const val LYR_ROUTE_CASING = "route-casing-layer"
private const val LYR_ROUTE_LINE = "route-line-layer"
private const val LYR_ROUTE_STOPS = "route-stops-layer"
private const val LYR_STOPS_CIRCLE = "stops-circle-layer"
private const val LYR_FAV_STOPS_CIRCLE = "fav-selected-stops-layer"
private const val LYR_STOPS_LABEL = "stops-label-layer"
private const val LYR_VEHICLES_ARROW = "vehicles-arrow-layer"
private const val LYR_VEHICLES_BADGE = "vehicles-badge-layer"

private fun TransportType.hexColor(): String = when (this) {
    TransportType.BUS -> "#16A34A"
    TransportType.TROL -> "#2563EB"
    TransportType.TRAM -> "#DC2626"
    TransportType.MINIBUS -> "#D97706"
}

private fun arrowImageId(type: TransportType): String = "arrow_${type.wire}"

private fun badgeImageId(type: TransportType, routeNum: String, selected: Boolean): String =
    "badge_${type.wire}_${routeNum}_${if (selected) "s" else "n"}"

private fun interpolateAngleDeg(from: Double, to: Double, t: Float): Double {
    var diff = ((to - from + 540.0) % 360.0) - 180.0
    if (diff < -180.0) diff += 360.0
    return (from + diff * t + 360.0) % 360.0
}

private class VehicleAnimState {
    var prevById: Map<String, Vehicle> = emptyMap()
    var lastRenderedById: Map<String, Vehicle> = emptyMap()
    var animator: ValueAnimator? = null
}

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(
    state: MainUiState,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFilterSelected: (TransportType?) -> Unit,
    onStopSelected: (Stop) -> Unit,
    onVehicleSelected: (String) -> Unit,
    onRouteSelected: (TransportType, String, String) -> Unit,
    onToggleRouteDirection: () -> Unit,
    onClearRouteSelection: () -> Unit,
    onCycleMapStyle: () -> Unit,
    onToggle3DMode: () -> Unit,
    onRefreshNow: () -> Unit,
    onMapCameraFocused: () -> Unit,
    onMapBoundsFocused: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val densityPx = LocalDensity.current.density

    val latestState by rememberUpdatedState(state)
    val latestOnStopSelected by rememberUpdatedState(onStopSelected)
    val latestOnVehicleSelected by rememberUpdatedState(onVehicleSelected)
    val latestOnClearSearch by rememberUpdatedState(onClearSearch)

    val mapView = remember {
        MapView(context).apply { onCreate(null) }
    }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var loadedStyleUrl by remember { mutableStateOf<String?>(null) }
    val registeredSprites = remember { HashSet<String>() }
    val animState = remember { VehicleAnimState() }

    val currentStyleSpec = MAP_STYLES[state.mapStyleIndex.coerceIn(0, MAP_STYLES.lastIndex)]

    fun ensureBaseSprites(style: Style) {
        TransportType.entries.forEach { t ->
            val id = arrowImageId(t)
            if (id !in registeredSprites) {
                style.addImage(id, MapSpriteFactory.createDirectionArrowBitmap(t.colorInt(), densityPx))
                registeredSprites.add(id)
            }
        }
    }

    fun ensureVehicleSprite(style: Style, type: TransportType, routeNum: String, selected: Boolean): String {
        val id = badgeImageId(type, routeNum, selected)
        if (id !in registeredSprites) {
            style.addImage(
                id,
                MapSpriteFactory.createVehicleBadgeBitmap(routeNum, type.colorInt(), selected, densityPx)
            )
            registeredSprites.add(id)
        }
        return id
    }

    fun setupCustomLayers(style: Style, isDark: Boolean) {
        registeredSprites.clear()
        ensureBaseSprites(style)

        style.addSource(GeoJsonSource(SRC_ROUTE))
        style.addSource(GeoJsonSource(SRC_ROUTE_STOPS))
        style.addSource(GeoJsonSource(SRC_STOPS))
        style.addSource(GeoJsonSource(SRC_FAV_STOPS))
        style.addSource(GeoJsonSource(SRC_VEHICLES))

        // Route casing + road-snapped line
        style.addLayer(
            LineLayer(LYR_ROUTE_CASING, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(if (isDark) "#0F172A" else "#FFFFFF"),
                PropertyFactory.lineWidth(9.5f),
                PropertyFactory.lineOpacity(0.92f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        style.addLayer(
            LineLayer(LYR_ROUTE_LINE, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(Expression.get("route_color")),
                PropertyFactory.lineWidth(5.5f),
                PropertyFactory.lineOpacity(0.98f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
        )

        // Regular stops (zoom >= 13.3)
        style.addLayer(
            CircleLayer(LYR_STOPS_CIRCLE, SRC_STOPS).apply {
                minZoom = 13.3f
                setProperties(
                    PropertyFactory.circleRadius(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(13.3, 3.2f),
                            Expression.stop(16.0, 5.5f)
                        )
                    ),
                    PropertyFactory.circleColor(if (isDark) "#1E293B" else "#FFFFFF"),
                    PropertyFactory.circleStrokeColor("#0F766E"),
                    PropertyFactory.circleStrokeWidth(2.0f)
                )
            }
        )

        // Stops belonging to currently selected route
        style.addLayer(
            CircleLayer(LYR_ROUTE_STOPS, SRC_ROUTE_STOPS).withProperties(
                PropertyFactory.circleRadius(5.5f),
                PropertyFactory.circleColor("#FFFFFF"),
                PropertyFactory.circleStrokeColor(Expression.get("route_color")),
                PropertyFactory.circleStrokeWidth(2.6f)
            )
        )

        // Favorite & selected stops (always visible)
        style.addLayer(
            CircleLayer(LYR_FAV_STOPS_CIRCLE, SRC_FAV_STOPS).withProperties(
                PropertyFactory.circleRadius(Expression.get("radius")),
                PropertyFactory.circleColor(Expression.get("fill")),
                PropertyFactory.circleStrokeColor(Expression.get("stroke")),
                PropertyFactory.circleStrokeWidth(2.6f)
            )
        )

        // Stop labels
        style.addLayer(
            SymbolLayer(LYR_STOPS_LABEL, SRC_STOPS).apply {
                minZoom = 15.0f
                setProperties(
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textSize(11f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.3f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDark) "#F1F5F9" else "#0F172A"),
                    PropertyFactory.textHaloColor(if (isDark) "#0F172A" else "#FFFFFF"),
                    PropertyFactory.textHaloWidth(1.6f),
                    PropertyFactory.textOptional(true)
                )
            }
        )

        // Vehicle direction arrows (rotate with map bearing)
        style.addLayer(
            SymbolLayer(LYR_VEHICLES_ARROW, SRC_VEHICLES).withProperties(
                PropertyFactory.iconImage(Expression.get("arrow_id")),
                PropertyFactory.iconRotate(Expression.get("bearing")),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(Expression.get("arrow_opacity"))
            )
        )

        // Vehicle upright pill badges
        style.addLayer(
            SymbolLayer(LYR_VEHICLES_BADGE, SRC_VEHICLES).withProperties(
                PropertyFactory.iconImage(Expression.get("icon_id")),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }

    fun activateLocationIfPermitted(map: MapLibreMap, style: Style) {
        if (!hasLocationPermission) return
        runCatching {
            val lc = map.locationComponent
            if (!lc.isLocationComponentActivated) {
                lc.activateLocationComponent(
                    LocationComponentActivationOptions.builder(context, style).build()
                )
            }
            lc.isLocationComponentEnabled = true
            lc.cameraMode = CameraMode.NONE
            lc.renderMode = RenderMode.COMPASS
        }
    }

    fun pushStopsAndRoute(style: Style, ui: MainUiState) {
        // 1) Route polyline (road-snapped preferred, stop-to-stop preview while loading)
        val curDir = ui.selectedRouteDirections.getOrNull(ui.selectedRouteDirIndex)
        val routeColorHex = ui.selectedRouteTransport?.hexColor() ?: "#0F766E"
        val linePts = when {
            ui.selectedRouteRoadPoints.size >= 2 -> ui.selectedRouteRoadPoints
            curDir != null && curDir.points.size >= 2 -> curDir.points
            else -> emptyList()
        }
        val routeFeatures = if (linePts.size >= 2) {
            val coords = linePts.map { Point.fromLngLat(it.lng, it.lat) }
            val feat = Feature.fromGeometry(LineString.fromLngLats(coords))
            feat.addStringProperty("route_color", routeColorHex)
            listOf(feat)
        } else {
            emptyList()
        }
        style.getSourceAs<GeoJsonSource>(SRC_ROUTE)
            ?.setGeoJson(FeatureCollection.fromFeatures(routeFeatures))

        // 2) Route stops
        val routeStopFeats = curDir?.points?.mapNotNull { pt ->
            val sid = pt.stopId ?: return@mapNotNull null
            Feature.fromGeometry(Point.fromLngLat(pt.lng, pt.lat)).apply {
                addStringProperty("stop_id", sid)
                addStringProperty("name", pt.stopName.orEmpty())
                addStringProperty("route_color", routeColorHex)
            }
        }.orEmpty()
        style.getSourceAs<GeoJsonSource>(SRC_ROUTE_STOPS)
            ?.setGeoJson(FeatureCollection.fromFeatures(routeStopFeats))

        // 3) Regular stops filtered by active transport type
        val regularStopFeats = ui.stops.mapNotNull { stop ->
            if (ui.activeFilter != null && stop.routes.none { it.transport == ui.activeFilter }) {
                return@mapNotNull null
            }
            Feature.fromGeometry(Point.fromLngLat(stop.lng, stop.lat)).apply {
                addStringProperty("stop_id", stop.id)
                addStringProperty("name", stop.name)
            }
        }
        style.getSourceAs<GeoJsonSource>(SRC_STOPS)
            ?.setGeoJson(FeatureCollection.fromFeatures(regularStopFeats))

        // 4) Favorite & selected stops
        val selId = ui.selectedStop?.id
        val favFeats = ui.stops.mapNotNull { stop ->
            val isSel = stop.id == selId
            val isFav = stop.id in ui.favoriteStopIds
            if (!isSel && !isFav) return@mapNotNull null
            Feature.fromGeometry(Point.fromLngLat(stop.lng, stop.lat)).apply {
                addStringProperty("stop_id", stop.id)
                addStringProperty("name", stop.name)
                addNumberProperty("radius", if (isSel) 9.0 else 6.8)
                addStringProperty("fill", if (isSel) "#0F766E" else "#F59E0B")
                addStringProperty("stroke", if (isSel) "#FFFFFF" else "#B45309")
            }
        }
        style.getSourceAs<GeoJsonSource>(SRC_FAV_STOPS)
            ?.setGeoJson(FeatureCollection.fromFeatures(favFeats))
    }

    fun pushVehicleFeatures(style: Style, ui: MainUiState, renderedList: List<Vehicle>) {
        val features = ArrayList<Feature>(renderedList.size)
        for (v in renderedList) {
            if (ui.activeFilter != null && v.transport != ui.activeFilter) continue
            val isRouteMatch = ui.selectedRouteNum != null &&
                ui.selectedRouteTransport == v.transport &&
                ui.selectedRouteNum.equals(v.routeNum, ignoreCase = true)
            if (ui.selectedRouteNum != null && !isRouteMatch && v.id != ui.selectedVehicle?.id) {
                continue
            }
            val isSel = v.id == ui.selectedVehicle?.id
            val iconId = ensureVehicleSprite(style, v.transport, v.routeNum, isSel)
            val f = Feature.fromGeometry(Point.fromLngLat(v.lng, v.lat)).apply {
                addStringProperty("vehicle_id", v.id)
                addStringProperty("icon_id", iconId)
                addStringProperty("arrow_id", arrowImageId(v.transport))
                addNumberProperty("bearing", v.bearingDeg)
                addNumberProperty("arrow_opacity", if (v.speedKmh >= 3.0) 1.0 else 0.0)
            }
            features.add(f)
        }
        style.getSourceAs<GeoJsonSource>(SRC_VEHICLES)
            ?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    // Lifecycle binding for MapView
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            animState.animator?.cancel()
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // Initialize MapLibreMap once
    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            mapLibreMap = map
            map.uiSettings.apply {
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isZoomGesturesEnabled = true
                isScrollGesturesEnabled = true
                isCompassEnabled = true
                setCompassMargins(
                    (12 * densityPx).toInt(),
                    (150 * densityPx).toInt(),
                    (12 * densityPx).toInt(),
                    0
                )
            }
            map.cameraPosition = CameraPosition.Builder()
                .target(CHELYABINSK_CENTER)
                .zoom(13.2)
                .tilt(if (latestState.is3DMode) 35.0 else 0.0)
                .build()

            map.addOnMapClickListener { latLng ->
                val screenPt = map.projection.toScreenLocation(latLng)
                val pad = 18f * densityPx
                val box = RectF(screenPt.x - pad, screenPt.y - pad, screenPt.x + pad, screenPt.y + pad)

                val vHits = map.queryRenderedFeatures(box, LYR_VEHICLES_BADGE)
                if (vHits.isNotEmpty()) {
                    val vid = vHits.first().getStringProperty("vehicle_id")
                    if (!vid.isNullOrBlank()) {
                        latestOnVehicleSelected(vid)
                        return@addOnMapClickListener true
                    }
                }

                val sHits = map.queryRenderedFeatures(
                    box,
                    LYR_FAV_STOPS_CIRCLE,
                    LYR_ROUTE_STOPS,
                    LYR_STOPS_CIRCLE
                )
                if (sHits.isNotEmpty()) {
                    val sid = sHits.first().getStringProperty("stop_id")
                    val stop = latestState.stops.firstOrNull { it.id == sid }
                    if (stop != null) {
                        latestOnStopSelected(stop)
                        return@addOnMapClickListener true
                    }
                }

                latestOnClearSearch()
                false
            }
        }
    }

    // Load or switch vector map style
    LaunchedEffect(mapLibreMap, currentStyleSpec.url) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (loadedStyleUrl == currentStyleSpec.url && loadedStyle != null) return@LaunchedEffect
        loadedStyle = null
        loadedStyleUrl = currentStyleSpec.url
        map.setStyle(Style.Builder().fromUri(currentStyleSpec.url)) { style ->
            setupCustomLayers(style, currentStyleSpec.isDark)
            activateLocationIfPermitted(map, style)
            loadedStyle = style
            pushStopsAndRoute(style, latestState)
            pushVehicleFeatures(style, latestState, latestState.vehicles)
        }
    }

    // Activate native GPS dot when permission is granted
    LaunchedEffect(hasLocationPermission, mapLibreMap, loadedStyle) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val style = loadedStyle ?: return@LaunchedEffect
        if (hasLocationPermission) {
            activateLocationIfPermitted(map, style)
        }
    }

    // Sync stops & route geometry
    LaunchedEffect(
        loadedStyle,
        state.stops,
        state.favoriteStopIds,
        state.selectedStop?.id,
        state.selectedRouteDirections,
        state.selectedRouteDirIndex,
        state.selectedRouteRoadPoints,
        state.selectedRouteTransport,
        state.activeFilter
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        pushStopsAndRoute(style, state)
    }

    // Smooth 60 FPS vehicle position interpolation whenever GPS updates arrive
    LaunchedEffect(loadedStyle, state.vehicles) {
        val style = loadedStyle ?: return@LaunchedEffect
        val targetList = state.vehicles
        if (targetList.isEmpty()) {
            pushVehicleFeatures(style, state, emptyList())
            return@LaunchedEffect
        }

        val startMap = animState.lastRenderedById.ifEmpty { animState.prevById }
        if (startMap.isEmpty()) {
            animState.prevById = targetList.associateBy { it.id }
            animState.lastRenderedById = animState.prevById
            pushVehicleFeatures(style, state, targetList)
            return@LaunchedEffect
        }

        animState.animator?.cancel()
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400L
            interpolator = LinearInterpolator()
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                val activeStyle = loadedStyle ?: return@addUpdateListener
                val interpolated = targetList.map { target ->
                    val start = startMap[target.id] ?: return@map target
                    val dLat = Math.abs(target.lat - start.lat)
                    val dLng = Math.abs(target.lng - start.lng)
                    // Jump immediately if GPS teleported > ~1.5 km
                    if (dLat > 0.015 || dLng > 0.015) return@map target
                    target.copy(
                        lat = start.lat + (target.lat - start.lat) * t,
                        lng = start.lng + (target.lng - start.lng) * t,
                        bearingDeg = interpolateAngleDeg(start.bearingDeg, target.bearingDeg, t)
                    )
                }
                animState.lastRenderedById = interpolated.associateBy { it.id }
                pushVehicleFeatures(activeStyle, latestState, interpolated)
            }
        }
        animState.prevById = targetList.associateBy { it.id }
        animState.animator = animator
        animator.start()
    }

    // Re-render vehicles immediately on filter/selection change
    LaunchedEffect(
        loadedStyle,
        state.activeFilter,
        state.selectedRouteTransport,
        state.selectedRouteNum,
        state.selectedVehicle?.id
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        val list = animState.lastRenderedById.values.toList().ifEmpty { state.vehicles }
        pushVehicleFeatures(style, state, list)
    }

    // Toggle 2D/3D tilt smoothly
    LaunchedEffect(state.is3DMode, mapLibreMap) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val cur = map.cameraPosition
        val targetTilt = if (state.is3DMode) 42.0 else 0.0
        if (Math.abs(cur.tilt - targetTilt) > 2.0) {
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(cur).tilt(targetTilt).build()
                ),
                450
            )
        }
    }

    // Animate camera to specific stop/point
    LaunchedEffect(state.pendingCameraTarget, mapLibreMap) {
        val target = state.pendingCameraTarget ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(target.lat, target.lng))
                    .zoom(target.zoom)
                    .tilt(if (state.is3DMode) 42.0 else 0.0)
                    .build()
            ),
            550
        )
        onMapCameraFocused()
    }

    // Fit full route polyline bounds cleanly
    LaunchedEffect(state.pendingBoundsTarget, mapLibreMap) {
        val pts = state.pendingBoundsTarget ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        if (pts.size >= 2) {
            runCatching {
                val builder = LatLngBounds.Builder()
                pts.forEach { builder.include(LatLng(it.lat, it.lng)) }
                val padSide = (48 * densityPx).toInt()
                val padTop = (165 * densityPx).toInt()
                val padBottom = (80 * densityPx).toInt()
                map.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(
                        builder.build(),
                        padSide,
                        padTop,
                        padSide,
                        padBottom
                    ),
                    650
                )
            }
        }
        onMapBoundsFocused()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        // Top overlay: Search bar, dropdown, filters, active route banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 6.dp,
                tonalElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            "Поиск маршрута или остановки...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = onClearSearch) {
                                Icon(Icons.Default.Close, contentDescription = "Очистить")
                            }
                        }
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Search results dropdown
            val hasResults = state.searchQuery.isNotBlank() &&
                (state.searchResults.routes.isNotEmpty() || state.searchResults.stops.isNotEmpty())
            AnimatedVisibility(visible = hasResults) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .heightIn(max = 320.dp)
                ) {
                    LazyColumn {
                        if (state.searchResults.routes.isNotEmpty()) {
                            item {
                                Text(
                                    "Маршруты",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                            items(
                                state.searchResults.routes,
                                key = { "r_${it.transport.wire}_${it.routeNum}" }
                            ) { route ->
                                SearchRouteRow(route) {
                                    onRouteSelected(route.transport, route.routeNum, route.title)
                                    onClearSearch()
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                        if (state.searchResults.stops.isNotEmpty()) {
                            item {
                                Text(
                                    "Остановки",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                            items(state.searchResults.stops, key = { "s_${it.id}" }) { stop ->
                                SearchStopRow(stop) {
                                    onStopSelected(stop)
                                    mapLibreMap?.animateCamera(
                                        CameraUpdateFactory.newLatLngZoom(LatLng(stop.lat, stop.lng), 16.0),
                                        500
                                    )
                                    onClearSearch()
                                }
                                HorizontalDivider(thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }

            // Filter chips
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = state.activeFilter == null,
                    onClick = { onFilterSelected(null) },
                    label = { Text("Все (${state.vehicles.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                    )
                )
                listOf(TransportType.BUS, TransportType.TROL, TransportType.TRAM).forEach { type ->
                    val count = state.vehicles.count { it.transport == type }
                    val label = when (type) {
                        TransportType.BUS -> "Автобусы"
                        TransportType.TROL -> "Троллейбусы"
                        TransportType.TRAM -> "Трамваи"
                        TransportType.MINIBUS -> "Маршрутки"
                    }
                    FilterChip(
                        selected = state.activeFilter == type,
                        onClick = {
                            onFilterSelected(if (state.activeFilter == type) null else type)
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(type.color())
                            )
                        },
                        label = { Text("$label ($count)") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        )
                    )
                }
            }

            // Active route banner
            val activeRouteNum = state.selectedRouteNum
            val activeRouteType = state.selectedRouteTransport
            if (activeRouteNum != null && activeRouteType != null) {
                val curDir = state.selectedRouteDirections.getOrNull(state.selectedRouteDirIndex)
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 5.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(activeRouteType.color())
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(activeRouteNum, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${activeRouteType.labelRu} №$activeRouteNum",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (state.isLoadingRouteRoad) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                if (state.isLoadingRouteRoad) {
                                    "Строим маршрут по дорогам..."
                                } else {
                                    curDir?.routeName?.ifBlank {
                                        "Направление ${state.selectedRouteDirIndex + 1}"
                                    } ?: "Маршрут"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.selectedRouteDirections.size > 1) {
                            IconButton(onClick = onToggleRouteDirection) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = "Сменить направление")
                            }
                        }
                        IconButton(onClick = onClearRouteSelection) {
                            Icon(Icons.Default.Close, contentDescription = "Сбросить маршрут")
                        }
                    }
                }
            }
        }

        // Status chip bottom-left
        val statusText = remember(
            state.isInitializing,
            state.isRefreshingGps,
            state.lastGpsEpochSec,
            state.statusError,
            currentStyleSpec.label
        ) {
            when {
                state.isInitializing -> "Загрузка Челябинска..."
                state.statusError != null -> state.statusError
                state.lastGpsEpochSec > 0 -> {
                    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    "${currentStyleSpec.label} • ${fmt.format(Date(state.lastGpsEpochSec * 1000L))}"
                }
                else -> "Подключение..."
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 4.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                if (state.isInitializing || state.isRefreshingGps) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.statusError == null) Color(0xFF16A34A) else Color(0xFFDC2626))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Right-side map controls: Style, 2D/3D, Zoom +/-, Refresh, Center, My Location
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 14.dp)
        ) {
            FloatingActionButton(
                onClick = onCycleMapStyle,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Icon(Icons.Default.Layers, contentDescription = "Стиль карты", modifier = Modifier.size(20.dp))
            }
            FloatingActionButton(
                onClick = onToggle3DMode,
                containerColor = if (state.is3DMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (state.is3DMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Text(
                    if (state.is3DMode) "3D" else "2D",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { mapLibreMap?.animateCamera(CameraUpdateFactory.zoomIn(), 250) },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Приблизить")
                    }
                    HorizontalDivider(modifier = Modifier.width(28.dp), thickness = 0.6.dp)
                    IconButton(
                        onClick = { mapLibreMap?.animateCamera(CameraUpdateFactory.zoomOut(), 250) },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Отдалить")
                    }
                }
            }
            FloatingActionButton(
                onClick = onRefreshNow,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить", modifier = Modifier.size(20.dp))
            }
            FloatingActionButton(
                onClick = {
                    mapLibreMap?.animateCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(CHELYABINSK_CENTER)
                                .zoom(13.2)
                                .tilt(if (state.is3DMode) 35.0 else 0.0)
                                .bearing(0.0)
                                .build()
                        ),
                        500
                    )
                },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Icon(Icons.Default.LocationCity, contentDescription = "Центр Челябинска", modifier = Modifier.size(20.dp))
            }
            FloatingActionButton(
                onClick = {
                    val map = mapLibreMap
                    if (hasLocationPermission && map != null) {
                        val loc = runCatching { map.locationComponent.lastKnownLocation }.getOrNull()
                        if (loc != null) {
                            map.animateCamera(
                                CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 16.0),
                                500
                            )
                        }
                    } else {
                        onRequestLocationPermission()
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Моё местоположение")
            }
        }
    }
}

@Composable
private fun SearchRouteRow(route: RouteSummary, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(route.transport.color())
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text(route.routeNum, color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${route.transport.labelRu} №${route.routeNum}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (route.title.isNotBlank()) {
                Text(
                    route.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.DirectionsBus,
                contentDescription = null,
                tint = route.transport.color(),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                "${route.liveCount}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SearchStopRow(stop: Stop, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(
            Icons.Default.Place,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stop.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val routesPreview = stop.routes.take(8).joinToString(", ") { it.routeNum }
            if (routesPreview.isNotBlank()) {
                Text(
                    routesPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
