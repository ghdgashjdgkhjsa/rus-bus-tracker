package ru.chelbustracker.app.ui.map

import android.annotation.SuppressLint
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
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
import kotlin.math.cos
import kotlin.math.hypot

private val CHELYABINSK_CENTER = LatLng(55.1644, 61.4368)

private data class MapStyleSpec(val label: String, val url: String, val isDark: Boolean)

private data class SelectedPoiInfo(
    val name: String,
    val category: PoiCategory,
    val lat: Double,
    val lng: Double
)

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
private const val SRC_VEHICLES_3D_SHADOW = "vehicles-3d-shadow-source"
private const val SRC_VEHICLES_3D = "vehicles-3d-source"

private const val LYR_POI_MAJOR = "custom-poi-major"
private const val LYR_POI_DETAIL = "custom-poi-detail"
private const val LYR_ROUTE_CASING = "route-casing-layer"
private const val LYR_ROUTE_LINE = "route-line-layer"
private const val LYR_ROUTE_STOPS = "route-stops-layer"
private const val LYR_STOPS_CIRCLE = "stops-circle-layer"
private const val LYR_FAV_STOPS_CIRCLE = "fav-selected-stops-layer"
private const val LYR_STOPS_LABEL = "stops-label-layer"
private const val LYR_VEHICLES_3D_SHADOW = "vehicles-3d-shadow-layer"
private const val LYR_VEHICLES_3D = "vehicles-3d-layer"
private const val LYR_VEHICLES_ARROW = "vehicles-arrow-layer"
private const val LYR_VEHICLES_BADGE = "vehicles-badge-layer"

private const val ZOOM_3D_VEHICLES = 14.5

private fun TransportType.hexColor(): String = when (this) {
    TransportType.BUS -> "#16A34A"
    TransportType.TROL -> "#2563EB"
    TransportType.TRAM -> "#DC2626"
    TransportType.MINIBUS -> "#D97706"
}

private fun arrowImageId(type: TransportType): String = "arrow_${type.wire}"

