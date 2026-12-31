package com.example.data.remote

import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTestResult
import com.example.data.model.FixtureItem
import com.example.data.model.MatchPrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Groq AI inference client using the exact configured endpoint and model:
 * Endpoint: https://api.groq.com/openai/v1/chat/completions
 * Model: openai/gpt-oss-120b
 *
 * Strictly analytical role: interprets pre-calculated Poisson probabilities and real supplied
 * match stats. Never fabricates fixtures, never receives API keys, and never overrides math.
 */
class GroqAiClient {

    companion object {
        const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        const val MODEL = "openai/gpt-oss-120b"
        private const val SOURCE_NAME = "Groq AI"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    data class AiAnalysisResult(
        val summary: String,
        val matchWinnerReason: String,
        val goalsReason: String,
        val bttsReason: String,
        val doubleChanceReason: String,
        val keyFactors: List<String>,
        val upsetRisk: String,
        val model: String = MODEL
    )

    suspend fun testConnection(apiKey: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext ConnectionTestResult(
                ConnectionState.INVALID_KEY,
                "Please enter your Groq API key."
            )
        }
        try {
            val payload = JSONObject().apply {
                put("model", MODEL)
                put("temperature", 0.1)
                put("max_completion_tokens", 32)
                put("reasoning_effort", "low")
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "Reply with a single JSON object {\"status\":\"ok\"}.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", "Verify connectivity.")
                    })
                })
                put("response_format", JSONObject().put("type", "json_object"))
            }

            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $cleanKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()

            HttpClientProvider.client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                HttpClientProvider.debugLog(SOURCE_NAME, "POST /chat/completions (test) -> HTTP ${resp.code}")
                val (remaining, qLabel) = HttpClientProvider.extractRemainingQuota(resp.headers)
                if (!resp.isSuccessful) {
                    val (state, msg) = HttpClientProvider.classifyHttpCode(resp.code, SOURCE_NAME, body)
                    val rateNote = resp.header("Retry-After")?.let { "Retry after ${it}s" }
                        ?: remaining?.let { "${qLabel ?: "Remaining"}: $it" }
                    val modelHint = if (resp.code == 404 || body.contains("model", ignoreCase = true) && body.contains("not found", true)) {
                        ConnectionState.PLAN_RESTRICTION to "Model $MODEL is unavailable on your Groq account. Confirm before switching models."
                    } else state to msg
                    return@withContext ConnectionTestResult(modelHint.first, modelHint.second, rateNote)
                }
                val root = runCatching { JSONObject(body) }.getOrNull()
                val returnedModel = root?.optString("model")?.takeIf { it.isNotBlank() } ?: MODEL
                val content = root
                    ?.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                if (content.isNullOrBlank()) {
                    return@withContext ConnectionTestResult(
                        ConnectionState.ERROR,
                        "Groq responded without a valid message payload."
                    )
                }
                val rateNote = remaining?.let { "${qLabel ?: "Remaining"}: $it" }
                ConnectionTestResult(
                    ConnectionState.CONNECTED,
                    "Connected successfully. Verified model: $returnedModel.",
                    rateNote
                )
            }
        } catch (e: Exception) {
            val (state, msg) = HttpClientProvider.classifyException(e, SOURCE_NAME)
            ConnectionTestResult(state, msg)
        }
    }

    suspend fun analyzeMatch(
        apiKey: String,
        fixture: FixtureItem,
        prediction: MatchPrediction
    ): Result<AiAnalysisResult> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Groq API key not configured."))
        }
        try {
            val userPrompt = buildStructuredPrompt(fixture, prediction)
            val payload = JSONObject().apply {
                put("model", MODEL)
                put("temperature", 0.3)
                put("max_completion_tokens", 700)
                put("reasoning_effort", "low")
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put(
                            "role",
                            "system"
                        )
                        put(
                            "content",
                            """You are Goscora's football analytics interpreter.
Analyze ONLY the supplied verified fixture data and pre-calculated Poisson probabilities.
STRICT RULES:
1. NEVER invent fixtures, injuries, lineups, weather, or missing statistics.
2. NEVER contradict or overwrite the supplied probability percentages.
3. Explicitly acknowledge uncertainty when data completeness is low.
4. Return pure analytical language — never encourage gambling or wagering.
5. Output ONLY a valid JSON object matching these exact keys:
{
  "summary": "2-3 sentence overview grounded in the supplied metrics",
  "matchWinnerReason": "1-2 sentences explaining the 1X2 probabilities",
  "goalsReason": "1-2 sentences explaining Over/Under 0.5–3.5 expectations",
  "bttsReason": "1-2 sentences explaining BTTS Yes vs No probabilities",
  "doubleChanceReason": "1-2 sentences explaining 1X, X2, 12 coverage",
  "keyFactors": ["short factor 1", "short factor 2", "short factor 3"],
  "upsetRisk": "1-2 sentences highlighting uncertainty and possible upset paths"
}"""
                        )
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                })
                put("response_format", JSONObject().put("type", "json_object"))
            }

            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $cleanKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()

            HttpClientProvider.client.newCall(req).execute().use { resp ->
                HttpClientProvider.debugLog(SOURCE_NAME, "POST /chat/completions (analyze) -> HTTP ${resp.code}")
                if (!resp.isSuccessful) {
                    val (_, msg) = HttpClientProvider.classifyHttpCode(resp.code, SOURCE_NAME)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val raw = resp.body?.string().orEmpty()
                val content = JSONObject(raw)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    ?: return@withContext Result.failure(IllegalStateException("Empty AI response."))

                val json = parseJsonContent(content)
                    ?: return@withContext Result.failure(IllegalStateException("Invalid structured JSON from Groq."))

                val factorsArray = json.optJSONArray("keyFactors")
                val factors = mutableListOf<String>()
                if (factorsArray != null) {
                    for (i in 0 until minOf(factorsArray.length(), 5)) {
                        val f = factorsArray.optString(i).trim()
                        if (f.isNotBlank()) factors.add(f)
                    }
                }

                Result.success(
                    AiAnalysisResult(
                        summary = json.optString("summary").ifBlank { prediction.statsReasons },
                        matchWinnerReason = json.optString("matchWinnerReason")
                            .ifBlank { "1X2 probabilities reflect expected goals of ${fmt(prediction.homeXg)} vs ${fmt(prediction.awayXg)}." },
                        goalsReason = json.optString("goalsReason")
                            .ifBlank { "Combined expected goals of ${fmt(prediction.homeXg + prediction.awayXg)} shape the Over/Under distribution." },
                        bttsReason = json.optString("bttsReason")
                            .ifBlank { "BTTS Yes stands at ${prediction.bttsYesProb}% vs No at ${prediction.bttsNoProb}%." },
                        doubleChanceReason = json.optString("doubleChanceReason")
                            .ifBlank { "Double Chance sums are derived directly from the 1X2 model." },
                        keyFactors = factors,
                        upsetRisk = json.optString("upsetRisk")
                            .ifBlank { "Football outcomes carry variance; treat probabilities as estimates, not certainties." },
                        model = MODEL
                    )
                )
            }
        } catch (e: Exception) {
            val (_, msg) = HttpClientProvider.classifyException(e, SOURCE_NAME)
            Result.failure(IllegalStateException(msg))
        }
    }

    private fun parseJsonContent(content: String): JSONObject? {
        runCatching { return JSONObject(content) }
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start >= 0 && end > start) {
            runCatching { return JSONObject(content.substring(start, end + 1)) }
        }
        return null
    }

    private fun buildStructuredPrompt(fixture: FixtureItem, pred: MatchPrediction): String {
        val sb = StringBuilder()
        sb.appendLine("MATCH: ${fixture.homeTeam} (Home) vs ${fixture.awayTeam} (Away)")
        sb.appendLine("COMPETITION: ${fixture.competition} (${fixture.country})")
        sb.appendLine("DATE (UTC): ${fixture.dateIso} | STATUS: ${fixture.status.label}")
        sb.appendLine("DATA SOURCES: ${fixture.dataSources.joinToString(", ").ifBlank { "Connected provider" }}")
        sb.appendLine("AVAILABLE STATISTICS:")
        sb.appendLine("- Home recent form: ${fixture.homeForm ?: "unavailable"}")
        sb.appendLine("- Away recent form: ${fixture.awayForm ?: "unavailable"}")
        sb.appendLine("- Home league position: ${fixture.homeStandingPos?.toString() ?: "unavailable"}")
        sb.appendLine("- Away league position: ${fixture.awayStandingPos?.toString() ?: "unavailable"}")
        sb.appendLine("- Home avg goals for/against: ${fixture.homeGoalsForAvg?.let(::fmt) ?: "n/a"} / ${fixture.homeGoalsAgainstAvg?.let(::fmt) ?: "n/a"}")
        sb.appendLine("- Away avg goals for/against: ${fixture.awayGoalsForAvg?.let(::fmt) ?: "n/a"} / ${fixture.awayGoalsAgainstAvg?.let(::fmt) ?: "n/a"}")
        sb.appendLine("- Head-to-head: ${fixture.h2hSummary ?: "unavailable"}")
        sb.appendLine("- Live/match stats: ${fixture.statisticsSummary ?: "unavailable"}")
        sb.appendLine()
        sb.appendLine("PRE-CALCULATED POISSON MODEL (DO NOT MODIFY):")
        sb.appendLine("- Expected goals (xG): ${fixture.homeTeam} ${fmt(pred.homeXg)} vs ${fixture.awayTeam} ${fmt(pred.awayXg)}")
        sb.appendLine("- 1X2: Home ${pred.homeWinProb}% | Draw ${pred.drawProb}% | Away ${pred.awayWinProb}%")
        sb.appendLine("- Over/Under: O0.5 ${pred.over05Prob}%, O1.5 ${pred.over15Prob}% / U1.5 ${pred.under15Prob}%, O2.5 ${pred.over25Prob}% / U2.5 ${pred.under25Prob}%, O3.5 ${pred.over35Prob}% / U3.5 ${pred.under35Prob}%")
        sb.appendLine("- BTTS: Yes ${pred.bttsYesProb}% | No ${pred.bttsNoProb}%")
        sb.appendLine("- Double Chance: 1X ${pred.dc1XProb}% | X2 ${pred.dcX2Prob}% | 12 ${pred.dc12Prob}%")
        sb.appendLine("- Model Confidence: ${pred.confidence.label} (${pred.dataCompletenessPct}% data completeness)")
        sb.appendLine("- Model Limitations: ${pred.modelLimitations}")
        return sb.toString()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
