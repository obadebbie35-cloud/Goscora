package com.example

import com.example.data.engine.FixtureNormalizer
import com.example.data.model.ConnectionState
import com.example.data.model.FixtureItem
import com.example.data.model.MatchStatus
import com.example.data.remote.HttpClientProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FixtureNormalizerAndHttpTest {

    @Test
    fun matchesDuplicatesAcrossProvidersAndRecordsScoreConflict() {
        val ss = FixtureItem(
            stableId = "2026-12-30_arsenal_vs_chelsea",
            sportStatsId = "ss_101",
            homeTeam = "Arsenal FC",
            awayTeam = "Chelsea",
            competition = "Premier League",
            country = "England",
            dateIso = "2026-12-30",
            kickoffEpochMs = 1_798_600_000_000L,
            status = MatchStatus.LIVE,
            homeScore = 1,
            awayScore = 0,
            dataSources = listOf("SportStatsAPI"),
            lastSyncedAtMs = 1000L
        )
        val sm = FixtureItem(
            stableId = "2026-12-30_arsenal_vs_chelsea_sm",
            sportmonksId = "sm_999",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea FC",
            competition = "England Premier League",
            country = "England",
            dateIso = "2026-12-30",
            kickoffEpochMs = 1_798_600_000_000L,
            status = MatchStatus.LIVE,
            homeScore = 2,
            awayScore = 0,
            dataSources = listOf("Sportmonks"),
            lastSyncedAtMs = 2000L
        )

        assertTrue(FixtureNormalizer.isSameMatch(ss, sm))
        val merged = FixtureNormalizer.merge(ss, sm)
        assertEquals("ss_101", merged.sportStatsId)
        assertEquals("sm_999", merged.sportmonksId)
        assertEquals(2, merged.homeScore) // fresher sync wins
        assertEquals(0, merged.awayScore)
        assertNotNull(merged.conflictNote)
        assertTrue(merged.conflictNote!!.contains("Score conflict"))
        assertEquals(2, merged.dataSources.size)
    }

    @Test
    fun doesNotMergeFixturesFromDifferentCompetitionsOrDates() {
        val leagueMatch = FixtureItem(
            stableId = "a",
            homeTeam = "Liverpool FC",
            awayTeam = "Everton",
            competition = "Premier League",
            country = "England",
            dateIso = "2026-12-30",
            kickoffEpochMs = 1_798_600_000_000L,
            status = MatchStatus.SCHEDULED
        )
        val cupMatch = leagueMatch.copy(
            stableId = "b",
            competition = "FA Cup",
            dateIso = "2027-01-05",
            kickoffEpochMs = 1_799_100_000_000L
        )
        assertFalse(FixtureNormalizer.isSameMatch(leagueMatch, cupMatch))
    }

    @Test
    fun classifiesPlanRestrictionAndSanitizesTokens() {
        val (state402, _) = HttpClientProvider.classifyHttpCode(402, "Sportmonks")
        assertEquals(ConnectionState.PLAN_RESTRICTION, state402)

        val (state403Plan, _) = HttpClientProvider.classifyHttpCode(
            403,
            "SportStatsAPI",
            """{"error":"Upgrade your subscription plan"}"""
        )
        assertEquals(ConnectionState.PLAN_RESTRICTION, state403Plan)

        val (state401, _) = HttpClientProvider.classifyHttpCode(401, "Groq AI")
        assertEquals(ConnectionState.INVALID_KEY, state401)

        val scrubbed = HttpClientProvider.sanitize(
            "Error calling Bearer sk_live_secret123&api_token=tok_abc",
            "sk_live_secret123"
        )
        assertFalse(scrubbed.contains("sk_live_secret123"))
        assertFalse(scrubbed.contains("tok_abc"))
    }
}
