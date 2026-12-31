package com.example.data.remote

import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTestResult
import com.example.data.model.FixtureItem
import com.example.data.model.LeagueSummary
import com.example.data.model.MatchStatus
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
 * Sportmonks Football API v3 client (https://api.sportmonks.com/v3/football).
 * Authenticates via the official raw `Authorization: <SPORTMONKS_API_KEY>` header
 * (NO "Bearer " prefix, keeping tokens completely out of URLs and logs).
 *
 * Implements fixtures, date range, team range, H2H, livescores (incl. /livescores/latest),
 * leagues/countries/seasons, standings, and graceful include downgrade for free plans.
 */
class SportmonksApiClient {

    companion object {
        private const val BASE_URL = "https://api.sportmonks.com/v3/football"
        private const val SOURCE_NAME = "Sportmonks"
        private const val FULL_INCLUDES = "participants;scores;league.country;state;statistics;lineups;venue"
        private const val BASIC_INCLUDES = "participants;scores;league;state"
    }

    data class FetchOutcome<T>(
        val data: T,
        val state: ConnectionState = ConnectionState.CONNECTED,
        val errorMessage: String? = null,
        val retryAfterSeconds: Long? = null,
        val remainingQuota: Int? = null,
        val quotaLabel: String? = null
    )

    suspend fun testConnection(apiKey: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext ConnectionTestResult(
                ConnectionState.INVALID_KEY,
                "Please enter your Sportmonks API token."
            )
        }
        val leaguesRes = fetchLeagues(cleanKey)
        if (leaguesRes.state != ConnectionState.CONNECTED) {
            val rateNote = leaguesRes.retryAfterSeconds?.let { "Retry after ${it}s" }
            return@withContext ConnectionTestResult(
                leaguesRes.state,
                leaguesRes.errorMessage ?: "Unable to verify Sportmonks token.",
                rateNote
            )
        }
        val fixturesRes = fetchFixturesByDate(cleanKey, todayUtc())
        val fixtureNote = when (fixturesRes.state) {
            ConnectionState.CONNECTED -> "Fixtures OK (${fixturesRes.data.size} today)."
            ConnectionState.PLAN_RESTRICTION -> "Some fixture includes restricted on plan."
            else -> "Fixtures probe: ${fixturesRes.state.label}."
        }
        val rateNote = leaguesRes.remainingQuota?.let { "${leaguesRes.quotaLabel ?: "Remaining"}: $it" }
        ConnectionTestResult(
            ConnectionState.CONNECTED,
            "Connected successfully (${leaguesRes.data.size} leagues accessible). $fixtureNote",
            rateNote
        )
    }

    // A. FIXTURES
    suspend fun fetchAllFixtures(apiKey: String, page: Int = 1): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(
            apiKey,
            "$BASE_URL/fixtures".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("per_page", "50")
        )

    suspend fun fetchFixtureById(apiKey: String, fixtureId: String): FetchOutcome<FixtureItem?> {
        val url = "$BASE_URL/fixtures/$fixtureId".toHttpUrl().newBuilder()
            .addQueryParameter("include", FULL_INCLUDES)
            .build().toString()
        val res = executeFixtureObject(apiKey, url)
        if (res.state == ConnectionState.PLAN_RESTRICTION || res.state == ConnectionState.AUTH_FAILED) {
            val basicUrl = "$BASE_URL/fixtures/$fixtureId".toHttpUrl().newBuilder()
                .addQueryParameter("include", BASIC_INCLUDES)
                .build().toString()
            return executeFixtureObject(apiKey, basicUrl)
        }
        return res
    }

    suspend fun fetchFixturesByDate(apiKey: String, dateIso: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(
            apiKey,
            "$BASE_URL/fixtures/date/$dateIso".toHttpUrl().newBuilder()
                .addQueryParameter("per_page", "50")
        )

    suspend fun fetchFixturesBetween(apiKey: String, startDate: String, endDate: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(
            apiKey,
            "$BASE_URL/fixtures/between/$startDate/$endDate".toHttpUrl().newBuilder()
                .addQueryParameter("per_page", "50")
        )

    suspend fun fetchTeamFixturesBetween(apiKey: String, startDate: String, endDate: String, teamId: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(
            apiKey,
            "$BASE_URL/fixtures/between/$startDate/$endDate/$teamId".toHttpUrl().newBuilder()
                .addQueryParameter("per_page", "50")
        )

    // B. LIVE MATCHES
    suspend fun fetchLivescores(apiKey: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(apiKey, "$BASE_URL/livescores".toHttpUrl().newBuilder())

    suspend fun fetchLiveInplay(apiKey: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(apiKey, "$BASE_URL/livescores/inplay".toHttpUrl().newBuilder())

    /** Efficient live polling endpoint returning only recently updated fixtures. */
    suspend fun fetchLiveLatest(apiKey: String): FetchOutcome<List<FixtureItem>> =
        fetchFixtureEndpointWithFallback(apiKey, "$BASE_URL/livescores/latest".toHttpUrl().newBuilder())

    // C. COMPETITIONS
    suspend fun fetchLeagues(apiKey: String): FetchOutcome<List<LeagueSummary>> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isBlank()) {
                return@withContext FetchOutcome(emptyList(), ConnectionState.NOT_CONFIGURED, "Sportmonks token not configured.")
            }
            val url = "$BASE_URL/leagues".toHttpUrl().newBuilder()
                .addQueryParameter("include", "country")
                .addQueryParameter("per_page", "25")
                .build()
            executeRequest(cleanKey, url.toString()) { body ->
                val data = JSONObject(body).optJSONArray("data") ?: return@executeRequest emptyList()
                val list = mutableListOf<LeagueSummary>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").ifBlank { "League $id" }
                    val country = obj.optJSONObject("country")?.optString("name").orEmpty().ifBlank { "International" }
                    list.add(LeagueSummary(id = id, name = name, country = country, provider = SOURCE_NAME))
                }
                list
            }
        }

    // D. H2H & STANDINGS
    suspend fun fetchHeadToHeadSummary(
        apiKey: String,
        team1Id: String,
        team2Id: String
    ): FetchOutcome<String?> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank() || team1Id.isBlank() || team2Id.isBlank()) {
            return@withContext FetchOutcome(null, ConnectionState.NOT_CONFIGURED)
        }
        val url = "$BASE_URL/fixtures/head-to-head/$team1Id/$team2Id".toHttpUrl().newBuilder()
            .addQueryParameter("include", "participants;scores")
            .addQueryParameter("per_page", "10")
            .build().toString()
        executeRequest(cleanKey, url) { body ->
            val data = JSONObject(body).optJSONArray("data") ?: return@executeRequest null
            if (data.length() == 0) return@executeRequest null
            var t1Wins = 0
            var draws = 0
            var t2Wins = 0
            var totalGoals = 0
            val n = minOf(data.length(), 10)
            for (i in 0 until n) {
                val f = data.optJSONObject(i) ?: continue
                val scores = extractCurrentScores(f.optJSONArray("scores"))
                val homeG = scores.first ?: continue
                val awayG = scores.second ?: continue
                totalGoals += homeG + awayG
                val homeId = findParticipant(f.optJSONArray("participants"), "home")?.optString("id")
                when {
                    homeG == awayG -> draws++
                    (homeG > awayG && homeId == team1Id) || (awayG > homeG && homeId != team1Id) -> t1Wins++
                    else -> t2Wins++
                }
            }
            val counted = t1Wins + draws + t2Wins
            if (counted == 0) return@executeRequest null
            val avgG = String.format(Locale.US, "%.2f", totalGoals.toDouble() / counted)
            "Last $counted meetings: Home $t1Wins W • $draws D • Away $t2Wins W (avg $avgG goals/match)"
        }
    }

    suspend fun fetchStandingsForSeason(
        apiKey: String,
        seasonId: String
    ): FetchOutcome<Map<String, Pair<Int, String?>>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank() || seasonId.isBlank()) {
            return@withContext FetchOutcome(emptyMap(), ConnectionState.NOT_CONFIGURED)
        }
        val url = "$BASE_URL/standings/seasons/$seasonId".toHttpUrl().newBuilder()
            .addQueryParameter("include", "form")
            .build().toString()
        executeRequest(cleanKey, url) { body ->
            val data = JSONObject(body).optJSONArray("data") ?: return@executeRequest emptyMap()
            val map = mutableMapOf<String, Pair<Int, String?>>()
            for (i in 0 until data.length()) {
                val row = data.optJSONObject(i) ?: continue
                val teamId = row.optString("participant_id").takeIf { it.isNotBlank() } ?: continue
                val pos = row.optInt("position", 0).takeIf { it > 0 } ?: continue
                val formStr = buildFormString(row.optJSONArray("form"))
                map[teamId] = pos to formStr
            }
            map
        }
    }

    private suspend fun fetchFixtureEndpointWithFallback(
        apiKey: String,
        baseBuilder: okhttp3.HttpUrl.Builder
    ): FetchOutcome<List<FixtureItem>> {
        val fullUrl = baseBuilder.build().newBuilder().addQueryParameter("include", FULL_INCLUDES).build().toString()
        val fullRes = executeFixtureList(apiKey, fullUrl)
        if (fullRes.state == ConnectionState.PLAN_RESTRICTION || fullRes.state == ConnectionState.AUTH_FAILED) {
            HttpClientProvider.debugLog(SOURCE_NAME, "Downgrading includes from FULL_INCLUDES to BASIC_INCLUDES (${fullRes.state.name})")
            val basicUrl = baseBuilder.build().newBuilder().addQueryParameter("include", BASIC_INCLUDES).build().toString()
            return executeFixtureList(apiKey, basicUrl)
        }
        return fullRes
    }

    private suspend fun executeFixtureList(apiKey: String, url: String): FetchOutcome<List<FixtureItem>> =
        executeRequest(apiKey.trim(), url) { body ->
            val obj = JSONObject(body)
            val data = obj.optJSONArray("data") ?: JSONArray()
            parseFixturesArray(data)
        }

    private suspend fun executeFixtureObject(apiKey: String, url: String): FetchOutcome<FixtureItem?> =
        executeRequest(apiKey.trim(), url) { body ->
            val obj = JSONObject(body).optJSONObject("data") ?: return@executeRequest null
            parseFixturesArray(JSONArray().put(obj)).firstOrNull()
        }

    private suspend fun <T> executeRequest(
        cleanKey: String,
        url: String,
        parser: (String) -> T
    ): FetchOutcome<T> = withContext(Dispatchers.IO) {
        if (cleanKey.isBlank()) {
            return@withContext FetchOutcome(parser("{}"), ConnectionState.NOT_CONFIGURED, "Sportmonks token not configured.")
        }
        val pathOnly = url.substringBefore("?").substringAfter(BASE_URL, url)
        try {
            // Official Sportmonks v3 header auth: raw token directly, NO "Bearer " prefix.
            val req = Request.Builder()
                .url(url)
                .header("Authorization", cleanKey)
                .header("Accept", "application/json")
                .get()
                .build()

            HttpClientProvider.client.newCall(req).execute().use { resp ->
                val retryAfter = resp.header("Retry-After")?.toLongOrNull()
                val body = resp.body?.string().orEmpty()
                HttpClientProvider.debugLog(SOURCE_NAME, "GET $pathOnly -> HTTP ${resp.code} (${body.length} bytes)")
                val bodyRateRemaining = runCatching {
                    JSONObject(body).optJSONObject("rate_limit")?.optInt("remaining", -1)?.takeIf { it >= 0 }
                }.getOrNull()
                val (headerRemaining, headerLabel) = HttpClientProvider.extractRemainingQuota(resp.headers)
                val remaining = bodyRateRemaining ?: headerRemaining
                val qLabel = if (bodyRateRemaining != null) "Rate window remaining" else headerLabel

                if (!resp.isSuccessful) {
                    val (state, msg) = HttpClientProvider.classifyHttpCode(resp.code, SOURCE_NAME, body)
                    return@withContext FetchOutcome(
                        data = parser("{\"data\":[]}"),
                        state = state,
                        errorMessage = msg,
                        retryAfterSeconds = retryAfter,
                        remainingQuota = remaining,
                        quotaLabel = qLabel
                    )
                }

                val rootObj = runCatching { JSONObject(body) }.getOrNull()
                if (rootObj != null && !rootObj.has("data") && rootObj.has("message")) {
                    val cleanMsg = HttpClientProvider.sanitize(rootObj.optString("message"), cleanKey)
                    HttpClientProvider.debugLog(SOURCE_NAME, "Envelope message without data on $pathOnly: $cleanMsg")
                    val state = if (
                        cleanMsg.contains("plan", true) ||
                        cleanMsg.contains("subscription", true) ||
                        cleanMsg.contains("include", true)
                    ) {
                        ConnectionState.PLAN_RESTRICTION
                    } else ConnectionState.AUTH_FAILED
                    return@withContext FetchOutcome(
                        data = parser("{\"data\":[]}"),
                        state = state,
                        errorMessage = cleanMsg.ifBlank { "Sportmonks rejected this request." },
                        remainingQuota = remaining,
                        quotaLabel = qLabel
                    )
                }

                val parsed = runCatching { parser(body) }.getOrElse { e ->
                    HttpClientProvider.debugLog(SOURCE_NAME, "Parse error on $pathOnly: ${e.javaClass.simpleName}: ${e.message}")
                    return@withContext FetchOutcome(
                        data = parser("{\"data\":[]}"),
                        state = ConnectionState.ERROR,
                        errorMessage = "Invalid JSON payload from Sportmonks.",
                        remainingQuota = remaining,
                        quotaLabel = qLabel
                    )
                }
                FetchOutcome(parsed, ConnectionState.CONNECTED, remainingQuota = remaining, quotaLabel = qLabel)
            }
        } catch (e: Exception) {
            HttpClientProvider.debugLog(SOURCE_NAME, "Request exception on $pathOnly: ${e.javaClass.simpleName}: ${e.message}")
            val (state, msg) = HttpClientProvider.classifyException(e, SOURCE_NAME)
            FetchOutcome(parser("{\"data\":[]}"), state, msg)
        }
    }

    private fun parseFixturesArray(data: JSONArray): List<FixtureItem> {
        val now = System.currentTimeMillis()
        val list = mutableListOf<FixtureItem>()
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val parts = obj.optJSONArray("participants")
            val home = findParticipant(parts, "home")
            val away = findParticipant(parts, "away")

            val nameFallback = obj.optString("name").split(" vs ").map { it.trim() }
            val homeName = home?.optString("name")?.takeIf { it.isNotBlank() }
                ?: nameFallback.getOrNull(0)?.takeIf { it.isNotBlank() }
                ?: continue
            val awayName = away?.optString("name")?.takeIf { it.isNotBlank() }
                ?: nameFallback.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: continue

            val startingAt = obj.optString("starting_at")
            val dateIso = startingAt.take(10).ifBlank { todayUtc() }
            val kickoffMs = parseUtcTimestamp(startingAt)

            val leagueObj = obj.optJSONObject("league")
            val competition = leagueObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "League"
            val country = leagueObj?.optJSONObject("country")?.optString("name")?.takeIf { it.isNotBlank() }
                ?: "International"

            val stateObj = obj.optJSONObject("state")
            val stateCode = (stateObj?.optString("state").orEmpty() + " " + stateObj?.optString("short_name").orEmpty())
                .uppercase(Locale.ROOT)
            val status = mapState(stateCode, obj.optInt("state_id", -1))

            val (homeScore, awayScore) = extractCurrentScores(obj.optJSONArray("scores"))
            val htScore = extractHalfTimeScore(obj.optJSONArray("scores"))
            val statsSummary = summarizeStats(obj.optJSONArray("statistics"), home?.optString("id"), away?.optString("id"))
            val lineupsCount = obj.optJSONArray("lineups")?.length() ?: 0
            val lineupsSummary = if (lineupsCount > 0) "$lineupsCount squad entries reported" else null
            val venueName = obj.optJSONObject("venue")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }

            val stableId = SportStatsApiClient.buildStableId(dateIso, homeName, awayName)

            list.add(
                FixtureItem(
                    stableId = stableId,
                    sportmonksId = obj.optString("id").takeIf { it.isNotBlank() },
                    sportmonksSeasonId = obj.optString("season_id").takeIf { it.isNotBlank() && it != "null" },
                    sportmonksHomeTeamId = home?.optString("id")?.takeIf { it.isNotBlank() },
                    sportmonksAwayTeamId = away?.optString("id")?.takeIf { it.isNotBlank() },
                    homeTeam = homeName,
                    awayTeam = awayName,
                    homeLogoUrl = home?.optString("image_path")?.takeIf { it.startsWith("https://") },
                    awayLogoUrl = away?.optString("image_path")?.takeIf { it.startsWith("https://") },
                    homeScore = homeScore,
                    awayScore = awayScore,
                    halfTimeScore = htScore,
                    competition = competition,
                    country = country,
                    dateIso = dateIso,
                    kickoffEpochMs = kickoffMs,
                    status = status,
                    minuteLabel = stateObj?.optString("short_name")?.takeIf { status.isLive && it.isNotBlank() },
                    venue = venueName,
                    statisticsSummary = statsSummary,
                    lineupsSummary = lineupsSummary,
                    dataSources = listOf(SOURCE_NAME),
                    lastSyncedAtMs = now,
                    isFromCache = false
                )
            )
        }
        return list
    }

    private fun buildFormString(arr: JSONArray?): String? {
        if (arr == null || arr.length() == 0) return null
        val sb = StringBuilder()
        val start = maxOf(0, arr.length() - 5)
        for (i in start until arr.length()) {
            val code = arr.optJSONObject(i)?.optString("form")?.uppercase(Locale.ROOT)?.take(1)
            if (code in listOf("W", "D", "L")) sb.append(code)
        }
        return sb.toString().ifBlank { null }
    }

    private fun findParticipant(parts: JSONArray?, location: String): JSONObject? {
        if (parts == null) return null
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optJSONObject("meta")?.optString("location").equals(location, ignoreCase = true)) {
                return p
            }
        }
        return when (location) {
            "home" -> if (parts.length() > 0) parts.optJSONObject(0) else null
            else -> if (parts.length() > 1) parts.optJSONObject(1) else null
        }
    }

    private fun extractCurrentScores(scores: JSONArray?): Pair<Int?, Int?> {
        if (scores == null) return null to null
        var home: Int? = null
        var away: Int? = null
        for (i in 0 until scores.length()) {
            val s = scores.optJSONObject(i) ?: continue
            val desc = s.optString("description").uppercase(Locale.ROOT)
            if (desc == "CURRENT" || desc == "2ND_HALF" || desc == "FT" || home == null || away == null) {
                val scoreObj = s.optJSONObject("score") ?: continue
                val goals = if (!scoreObj.isNull("goals")) scoreObj.optInt("goals") else continue
                when (scoreObj.optString("participant").lowercase(Locale.ROOT)) {
                    "home" -> if (desc == "CURRENT" || home == null) home = goals
                    "away" -> if (desc == "CURRENT" || away == null) away = goals
                }
            }
        }
        return home to away
    }

    private fun extractHalfTimeScore(scores: JSONArray?): String? {
        if (scores == null) return null
        var h: Int? = null
        var a: Int? = null
        for (i in 0 until scores.length()) {
            val s = scores.optJSONObject(i) ?: continue
            if (s.optString("description").uppercase(Locale.ROOT) in listOf("1ST_HALF", "HT")) {
                val sc = s.optJSONObject("score") ?: continue
                when (sc.optString("participant").lowercase(Locale.ROOT)) {
                    "home" -> h = sc.optInt("goals")
                    "away" -> a = sc.optInt("goals")
                }
            }
        }
        return if (h != null && a != null) "$h-$a" else null
    }

    private fun summarizeStats(stats: JSONArray?, homeId: String?, awayId: String?): String? {
        if (stats == null || stats.length() == 0) return null
        var homePoss: Int? = null
        var awayPoss: Int? = null
        var homeShots: Int? = null
        var awayShots: Int? = null
        for (i in 0 until stats.length()) {
            val st = stats.optJSONObject(i) ?: continue
            val typeId = st.optInt("type_id", -1)
            val pid = st.optString("participant_id")
            val valNum = st.optJSONObject("data")?.optInt("value", -1)?.takeIf { it >= 0 } ?: continue
            if (typeId == 45) {
                if (pid == homeId) homePoss = valNum
                if (pid == awayId) awayPoss = valNum
            } else if (typeId == 42) {
                if (pid == homeId) homeShots = valNum
                if (pid == awayId) awayShots = valNum
            }
        }
        val parts = mutableListOf<String>()
        if (homePoss != null && awayPoss != null) parts.add("Possession: $homePoss% - $awayPoss%")
        if (homeShots != null && awayShots != null) parts.add("Shots: $homeShots - $awayShots")
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    }

    private fun mapState(raw: String, stateId: Int): MatchStatus = when {
        stateId in listOf(2, 22, 23, 25) || raw.contains("INPLAY") || raw.contains("LIVE") || raw.contains("1H") || raw.contains("2H") -> MatchStatus.LIVE
        stateId == 3 || raw.contains("HT") -> MatchStatus.HALF_TIME
        stateId in listOf(5, 7, 8) || raw.contains("FT") || raw.contains("AET") || raw.contains("FT_PEN") -> MatchStatus.FINISHED
        stateId == 10 || raw.contains("POSTP") -> MatchStatus.POSTPONED
        stateId in listOf(11, 12, 13, 14, 15) || raw.contains("CAN") || raw.contains("ABAND") -> MatchStatus.CANCELLED
        stateId == 1 || raw.contains("NS") -> MatchStatus.SCHEDULED
        else -> MatchStatus.UNKNOWN
    }

    private fun parseUtcTimestamp(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss")
        for (f in formats) {
            runCatching {
                val sdf = SimpleDateFormat(f, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                return sdf.parse(raw)?.time ?: continue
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
