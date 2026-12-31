package ru.chelbustracker.app.rust

object NativeBridge {
    init {
        System.loadLibrary("rus_bus_core")
    }

    external fun initFromCache(cacheDir: String, allowStale: Boolean): String

    external fun loadStaticData(cacheDir: String, stopsText: String, routesText: String): String

    external fun ingestGps(gpsText: String): String

    external fun ingestGpsAndEvaluateAlerts(gpsText: String, alertsJson: String): String

    external fun evaluateAlerts(alertsJson: String): String

    external fun getStops(): String

    external fun getRoutes(): String

    external fun getRouteGeometry(transport: String, routeNum: String): String

    external fun getStopArrivals(stopId: String): String

    external fun getVehicleDetails(vehicleId: String): String

    external fun search(query: String): String

    external fun decodeOsrmRoute(osrmJson: String): String

    external fun parseOverpassRoute(
        overpassJson: String,
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): String
}
