package com.example

import com.example.data.engine.PoissonPredictionEngine
import com.example.data.model.FixtureItem
import com.example.data.model.MatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoissonPredictionEngineTest {

    @Test
    fun probabilitiesAreMathematicallyConsistentAcrossAllFourMarkets() {
        val sampleFixture = FixtureItem(
            stableId = "2026-12-30_alpha_vs_beta",
            homeTeam = "Alpha FC",
            awayTeam = "Beta SC",
            competition = "Test League",
            country = "Testland",
            dateIso = "2026-12-30",
            kickoffEpochMs = 1_798_600_000_000L,
            status = MatchStatus.SCHEDULED,
            homeForm = "WWWDW",
            awayForm = "LDWLL",
            homeStandingPos = 2,
            awayStandingPos = 14,
            homeGoalsForAvg = 2.1,
            homeGoalsAgainstAvg = 0.8,
            awayGoalsForAvg = 1.0,
            awayGoalsAgainstAvg = 1.7,
            homeCleanSheetsRate = 0.45,
            awayCleanSheetsRate = 0.15,
            h2hSummary = "Last 5: 3W 1D 1L"
        )

        val pred = PoissonPredictionEngine.calculate(sampleFixture)

        // 1X2 strictly sums to 100
        assertEquals(100, pred.homeWinProb + pred.drawProb + pred.awayWinProb)

        // Over/Under threshold pairs strictly sum to 100
        assertEquals(100, pred.over15Prob + pred.under15Prob)
        assertEquals(100, pred.over25Prob + pred.under25Prob)
        assertEquals(100, pred.over35Prob + pred.under35Prob)

        // Monotonic Over probabilities
        assertTrue(pred.over05Prob >= pred.over15Prob)
        assertTrue(pred.over15Prob >= pred.over25Prob)
        assertTrue(pred.over25Prob >= pred.over35Prob)

        // BTTS strictly sums to 100
        assertEquals(100, pred.bttsYesProb + pred.bttsNoProb)

        // Double Chance exact derivation from 1X2
        assertEquals(pred.homeWinProb + pred.drawProb, pred.dc1XProb)
        assertEquals(pred.awayWinProb + pred.drawProb, pred.dcX2Prob)
        assertEquals(pred.homeWinProb + pred.awayWinProb, pred.dc12Prob)

        // Stronger home stats should yield higher home win prob than away win prob
        assertTrue(pred.homeWinProb > pred.awayWinProb)
    }

    @Test
    fun missingStatsLowerCompletenessAndDiscloseLimitations() {
        val sparseFixture = FixtureItem(
            stableId = "2026-12-30_gamma_vs_delta",
            homeTeam = "Gamma",
            awayTeam = "Delta",
            competition = "Sparse Cup",
            country = "Elsewhere",
            dateIso = "2026-12-30",
            kickoffEpochMs = 1_798_600_000_000L,
            status = MatchStatus.SCHEDULED
        )

        val pred = PoissonPredictionEngine.calculate(sparseFixture)
        assertEquals(100, pred.homeWinProb + pred.drawProb + pred.awayWinProb)
        assertTrue(pred.dataCompletenessPct < 40)
        assertTrue(pred.modelLimitations.isNotBlank())
    }
}
