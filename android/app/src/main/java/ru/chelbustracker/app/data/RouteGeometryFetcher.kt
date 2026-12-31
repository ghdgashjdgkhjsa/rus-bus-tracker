package ru.chelbustracker.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.chelbustracker.app.rust.NativeBridge
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class RouteGeometryFetcher(context: Context, private val json: Json) {
    private val cacheDir = File(context.applicationContext.cacheDir, "route_shapes").apply {
        mkdirs()
    }

    suspend fun resolveRoadPath(
        transport: TransportType,
        routeNum: String,
        direction: RouteDirectionGeometry
    ): List<GeoPoint> = withContext(Dispatchers.IO) {
        val stopPoints = direction.points
        if (stopPoints.size < 2) return@withContext stopPoints

        val cacheFile = buildCacheFile(transport, routeNum, direction.routeType)
        readFreshCache(cacheFile)?.let { return@withContext it }

        val resolved: List<GeoPoint> = when (transport) {
            TransportType.TRAM -> {
                fetchTramViaOverpass(routeNum, stopPoints)
                    .takeIf { it.size >= 10 }
                    ?: fetchViaOsrmChunked(stopPoints)
            }
            TransportType.BUS, TransportType.TROL, TransportType.MINIBUS -> {
                fetchViaOsrmChunked(stopPoints)
            }
        }

        if (resolved.size >= stopPoints.size && resolved.size >= 2) {
            writeCache(cacheFile, resolved)
            resolved
        } else {
            // If offline, try stale cache before straight stop-to-stop fallback
            readCacheIgnoreAge(cacheFile)?.takeIf { it.size >= 2 } ?: stopPoints
        }
    }

    private fun buildCacheFile(
        transport: TransportType,
        routeNum: String,
        routeType: String
    ): File {
        val safeNum = routeNum.trim().replace(Regex("[^a-zA-Z0-9а-яА-ЯёЁ_-]"), "_")
        val safeType = routeType.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "dir" }
        return File(cacheDir, "${transport.wire}_${safeNum}_${safeType}.json")
    }

    private fun readFreshCache(file: File): List<GeoPoint>? {
        if (!file.exists()) return null
        val ageMs = System.currentTimeMillis() - file.lastModified()
        if (ageMs > CACHE_TTL_MS) return null
        return readCacheIgnoreAge(file)
    }

    private fun readCacheIgnoreAge(file: File): List<GeoPoint>? {
        if (!file.exists()) return null
        return runCatching {
            val pts = json.decodeFromString<List<GeoPoint>>(file.readText(StandardCharsets.UTF_8))
            pts.takeIf { it.size >= 2 }
        }.getOrNull()
    }

    private fun writeCache(file: File, points: List<GeoPoint>) {
        runCatching {
            file.writeText(json.encodeToString(points), StandardCharsets.UTF_8)
        }
    }

    private fun fetchTramViaOverpass(routeNum: String, stops: List<GeoPoint>): List<GeoPoint> {
        val cleanRef = routeNum.trim().uppercase(Locale.getDefault()).replace(Regex("\\(.*"), "")
        val query = """[out:json][timeout:10];relation["type"="route"]["route"="tram"]["ref"="$cleanRef"](55.02,61.15,55.32,61.56);out geom;"""
        val body = "data=" + URLEncoder.encode(query, "UTF-8")

        return runCatching {
            val conn = (URL(OVERPASS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching emptyList()
                val raw = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val first = stops.first()
                val last = stops.last()
                val parsedJson = NativeBridge.parseOverpassRoute(
                    raw,
                    first.lat,
                    first.lng,
                    last.lat,
                    last.lng
                )
                json.decodeFromString<List<GeoPoint>>(parsedJson)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchViaOsrmChunked(stops: List<GeoPoint>): List<GeoPoint> {
        val stitched = ArrayList<GeoPoint>()
        var start = 0
        while (start < stops.size - 1) {
            val end = (start + OSRM_MAX_WAYPOINTS).coerceAtMost(stops.size)
            val chunk = stops.subList(start, end)
            val chunkPoints = fetchOsrmChunk(chunk)
            val toAppend = if (chunkPoints.size >= 2) chunkPoints else chunk
            if (stitched.isNotEmpty() && toAppend.isNotEmpty()) {
                stitched.addAll(toAppend.drop(1))
            } else {
                stitched.addAll(toAppend)
            }
            if (end >= stops.size) break
            start += OSRM_STEP
        }
        return stitched
    }

    private fun fetchOsrmChunk(chunk: List<GeoPoint>): List<GeoPoint> {
        if (chunk.size < 2) return emptyList()
        val coords = chunk.joinToString(";") { pt ->
            String.format(Locale.US, "%.5f,%.5f", pt.lng, pt.lat)
        }
        val url = "$OSRM_BASE_URL/$coords?overview=full&geometries=polyline&continue_straight=true"

        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching emptyList()
                val raw = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val decodedJson = NativeBridge.decodeOsrmRoute(raw)
                json.decodeFromString<List<GeoPoint>>(decodedJson)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        private const val OSRM_BASE_URL = "https://router.project-osrm.org/route/v1/driving"
        private const val USER_AGENT = "RusBusTracker/1.0 (Android; Chelyabinsk)"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 12_000
        private const val OSRM_MAX_WAYPOINTS = 35
        private const val OSRM_STEP = 34
        private const val CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
