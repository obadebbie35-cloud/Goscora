package com.example.data.engine

import com.example.data.model.FixtureItem
import com.example.data.model.MatchStatus
import java.util.Locale
import kotlin.math.abs

/**
 * Provider-independent football fixture normalisation, duplicate matching,
 * and documented conflict resolution.
 *
 * Matching rule: Two fixtures are treated as the same match only when:
 *  - Their UTC match date matches (or kickoff timestamps are within 3 hours), AND
 *  - Normalized home and away team names match, AND
 *  - Competitions are compatible (matching/substring/generic placeholder).
 *
 * Priority rule on disagreement:
 *  - Conflicts in score or match status between providers are NEVER silently discarded;
 *    they are recorded in `conflictNote`.
 *  - The fresher record (`lastSyncedAtMs`) wins for live/score updates, with Sportmonks
 *    preferred on tie for structured match state/statistics.
 */
object FixtureNormalizer {

    private const val KICKOFF_PROXIMITY_MS = 3L * 60L * 60L * 1000L // 3 hours

    fun normalizeTeamName(raw: String): String = raw.lowercase(Locale.ROOT)
        .replace(Regex("\\b(fc|cf|sc|ac|afc|club|football)\\b"), "")
        .replace(Regex("[^a-z0-9]"), "")
        .ifBlank { raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "") }

    private fun isGenericCompetition(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT).trim()
        return n.isBlank() || n == "league" || n == "football competition" || n == "international"
    }

    private fun competitionsCompatible(a: String, b: String): Boolean {
        if (isGenericCompetition(a) || isGenericCompetition(b)) return true
        val na = a.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        val nb = b.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        return na == nb || na.contains(nb) || nb.contains(na)
    }

    fun isSameMatch(a: FixtureItem, b: FixtureItem): Boolean {
        // Explicit provider ID match is strongest
        if (!a.sportmonksId.isNullOrBlank() && a.sportmonksId == b.sportmonksId) return true
        if (!a.sportStatsId.isNullOrBlank() && a.sportStatsId == b.sportStatsId) return true

        val teamsMatch = normalizeTeamName(a.homeTeam) == normalizeTeamName(b.homeTeam) &&
            normalizeTeamName(a.awayTeam) == normalizeTeamName(b.awayTeam)
        if (!teamsMatch) return false

        val sameDayOrCloseKickoff = a.dateIso == b.dateIso ||
            (a.kickoffEpochMs > 0 && b.kickoffEpochMs > 0 && abs(a.kickoffEpochMs - b.kickoffEpochMs) <= KICKOFF_PROXIMITY_MS)
        if (!sameDayOrCloseKickoff) return false

        return competitionsCompatible(a.competition, b.competition)
    }

    fun merge(existing: FixtureItem, incoming: FixtureItem): FixtureItem {
        val conflicts = mutableListOf<String>()
        existing.conflictNote?.takeIf { it.isNotBlank() }?.let { conflicts.add(it) }

        val incomingScorePresent = incoming.homeScore != null && incoming.awayScore != null
        val existingScorePresent = existing.homeScore != null && existing.awayScore != null
        val crossProvider = (incoming.dataSources - existing.dataSources.toSet()).isNotEmpty()

        val scoreConflict = crossProvider && existingScorePresent && incomingScorePresent &&
            (existing.homeScore != incoming.homeScore || existing.awayScore != incoming.awayScore)
        if (scoreConflict) {
            val note = "Score conflict: ${existing.dataSources.joinToString("/")} reported ${existing.homeScore}-${existing.awayScore} vs ${incoming.dataSources.joinToString("/")} ${incoming.homeScore}-${incoming.awayScore}"
            if (conflicts.none { it == note }) conflicts.add(note)
        }

        val statusConflict = crossProvider &&
            existing.status != MatchStatus.UNKNOWN &&
            incoming.status != MatchStatus.UNKNOWN &&
            existing.status != incoming.status &&
            !(existing.status == MatchStatus.SCHEDULED && incoming.status.isLive) &&
            !(existing.status.isLive && incoming.status.isFinished)
        if (statusConflict) {
            val note = "Status conflict: ${existing.status.label} vs ${incoming.status.label}"
            if (conflicts.none { it == note }) conflicts.add(note)
        }

        // Priority rule: fresher sync wins; on tie prefer Sportmonks for live/structured detail
        val preferIncoming = when {
            incoming.lastSyncedAtMs > existing.lastSyncedAtMs -> true
            incoming.lastSyncedAtMs == existing.lastSyncedAtMs && incoming.dataSources.contains("Sportmonks") -> true
            else -> false
        }

        val chosenHomeScore = when {
            scoreConflict && preferIncoming -> incoming.homeScore
            scoreConflict -> existing.homeScore
            else -> incoming.homeScore ?: existing.homeScore
        }
        val chosenAwayScore = when {
            scoreConflict && preferIncoming -> incoming.awayScore
            scoreConflict -> existing.awayScore
            else -> incoming.awayScore ?: existing.awayScore
        }
        val chosenStatus = when {
            incoming.status == MatchStatus.UNKNOWN -> existing.status
            existing.status == MatchStatus.UNKNOWN -> incoming.status
            incoming.status.isFinished -> incoming.status
            existing.status.isFinished -> existing.status
            statusConflict && !preferIncoming -> existing.status
            else -> incoming.status
        }

        return existing.copy(
            sportStatsId = incoming.sportStatsId ?: existing.sportStatsId,
            sportmonksId = incoming.sportmonksId ?: existing.sportmonksId,
            sportmonksSeasonId = incoming.sportmonksSeasonId ?: existing.sportmonksSeasonId,
            sportmonksHomeTeamId = incoming.sportmonksHomeTeamId ?: existing.sportmonksHomeTeamId,
            sportmonksAwayTeamId = incoming.sportmonksAwayTeamId ?: existing.sportmonksAwayTeamId,
            homeLogoUrl = incoming.homeLogoUrl ?: existing.homeLogoUrl,
            awayLogoUrl = incoming.awayLogoUrl ?: existing.awayLogoUrl,
            homeScore = chosenHomeScore,
            awayScore = chosenAwayScore,
            halfTimeScore = incoming.halfTimeScore ?: existing.halfTimeScore,
            competition = if (isGenericCompetition(existing.competition)) incoming.competition else existing.competition,
            competitionCode = incoming.competitionCode ?: existing.competitionCode,
            country = if (existing.country == "International" && incoming.country != "International") incoming.country else existing.country,
            kickoffEpochMs = if (incoming.kickoffEpochMs > 0) incoming.kickoffEpochMs else existing.kickoffEpochMs,
            status = chosenStatus,
            minuteLabel = incoming.minuteLabel ?: existing.minuteLabel,
            venue = incoming.venue ?: existing.venue,
            homeForm = incoming.homeForm ?: existing.homeForm,
            awayForm = incoming.awayForm ?: existing.awayForm,
            homeStandingPos = incoming.homeStandingPos ?: existing.homeStandingPos,
            awayStandingPos = incoming.awayStandingPos ?: existing.awayStandingPos,
            h2hSummary = incoming.h2hSummary ?: existing.h2hSummary,
            statisticsSummary = incoming.statisticsSummary ?: existing.statisticsSummary,
            lineupsSummary = incoming.lineupsSummary ?: existing.lineupsSummary,
            conflictNote = conflicts.takeIf { it.isNotEmpty() }?.distinct()?.joinToString(" • "),
            dataSources = (existing.dataSources + incoming.dataSources).distinct(),
            lastSyncedAtMs = maxOf(existing.lastSyncedAtMs, incoming.lastSyncedAtMs),
            isFromCache = false
        )
    }
}
