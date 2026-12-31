package ru.chelbustracker.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLException

object TransitHttpClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val USER_AGENT = "RusBusTracker/1.0 (Android; Chelyabinsk)"

    const val STOPS_PATH = "/chelyabinsk/stops.txt"
    const val ROUTES_PATH = "/chelyabinsk/routes.txt"
    const val GPS_PATH = "/gps.txt"

    fun fetchGortransText(path: String): String {
        val httpsUrl = "https://gortrans74.ru$path"
        return try {
            fetchUrl(httpsUrl)
        } catch (_: SSLException) {
            // Fallback strictly scoped to gortrans74.ru in case a device TLS stack rejects IIS ciphers
            fetchUrl("http://gortrans74.ru$path")
        }
    }

    private fun fetchUrl(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/plain, */*")
            setRequestProperty("Accept-Charset", "utf-8")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code для $urlString")
            }
            return conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
