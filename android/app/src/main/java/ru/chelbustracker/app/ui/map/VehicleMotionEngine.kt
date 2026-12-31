package ru.chelbustracker.app.ui.map

import ru.chelbustracker.app.data.GeoPoint
import ru.chelbustracker.app.data.TransportType
import ru.chelbustracker.app.data.Vehicle
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Continuous kinematic motion engine that makes 15-second GPS updates glide smoothly at 30 FPS
 * (just like Yandex Maps), with optional road-polyline snapping for the selected route.
 */
class VehicleMotionEngine {

    private class TrackState(
        var startLat: Double,
        var startLng: Double,
        var startBearing: Double,
        var targetLat: Double,
        var targetLng: Double,
        var targetBearing: Double,
        var startTimeMs: Long,
        var durationMs: Long,
        var speedKmh: Double,
        var hasSecondFix: Boolean,
        var vehicle: Vehicle,
        var roadSlice: List<GeoPoint>? = null,
        var roadCumMeters: DoubleArray? = null
    )

    private val tracks = HashMap<String, TrackState>()

    @Synchronized
    fun onGpsTick(
        newVehicles: List<Vehicle>,
        nowMs: Long,
        intervalMs: Long,
        activeRouteTransport: TransportType?,
        activeRouteNum: String?,
        activeRouteRoad: List<GeoPoint>
    ) {
        val seen = HashSet<String>(newVehicles.size)
        val clampedInterval = intervalMs.coerceIn(8_000L, 17_000L)

        for (v in newVehicles) {
            seen.add(v.id)
            val prev = tracks[v.id]
            if (prev == null) {
                tracks[v.id] = TrackState(
                    startLat = v.lat,
                    startLng = v.lng,
                    startBearing = v.bearingDeg,
                    targetLat = v.lat,
                    targetLng = v.lng,
                    targetBearing = v.bearingDeg,
                    startTimeMs = nowMs,
                    durationMs = clampedInterval,
                    speedKmh = v.speedKmh,
                    hasSecondFix = false,
                    vehicle = v
                )
                continue
            }

            // Sample exact currently rendered pose -> zero teleport/jump!
            val cur = sampleTrack(prev, nowMs)
            val distM = approxDistM(cur.lat, cur.lng, v.lat, v.lng)
            val rawGpsMoveM = approxDistM(prev.targetLat, prev.targetLng, v.lat, v.lng)

            if (rawGpsMoveM < 2.0) {
                // Vehicle is stationary or server returned same coordinates for this unit
                prev.startLat = cur.lat
                prev.startLng = cur.lng
                prev.startBearing = cur.bearingDeg
                prev.targetLat = v.lat
                prev.targetLng = v.lng
                prev.targetBearing = if (v.speedKmh >= 4.0) v.bearingDeg else cur.bearingDeg
                prev.startTimeMs = nowMs
                prev.durationMs = 2_500L
                prev.speedKmh = v.speedKmh
                prev.hasSecondFix = true
                prev.vehicle = v
                prev.roadSlice = null
                prev.roadCumMeters = null
                continue
            }

            if (distM > 1_800.0) {
                // Large GPS jump (e.g., unit switched depot/route) -> snap cleanly
                prev.startLat = v.lat
                prev.startLng = v.lng
                prev.startBearing = v.bearingDeg
                prev.targetLat = v.lat
                prev.targetLng = v.lng
                prev.targetBearing = v.bearingDeg
                prev.startTimeMs = nowMs
                prev.durationMs = clampedInterval
                prev.speedKmh = v.speedKmh
                prev.hasSecondFix = false
                prev.vehicle = v
                prev.roadSlice = null
                prev.roadCumMeters = null
                continue
            }

            val travelBearing = if (distM >= 8.0) {
                val tb = computeBearingDeg(cur.lat, cur.lng, v.lat, v.lng)
                if (v.speedKmh >= 5.0) interpolateAngleDeg(tb, v.bearingDeg, 0.25) else tb
            } else {
                v.bearingDeg
            }

            // Road-snap along the selected route's real street/track geometry if matched
            var slice: List<GeoPoint>? = null
            var cum: DoubleArray? = null
            val matchesActiveRoute = activeRouteNum != null &&
                activeRouteTransport == v.transport &&
                activeRouteNum.equals(v.routeNum, ignoreCase = true) &&
                activeRouteRoad.size >= 4
            if (matchesActiveRoute) {
                val extracted = extractRoadSlice(
                    activeRouteRoad,
                    cur.lat,
                    cur.lng,
                    v.lat,
                    v.lng
                )
                if (extracted != null) {
                    slice = extracted.first
                    cum = extracted.second
                }
            }

            prev.startLat = cur.lat
            prev.startLng = cur.lng
            prev.startBearing = cur.bearingDeg
            prev.targetLat = v.lat
            prev.targetLng = v.lng
            prev.targetBearing = travelBearing
            prev.startTimeMs = nowMs
            prev.durationMs = clampedInterval
            prev.speedKmh = v.speedKmh
            prev.hasSecondFix = true
            prev.vehicle = v
            prev.roadSlice = slice
            prev.roadCumMeters = cum
        }

        // Remove stale vehicles no longer in the feed
        tracks.keys.retainAll(seen)
    }

