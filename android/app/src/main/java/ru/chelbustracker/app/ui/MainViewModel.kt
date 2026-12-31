package ru.chelbustracker.app.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.chelbustracker.app.data.AlertLiveEta
import ru.chelbustracker.app.data.AlertRule
import ru.chelbustracker.app.data.FavoriteRouteKey
import ru.chelbustracker.app.data.GeoPoint
import ru.chelbustracker.app.data.RouteDirectionGeometry
import ru.chelbustracker.app.data.SearchResult
import ru.chelbustracker.app.data.Stop
import ru.chelbustracker.app.data.StopArrival
import ru.chelbustracker.app.data.TransitRepository
import ru.chelbustracker.app.data.TransportType
import ru.chelbustracker.app.data.Vehicle
import ru.chelbustracker.app.data.VehicleDetailsResponse
import ru.chelbustracker.app.service.BusMonitorService
import ru.chelbustracker.app.service.NotificationHelper
import java.util.UUID

data class CameraTarget(
    val lat: Double,
    val lng: Double,
    val zoom: Double = 16.0
)

data class MainUiState(
    val isInitializing: Boolean = true,
    val isRefreshingGps: Boolean = false,
    val statusError: String? = null,
    val lastGpsEpochSec: Long = 0,
    val gpsUpdateSeq: Long = 0,
    val gpsIntervalMs: Long = 15_000L,
    val stops: List<Stop> = emptyList(),
    val vehicles: List<Vehicle> = emptyList(),
    val activeFilter: TransportType? = null,
    val searchQuery: String = "",
    val searchResults: SearchResult = SearchResult(),
    val selectedStop: Stop? = null,
    val selectedStopArrivals: List<StopArrival> = emptyList(),
    val selectedVehicle: Vehicle? = null,
    val selectedVehicleDetails: VehicleDetailsResponse? = null,
    val selectedRouteTransport: TransportType? = null,
    val selectedRouteNum: String? = null,
    val selectedRouteTitle: String = "",
    val selectedRouteDirections: List<RouteDirectionGeometry> = emptyList(),
    val selectedRouteDirIndex: Int = 0,
    val selectedRouteRoadPoints: List<GeoPoint> = emptyList(),
    val isLoadingRouteRoad: Boolean = false,
    val mapStyleIndex: Int = 0,
    val is3DMode: Boolean = true,
    val favoriteStopIds: Set<String> = emptySet(),
    val favoriteStopArrivals: Map<String, List<StopArrival>> = emptyMap(),
    val favoriteRoutes: List<FavoriteRouteKey> = emptyList(),
    val alertRules: List<AlertRule> = emptyList(),
    val alertLiveEtas: Map<String, AlertLiveEta> = emptyMap(),
    val pendingCameraTarget: CameraTarget? = null,
    val pendingBoundsTarget: List<GeoPoint>? = null,
    val activeTab: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TransitRepository(application)
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private var searchJob: Job? = null
    private var routeShapeJob: Job? = null
    private var lastServerChangeMs: Long = 0L

    init {
        val favStops = repository.loadFavoriteStopIds()
        val favRoutes = repository.loadFavoriteRoutes()
        val alerts = repository.loadAlertRules()
        _uiState.update {
            it.copy(
                favoriteStopIds = favStops,
                favoriteRoutes = favRoutes,
                alertRules = alerts
            )
        }
        initializeAndStartPolling()
    }

    private fun initializeAndStartPolling() {
        viewModelScope.launch {
            _uiState.update { it.copy(isInitializing = true, statusError = null) }
            val status = repository.initialize(forceRefresh = false)
            if (status.ok) {
                val stops = repository.getStops()
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        stops = stops,
                        statusError = status.error
                    )
                }
                refreshGpsOnce(force = true)
                startForegroundPolling()
                BusMonitorService.syncState(
                    getApplication(),
                    _uiState.value.alertRules.count { it.enabled }
                )
            } else {
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        statusError = status.error ?: "Не удалось загрузить данные"
                    )
                }
            }
        }
    }

    private fun startForegroundPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                delay(FOREGROUND_POLL_MS)
                refreshGpsOnce()
            }
        }
    }

    fun refreshGpsOnce(force: Boolean = false) {
        if (_uiState.value.isRefreshingGps) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingGps = true) }
            val resp = repository.refreshGps(force = force)
            if (resp == null) {
                // HTTP 304 Not Modified — keep current smooth motion undisturbed!
                _uiState.update { it.copy(isRefreshingGps = false, statusError = null) }
                return@launch
            }
            val nowMs = SystemClock.uptimeMillis()
            val measuredInterval = if (lastServerChangeMs > 0L && resp.vehicles.isNotEmpty()) {
                (nowMs - lastServerChangeMs).coerceIn(8_000L, 17_000L)
            } else {
                15_000L
            }
            if (resp.vehicles.isNotEmpty() && resp.error == null) {
                lastServerChangeMs = nowMs
            }
            _uiState.update {
                it.copy(
                    isRefreshingGps = false,
                    vehicles = if (resp.vehicles.isNotEmpty()) resp.vehicles else it.vehicles,
                    lastGpsEpochSec = if (resp.updatedEpochSec > 0) resp.updatedEpochSec else it.lastGpsEpochSec,
                    gpsUpdateSeq = if (resp.vehicles.isNotEmpty()) it.gpsUpdateSeq + 1 else it.gpsUpdateSeq,
                    gpsIntervalMs = measuredInterval,
                    statusError = resp.error
                )
            }
            refreshDynamicPanels()
        }
    }

    private suspend fun refreshDynamicPanels() {
        val snapshot = _uiState.value

        // Selected stop arrivals
        snapshot.selectedStop?.let { stop ->
            val arr = repository.getStopArrivals(stop.id)
            _uiState.update { it.copy(selectedStopArrivals = arr.arrivals) }
        }

        // Selected vehicle details
        snapshot.selectedVehicle?.let { v ->
            val det = repository.getVehicleDetails(v.id)
            _uiState.update {
                it.copy(
                    selectedVehicle = det.vehicle ?: it.selectedVehicle,
                    selectedVehicleDetails = det
                )
            }
        }

        // Favorite stops preview arrivals
        if (snapshot.favoriteStopIds.isNotEmpty()) {
            val map = mutableMapOf<String, List<StopArrival>>()
            for (sid in snapshot.favoriteStopIds) {
                map[sid] = repository.getStopArrivals(sid).arrivals
            }
            _uiState.update { it.copy(favoriteStopArrivals = map) }
        }

        // Evaluate alerts locally (foreground sync + live ETA badges)
        if (snapshot.alertRules.isNotEmpty()) {
            val poll = repository.evaluateAlertsLocal(snapshot.alertRules)
            val etaMap = poll.alertEtas.associateBy { it.alertId }
            _uiState.update { it.copy(alertLiveEtas = etaMap) }
            poll.events.forEach { ev ->
                NotificationHelper.showArrivalAlert(getApplication(), ev)
            }
        }
    }

    fun setActiveTab(index: Int) {
        _uiState.update { it.copy(activeTab = index) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = SearchResult()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(180L)
            val res = repository.search(query)
            _uiState.update { it.copy(searchResults = res) }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = "", searchResults = SearchResult()) }
    }

    fun setFilter(filter: TransportType?) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun selectStop(stop: Stop, focusCamera: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedStop = stop,
                    selectedVehicle = null,
                    selectedVehicleDetails = null,
                    activeTab = 0,
                    pendingCameraTarget = if (focusCamera) CameraTarget(stop.lat, stop.lng, 16.0) else it.pendingCameraTarget
                )
            }
            val arr = repository.getStopArrivals(stop.id)
            _uiState.update { it.copy(selectedStopArrivals = arr.arrivals) }
        }
    }

    fun selectStopById(stopId: String, focusCamera: Boolean = false) {
        val stop = _uiState.value.stops.firstOrNull { it.id == stopId } ?: return
        selectStop(stop, focusCamera)
    }

    fun dismissStopSheet() {
        _uiState.update { it.copy(selectedStop = null, selectedStopArrivals = emptyList()) }
    }

    fun selectVehicle(vehicleId: String) {
        viewModelScope.launch {
            val vehicle = _uiState.value.vehicles.firstOrNull { it.id == vehicleId }
            val det = repository.getVehicleDetails(vehicleId)
            _uiState.update {
                it.copy(
                    selectedVehicle = det.vehicle ?: vehicle,
                    selectedVehicleDetails = det,
                    selectedStop = null,
                    selectedStopArrivals = emptyList()
                )
            }
        }
    }

    fun dismissVehicleSheet() {
        _uiState.update { it.copy(selectedVehicle = null, selectedVehicleDetails = null) }
    }

    fun selectRoute(transport: TransportType, routeNum: String, title: String = "") {
        routeShapeJob?.cancel()
        viewModelScope.launch {
            val dirs = repository.getRouteGeometry(transport, routeNum)
            _uiState.update {
                it.copy(
                    selectedRouteTransport = transport,
                    selectedRouteNum = routeNum,
                    selectedRouteTitle = title.ifBlank { dirs.firstOrNull()?.routeName.orEmpty() },
                    selectedRouteDirections = dirs,
                    selectedRouteDirIndex = 0,
                    selectedRouteRoadPoints = emptyList(),
                    isLoadingRouteRoad = dirs.isNotEmpty(),
                    selectedStop = null,
                    selectedStopArrivals = emptyList(),
                    selectedVehicle = null,
                    selectedVehicleDetails = null,
                    activeTab = 0
                )
            }
            val firstDir = dirs.firstOrNull()
            if (firstDir != null) {
                loadRoadGeometryForDirection(transport, routeNum, firstDir, fitBounds = true)
            }
        }
    }

    fun toggleRouteDirection() {
        val state = _uiState.value
        if (state.selectedRouteDirections.size <= 1) return
        val nextIdx = (state.selectedRouteDirIndex + 1) % state.selectedRouteDirections.size
        val nextDir = state.selectedRouteDirections.getOrNull(nextIdx) ?: return
        val transport = state.selectedRouteTransport ?: return
        val routeNum = state.selectedRouteNum ?: return

        routeShapeJob?.cancel()
        _uiState.update {
            it.copy(
                selectedRouteDirIndex = nextIdx,
                selectedRouteRoadPoints = emptyList(),
                isLoadingRouteRoad = true
            )
        }
        loadRoadGeometryForDirection(transport, routeNum, nextDir, fitBounds = true)
    }

    private fun loadRoadGeometryForDirection(
        transport: TransportType,
        routeNum: String,
        direction: RouteDirectionGeometry,
        fitBounds: Boolean
    ) {
        routeShapeJob = viewModelScope.launch {
            val roadPts = repository.resolveRoadPath(transport, routeNum, direction)
            _uiState.update { current ->
                if (current.selectedRouteTransport == transport &&
                    current.selectedRouteNum == routeNum
                ) {
                    current.copy(
                        selectedRouteRoadPoints = roadPts,
                        isLoadingRouteRoad = false,
                        pendingBoundsTarget = if (fitBounds && roadPts.size >= 2) roadPts else current.pendingBoundsTarget
                    )
                } else {
                    current
                }
            }
        }
    }

    fun clearRouteSelection() {
        routeShapeJob?.cancel()
        _uiState.update {
            it.copy(
                selectedRouteTransport = null,
                selectedRouteNum = null,
                selectedRouteTitle = "",
                selectedRouteDirections = emptyList(),
                selectedRouteDirIndex = 0,
                selectedRouteRoadPoints = emptyList(),
                isLoadingRouteRoad = false
            )
        }
    }

    fun cycleMapStyle() {
        _uiState.update { it.copy(mapStyleIndex = (it.mapStyleIndex + 1) % 3) }
    }

    fun toggle3DMode() {
        _uiState.update { it.copy(is3DMode = !it.is3DMode) }
    }

    fun onBoundsFocused() {
        _uiState.update { it.copy(pendingBoundsTarget = null) }
    }

    fun onCameraFocused() {
        _uiState.update { it.copy(pendingCameraTarget = null) }
    }

    fun toggleFavoriteStop(stopId: String) {
        val current = _uiState.value.favoriteStopIds
        val updated = if (stopId in current) current - stopId else current + stopId
        repository.saveFavoriteStopIds(updated)
        _uiState.update { it.copy(favoriteStopIds = updated) }
        if (stopId in updated) {
            viewModelScope.launch {
                val arr = repository.getStopArrivals(stopId).arrivals
                _uiState.update {
                    it.copy(favoriteStopArrivals = it.favoriteStopArrivals + (stopId to arr))
                }
            }
        }
    }

    fun toggleFavoriteRoute(transport: TransportType, routeNum: String, title: String) {
        val key = FavoriteRouteKey(transport = transport, routeNum = routeNum, title = title)
        val current = _uiState.value.favoriteRoutes
        val exists = current.any { it.compositeId == key.compositeId }
        val updated = if (exists) {
            current.filterNot { it.compositeId == key.compositeId }
        } else {
            current + key
        }
        repository.saveFavoriteRoutes(updated)
        _uiState.update { it.copy(favoriteRoutes = updated) }
    }

    fun addAlertRule(
        stop: Stop,
        transport: TransportType?,
        routeNum: String?,
        leadMinutes: Long,
        notifyArriving: Boolean
    ) {
        val rule = AlertRule(
            id = UUID.randomUUID().toString(),
            stopId = stop.id,
            stopName = stop.name,
            transport = transport,
            routeNum = routeNum,
            leadMinutes = leadMinutes,
            notifyArriving = notifyArriving,
            enabled = true
        )
        val updated = _uiState.value.alertRules + rule
        persistAndSyncAlerts(updated)
    }

    fun toggleAlertRule(alertId: String, enabled: Boolean) {
        val updated = _uiState.value.alertRules.map {
            if (it.id == alertId) it.copy(enabled = enabled) else it
        }
        persistAndSyncAlerts(updated)
    }

    fun deleteAlertRule(alertId: String) {
        val updated = _uiState.value.alertRules.filterNot { it.id == alertId }
        persistAndSyncAlerts(updated)
    }

    fun reloadAlertsFromPrefs() {
        val rules = repository.loadAlertRules()
        _uiState.update { it.copy(alertRules = rules) }
    }

    private fun persistAndSyncAlerts(rules: List<AlertRule>) {
        repository.saveAlertRules(rules)
        _uiState.update { it.copy(alertRules = rules) }
        BusMonitorService.syncState(getApplication(), rules.count { it.enabled })
        viewModelScope.launch {
            val poll = repository.evaluateAlertsLocal(rules)
            _uiState.update { it.copy(alertLiveEtas = poll.alertEtas.associateBy { e -> e.alertId }) }
            poll.events.forEach { ev ->
                NotificationHelper.showArrivalAlert(getApplication(), ev)
            }
        }
    }

    fun sendTestNotification() {
        NotificationHelper.showTestNotification(getApplication())
    }

    companion object {
        private const val FOREGROUND_POLL_MS = 4_000L
    }
}
