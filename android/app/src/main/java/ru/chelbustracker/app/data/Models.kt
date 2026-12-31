package ru.chelbustracker.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TransportType(val wire: String, val labelRu: String, val shortLabelRu: String) {
    @SerialName("bus")
    BUS("bus", "Автобус", "Авт"),

    @SerialName("trol")
    TROL("trol", "Троллейбус", "Трол"),

    @SerialName("tram")
    TRAM("tram", "Трамвай", "Трам"),

    @SerialName("minibus")
    MINIBUS("minibus", "Маршрутка", "МТ");
}

@Serializable
data class RouteBadge(
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    @SerialName("normalized_num") val normalizedNum: String = ""
)

@Serializable
data class Stop(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val street: String = "",
    val routes: List<RouteBadge> = emptyList()
)

@Serializable
data class RouteSummary(
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    @SerialName("normalized_num") val normalizedNum: String = "",
    val title: String = "",
    val directions: List<String> = emptyList(),
    @SerialName("live_count") val liveCount: Int = 0
)

@Serializable
data class GeoPoint(
    val lat: Double,
    val lng: Double,
    @SerialName("stop_id") val stopId: String? = null,
    @SerialName("stop_name") val stopName: String? = null
)

@Serializable
data class RouteDirectionGeometry(
    @SerialName("route_type") val routeType: String = "",
    @SerialName("route_name") val routeName: String = "",
    val points: List<GeoPoint> = emptyList()
)

@Serializable
data class Vehicle(
    val id: String,
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    @SerialName("normalized_num") val normalizedNum: String = "",
    val lat: Double,
    val lng: Double,
    @SerialName("speed_kmh") val speedKmh: Double = 0.0,
    @SerialName("bearing_deg") val bearingDeg: Double = 0.0,
    @SerialName("low_floor") val lowFloor: Boolean = false
)

@Serializable
data class StopArrival(
    @SerialName("vehicle_id") val vehicleId: String,
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    @SerialName("normalized_num") val normalizedNum: String = "",
    @SerialName("direction_name") val directionName: String = "",
    @SerialName("route_type") val routeType: String = "",
    @SerialName("eta_seconds") val etaSeconds: Long = 0,
    @SerialName("eta_minutes") val etaMinutes: Long = 0,
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("stops_away") val stopsAway: Int = 0,
    @SerialName("arriving_now") val arrivingNow: Boolean = false,
    @SerialName("low_floor") val lowFloor: Boolean = false,
    @SerialName("speed_kmh") val speedKmh: Double = 0.0
)

@Serializable
data class StopArrivalsResponse(
    val stop: Stop? = null,
    val arrivals: List<StopArrival> = emptyList(),
    @SerialName("updated_epoch_sec") val updatedEpochSec: Long = 0,
    val error: String? = null
)

@Serializable
data class VehicleNextStop(
    @SerialName("stop_id") val stopId: String,
    @SerialName("stop_name") val stopName: String,
    val lat: Double,
    val lng: Double,
    @SerialName("eta_seconds") val etaSeconds: Long = 0,
    @SerialName("eta_minutes") val etaMinutes: Long = 0,
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("arriving_now") val arrivingNow: Boolean = false
)

@Serializable
data class VehicleDetailsResponse(
    val vehicle: Vehicle? = null,
    @SerialName("direction_name") val directionName: String = "",
    @SerialName("route_type") val routeType: String = "",
    @SerialName("upcoming_stops") val upcomingStops: List<VehicleNextStop> = emptyList(),
    val error: String? = null
)

@Serializable
data class SearchResult(
    val routes: List<RouteSummary> = emptyList(),
    val stops: List<Stop> = emptyList()
)

@Serializable
data class AlertRule(
    val id: String,
    @SerialName("stop_id") val stopId: String,
    @SerialName("stop_name") val stopName: String,
    val transport: TransportType? = null,
    @SerialName("route_num") val routeNum: String? = null,
    @SerialName("lead_minutes") val leadMinutes: Long = 5,
    @SerialName("notify_arriving") val notifyArriving: Boolean = true,
    val enabled: Boolean = true
)

@Serializable
enum class AlertKind {
    @SerialName("lead_time")
    LEAD_TIME,

    @SerialName("arriving_now")
    ARRIVING_NOW
}

@Serializable
data class AlertTriggerEvent(
    @SerialName("alert_id") val alertId: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("stop_id") val stopId: String,
    @SerialName("stop_name") val stopName: String,
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    val kind: AlertKind,
    @SerialName("eta_minutes") val etaMinutes: Long,
    @SerialName("distance_meters") val distanceMeters: Double,
    val title: String,
    val body: String
)

@Serializable
data class AlertLiveEta(
    @SerialName("alert_id") val alertId: String,
    @SerialName("eta_minutes") val etaMinutes: Long? = null,
    @SerialName("arriving_now") val arrivingNow: Boolean = false,
    @SerialName("approaching_route") val approachingRoute: String? = null,
    @SerialName("distance_meters") val distanceMeters: Double? = null
)

@Serializable
data class EngineStatus(
    val ok: Boolean = false,
    @SerialName("stops_count") val stopsCount: Int = 0,
    @SerialName("routes_count") val routesCount: Int = 0,
    @SerialName("variants_count") val variantsCount: Int = 0,
    @SerialName("vehicles_count") val vehiclesCount: Int = 0,
    @SerialName("from_cache") val fromCache: Boolean = false,
    @SerialName("updated_epoch_sec") val updatedEpochSec: Long = 0,
    val error: String? = null
)

@Serializable
data class GpsRefreshResponse(
    val vehicles: List<Vehicle> = emptyList(),
    @SerialName("updated_epoch_sec") val updatedEpochSec: Long = 0,
    val error: String? = null
)

@Serializable
data class BackgroundPollResponse(
    @SerialName("vehicles_count") val vehiclesCount: Int = 0,
    @SerialName("updated_epoch_sec") val updatedEpochSec: Long = 0,
    val events: List<AlertTriggerEvent> = emptyList(),
    @SerialName("alert_etas") val alertEtas: List<AlertLiveEta> = emptyList(),
    val error: String? = null
)

@Serializable
data class FavoriteRouteKey(
    val transport: TransportType,
    @SerialName("route_num") val routeNum: String,
    val title: String = ""
) {
    val compositeId: String get() = "${transport.wire}:$routeNum"
}