    @Synchronized
    fun sampleFrame(nowMs: Long): List<Vehicle> {
        val out = ArrayList<Vehicle>(tracks.size)
        for (track in tracks.values) {
            out.add(sampleTrack(track, nowMs))
        }
        return out
    }

    private fun sampleTrack(tr: TrackState, nowMs: Long): Vehicle {
        val elapsedMs = (nowMs - tr.startTimeMs).coerceAtLeast(0L)

        // First fix: gentle tapered forward dead-reckoning so buses move smoothly right after app start
        if (!tr.hasSecondFix) {
            if (tr.speedKmh < 4.0) return tr.vehicle
            val elapsedSec = elapsedMs / 1000.0
            val effectiveSec = when {
                elapsedSec <= 8.0 -> elapsedSec
                elapsedSec <= 13.0 -> 8.0 + (elapsedSec - 8.0) * (1.0 - (elapsedSec - 8.0) / 10.0)
                else -> 10.5
            }
            val moveM = (tr.speedKmh / 3.6) * 0.55 * effectiveSec
            val (lat, lng) = offsetByMeters(tr.targetLat, tr.targetLng, tr.targetBearing, moveM)
            return tr.vehicle.copy(lat = lat, lng = lng, bearingDeg = tr.targetBearing)
        }

        val dur = tr.durationMs.coerceAtLeast(1L).toDouble()
        val t = elapsedMs.toDouble() / dur

        if (t <= 1.0) {
            val slice = tr.roadSlice
            val cum = tr.roadCumMeters
            if (slice != null && cum != null && slice.size >= 2 && cum.last() > 1.0) {
                val targetDist = t * cum.last()
                val sampled = samplePolyline(slice, cum, targetDist)
                val bearing = if (t < 0.15) {
                    interpolateAngleDeg(tr.startBearing, sampled.third, t / 0.15)
                } else {
                    sampled.third
                }
                return tr.vehicle.copy(
                    lat = sampled.first,
                    lng = sampled.second,
                    bearingDeg = bearing
                )
            }

            val lat = tr.startLat + (tr.targetLat - tr.startLat) * t
            val lng = tr.startLng + (tr.targetLng - tr.startLng) * t
            val bearingT = (t * 4.0).coerceAtMost(1.0)
            val bearing = interpolateAngleDeg(tr.startBearing, tr.targetBearing, bearingT)
            return tr.vehicle.copy(lat = lat, lng = lng, bearingDeg = bearing)
        }

        // Gentle damped coasting if the next 15s server tick arrives 1-3 seconds late
        if (tr.speedKmh >= 5.0) {
            val extraSec = ((t - 1.0).coerceAtMost(0.25)) * (dur / 1000.0)
            val coastM = (tr.speedKmh / 3.6) * 0.30 * extraSec
            val (lat, lng) = offsetByMeters(tr.targetLat, tr.targetLng, tr.targetBearing, coastM)
            return tr.vehicle.copy(lat = lat, lng = lng, bearingDeg = tr.targetBearing)
        }

        return tr.vehicle.copy(
            lat = tr.targetLat,
            lng = tr.targetLng,
            bearingDeg = tr.targetBearing
        )
    }

