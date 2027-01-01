package com.example.data.remote

import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTestResult
import com.example.data.model.FixtureItem
import com.example.data.model.LeagueSummary
import com.example.data.model.MatchPrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Production HTTPS backend proxy client.
 *
 * Strictly rejects http://, localhost, 127.0.0.1, 10.0.2.2, and private IP hosts so a production
 * APK can never accidentally call a developer preview or local loopback address.
 *
 * Includes bounded automatic retry with backoff for transient cold-start responses (HTTP 502/503/504)
 * and brief Wi-Fi/connection resets.
 */
class GoscoraBackendClient(
    private val sportStatsParser: SportStatsApiClient = SportStatsApiClient()
) {

    companion object {
        const val DEFAULT_PRODUCTION_BACKEND_URL = "https://goscora.onrender.com"
        private const val SOURCE_NAME = "Goscora Backend"
        private const val USER_AGENT = "GoscoraAndroid/1.0"
        private const val MAX_TRANSIENT_RETRIES = 2
        private const val RETRY_BASE_DELAY_MS = 1_500L
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        private val BLOCKED_HOSTS = setOf("localhost", "127.0.0.1", "0.0.0.0", "10.0.2.2", "::1")

        /**
         * Validates and normalizes a production backend base URL.
         * Returns the normalized HTTPS URL without trailing slash, or null with a clear error message.
         */
        fun validateHttpsBackendUrl(raw: String): Pair<String?, String?> {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return null to "Please enter a backend HTTPS URL."
            if (!trimmed.startsWith("https://", ignoreCase = true)) {
                return null to "Backend URL must use HTTPS (not HTTP)."
            }
            val parsed = trimmed.toHttpUrlOrNull()
                ?: return null to "Backend URL format is invalid."
            val host = parsed.host.lowercase(Locale.ROOT)
            if (host in BLOCKED_HOSTS || host.endsWith(".local")) {
                return null to "Localhost or preview loopback addresses are not allowed in production builds."
            }
            if (isPrivateIpv4(host)) {
                return null to "Private LAN IP addresses cannot be used as a public production backend."
            }
            return trimmed to null
        }

        private fun isPrivateIpv4(host: String): Boolean {
            val parts = host.split(".")
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b) = octets[0] to octets[1]
            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254)
        }
    }

    data class BackendFetchOutcome<T>(
        val data: T,
        val state: ConnectionState,
        val errorMessage: String? = null
    )

    private data class RawHttpOutcome(
        val code: Int,
        val body: String,
        val exception: Throwable? = null
    )

    private suspend fun executeWithRetry(request: Request, label: String): RawHttpOutcome {
        var lastOutcome = RawHttpOutcome(0, "")
        for (attempt in 0..MAX_TRANSIENT_RETRIES) {
            try {
                HttpClientProvider.client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    HttpClientProvider.debugLog("Backend", "${request.method} $label -> HTTP ${resp.code} (${body.length} bytes, attempt ${attempt + 1})")
                    lastOutcome = RawHttpOutcome(resp.code, body)
                    if (resp.isSuccessful || !HttpClientProvider.isRetryableHttpCode(resp.code) || attempt == MAX_TRANSIENT_RETRIES) {
                        return lastOutcome
                    }
                }
            } catch (e: Exception) {
                HttpClientProvider.debugLog("Backend", "${request.method} $label failed: ${e.javaClass.simpleName} (attempt ${attempt + 1})")
                lastOutcome = RawHttpOutcome(0, "", e)
                if (!HttpClientProvider.isRetryableException(e) || attempt == MAX_TRANSIENT_RETRIES) {
                    return lastOutcome
                }
            }
            delay(RETRY_BASE_DELAY_MS * (attempt + 1))
        }
        return lastOutcome
    }

    suspend fun testHealth(baseUrl: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        val (cleanUrl, err) = validateHttpsBackendUrl(baseUrl)
        if (cleanUrl == null) {
            return@withContext ConnectionTestResult(ConnectionState.ERROR, err ?: "Invalid backend URL.")
        }
        val req = Request.Builder()
            .url("$cleanUrl/health")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val outcome = executeWithRetry(req, "/health")
        if (outcome.exception != null) {
            val (state, msg) = HttpClientProvider.classifyException(outcome.exception, SOURCE_NAME)
            return@withContext ConnectionTestResult(state, msg)
        }
        if (outcome.code !in 200..299) {
            val (state, msg) = HttpClientProvider.classifyHttpCode(outcome.code, SOURCE_NAME, outcome.body)
            return@withContext ConnectionTestResult(state, msg)
        }
        val summary = runCatching {
            val obj = JSONObject(outcome.body)
            val prov = obj.optJSONObject("providersConfigured")
            if (prov != null) {
                val active = buildList {
                    if (prov.optBoolean("sportStatsApi")) add("SportStatsAPI")
                    if (prov.optBoolean("sportmonks")) add("Sportmonks")
                    if (prov.optBoolean("groqAi")) add("Groq AI")
                }
                if (active.isEmpty()) {
                    "Backend online, but no provider keys are set on the server yet."
                } else {
                    "Connected ($cleanUrl). Ready: ${active.joinToString(", ")}."
                }
            } else {
                "Connected to production backend ($cleanUrl)."
            }
        }.getOrDefault("Connected to production backend ($cleanUrl).")
        ConnectionTestResult(ConnectionState.CONNECTED, summary)
    }

    suspend fun fetchLeagues(baseUrl: String): BackendFetchOutcome<List<LeagueSummary>> = withContext(Dispatchers.IO) {
        val (cleanUrl, err) = validateHttpsBackendUrl(baseUrl)
        if (cleanUrl == null) {
            return@withContext BackendFetchOutcome(emptyList(), ConnectionState.ERROR, err)
        }
        val req = Request.Builder()
            .url("$cleanUrl/leagues")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val outcome = executeWithRetry(req, "/leagues")
        if (outcome.exception != null) {
            val (state, msg) = HttpClientProvider.classifyException(outcome.exception, SOURCE_NAME)
            return@withContext BackendFetchOutcome(emptyList(), state, msg)
        }
        if (outcome.code !in 200..299) {
            val (state, msg) = HttpClientProvider.classifyHttpCode(outcome.code, SOURCE_NAME, outcome.body)
            return@withContext BackendFetchOutcome(emptyList(), state, msg)
        }
        val leagues = runCatching {
            val root = JSONObject(outcome.body)
            val arr = root.optJSONArray("data") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        LeagueSummary(
                            id = id,
                            name = obj.optString("name").ifBlank { "League $id" },
                            country = obj.optString("country").ifBlank { "International" },
                            provider = obj.optString("provider").ifBlank { SOURCE_NAME }
                        )
                    )
                }
            }
        }.getOrElse {
            return@withContext BackendFetchOutcome(emptyList(), ConnectionState.ERROR, "Backend returned an unreadable leagues payload.")
        }
        BackendFetchOutcome(leagues, ConnectionState.CONNECTED)
    }

    suspend fun fetchFixturesByDate(
        baseUrl: String,
        dateIso: String
    ): BackendFetchOutcome<List<FixtureItem>> = withContext(Dispatchers.IO) {
        val (cleanUrl, err) = validateHttpsBackendUrl(baseUrl)
        if (cleanUrl == null) {
            return@withContext BackendFetchOutcome(emptyList(), ConnectionState.ERROR, err)
        }
        val url = "$cleanUrl/fixtures".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("date", dateIso)
            ?.build()
            ?: return@withContext BackendFetchOutcome(emptyList(), ConnectionState.ERROR, "Invalid backend fixtures URL.")

        executeFixturesGet(url.toString(), dateIso, "/fixtures")
    }

    suspend fun fetchLiveMatches(
        baseUrl: String,
        todayIso: String
    ): BackendFetchOutcome<List<FixtureItem>> = withContext(Dispatchers.IO) {
        val (cleanUrl, err) = validateHttpsBackendUrl(baseUrl)
        if (cleanUrl == null) {
            return@withContext BackendFetchOutcome(emptyList(), ConnectionState.ERROR, err)
        }
        executeFixturesGet("$cleanUrl/livescores", todayIso, "/livescores")
    }

    private suspend fun executeFixturesGet(
        url: String,
        fallbackDateIso: String,
        pathLabel: String
    ): BackendFetchOutcome<List<FixtureItem>> {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val outcome = executeWithRetry(req, pathLabel)
        if (outcome.exception != null) {
            val (state, msg) = HttpClientProvider.classifyException(outcome.exception, SOURCE_NAME)
            return BackendFetchOutcome(emptyList(), state, msg)
        }
        if (outcome.code !in 200..299) {
            val (state, msg) = HttpClientProvider.classifyHttpCode(outcome.code, SOURCE_NAME, outcome.body)
            return BackendFetchOutcome(emptyList(), state, msg)
        }
        val parsed = runCatching {
            sportStatsParser.parseNormalizedFixturesJson(outcome.body, fallbackDateIso, SOURCE_NAME)
        }.getOrElse { e ->
            HttpClientProvider.debugLog("Backend", "JSON parse error on $pathLabel: ${e.message}")
            return BackendFetchOutcome(
                emptyList(),
                ConnectionState.ERROR,
                "Backend returned an unreadable fixtures payload."
            )
        }
        HttpClientProvider.debugLog("Backend", "GET $pathLabel parsed ${parsed.size} fixtures")
        return BackendFetchOutcome(parsed, ConnectionState.CONNECTED)
    }

    suspend fun analyzeMatch(
        baseUrl: String,
        fixture: FixtureItem,
        prediction: MatchPrediction
    ): Result<GroqAiClient.AiAnalysisResult> = withContext(Dispatchers.IO) {
        val (cleanUrl, err) = validateHttpsBackendUrl(baseUrl)
        if (cleanUrl == null) {
            return@withContext Result.failure(IllegalStateException(err ?: "Invalid backend URL."))
        }
        val payload = JSONObject().apply {
            put("fixtureId", fixture.stableId)
            put("homeTeam", fixture.homeTeam)
            put("awayTeam", fixture.awayTeam)
            put("competition", fixture.competition)
            put("country", fixture.country)
            put("dateIso", fixture.dateIso)
            put("homeXg", prediction.homeXg)
            put("awayXg", prediction.awayXg)
            put("homeWinProb", prediction.homeWinProb)
            put("drawProb", prediction.drawProb)
            put("awayWinProb", prediction.awayWinProb)
            put("over25Prob", prediction.over25Prob)
            put("under25Prob", prediction.under25Prob)
            put("bttsYesProb", prediction.bttsYesProb)
            put("bttsNoProb", prediction.bttsNoProb)
            put("dc1XProb", prediction.dc1XProb)
            put("dcX2Prob", prediction.dcX2Prob)
            put("dc12Prob", prediction.dc12Prob)
            put("confidence", prediction.confidence.label)
            put("dataCompletenessPct", prediction.dataCompletenessPct)
        }
        val req = Request.Builder()
            .url("$cleanUrl/predictions/analyze")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        val outcome = executeWithRetry(req, "/predictions/analyze")
        if (outcome.exception != null) {
            val (_, msg) = HttpClientProvider.classifyException(outcome.exception, SOURCE_NAME)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (outcome.code !in 200..299) {
            val (_, msg) = HttpClientProvider.classifyHttpCode(outcome.code, SOURCE_NAME, outcome.body)
            return@withContext Result.failure(IllegalStateException(msg))
        }
        runCatching {
            val json = JSONObject(outcome.body)
            val data = json.optJSONObject("data") ?: json
            val factorsArr = data.optJSONArray("keyFactors") ?: JSONArray()
            val factors = mutableListOf<String>()
            for (i in 0 until minOf(factorsArr.length(), 5)) {
                val f = factorsArr.optString(i).trim()
                if (f.isNotBlank()) factors.add(f)
            }
            GroqAiClient.AiAnalysisResult(
                summary = data.optString("summary").ifBlank { prediction.statsReasons },
                matchWinnerReason = data.optString("matchWinnerReason"),
                goalsReason = data.optString("goalsReason"),
                bttsReason = data.optString("bttsReason"),
                doubleChanceReason = data.optString("doubleChanceReason"),
                keyFactors = factors,
                upsetRisk = data.optString("upsetRisk"),
                model = data.optString("model").ifBlank { GroqAiClient.MODEL }
            )
        }.onFailure {
            HttpClientProvider.debugLog("Backend", "POST /predictions/analyze parse error: ${it.javaClass.simpleName}")
        }
    }
}
