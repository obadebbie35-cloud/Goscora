package com.example.data.model

enum class ApiProvider(val displayName: String, val envKeyName: String) {
    SPORTSTATSAPI("SportStatsAPI", "SPORTSTATSAPI_API_KEY"),
    SPORTMONKS("Sportmonks", "SPORTMONKS_API_KEY"),
    GROQ("Groq AI", "GROQ_API_KEY")
}

enum class ConnectionState(val label: String) {
    NOT_CONFIGURED("CONNECTION NOT TESTED"),
    TESTING("Testing..."),
    CONNECTED("CONNECTED"),
    INVALID_KEY("INVALID KEY"),
    AUTH_FAILED("AUTHENTICATION FAILED"),
    RATE_LIMITED("RATE LIMIT REACHED"),
    PLAN_RESTRICTION("PLAN RESTRICTION"),
    UNAVAILABLE("PROVIDER UNAVAILABLE"),
    ERROR("Unable to connect")
}

data class ProviderStatusInfo(
    val provider: ApiProvider,
    val isConfigured: Boolean = false,
    val maskedHint: String = "",
    val state: ConnectionState = ConnectionState.NOT_CONFIGURED,
    val message: String = "",
    val lastCheckedAtMs: Long = 0L,
    val backoffUntilMs: Long = 0L,
    val source: KeySource = KeySource.NONE,
    val verifiedModel: String? = null
)

data class ProviderUsageStats(
    val provider: ApiProvider,
    val totalRequests: Int = 0,
    val failedRequests: Int = 0,
    val rateLimitHits: Int = 0,
    val cachedResponses: Int = 0,
    val lastSuccessAtMs: Long = 0L,
    val remainingQuota: Int? = null, // null when provider does not expose remaining quota
    val quotaWindowLabel: String? = null
)

data class LeagueSummary(
    val id: String,
    val name: String,
    val country: String,
    val provider: String,
    val seasonId: String? = null
)

data class TopScorerEntry(
    val playerName: String,
    val teamName: String,
    val goals: Int,
    val assists: Int? = null
)

data class SquadMemberEntry(
    val playerName: String,
    val position: String,
    val nationality: String? = null
)

enum class KeySource { NONE, SECURE_STORE, BUILD_CONFIG }

enum class MatchStatus(val label: String, val isLive: Boolean, val isFinished: Boolean) {
    SCHEDULED("Scheduled", false, false),
    LIVE("LIVE", true, false),
    HALF_TIME("HT", true, false),
    FINISHED("FT", false, true),
    POSTPONED("Postponed", false, false),
    CANCELLED("Cancelled", false, false),
    UNKNOWN("Pending", false, false)
}