    private fun extractRoadSlice(
        road: List<GeoPoint>,
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double
    ): Pair<List<GeoPoint>, DoubleArray>? {
        val startIdx = findNearestPointIndex(road, startLat, startLng, 140.0) ?: return null
        val endIdx = findNearestPointIndex(road, endLat, endLng, 140.0) ?: return null
        if (endIdx <= startIdx) return null

        val sub = ArrayList<GeoPoint>((endIdx - startIdx) + 3)
        sub.add(GeoPoint(startLat, startLng))
        for (i in (startIdx + 1) until endIdx) {
            sub.add(road[i])
        }
        sub.add(GeoPoint(endLat, endLng))
        if (sub.size < 2) return null

        val cum = DoubleArray(sub.size)
        var total = 0.0
        for (i in 1 until sub.size) {
            total += approxDistM(sub[i - 1].lat, sub[i - 1].lng, sub[i].lat, sub[i].lng)
            cum[i] = total
        }
        if (total < 5.0 || total > 1_500.0) return null
        return sub to cum
    }

    private fun findNearestPointIndex(
        road: List<GeoPoint>,
        lat: Double,
        lng: Double,
        maxDistM: Double
    ): Int? {
        var bestIdx = -1
        var bestDist = maxDistM
        for (i in road.indices) {
            val d = approxDistM(lat, lng, road[i].lat, road[i].lng)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return if (bestIdx >= 0) bestIdx else null
    }

    private fun samplePolyline(
        pts: List<GeoPoint>,
        cum: DoubleArray,
        dist: Double
    ): Triple<Double, Double, Double> {
        val clamped = dist.coerceIn(0.0, cum.last())
        var idx = 0
        while (idx < cum.size - 2 && cum[idx + 1] < clamped) {
            idx++
        }
        val segStart = cum[idx]
        val segLen = (cum[idx + 1] - segStart).coerceAtLeast(1e-6)
        val frac = ((clamped - segStart) / segLen).coerceIn(0.0, 1.0)
        val a = pts[idx]
        val b = pts[idx + 1]
        val lat = a.lat + (b.lat - a.lat) * frac
        val lng = a.lng + (b.lng - a.lng) * frac
        val brg = computeBearingDeg(a.lat, a.lng, b.lat, b.lng)
        return Triple(lat, lng, brg)
    }

    private fun approxDistM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dy = (lat2 - lat1) * METERS_PER_DEG_LAT
        val dx = (lng2 - lng1) * METERS_PER_DEG_LNG
        return hypot(dx, dy)
    }

    private fun offsetByMeters(lat: Double, lng: Double, bearingDeg: Double, distM: Double): Pair<Double, Double> {
        val rad = bearingDeg * PI / 180.0
        val dLat = (distM * cos(rad)) / METERS_PER_DEG_LAT
        val dLng = (distM * sin(rad)) / METERS_PER_DEG_LNG
        return (lat + dLat) to (lng + dLng)
    }

    private fun computeBearingDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r1 = lat1 * PI / 180.0
        val r2 = lat2 * PI / 180.0
        val dLng = (lng2 - lng1) * PI / 180.0
        val y = sin(dLng) * cos(r2)
        val x = cos(r1) * sin(r2) - sin(r1) * cos(r2) * cos(dLng)
        val b = atan2(y, x) * 180.0 / PI
        return (b + 360.0) % 360.0
    }

    private fun interpolateAngleDeg(from: Double, to: Double, t: Double): Double {
        var diff = ((to - from + 540.0) % 360.0) - 180.0
        if (diff < -180.0) diff += 360.0
        return (from + diff * t + 360.0) % 360.0
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_000.0
        private const val METERS_PER_DEG_LAT = (PI / 180.0) * EARTH_RADIUS_M
        private const val REF_LAT_RAD = 55.16 * PI / 180.0
        private val METERS_PER_DEG_LNG = METERS_PER_DEG_LAT * cos(REF_LAT_RAD)
    }
}
