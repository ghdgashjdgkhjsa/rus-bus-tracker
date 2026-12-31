package ru.chelbustracker.app.ui.map

import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import ru.chelbustracker.app.data.TransportType
import ru.chelbustracker.app.data.Vehicle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class Vehicle3DBatch(
    val shadowFeatures: List<Feature>,
    val extrusionFeatures: List<Feature>
)

/**
 * Generates lightweight oriented multi-part 3D FillExtrusion polygons for visible transit vehicles:
 * - Buses: green chassis, dark glass, headlights/taillights, white roof, roof AC pod
 * - Trolleybuses: blue chassis, white roof, resistor box, twin rear-angled poles with contact shoes
 * - Trams: longer red railcar, panoramic glass, silver-white roof, raised pantograph
 * - Minibuses: compact amber van
 */
object Vehicle3DGeometryBuilder {
    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val METERS_PER_DEG_LAT = (PI / 180.0) * EARTH_RADIUS_M
    private const val REF_LAT_RAD = 55.16 * PI / 180.0
    private val METERS_PER_DEG_LNG = METERS_PER_DEG_LAT * cos(REF_LAT_RAD)

    fun buildVisible3D(
        vehicles: List<Vehicle>,
        selectedVehicleId: String?,
        bounds: LatLngBounds?
    ): Vehicle3DBatch {
        val shadows = ArrayList<Feature>()
        val parts = ArrayList<Feature>()

        val minLat = bounds?.latitudeSouth?.minus(0.005)
        val maxLat = bounds?.latitudeNorth?.plus(0.005)
        val minLng = bounds?.longitudeWest?.minus(0.008)
        val maxLng = bounds?.longitudeEast?.plus(0.008)

        for (v in vehicles) {
            if (minLat != null && maxLat != null && minLng != null && maxLng != null) {
                if (v.lat < minLat || v.lat > maxLat || v.lng < minLng || v.lng > maxLng) {
                    continue
                }
            }

            val selected = v.id == selectedVehicleId
            val rad = v.bearingDeg * PI / 180.0
            val fwdE = sin(rad)
            val fwdN = cos(rad)
            val rightE = cos(rad)
            val rightN = -sin(rad)

            when (v.transport) {
                TransportType.BUS -> addBus(
                    v, selected, fwdE, fwdN, rightE, rightN, shadows, parts
                )
                TransportType.TROL -> addTrolleybus(
                    v, selected, fwdE, fwdN, rightE, rightN, shadows, parts
                )
                TransportType.TRAM -> addTram(
                    v, selected, fwdE, fwdN, rightE, rightN, shadows, parts
                )
                TransportType.MINIBUS -> addMinibus(
                    v, selected, fwdE, fwdN, rightE, rightN, shadows, parts
                )
            }
        }

        return Vehicle3DBatch(shadowFeatures = shadows, extrusionFeatures = parts)
    }

    private fun addBus(
        v: Vehicle,
        selected: Boolean,
        fe: Double, fn: Double, re: Double, rn: Double,
        shadows: MutableList<Feature>,
        parts: MutableList<Feature>
    ) {
        val bodyColor = if (selected) "#22C55E" else "#16A34A"
        // Ground shadow
        shadows.add(shadowPoly(v, fe, fn, re, rn, -6.15, 6.15, -1.65, 1.65))
        // Lower chassis body (11.6m x 2.6m)
        parts.add(box(v, fe, fn, re, rn, -5.8, 5.8, -1.30, 1.30, 0.35, 1.65, bodyColor))
        // Selection glowing base rim
        if (selected) {
            parts.add(box(v, fe, fn, re, rn, -6.1, 6.1, -1.55, 1.55, 0.05, 0.30, "#FACC15"))
        }
        // Dark window band / cabin
        parts.add(box(v, fe, fn, re, rn, -5.55, 5.60, -1.24, 1.24, 1.65, 2.60, "#1E293B"))
        // Front windshield panel slightly proud
        parts.add(box(v, fe, fn, re, rn, 5.58, 5.76, -1.16, 1.16, 1.55, 2.65, "#0F172A"))
        // Headlights (front) & taillights (rear)
        parts.add(box(v, fe, fn, re, rn, 5.72, 5.90, -1.05, -0.55, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, 5.72, 5.90, 0.55, 1.05, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, -5.90, -5.72, -1.05, -0.55, 0.70, 1.05, "#EF4444"))
        parts.add(box(v, fe, fn, re, rn, -5.90, -5.72, 0.55, 1.05, 0.70, 1.05, "#EF4444"))
        // White roof
        parts.add(box(v, fe, fn, re, rn, -5.65, 5.65, -1.26, 1.26, 2.60, 3.05, "#F8FAFC"))
        // Roof AC unit
        parts.add(box(v, fe, fn, re, rn, -1.6, 1.8, -0.82, 0.82, 3.05, 3.55, "#CBD5E1"))
    }

