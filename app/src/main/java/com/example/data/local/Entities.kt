package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "fixtures",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["status"]),
        Index(value = ["competition"]),
        Index(value = ["country"])
    ]
)
data class FixtureEntity(
    @PrimaryKey val stableId: String,
    val sportStatsId: String?,
    val sportmonksId: String?,
    val sportmonksSeasonId: String?,
    val sportmonksHomeTeamId: String?,
    val sportmonksAwayTeamId: String?,
    val homeTeam: String,
    val awayTeam: String,
    val homeLogoUrl: String?,
    val awayLogoUrl: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    val halfTimeScore: String?,
    val competition: String,
    val competitionCode: String?,
    val country: String,
    val dateIso: String,
    val kickoffEpochMs: Long,
    val status: String,
    val minuteLabel: String?,
    val venue: String?,
    val homeForm: String?,
    val awayForm: String?,
    val homeStandingPos: Int?,
    val awayStandingPos: Int?,
    val homeGoalsForAvg: Double?,
    val homeGoalsAgainstAvg: Double?,
    val awayGoalsForAvg: Double?,
    val awayGoalsAgainstAvg: Double?,
    val homeCleanSheetsRate: Double?,
    val awayCleanSheetsRate: Double?,
    val homeFailedToScoreRate: Double?,
    val awayFailedToScoreRate: Double?,
    val h2hSummary: String?,
    val statisticsSummary: String?,
    val lineupsSummary: String?,
    val conflictNote: String?,
    val dataSourcesCsv: String,
    val lastSyncedAtMs: Long
)

@Entity(tableName = "predictions")
data class PredictionEntity(
    @PrimaryKey val fixtureId: String,
    val calculatedAtMs: Long,
    val homeXg: Double,
    val awayXg: Double,
    val homeWinProb: Int,
    val drawProb: Int,
    val awayWinProb: Int,
    val over05Prob: Int,
    val over15Prob: Int,
    val under15Prob: Int,
    val over25Prob: Int,
    val under25Prob: Int,
    val over35Prob: Int,
    val under35Prob: Int,
    val bttsYesProb: Int,
    val bttsNoProb: Int,
    val dc1XProb: Int,
    val dcX2Prob: Int,
    val dc12Prob: Int,
    val confidence: String,
    val dataCompletenessPct: Int,
    val modelLimitations: String,
    val statsReasons: String,
    val aiSummary: String?,
    val aiMatchWinnerReason: String?,
    val aiGoalsReason: String?,
    val aiBttsReason: String?,
    val aiDoubleChanceReason: String?,
    val aiKeyFactorsDelimited: String?,
    val aiUpsetRisk: String?,
    val aiModel: String?,
    val aiGeneratedAtMs: Long?,
    val aiError: String?
)

@Entity(
    tableName = "prediction_history",
    indices = [Index(value = ["dateIso"]), Index(value = ["status1X2"])]
)
data class HistoryEntity(
    @PrimaryKey val fixtureId: String,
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
    val matchStatus: String,
    val status1X2: String,
    val statusOver25: String,
    val statusBtts: String,
    val statusDc: String
)

@Entity(tableName = "api_cache_meta")
data class ApiCacheMetaEntity(
    @PrimaryKey val cacheKey: String,
    val provider: String,
    val fetchedAtMs: Long,
    val expiresAtMs: Long,
    val itemCount: Int,
    val lastError: String?
)

@Entity(tableName = "provider_usage")
data class ProviderUsageEntity(
    @PrimaryKey val providerKey: String,
    val totalRequests: Int,
    val failedRequests: Int,
    val rateLimitHits: Int,
    val cachedResponses: Int,
    val lastSuccessAtMs: Long,
    val remainingQuota: Int?,
    val quotaWindowLabel: String?
)

@Entity(tableName = "competitions")
data class CompetitionEntity(
    @PrimaryKey val compositeId: String,
    val externalId: String,
    val name: String,
    val country: String,
    val provider: String,
    val seasonId: String?,
    val updatedAtMs: Long
)
