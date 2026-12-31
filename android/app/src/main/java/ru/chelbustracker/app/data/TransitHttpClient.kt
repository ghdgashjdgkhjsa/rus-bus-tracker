package ru.chelbustracker.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLException

sealed interface GpsFetchResult {
    data object NotModified : GpsFetchResult
    data class Updated(val text: String, val lastModified: String?) : GpsFetchResult
}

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
            fetchUrl(httpsUrl, null).let {
                when (it) {
                    is GpsFetchResult.Updated -> it.text
                    GpsFetchResult.NotModified -> ""
                }
            }
        } catch (_: SSLException) {
            fetchUrl("http://gortrans74.ru$path", null).let {
                when (it) {
                    is GpsFetchResult.Updated -> it.text
                    GpsFetchResult.NotModified -> ""
                }
            }
        }
    }

    fun fetchGpsIfModified(lastModified: String?): GpsFetchResult {
        val httpsUrl = "https://gortrans74.ru$GPS_PATH"
        return try {
            fetchUrl(httpsUrl, lastModified)
        } catch (_: SSLException) {
            fetchUrl("http://gortrans74.ru$GPS_PATH", lastModified)
        }
    }

    private fun fetchUrl(urlString: String, ifModifiedSince: String?): GpsFetchResult {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/plain, */*")
            setRequestProperty("Accept-Charset", "utf-8")
            if (!ifModifiedSince.isNullOrBlank()) {
                setRequestProperty("If-Modified-Since", ifModifiedSince)
            }
        }

        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return GpsFetchResult.NotModified
            }
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code для $urlString")
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val lm = conn.getHeaderField("Last-Modified")
            return GpsFetchResult.Updated(body, lm)
        } finally {
            conn.disconnect()
        }
    }
}