    private fun addTrolleybus(
        v: Vehicle,
        selected: Boolean,
        fe: Double, fn: Double, re: Double, rn: Double,
        shadows: MutableList<Feature>,
        parts: MutableList<Feature>
    ) {
        val bodyColor = if (selected) "#3B82F6" else "#2563EB"
        // Ground shadow
        shadows.add(shadowPoly(v, fe, fn, re, rn, -6.35, 6.35, -1.65, 1.65))
        // Lower blue body (12.0m x 2.6m)
        parts.add(box(v, fe, fn, re, rn, -6.0, 6.0, -1.30, 1.30, 0.35, 1.65, bodyColor))
        if (selected) {
            parts.add(box(v, fe, fn, re, rn, -6.3, 6.3, -1.55, 1.55, 0.05, 0.30, "#FACC15"))
        }
        // Glass cabin + windshield
        parts.add(box(v, fe, fn, re, rn, -5.75, 5.80, -1.24, 1.24, 1.65, 2.65, "#1E293B"))
        parts.add(box(v, fe, fn, re, rn, 5.78, 5.96, -1.16, 1.16, 1.55, 2.68, "#0F172A"))
        // Lights
        parts.add(box(v, fe, fn, re, rn, 5.92, 6.10, -1.05, -0.55, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, 5.92, 6.10, 0.55, 1.05, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, -6.10, -5.92, -1.05, -0.55, 0.70, 1.05, "#EF4444"))
        parts.add(box(v, fe, fn, re, rn, -6.10, -5.92, 0.55, 1.05, 0.70, 1.05, "#EF4444"))
        // Roof & electrical resistor box
        parts.add(box(v, fe, fn, re, rn, -5.85, 5.85, -1.26, 1.26, 2.65, 3.10, "#EFF6FF"))
        parts.add(box(v, fe, fn, re, rn, -1.2, 2.4, -0.80, 0.80, 3.10, 3.55, "#94A3B8"))
        // Twin rear-angled trolley poles (штанги) — stepped heights
        parts.add(box(v, fe, fn, re, rn, -3.4, -1.0, -0.52, -0.34, 3.20, 3.85, "#334155"))
        parts.add(box(v, fe, fn, re, rn, -3.4, -1.0, 0.34, 0.52, 3.20, 3.85, "#334155"))
        parts.add(box(v, fe, fn, re, rn, -6.2, -3.2, -0.52, -0.34, 3.85, 4.45, "#334155"))
        parts.add(box(v, fe, fn, re, rn, -6.2, -3.2, 0.34, 0.52, 3.85, 4.45, "#334155"))
        // Amber contact shoes at rear tips
        parts.add(box(v, fe, fn, re, rn, -6.45, -6.05, -0.58, -0.28, 4.30, 4.60, "#F59E0B"))
        parts.add(box(v, fe, fn, re, rn, -6.45, -6.05, 0.28, 0.58, 4.30, 4.60, "#F59E0B"))
    }

    private fun addTram(
        v: Vehicle,
        selected: Boolean,
        fe: Double, fn: Double, re: Double, rn: Double,
        shadows: MutableList<Feature>,
        parts: MutableList<Feature>
    ) {
        val bodyColor = if (selected) "#EF4444" else "#DC2626"
        // Longer ground shadow (15.4m railcar)
        shadows.add(shadowPoly(v, fe, fn, re, rn, -8.05, 8.05, -1.60, 1.60))
        // Lower red railcar body
        parts.add(box(v, fe, fn, re, rn, -7.7, 7.7, -1.25, 1.25, 0.35, 1.70, bodyColor))
        if (selected) {
            parts.add(box(v, fe, fn, re, rn, -8.0, 8.0, -1.50, 1.50, 0.05, 0.30, "#FACC15"))
        }
        // Panoramic dark glass cabin
        parts.add(box(v, fe, fn, re, rn, -7.35, 7.35, -1.20, 1.20, 1.70, 2.75, "#1E293B"))
        parts.add(box(v, fe, fn, re, rn, 7.33, 7.55, -1.10, 1.10, 1.55, 2.75, "#0F172A"))
        // Front & rear lights
        parts.add(box(v, fe, fn, re, rn, 7.62, 7.82, -0.95, -0.45, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, 7.62, 7.82, 0.45, 0.95, 0.65, 1.00, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, -7.82, -7.62, -0.95, -0.45, 0.70, 1.05, "#EF4444"))
        parts.add(box(v, fe, fn, re, rn, -7.82, -7.62, 0.45, 0.95, 0.70, 1.05, "#EF4444"))
        // Silver-white roof
        parts.add(box(v, fe, fn, re, rn, -7.45, 7.45, -1.22, 1.22, 2.75, 3.20, "#F1F5F9"))
        // Raised pantograph (пантограф) frame + wide amber collector cross-bar
        parts.add(box(v, fe, fn, re, rn, 0.4, 2.6, -0.65, 0.65, 3.20, 4.00, "#475569"))
        parts.add(box(v, fe, fn, re, rn, 1.25, 1.75, -1.10, 1.10, 4.00, 4.45, "#F59E0B"))
    }