private fun badgeImageId(type: TransportType, routeNum: String, selected: Boolean): String =
    "badge_${type.wire}_${routeNum}_${if (selected) "s" else "n"}"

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
    val motionEngine = remember { VehicleMotionEngine() }
    var isMapResumed by remember { mutableStateOf(true) }
    var selectedPoi by remember { mutableStateOf<SelectedPoiInfo?>(null) }
    val had3DFeatures = remember { BooleanArray(1) }

    val currentStyleSpec = MAP_STYLES[state.mapStyleIndex.coerceIn(0, MAP_STYLES.lastIndex)]

    fun ensureBaseSprites(style: Style) {
        TransportType.entries.forEach { t ->
            val id = arrowImageId(t)
            if (id !in registeredSprites) {
                style.addImage(id, MapSpriteFactory.createDirectionArrowBitmap(t.colorInt(), densityPx))
                registeredSprites.add(id)
            }
        }
        PoiCategory.entries.forEach { cat ->
            if (cat.spriteId !in registeredSprites) {
                style.addImage(cat.spriteId, MapSpriteFactory.createPoiIconBitmap(cat, densityPx))
                registeredSprites.add(cat.spriteId)
            }
        }
    }

    fun buildPoiIconExpression(): Expression {
        val keyExpr = Expression.coalesce(Expression.get("subclass"), Expression.get("class"))
        return Expression.match(
            keyExpr,
            Expression.literal(PoiCategory.GENERIC.spriteId),
            Expression.stop("cafe", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("restaurant", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("fast_food", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("bar", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("pub", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("bakery", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("ice_cream", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("food_court", Expression.literal(PoiCategory.FOOD.spriteId)),
            Expression.stop("school", Expression.literal(PoiCategory.SCHOOL.spriteId)),
            Expression.stop("university", Expression.literal(PoiCategory.SCHOOL.spriteId)),
            Expression.stop("college", Expression.literal(PoiCategory.SCHOOL.spriteId)),
            Expression.stop("kindergarten", Expression.literal(PoiCategory.SCHOOL.spriteId)),
            Expression.stop("library", Expression.literal(PoiCategory.SCHOOL.spriteId)),
            Expression.stop("bank", Expression.literal(PoiCategory.BANK.spriteId)),
            Expression.stop("atm", Expression.literal(PoiCategory.BANK.spriteId)),
            Expression.stop("hospital", Expression.literal(PoiCategory.HEALTH.spriteId)),
            Expression.stop("clinic", Expression.literal(PoiCategory.HEALTH.spriteId)),
            Expression.stop("pharmacy", Expression.literal(PoiCategory.HEALTH.spriteId)),
            Expression.stop("doctors", Expression.literal(PoiCategory.HEALTH.spriteId)),
            Expression.stop("dentist", Expression.literal(PoiCategory.HEALTH.spriteId)),
            Expression.stop("grocery", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("supermarket", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("shop", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("mall", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("convenience", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("clothes", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("clothing_store", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("department_store", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("electronics", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("hardware", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("bookshop", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("florist", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("beauty", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("hairdresser", Expression.literal(PoiCategory.SHOP.spriteId)),
            Expression.stop("park", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("stadium", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("playground", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("cinema", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("theatre", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("museum", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("attraction", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("fitness_centre", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("swimming_pool", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("lodging", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("hotel", Expression.literal(PoiCategory.LEISURE.spriteId)),
            Expression.stop("fuel", Expression.literal(PoiCategory.AUTO.spriteId)),
            Expression.stop("parking", Expression.literal(PoiCategory.AUTO.spriteId)),
            Expression.stop("car_repair", Expression.literal(PoiCategory.AUTO.spriteId)),
            Expression.stop("car_wash", Expression.literal(PoiCategory.AUTO.spriteId))
        )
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
        had3DFeatures[0] = false
        ensureBaseSprites(style)

        // Hide built-in transliterated POI layers so our Russian categorized POI layers shine
        listOf("poi_r20", "poi_r7", "poi_r1", "poi_transit").forEach { oldId ->
            style.getLayer(oldId)?.setProperties(PropertyFactory.visibility(Property.NONE))
        }

        // Add rich Russian categorized POIs from OpenFreeMap's existing vector source
        if (style.getSource("openmaptiles") != null) {
            val poiIconExpr = buildPoiIconExpression()
            val poiTextExpr = Expression.coalesce(
                Expression.get("name:ru"),
                Expression.get("name:nonlatin"),
                Expression.get("name")
            )
            val isNotBus = Expression.neq(Expression.get("class"), Expression.literal("bus"))
            val rankExpr = Expression.coalesce(Expression.get("rank"), Expression.literal(99))
            val isImportantClass = Expression.match(
                Expression.coalesce(Expression.get("subclass"), Expression.get("class")),
                Expression.literal(false),
                Expression.stop("cafe", Expression.literal(true)),
                Expression.stop("restaurant", Expression.literal(true)),
                Expression.stop("fast_food", Expression.literal(true)),
                Expression.stop("school", Expression.literal(true)),
                Expression.stop("university", Expression.literal(true)),
                Expression.stop("college", Expression.literal(true)),
                Expression.stop("kindergarten", Expression.literal(true)),
                Expression.stop("bank", Expression.literal(true)),
                Expression.stop("atm", Expression.literal(true)),
                Expression.stop("hospital", Expression.literal(true)),
                Expression.stop("clinic", Expression.literal(true)),
                Expression.stop("pharmacy", Expression.literal(true)),
                Expression.stop("grocery", Expression.literal(true)),
                Expression.stop("supermarket", Expression.literal(true)),
                Expression.stop("mall", Expression.literal(true)),
                Expression.stop("park", Expression.literal(true)),
                Expression.stop("cinema", Expression.literal(true)),
                Expression.stop("theatre", Expression.literal(true)),
                Expression.stop("museum", Expression.literal(true)),
                Expression.stop("fuel", Expression.literal(true))
            )

            style.addLayer(
                SymbolLayer(LYR_POI_MAJOR, "openmaptiles").apply {
                    sourceLayer = "poi"
                    minZoom = 13.6f
                    setFilter(
                        Expression.all(
                            isNotBus,
                            Expression.any(Expression.lte(rankExpr, Expression.literal(12)), isImportantClass)
                        )
                    )
                    setProperties(
                        PropertyFactory.iconImage(poiIconExpr),
                        PropertyFactory.iconSize(0.85f),
                        PropertyFactory.iconAllowOverlap(false),
                        PropertyFactory.textField(poiTextExpr),
                        PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                        PropertyFactory.textSize(10.5f),
                        PropertyFactory.textOffset(arrayOf(0f, 1.25f)),
                        PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                        PropertyFactory.textMaxWidth(9f),
                        PropertyFactory.textOptional(true),
                        PropertyFactory.textColor(if (isDark) "#E2E8F0" else "#1E293B"),
                        PropertyFactory.textHaloColor(if (isDark) "#0F172A" else "#FFFFFF"),
                        PropertyFactory.textHaloWidth(1.5f)
                    )
                }
            )

            style.addLayer(
                SymbolLayer(LYR_POI_DETAIL, "openmaptiles").apply {
                    sourceLayer = "poi"
                    minZoom = 15.3f
                    setFilter(
                        Expression.all(
                            isNotBus,
                            Expression.gt(rankExpr, Expression.literal(12)),
                            Expression.not(isImportantClass)
                        )
                    )
                    setProperties(
                        PropertyFactory.iconImage(poiIconExpr),
                        PropertyFactory.iconSize(0.75f),
                        PropertyFactory.iconAllowOverlap(false),
                        PropertyFactory.textField(poiTextExpr),
                        PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                        PropertyFactory.textSize(9.8f),
                        PropertyFactory.textOffset(arrayOf(0f, 1.2f)),
                        PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                        PropertyFactory.textMaxWidth(8.5f),
                        PropertyFactory.textOptional(true),
                        PropertyFactory.textColor(if (isDark) "#CBD5E1" else "#334155"),
                        PropertyFactory.textHaloColor(if (isDark) "#0F172A" else "#FFFFFF"),
                        PropertyFactory.textHaloWidth(1.4f)
                    )
                }
            )
        }

        style.addSource(GeoJsonSource(SRC_ROUTE))
        style.addSource(GeoJsonSource(SRC_ROUTE_STOPS))
        style.addSource(GeoJsonSource(SRC_STOPS))
        style.addSource(GeoJsonSource(SRC_FAV_STOPS))
        style.addSource(GeoJsonSource(SRC_VEHICLES_3D_SHADOW))
        style.addSource(GeoJsonSource(SRC_VEHICLES_3D))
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
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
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

        // 3D vehicle ground shadows (appear smoothly at zoom >= 14.5)
        style.addLayer(
            FillLayer(LYR_VEHICLES_3D_SHADOW, SRC_VEHICLES_3D_SHADOW).apply {
                minZoom = ZOOM_3D_VEHICLES.toFloat()
                setProperties(
                    PropertyFactory.fillColor("#000000"),
                    PropertyFactory.fillOpacity(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(14.5, 0.0f),
                            Expression.stop(15.0, 0.28f)
                        )
                    )
                )
            }
        )

        // 3D extruded multi-part vehicles (buses, trolleybuses w/ poles, trams w/ pantographs)
        style.addLayer(
            FillExtrusionLayer(LYR_VEHICLES_3D, SRC_VEHICLES_3D).apply {
                minZoom = ZOOM_3D_VEHICLES.toFloat()
                setProperties(
                    PropertyFactory.fillExtrusionColor(Expression.get("color")),
                    PropertyFactory.fillExtrusionBase(Expression.get("base")),
                    PropertyFactory.fillExtrusionHeight(Expression.get("height")),
                    PropertyFactory.fillExtrusionOpacity(0.96f)
                )
            }
        )

        // 2D vehicle direction arrows (visible below 3D threshold)
        style.addLayer(
            SymbolLayer(LYR_VEHICLES_ARROW, SRC_VEHICLES).apply {
                maxZoom = 14.9f
                setProperties(
                    PropertyFactory.iconImage(Expression.get("arrow_id")),
                    PropertyFactory.iconRotate(Expression.get("bearing")),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconOpacity(Expression.get("arrow_opacity"))
                )
            }
        )

        // Vehicle upright pill badges (float above 3D roof when zoomed in)
        style.addLayer(
            SymbolLayer(LYR_VEHICLES_BADGE, SRC_VEHICLES).withProperties(
                PropertyFactory.iconImage(Expression.get("icon_id")),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(14.4, 1.0f),
                        Expression.stop(15.4, 0.78f)
                    )
                ),
                PropertyFactory.iconOffset(
                    Expression.step(
                        Expression.zoom(),
                        Expression.literal(arrayOf(0f, 0f)),
                        Expression.stop(14.8, Expression.literal(arrayOf(0f, -22f)))
                    )
                ),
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

    fun pushVehicleFeatures(style: Style, ui: MainUiState, renderedList: List<Vehicle>, map: MapLibreMap?) {
        val features = ArrayList<Feature>(renderedList.size)
        val visibleVehicles = ArrayList<Vehicle>(renderedList.size)
        for (v in renderedList) {
            if (ui.activeFilter != null && v.transport != ui.activeFilter) continue
            val isRouteMatch = ui.selectedRouteNum != null &&
                ui.selectedRouteTransport == v.transport &&
                ui.selectedRouteNum.equals(v.routeNum, ignoreCase = true)
            if (ui.selectedRouteNum != null && !isRouteMatch && v.id != ui.selectedVehicle?.id) {
                continue
            }
            visibleVehicles.add(v)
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

        val zoom = map?.cameraPosition?.zoom ?: 13.0
        if (zoom >= ZOOM_3D_VEHICLES) {
            val bounds = runCatching { map?.projection?.visibleRegion?.latLngBounds }.getOrNull()
            val batch = Vehicle3DGeometryBuilder.buildVisible3D(
                vehicles = visibleVehicles,
                selectedVehicleId = ui.selectedVehicle?.id,
                bounds = bounds
            )
            style.getSourceAs<GeoJsonSource>(SRC_VEHICLES_3D_SHADOW)
                ?.setGeoJson(FeatureCollection.fromFeatures(batch.shadowFeatures))
            style.getSourceAs<GeoJsonSource>(SRC_VEHICLES_3D)
                ?.setGeoJson(FeatureCollection.fromFeatures(batch.extrusionFeatures))
            had3DFeatures[0] = true
        } else if (had3DFeatures[0]) {
            val empty = FeatureCollection.fromFeatures(emptyList())
            style.getSourceAs<GeoJsonSource>(SRC_VEHICLES_3D_SHADOW)?.setGeoJson(empty)
            style.getSourceAs<GeoJsonSource>(SRC_VEHICLES_3D)?.setGeoJson(empty)
            had3DFeatures[0] = false
        }
    }

    // Lifecycle binding for MapView
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> {
                    isMapResumed = true
                    mapView.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isMapResumed = false
                    mapView.onPause()
                }
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isMapResumed = false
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

                val vHits = map.queryRenderedFeatures(box, LYR_VEHICLES_BADGE, LYR_VEHICLES_3D)
                if (vHits.isNotEmpty()) {
                    val vid = vHits.first().getStringProperty("vehicle_id")
                    if (!vid.isNullOrBlank()) {
                        selectedPoi = null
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
                        selectedPoi = null
                        latestOnStopSelected(stop)
                        return@addOnMapClickListener true
                    }
                }

                val poiHits = runCatching {
                    map.queryRenderedFeatures(box, LYR_POI_MAJOR, LYR_POI_DETAIL)
                }.getOrDefault(emptyList())
                if (poiHits.isNotEmpty()) {
                    val feat = poiHits.first()
                    val name = feat.getStringProperty("name:ru")
                        ?: feat.getStringProperty("name:nonlatin")
                        ?: feat.getStringProperty("name")
                        ?: ""
                    val subclass = feat.getStringProperty("subclass")
                    val osmClass = feat.getStringProperty("class")
                    val cat = PoiCategory.fromOsmTag(subclass, osmClass)
                    val pt = feat.geometry() as? Point
                    if (name.isNotBlank() && pt != null) {
                        selectedPoi = SelectedPoiInfo(
                            name = name,
                            category = cat,
                            lat = pt.latitude(),
                            lng = pt.longitude()
                        )
                        return@addOnMapClickListener true
                    }
                }

                selectedPoi = null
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
            pushVehicleFeatures(style, latestState, latestState.vehicles, map)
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

    // Feed fresh server GPS ticks into the continuous kinematic motion engine
    LaunchedEffect(state.gpsUpdateSeq, state.vehicles) {
        if (state.vehicles.isEmpty()) return@LaunchedEffect
        motionEngine.onGpsTick(
            newVehicles = state.vehicles,
            nowMs = SystemClock.uptimeMillis(),
            intervalMs = state.gpsIntervalMs,
            activeRouteTransport = state.selectedRouteTransport,
            activeRouteNum = state.selectedRouteNum,
            activeRouteRoad = state.selectedRouteRoadPoints
        )
    }

    // Continuous 30 FPS silky-smooth movement loop (Yandex Maps style)
    LaunchedEffect(loadedStyle, isMapResumed, mapLibreMap) {
        val style = loadedStyle ?: return@LaunchedEffect
        if (!isMapResumed) return@LaunchedEffect
        while (isActive) {
            val frameVehicles = motionEngine.sampleFrame(SystemClock.uptimeMillis())
            if (frameVehicles.isNotEmpty()) {
                pushVehicleFeatures(style, latestState, frameVehicles, mapLibreMap)
            }
            delay(33L)
        }
    }

    // Re-render immediately on filter/selection changes
    LaunchedEffect(
        loadedStyle,
        mapLibreMap,
        state.activeFilter,
        state.selectedRouteTransport,
        state.selectedRouteNum,
        state.selectedVehicle?.id
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        val list = motionEngine.sampleFrame(SystemClock.uptimeMillis()).ifEmpty { state.vehicles }
        pushVehicleFeatures(style, state, list, mapLibreMap)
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

        // Tappable POI bottom card with 1-tap "Ближайшая остановка"
        val poi = selectedPoi
        if (poi != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 68.dp, bottom = 56.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(poi.category.colorInt))
                    ) {
                        Icon(
                            Icons.Default.Place,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            poi.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            poi.category.labelRu,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.clickable {
                                val nearest = state.stops.minByOrNull { s ->
                                    val dy = (s.lat - poi.lat) * 111320.0
                                    val dx = (s.lng - poi.lng) * 111320.0 * cos(Math.toRadians(poi.lat))
                                    hypot(dx, dy)
                                }
                                selectedPoi = null
                                if (nearest != null) {
                                    onStopSelected(nearest)
                                    mapLibreMap?.animateCamera(
                                        CameraUpdateFactory.newLatLngZoom(LatLng(nearest.lat, nearest.lng), 16.0),
                                        500
                                    )
                                }
                            }
                        ) {
                            Text(
                                "Ближайшая остановка",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    IconButton(onClick = { selectedPoi = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }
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
