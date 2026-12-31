package ru.chelbustracker.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.chelbustracker.app.rust.NativeBridge

class TransitRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cacheDirPath = appContext.cacheDir.absolutePath

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val routeGeometryFetcher = RouteGeometryFetcher(appContext, json)

    @Volatile
    private var lastGpsModifiedHeader: String? = null

    suspend fun initialize(forceRefresh: Boolean = false): EngineStatus =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                val cachedRaw = NativeBridge.initFromCache(cacheDirPath, allowStale = false)
                val cached = decodeOrDefault(cachedRaw) { EngineStatus(ok = false, error = it) }
                if (cached.ok) {
                    return@withContext cached
                }
            }

            try {
                val routesText = TransitHttpClient.fetchGortransText(TransitHttpClient.ROUTES_PATH)
                val stopsText = TransitHttpClient.fetchGortransText(TransitHttpClient.STOPS_PATH)
                val loadedRaw = NativeBridge.loadStaticData(cacheDirPath, stopsText, routesText)
                decodeOrDefault(loadedRaw) { EngineStatus(ok = false, error = it) }
            } catch (e: Exception) {
                // Offline fallback to stale cache if available
                val staleRaw = NativeBridge.initFromCache(cacheDirPath, allowStale = true)
                val stale = decodeOrDefault(staleRaw) { EngineStatus(ok = false, error = it) }
                if (stale.ok) {
                    stale.copy(error = "Нет сети, используются сохранённые данные")
                } else {
                    EngineStatus(
                        ok = false,
                        error = "Не удалось загрузить справочники: ${e.message ?: "ошибка сети"}"
                    )
                }
            }
        }

    suspend fun ensureStaticLoadedForBackground(): Boolean = withContext(Dispatchers.IO) {
        val cached = decodeOrDefault(NativeBridge.initFromCache(cacheDirPath, allowStale = true)) {
            EngineStatus(ok = false, error = it)
        }
        if (cached.ok) return@withContext true
        initialize(forceRefresh = false).ok
    }

    suspend fun refreshGps(force: Boolean = false): GpsRefreshResponse? = withContext(Dispatchers.IO) {
        try {
            when (val res = TransitHttpClient.fetchGpsIfModified(if (force) null else lastGpsModifiedHeader)) {
                GpsFetchResult.NotModified -> null
                is GpsFetchResult.Updated -> {
                    lastGpsModifiedHeader = res.lastModified
                    val raw = NativeBridge.ingestGps(res.text)
                    decodeOrDefault(raw) { GpsRefreshResponse(error = it) }
                }
            }
        } catch (e: Exception) {
            GpsRefreshResponse(error = "Ошибка обновления GPS: ${e.message ?: "нет связи"}")
        }
    }

    suspend fun refreshGpsAndEvaluateAlerts(rules: List<AlertRule>): BackgroundPollResponse =
        withContext(Dispatchers.IO) {
            try {
                val gpsText = TransitHttpClient.fetchGortransText(TransitHttpClient.GPS_PATH)
                val alertsJson = json.encodeToString(rules)
                val raw = NativeBridge.ingestGpsAndEvaluateAlerts(gpsText, alertsJson)
                decodeOrDefault(raw) { BackgroundPollResponse(error = it) }
            } catch (e: Exception) {
                BackgroundPollResponse(error = "Ошибка опроса: ${e.message ?: "нет связи"}")
            }
        }

    suspend fun evaluateAlertsLocal(rules: List<AlertRule>): BackgroundPollResponse =
        withContext(Dispatchers.IO) {
            val alertsJson = json.encodeToString(rules)
            val raw = NativeBridge.evaluateAlerts(alertsJson)
            decodeOrDefault(raw) { BackgroundPollResponse(error = it) }
        }

    suspend fun getStops(): List<Stop> = withContext(Dispatchers.IO) {
        decodeOrDefault(NativeBridge.getStops()) { emptyList() }
    }

    suspend fun getRoutes(): List<RouteSummary> = withContext(Dispatchers.IO) {
        decodeOrDefault(NativeBridge.getRoutes()) { emptyList() }
    }

    suspend fun getRouteGeometry(
        transport: TransportType,
        routeNum: String
    ): List<RouteDirectionGeometry> = withContext(Dispatchers.IO) {
        val raw = NativeBridge.getRouteGeometry(transport.wire, routeNum)
        decodeOrDefault(raw) { emptyList() }
    }

    suspend fun resolveRoadPath(
        transport: TransportType,
        routeNum: String,
        direction: RouteDirectionGeometry
    ): List<GeoPoint> = routeGeometryFetcher.resolveRoadPath(transport, routeNum, direction)

    suspend fun getStopArrivals(stopId: String): StopArrivalsResponse = withContext(Dispatchers.IO) {
        decodeOrDefault(NativeBridge.getStopArrivals(stopId)) { StopArrivalsResponse(error = it) }
    }

    suspend fun getVehicleDetails(vehicleId: String): VehicleDetailsResponse =
        withContext(Dispatchers.IO) {
            decodeOrDefault(NativeBridge.getVehicleDetails(vehicleId)) {
                VehicleDetailsResponse(error = it)
            }
        }

    suspend fun search(query: String): SearchResult = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SearchResult()
        decodeOrDefault(NativeBridge.search(query)) { SearchResult() }
    }

    // ---- SharedPreferences persistence ----

    fun loadFavoriteStopIds(): Set<String> {
        return prefs.getStringSet(KEY_FAV_STOPS, emptySet())?.toSet() ?: emptySet()
    }

    fun saveFavoriteStopIds(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_FAV_STOPS, ids).apply()
    }

    fun loadFavoriteRoutes(): List<FavoriteRouteKey> {
        val raw = prefs.getString(KEY_FAV_ROUTES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<FavoriteRouteKey>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveFavoriteRoutes(routes: List<FavoriteRouteKey>) {
        prefs.edit().putString(KEY_FAV_ROUTES, json.encodeToString(routes)).apply()
    }

    fun loadAlertRules(): List<AlertRule> {
        val raw = prefs.getString(KEY_ALERTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AlertRule>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveAlertRules(rules: List<AlertRule>) {
        prefs.edit().putString(KEY_ALERTS, json.encodeToString(rules)).apply()
    }

    private inline fun <reified T> decodeOrDefault(raw: String, fallback: (String) -> T): T {
        return try {
            json.decodeFromString<T>(raw)
        } catch (e: Exception) {
            fallback(e.message ?: "JSON parse error")
        }
    }

    companion object {
        private const val PREFS_NAME = "chel_bus_tracker_prefs"
        private const val KEY_FAV_STOPS = "favorite_stop_ids"
        private const val KEY_FAV_ROUTES = "favorite_routes_json"
        private const val KEY_ALERTS = "alert_rules_json"
    }
}