    private fun addMinibus(
        v: Vehicle,
        selected: Boolean,
        fe: Double, fn: Double, re: Double, rn: Double,
        shadows: MutableList<Feature>,
        parts: MutableList<Feature>
    ) {
        val bodyColor = if (selected) "#F59E0B" else "#D97706"
        shadows.add(shadowPoly(v, fe, fn, re, rn, -3.75, 3.75, -1.35, 1.35))
        parts.add(box(v, fe, fn, re, rn, -3.4, 3.4, -1.05, 1.05, 0.30, 1.40, bodyColor))
        if (selected) {
            parts.add(box(v, fe, fn, re, rn, -3.65, 3.65, -1.30, 1.30, 0.05, 0.28, "#FACC15"))
        }
        parts.add(box(v, fe, fn, re, rn, -3.2, 3.2, -1.00, 1.00, 1.40, 2.15, "#1E293B"))
        parts.add(box(v, fe, fn, re, rn, 3.32, 3.48, -0.82, -0.40, 0.60, 0.88, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, 3.32, 3.48, 0.40, 0.82, 0.60, 0.88, "#FEF08A"))
        parts.add(box(v, fe, fn, re, rn, -3.48, -3.32, -0.82, -0.40, 0.60, 0.88, "#EF4444"))
        parts.add(box(v, fe, fn, re, rn, -3.48, -3.32, 0.40, 0.82, 0.60, 0.88, "#EF4444"))
        parts.add(box(v, fe, fn, re, rn, -3.25, 3.25, -1.02, 1.02, 2.15, 2.55, "#FFFBEB"))
    }

    private fun shadowPoly(
        v: Vehicle,
        fe: Double, fn: Double, re: Double, rn: Double,
        fwdMin: Double, fwdMax: Double, rightMin: Double, rightMax: Double
    ): Feature {
        return Feature.fromGeometry(
            orientedPolygon(v.lat, v.lng, fe, fn, re, rn, fwdMin, fwdMax, rightMin, rightMax)
        )
    }

    private fun box(
        v: Vehicle,
        fe: Double, fn: Double, re: Double, rn: Double,
        fwdMin: Double, fwdMax: Double, rightMin: Double, rightMax: Double,
        baseM: Double, heightM: Double, colorHex: String
    ): Feature {
        return Feature.fromGeometry(
            orientedPolygon(v.lat, v.lng, fe, fn, re, rn, fwdMin, fwdMax, rightMin, rightMax)
        ).apply {
            addStringProperty("color", colorHex)
            addNumberProperty("base", baseM)
            addNumberProperty("height", heightM)
            addStringProperty("vehicle_id", v.id)
        }
    }

    private fun orientedPolygon(
        centerLat: Double,
        centerLng: Double,
        fe: Double, fn: Double,
        re: Double, rn: Double,
        fwdMin: Double, fwdMax: Double,
        rightMin: Double, rightMax: Double
    ): Polygon {
        fun corner(fwd: Double, right: Double): Point {
            val eastM = fwd * fe + right * re
            val northM = fwd * fn + right * rn
            val lat = centerLat + northM / METERS_PER_DEG_LAT
            val lng = centerLng + eastM / METERS_PER_DEG_LNG
            return Point.fromLngLat(lng, lat)
        }

        val p0 = corner(fwdMin, rightMin)
        val p1 = corner(fwdMax, rightMin)
        val p2 = corner(fwdMax, rightMax)
        val p3 = corner(fwdMin, rightMax)
        return Polygon.fromLngLats(listOf(listOf(p0, p1, p2, p3, p0)))
    }
}
