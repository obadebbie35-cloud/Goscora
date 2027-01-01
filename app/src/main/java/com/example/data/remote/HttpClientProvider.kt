package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ConnectionState
import okhttp3.Headers
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

object HttpClientProvider {
    private const val LOG_TAG = "GoscoraNet"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun isRetryableHttpCode(code: Int): Boolean = code == 502 || code == 503 || code == 504 || code == 408

    fun isRetryableException(e: Throwable): Boolean =
        e is SocketTimeoutException || e is ConnectException || (e is IOException && e !is UnknownHostException && e !is SSLException)

    /**
     * Emits sanitized diagnostic logs strictly in debug builds (never in release APKs).
     * Never pass Authorization headers, query tokens, or API keys into this helper.
     */
    fun debugLog(component: String, message: String) {
        if (BuildConfig.DEBUG) {
            runCatching {
                Log.d(LOG_TAG, "[$component] ${sanitize(message, null)}")
            }
        }
    }

    /**
     * Maps HTTP status codes to clear user-facing ConnectionState values
     * without ever leaking API keys, headers, or query tokens.
     */
    fun classifyHttpCode(code: Int, providerName: String, bodySnippet: String? = null): Pair<ConnectionState, String> {
        val lowerBody = bodySnippet?.lowercase().orEmpty()
        val mentionsPlanOrInclude = lowerBody.contains("plan") ||
            lowerBody.contains("subscription") ||
            lowerBody.contains("upgrade") ||
            lowerBody.contains("tier") ||
            lowerBody.contains("include") ||
            lowerBody.contains("access") ||
            lowerBody.contains("permission")
        val isPlanRestricted = code == 402 ||
            ((code == 403 || code == 400 || code == 422) && mentionsPlanOrInclude)

        return when {
            code in 200..299 -> ConnectionState.CONNECTED to "Connected successfully to $providerName."
            isPlanRestricted -> ConnectionState.PLAN_RESTRICTION to "This $providerName endpoint or field set requires a higher plan."
            code == 401 -> ConnectionState.INVALID_KEY to "Invalid API key rejected by $providerName."
            code == 403 -> ConnectionState.AUTH_FAILED to "Authentication failed or access denied by $providerName."
            code == 429 -> ConnectionState.RATE_LIMITED to "Request limit reached for $providerName. Backing off automatically."
            code == 502 || code == 503 || code == 504 ->
                ConnectionState.UNAVAILABLE to "$providerName is waking up or temporarily unavailable (HTTP $code). Please retry."
            code in 500..599 -> ConnectionState.UNAVAILABLE to "$providerName is temporarily unavailable (HTTP $code)."
            else -> ConnectionState.ERROR to "Unexpected response from $providerName (HTTP $code)."
        }
    }

    fun classifyException(e: Throwable, providerName: String): Pair<ConnectionState, String> = when (e) {
        is UnknownHostException -> ConnectionState.ERROR to "Unable to reach $providerName. Check your Wi-Fi or mobile internet."
        is SocketTimeoutException -> ConnectionState.UNAVAILABLE to "Connection to $providerName timed out. Tap Retry to reconnect."
        is SSLException -> ConnectionState.ERROR to "Secure HTTPS handshake failed while contacting $providerName."
        is ConnectException -> ConnectionState.UNAVAILABLE to "Could not reach $providerName right now. Tap Retry shortly."
        is IOException -> ConnectionState.ERROR to "Network error while contacting $providerName. Tap Retry to reconnect."
        else -> ConnectionState.ERROR to "Unable to connect to $providerName."
    }

    /** Extracts remaining quota ONLY when explicitly exposed by provider headers. */
    fun extractRemainingQuota(headers: Headers): Pair<Int?, String?> {
        val candidates = listOf(
            "x-ratelimit-remaining-requests" to "Requests remaining",
            "x-ratelimit-remaining" to "Window remaining",
            "ratelimit-remaining" to "Window remaining",
            "x-requests-remaining" to "Quota remaining"
        )
        for ((headerName, label) in candidates) {
            val value = headers[headerName]?.trim()?.toIntOrNull()
            if (value != null && value >= 0) return value to label
        }
        return null to null
    }

    /** Strips secrets if any raw string ever happens to be echoed by an upstream service. */
    fun sanitize(text: String?, secret: String?): String {
        if (text.isNullOrBlank()) return ""
        var out = text
        if (!secret.isNullOrBlank() && secret.length >= 4) {
            out = out.replace(secret, "[REDACTED]")
        }
        return out.replace(Regex("api_token=[^&\\s]+"), "api_token=[REDACTED]")
            .replace(Regex("Bearer\\s+[A-Za-z0-9_\\-\\.]+"), "Bearer [REDACTED]")
            .take(240)
    }
}
