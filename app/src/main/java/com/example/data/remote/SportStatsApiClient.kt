package com.example.data.remote

import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTestResult
import com.example.data.model.FixtureItem
import com.example.data.model.LeagueSummary
import com.example.data.model.MatchStatus
import com.example.data.model.SquadMemberEntry
import com.example.data.model.TopScorerEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * SportStatsAPI integration client (https://api.sportstatsapi.com/api/v1).
 * Uses `Authorization: Bearer YOUR_API_KEY`.
 *
 * Implements all 6 documented football endpoints:
 * 1. GET /soccer/leagues
 * 2. GET /soccer/matches (date, league, team filters)
 * 3. GET /soccer/matches/live
 * 4. GET /soccer/leagues/{id}/standings
 * 5. GET /soccer/leagues/{id}/top-scorers
 * 6. GET /soccer/teams/{id}/squad
 */
class SportStatsApiClient {

    companion object {
        private const val BASE_URL = "https://api.sportstatsapi.com/api/v1"
        private const val SOURCE_NAME = "SportStatsAPI"

        fun buildStableId(dateIso: String, home: String, away: String): String {
            fun norm(s: String): String = s.lowercase(Locale.ROOT)
                .replace(Regex("\\b(fc|cf|sc|ac|afc|club|united|city)\\b"), "")
                .replace(Regex("[^a-z0-9]"), "")
                .ifBlank { s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "") }
            return "${dateIso.take(10)}_${norm(home)}_vs_${norm(away)}"
        }
    }

    data class FetchOutcome<T>(
        val data: T,
        val state: ConnectionState = ConnectionState.CONNECTED,
        val errorMessage: String? = null,
        val retryAfterSeconds: Long? = null,
        val remainingQuota: Int? = null,
        val quotaLabel: String? = null
    )

    /** Verifies authentication against GET /soccer/leagues and checks /soccer/matches/live availability. */
    suspend fun testConnection(apiKey: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext ConnectionTestResult(
                ConnectionState.INVALID_KEY,
                "Please enter your SportStatsAPI API key."
            )
        }
        val leaguesOutcome = fetchLeagues(cleanKey)
        if (leaguesOutcome.state != ConnectionState.CONNECTED) {
            val rateNote = leaguesOutcome.retryAfterSeconds?.let { "Retry after ${it}s" }
            return@withContext ConnectionTestResult(
                leaguesOutcome.state,
                leaguesOutcome.errorMessage ?: "Unable to verify SportStatsAPI key.",
                rateNote
            )
        }
        val liveOutcome = fetchLiveMatches(cleanKey)
        val liveNote = when (liveOutcome.state) {
            ConnectionState.CONNECTED -> "Live feed OK (${liveOutcome.data.size} live)."
            ConnectionState.PLAN_RESTRICTION -> "Live feed restricted on current plan."
            else -> "Live probe: ${liveOutcome.state.label}."
        }
        val quotaNote = leaguesOutcome.remainingQuota?.let { "${leaguesOutcome.quotaLabel ?: "Remaining"}: $it" }
        ConnectionTestResult(
            ConnectionState.CONNECTED,
            "Connected successfully (${leaguesOutcome.data.size} competitions returned). $liveNote",
            quotaNote
        )
    }

    /** 1. GET /soccer/leagues */
    suspend fun fetchLeagues(apiKey: String): FetchOutcome<List<LeagueSummary>> =
        executeGet(apiKey, "$BASE_URL/soccer/leagues") { body ->
            val arr = extractArray(body, listOf("data", "leagues")) ?: return@executeGet emptyList()
            val list = mutableListOf<LeagueSummary>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("code") }.takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").ifBlank { "League $id" }
                val country = obj.optString("country").ifBlank {
                    obj.optJSONObject("country")?.optString("name").orEmpty()
                }.ifBlank { "International" }
                list.add(LeagueSummary(id = id, name = name, country = country, provider = SOURCE_NAME))
            }
            list
        }

    /** 2. GET /soccer/matches with optional date, league, and team filters. */
    suspend fun fetchMatches(
        apiKey: String,
        dateIso: String? = null,
        leagueId: String? = null,
        teamId: String? = null
    ): FetchOutcome<List<FixtureItem>> {
        val builder = "$BASE_URL/soccer/matches".toHttpUrl().newBuilder()
        if (!dateIso.isNullOrBlank()) builder.addQueryParameter("date", dateIso)
        if (!leagueId.isNullOrBlank()) builder.addQueryParameter("league", leagueId)
        if (!teamId.isNullOrBlank()) builder.addQueryParameter("team", teamId)
        val fallbackDate = dateIso ?: todayUtc()
        return executeGet(apiKey, builder.build().toString()) { body ->
            parseFixtures(body, fallbackDate)
        }
    }

    /** 3. GET /soccer/matches/live */
    suspend fun fetchLiveMatches(apiKey: String): FetchOutcome<List<FixtureItem>> =
        executeGet(apiKey, "$BASE_URL/soccer/matches/live") { body ->
            parseFixtures(body, todayUtc())
        }

    /** 4. GET /soccer/leagues/{id}/standings */
    suspend fun fetchLeagueStandings(
        apiKey: String,
        leagueId: String
    ): FetchOutcome<Map<String, Int>> =
        executeGet(apiKey, "$BASE_URL/soccer/leagues/$leagueId/standings") { body ->
            val arr = extractArray(body, listOf("table", "standings", "data")) ?: return@executeGet emptyMap()
            val map = mutableMapOf<String, Int>()
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val teamName = row.optString("team").ifBlank {
                    row.optJSONObject("team")?.optString("name").orEmpty()
                }.trim()
                val pos = row.optInt("position", row.optInt("rank", 0))
                if (teamName.isNotBlank() && pos > 0) map[teamName.lowercase(Locale.ROOT)] = pos
            }
            map
        }

    /** 5. GET /soccer/leagues/{id}/top-scorers */
    suspend fun fetchTopScorers(
        apiKey: String,
        leagueId: String
    ): FetchOutcome<List<TopScorerEntry>> =
        executeGet(apiKey, "$BASE_URL/soccer/leagues/$leagueId/top-scorers") { body ->
            val arr = extractArray(body, listOf("data", "top_scorers", "scorers")) ?: return@executeGet emptyList()
            val list = mutableListOf<TopScorerEntry>()
            for (i in 0 until minOf(arr.length(), 15)) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("player").ifBlank { obj.optString("name") }.ifBlank { continue }
                val team = obj.optString("team").ifBlank {
                    obj.optJSONObject("team")?.optString("name").orEmpty()
                }
                val goals = obj.optInt("goals", obj.optInt("scored", 0))
                val assists = if (obj.has("assists") && !obj.isNull("assists")) obj.optInt("assists") else null
                list.add(TopScorerEntry(name, team, goals, assists))
            }
            list
        }

    /** 6. GET /soccer/teams/{id}/squad */
    suspend fun fetchTeamSquad(
        apiKey: String,
        teamId: String
    ): FetchOutcome<List<SquadMemberEntry>> =
        executeGet(apiKey, "$BASE_URL/soccer/teams/$teamId/squad") { body ->
            val arr = extractArray(body, listOf("squad", "players", "data")) ?: return@executeGet emptyList()
            val list = mutableListOf<SquadMemberEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").ifBlank { obj.optString("player_name") }.ifBlank { continue }
                val pos = obj.optString("position").ifBlank { "Player" }
                val nat = obj.optString("nationality").takeIf { it.isNotBlank() && it != "null" }
                list.add(SquadMemberEntry(name, pos, nat))
            }
            list
        }

    private suspend fun <T> executeGet(
        apiKey: String,
        url: String,
        parser: (String) -> T
    ): FetchOutcome<T> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            @Suppress("UNCHECKED_CAST")
            return@withContext FetchOutcome(
                data = parser(""),
                state = ConnectionState.NOT_CONFIGURED,
                errorMessage = "SportStatsAPI key not configured."
            )
        }
        try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $cleanKey")
                .header("Accept", "application/json")
                .get()
                .build()

            HttpClientProvider.client.newCall(request).execute().use { response ->
                val pathOnly = url.substringBefore("?").substringAfter(BASE_URL, url)
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                val (remaining, qLabel) = HttpClientProvider.extractRemainingQuota(response.headers)
                val body = response.body?.string().orEmpty()
                HttpClientProvider.debugLog(SOURCE_NAME, "GET $pathOnly -> HTTP ${response.code} (${body.length} bytes)")
                if (!response.isSuccessful) {
                    val (state, msg) = HttpClientProvider.classifyHttpCode(response.code, SOURCE_NAME, body)
                    return@withContext FetchOutcome(
                        data = parser(""),
                        state = state,
                        errorMessage = msg,
                        retryAfterSeconds = retryAfter,
                        remainingQuota = remaining,
                        quotaLabel = qLabel
                    )
                }
                val parsed = runCatching { parser(body) }.getOrElse { e ->
                    HttpClientProvider.debugLog(SOURCE_NAME, "Parse error on $pathOnly: ${e.javaClass.simpleName}: ${e.message}")
                    return@withContext FetchOutcome(
                        data = parser(""),
                        state = ConnectionState.ERROR,
                        errorMessage = "Unexpected JSON structure returned by SportStatsAPI.",
                        remainingQuota = remaining,
                        quotaLabel = qLabel
                    )
                }
                FetchOutcome(
                    data = parsed,
                    state = ConnectionState.CONNECTED,
                    remainingQuota = remaining,
                    quotaLabel = qLabel
                )
            }
        } catch (e: Exception) {
            HttpClientProvider.debugLog(SOURCE_NAME, "Request exception: ${e.javaClass.simpleName}: ${e.message}")
            val (state, msg) = HttpClientProvider.classifyException(e, SOURCE_NAME)
            FetchOutcome(
                data = parser(""),
                state = state,
                errorMessage = msg
            )
        }
    }

    private fun extractArray(raw: String, keys: List<String>): JSONArray? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    for (k in keys) {
                        val arr = obj.optJSONArray(k)
                        if (arr != null) return@runCatching arr
                    }
                    // Support nested response envelopes (e.g. {"data":{"matches":[...]}})
                    val nested = obj.optJSONObject("data") ?: obj.optJSONObject("response")
                    if (nested != null) {
                        for (k in keys) {
                            val arr = nested.optJSONArray(k)
                            if (arr != null) return@runCatching arr
                        }
                    }
                    null
                }
                else -> null
            }
        }.getOrNull()
    }

    /** Public reusable parser for normalized fixture payloads from SportStatsAPI or a Goscora backend proxy. */
    fun parseNormalizedFixturesJson(
        raw: String,
        fallbackDateIso: String,
        sourceLabel: String = SOURCE_NAME
    ): List<FixtureItem> = parseFixtures(raw, fallbackDateIso, sourceLabel)

    private fun parseFixtures(
        raw: String,
        fallbackDateIso: String,
        sourceLabel: String = SOURCE_NAME
    ): List<FixtureItem> {
        val array = extractArray(raw, listOf("data", "matches", "fixtures", "results", "response", "items")) ?: return emptyList()
        val now = System.currentTimeMillis()
        val list = mutableListOf<FixtureItem>()

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val homeObj = obj.optJSONObject("home_team") ?: obj.optJSONObject("home")
            val awayObj = obj.optJSONObject("away_team") ?: obj.optJSONObject("away")
            val homeName = homeObj?.optString("display_name")?.takeIf { it.isNotBlank() }
                ?: homeObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: obj.optString("home_team_name").takeIf { it.isNotBlank() }
                ?: continue
            val awayName = awayObj?.optString("display_name")?.takeIf { it.isNotBlank() }
                ?: awayObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: obj.optString("away_team_name").takeIf { it.isNotBlank() }
                ?: continue

            val rawId = obj.optString("id").takeIf { it.isNotBlank() } ?: "${homeName}_${awayName}_$fallbackDateIso"
            val leagueObj = obj.optJSONObject("league") ?: obj.optJSONObject("competition")
            val rawCompetition = leagueObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: obj.optString("league_name").takeIf { it.isNotBlank() }
                ?: obj.optString("competition_name").takeIf { it.isNotBlank() }
                ?: "Football Competition"
            val compCode = leagueObj?.optString("id")?.takeIf { it.isNotBlank() }
                ?: leagueObj?.optString("code")?.takeIf { it.isNotBlank() }
                ?: obj.optString("league_code").takeIf { it.isNotBlank() }
            val rawCountry = leagueObj?.optString("country")?.takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("country")?.optString("name")?.takeIf { it.isNotBlank() }
                ?: obj.optString("country").takeIf { it.isNotBlank() }
                ?: "International"
            val (country, competition) = normalizeCountryAndCompetition(rawCountry, rawCompetition)

            val dateStr = obj.optString("utc_date").takeIf { it.isNotBlank() }
                ?: obj.optString("start_date").takeIf { it.isNotBlank() }
                ?: fallbackDateIso
            val timeStr = obj.optString("start_time").takeIf { it.isNotBlank() }
            val kickoffMs = parseKickoffMs(dateStr, timeStr)
            val dateIso = dateStr.take(10).ifBlank { fallbackDateIso }

            val homeScore = parseOptionalInt(homeObj, "score") ?: parseScorePart(obj.optString("full_time_score"), 0)
            val awayScore = parseOptionalInt(awayObj, "score") ?: parseScorePart(obj.optString("full_time_score"), 1)

            val statusRaw = (obj.optString("status").ifBlank { obj.optString("state") }).uppercase(Locale.ROOT)
            val status = mapStatus(statusRaw)
            val minute = obj.optString("minute").takeIf { it.isNotBlank() && it != "null" }?.let { "$it'" }
                ?: obj.optString("match_time").takeIf { it.isNotBlank() && it != "null" }

            val statsSummary = buildStatsSummary(obj)
            val stableId = buildStableId(dateIso, homeName, awayName)

            list.add(
                FixtureItem(
                    stableId = stableId,
                    sportStatsId = rawId,
                    homeTeam = homeName,
                    awayTeam = awayName,
                    homeLogoUrl = homeObj?.optString("logo")?.takeIf { it.startsWith("https://") }
                        ?: homeObj?.optString("image_path")?.takeIf { it.startsWith("https://") },
                    awayLogoUrl = awayObj?.optString("logo")?.takeIf { it.startsWith("https://") }
                        ?: awayObj?.optString("image_path")?.takeIf { it.startsWith("https://") },
                    homeScore = homeScore,
                    awayScore = awayScore,
                    halfTimeScore = cleanHalfTimeScore(obj.optString("half_time_score")),
                    competition = competition,
                    competitionCode = compCode,
                    country = country,
                    dateIso = dateIso,
                    kickoffEpochMs = kickoffMs,
                    status = status,
                    minuteLabel = minute,
                    venue = obj.optString("venue").takeIf { it.isNotBlank() && it != "null" },
                    statisticsSummary = statsSummary,
                    dataSources = listOf(sourceLabel),
                    lastSyncedAtMs = now,
                    isFromCache = false
                )
            )
        }
        return list
    }

    private fun parseOptionalInt(obj: JSONObject?, key: String): Int? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        return runCatching {
            val raw = obj.get(key)
            when (raw) {
                is Number -> raw.toInt()
                is String -> raw.trim().toIntOrNull()
                else -> null
            }
        }.getOrNull()
    }

    private fun parseScorePart(scoreStr: String?, index: Int): Int? {
        if (scoreStr.isNullOrBlank() || scoreStr == "null") return null
        val parts = scoreStr.split("-", ":").map { it.trim().toIntOrNull() }
        return parts.getOrNull(index)
    }

    private fun buildStatsSummary(obj: JSONObject): String? {
        val parts = mutableListOf<String>()
        val attendance = obj.optInt("attendance", 0)
        if (attendance > 0) parts.add("Attendance: $attendance")
        val events = obj.optJSONArray("events")
        if (events != null && events.length() > 0) parts.add("${events.length()} match events")
        val goals = obj.optJSONArray("goals")
        if (goals != null && goals.length() > 0) parts.add("${goals.length()} goals logged")
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    }

    private fun mapStatus(raw: String): MatchStatus = when {
        raw.contains("LIVE") || raw.contains("INPLAY") || raw.contains("1H") || raw.contains("2H") || raw.contains("ET") -> MatchStatus.LIVE
        raw == "HT" || raw.contains("HALF") -> MatchStatus.HALF_TIME
        raw.contains("FT") || raw.contains("FINISH") || raw.contains("COMPLET") || raw.contains("ENDED") || raw.contains("AET") || raw.contains("PEN") -> MatchStatus.FINISHED
        raw.contains("POSTP") -> MatchStatus.POSTPONED
        raw.contains("CANCEL") || raw.contains("ABAND") -> MatchStatus.CANCELLED
        raw.contains("SCHED") || raw.contains("NS") || raw.contains("UPCOM") || raw.isBlank() -> MatchStatus.SCHEDULED
        else -> MatchStatus.UNKNOWN
    }

    private fun normalizeCountryAndCompetition(rawCountry: String, rawCompetition: String): Pair<String, String> {
        if (!rawCountry.equals("International", ignoreCase = true)) {
            return rawCountry to rawCompetition
        }
        val match = Regex("^([A-Za-z][A-Za-z\\s\\-']{1,28}):\\s*(.+)$").matchEntire(rawCompetition.trim())
            ?: return rawCountry to rawCompetition
        val extractedCountry = match.groupValues[1].trim()
        val extractedLeague = match.groupValues[2].trim()
        return if (extractedCountry.isNotBlank() && extractedLeague.isNotBlank()) {
            extractedCountry to extractedLeague
        } else {
            rawCountry to rawCompetition
        }
    }

    private fun cleanHalfTimeScore(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val cleaned = raw.trim().removePrefix("[").removeSuffix("]").trim()
        return cleaned.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun parseKickoffMs(dateStr: String, timeStr: String?): Long {
        val candidates = listOfNotNull(
            dateStr.takeIf { it.contains("T") || it.contains(" ") },
            if (!timeStr.isNullOrBlank()) "${dateStr.take(10)} ${timeStr.take(8)}" else null,
            "${dateStr.take(10)} 12:00:00"
        )
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mmXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm"
        )
        for (c in candidates) {
            for (p in patterns) {
                runCatching {
                    val sdf = SimpleDateFormat(p, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    return sdf.parse(c)?.time ?: continue
                }
            }
        }
        return System.currentTimeMillis()
    }

    private fun todayUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(System.currentTimeMillis())
    }
}