enum class DateScope(val label: String) {
    YESTERDAY("Yesterday"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    LIVE("Live"),
    UPCOMING("Upcoming"),
    COMPLETED("Completed"),
    CUSTOM("Date")
}

enum class ConfidenceLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

enum class MarketCategory(val label: String) {
    MATCH_WINNER("Match Winner (1X2)"),
    OVER_UNDER("Over / Under"),
    BTTS("BTTS"),
    DOUBLE_CHANCE("Double Chance")
}

enum class EvaluationStatus(val label: String) {
    PENDING("Pending"),
    CORRECT("Correct"),
    INCORRECT("Incorrect"),
    VOID("Void")
}

data class FixtureItem(
    val stableId: String,
    val sportStatsId: String? = null,
    val sportmonksId: String? = null,
    val sportmonksSeasonId: String? = null,
    val sportmonksHomeTeamId: String? = null,
    val sportmonksAwayTeamId: String? = null,
    val homeTeam: String,
    val awayTeam: String,
    val homeLogoUrl: String? = null,
    val awayLogoUrl: String? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val halfTimeScore: String? = null,
    val competition: String,
    val competitionCode: String? = null,
    val country: String,
    val dateIso: String, // YYYY-MM-DD in UTC
    val kickoffEpochMs: Long,
    val status: MatchStatus,
    val minuteLabel: String? = null,
    val venue: String? = null,
    val homeForm: String? = null, // e.g. "WWDLW"
    val awayForm: String? = null,
    val homeStandingPos: Int? = null,
    val awayStandingPos: Int? = null,
    val homeGoalsForAvg: Double? = null,
    val homeGoalsAgainstAvg: Double? = null,
    val awayGoalsForAvg: Double? = null,
    val awayGoalsAgainstAvg: Double? = null,
    val homeCleanSheetsRate: Double? = null,
    val awayCleanSheetsRate: Double? = null,
    val homeFailedToScoreRate: Double? = null,
    val awayFailedToScoreRate: Double? = null,
    val h2hSummary: String? = null,
    val statisticsSummary: String? = null,
    val lineupsSummary: String? = null,
    val conflictNote: String? = null,
    val dataSources: List<String> = emptyList(),
    val lastSyncedAtMs: Long = 0L,
    val isFromCache: Boolean = true
)

data class OverUnderLine(
    val threshold: Double,
    val overProb: Int,
    val underProb: Int
) {
    val recommendedSide: String
        get() = if (overProb >= underProb) "Over $threshold" else "Under $threshold"
    val recommendedProb: Int
        get() = maxOf(overProb, underProb)
}

data class MatchPrediction(
    val fixtureId: String,
    val calculatedAtMs: Long,
    val homeXg: Double,
    val awayXg: Double,
    // 1X2 — strictly sum to 100
    val homeWinProb: Int,
    val drawProb: Int,
    val awayWinProb: Int,
    // Over/Under lines — each threshold pair strictly sums to 100
    val over05Prob: Int,
    val over15Prob: Int,
    val under15Prob: Int,
    val over25Prob: Int,
    val under25Prob: Int,
    val over35Prob: Int,
    val under35Prob: Int,
    // BTTS — strictly sums to 100
    val bttsYesProb: Int,
    val bttsNoProb: Int,
    // Double Chance — derived directly from 1X2
    val dc1XProb: Int,
    val dcX2Prob: Int,
    val dc12Prob: Int,
    // Confidence & transparency
    val confidence: ConfidenceLevel,
    val dataCompletenessPct: Int,
    val modelLimitations: String,
    val statsReasons: String,
    // Groq AI enrichment (never overwrites probabilities)
    val aiSummary: String? = null,
    val aiMatchWinnerReason: String? = null,
    val aiGoalsReason: String? = null,
    val aiBttsReason: String? = null,
    val aiDoubleChanceReason: String? = null,
    val aiKeyFactors: List<String> = emptyList(),
    val aiUpsetRisk: String? = null,
    val aiModel: String? = null,
    val aiGeneratedAtMs: Long? = null,
    val aiError: String? = null
) {
    val strongest1X2Label: String
        get() = when {
            homeWinProb >= drawProb && homeWinProb >= awayWinProb -> "Home Win (1)"
            awayWinProb >= homeWinProb && awayWinProb >= drawProb -> "Away Win (2)"
            else -> "Draw (X)"
        }

    val strongest1X2Short: String
        get() = when {
            homeWinProb >= drawProb && homeWinProb >= awayWinProb -> "1 ($homeWinProb%)"
            awayWinProb >= homeWinProb && awayWinProb >= drawProb -> "2 ($awayWinProb%)"
            else -> "X ($drawProb%)"
        }

    val strongest1X2Prob: Int
        get() = maxOf(homeWinProb, drawProb, awayWinProb)

    val strongestBttsLabel: String
        get() = if (bttsYesProb >= bttsNoProb) "BTTS Yes" else "BTTS No"

    val strongestBttsProb: Int
        get() = maxOf(bttsYesProb, bttsNoProb)

    val strongestDoubleChanceLabel: String
        get() = when {
            dc1XProb >= dcX2Prob && dc1XProb >= dc12Prob -> "1X (Home or Draw)"
            dcX2Prob >= dc1XProb && dcX2Prob >= dc12Prob -> "X2 (Away or Draw)"
            else -> "12 (Either Team)"
        }

    val strongestDoubleChanceShort: String
        get() = when {
            dc1XProb >= dcX2Prob && dc1XProb >= dc12Prob -> "1X ($dc1XProb%)"
            dcX2Prob >= dc1XProb && dcX2Prob >= dc12Prob -> "X2 ($dcX2Prob%)"
            else -> "12 ($dc12Prob%)"
        }

    val overUnderLines: List<OverUnderLine>
        get() = listOf(
            OverUnderLine(0.5, over05Prob, 100 - over05Prob),
            OverUnderLine(1.5, over15Prob, under15Prob),
            OverUnderLine(2.5, over25Prob, under25Prob),
            OverUnderLine(3.5, over35Prob, under35Prob)
        )

    val strongestOver25Label: String
        get() = if (over25Prob >= under25Prob) "Over 2.5 ($over25Prob%)" else "Under 2.5 ($under25Prob%)"
}

data class FixtureWithPrediction(
    val fixture: FixtureItem,
    val prediction: MatchPrediction?
)

data class PredictionHistoryEntry(
    val fixtureId: String,
    val homeTeam: String,
    val awayTeam: String,
    val competition: String,
    val country: String,
    val dateIso: String,
    val kickoffEpochMs: Long,
    val predictedAtMs: Long,
    val homeWinProb: Int,
    val drawProb: Int,
    val awayWinProb: Int,
    val over25Prob: Int,
    val under25Prob: Int,
    val bttsYesProb: Int,
    val bttsNoProb: Int,
    val dc1XProb: Int,
    val dcX2Prob: Int,
    val dc12Prob: Int,
    val strongest1X2Pick: String,
    val strongestOver25Pick: String,
    val strongestBttsPick: String,
    val strongestDcPick: String,
    val dataSources: String,
    val actualHomeScore: Int?,
    val actualAwayScore: Int?,
    val matchStatus: MatchStatus,
    val status1X2: EvaluationStatus,
    val statusOver25: EvaluationStatus,
    val statusBtts: EvaluationStatus,
    val statusDc: EvaluationStatus
)

data class AccuracySummary(
    val totalEntries: Int = 0,
    val evaluatedCount: Int = 0,
    val pendingCount: Int = 0,
    val correct1X2: Int = 0,
    val incorrect1X2: Int = 0,
    val correctOver25: Int = 0,
    val correctBtts: Int = 0,
    val correctDc: Int = 0
) {
    val accuracy1X2Pct: Int?
        get() = if (evaluatedCount == 0) null else ((correct1X2 * 100.0) / evaluatedCount).toInt()
    val accuracyOver25Pct: Int?
        get() = if (evaluatedCount == 0) null else ((correctOver25 * 100.0) / evaluatedCount).toInt()
    val accuracyBttsPct: Int?
        get() = if (evaluatedCount == 0) null else ((correctBtts * 100.0) / evaluatedCount).toInt()
    val accuracyDcPct: Int?
        get() = if (evaluatedCount == 0) null else ((correctDc * 100.0) / evaluatedCount).toInt()
    val hasEnoughSample: Boolean
        get() = evaluatedCount >= 20
}

data class ConnectionTestResult(
    val state: ConnectionState,
    val message: String,
    val rateLimitNote: String? = null
)
