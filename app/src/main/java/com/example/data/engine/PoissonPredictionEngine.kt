package com.example.data.engine

import com.example.data.model.ConfidenceLevel
import com.example.data.model.FixtureItem
import com.example.data.model.MatchPrediction
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Real mathematical football prediction engine based on the Poisson goal distribution
 * with a light Dixon-Coles low-score correlation adjustment.
 *
 * Guarantees mathematical consistency across all 4 core prediction markets:
 * - 1X2 probabilities strictly sum to 100%
 * - Every Over/Under threshold pair strictly sums to 100% and is monotonically non-increasing
 * - BTTS Yes + No strictly sum to 100%
 * - Double Chance values are derived directly from the rounded 1X2 probabilities:
 *   1X = Home + Draw, X2 = Away + Draw, 12 = Home + Away
 *
 * Confidence is strictly gated by data completeness and model margin.
 */
object PoissonPredictionEngine {

    private const val MAX_GOALS = 10
    private const val BASE_HOME_XG = 1.48
    private const val BASE_AWAY_XG = 1.18
    private const val DIXON_COLES_RHO = -0.05

    fun calculate(fixture: FixtureItem): MatchPrediction {
        val limitations = mutableListOf<String>()
        var completeness = 0

        // Baseline league-average priors adjusted for home advantage
        var homeAttack = 1.0
        var homeDefense = 1.0
        var awayAttack = 1.0
        var awayDefense = 1.0

        // 1. Direct goal averages (highest weight)
        if (fixture.homeGoalsForAvg != null && fixture.homeGoalsAgainstAvg != null) {
            homeAttack = (fixture.homeGoalsForAvg / BASE_HOME_XG).coerceIn(0.45, 2.2)
            homeDefense = (fixture.homeGoalsAgainstAvg / BASE_AWAY_XG).coerceIn(0.45, 2.2)
            completeness += 25
        } else {
            limitations.add("Home team goal averages unavailable (using baseline prior)")
        }

        if (fixture.awayGoalsForAvg != null && fixture.awayGoalsAgainstAvg != null) {
            awayAttack = (fixture.awayGoalsForAvg / BASE_AWAY_XG).coerceIn(0.45, 2.2)
            awayDefense = (fixture.awayGoalsAgainstAvg / BASE_HOME_XG).coerceIn(0.45, 2.2)
            completeness += 25
        } else {
            limitations.add("Away team goal averages unavailable (using baseline prior)")
        }

        // 2. Recent form string adjustment ("WWDLW")
        val homeFormScore = parseFormFactor(fixture.homeForm)
        val awayFormScore = parseFormFactor(fixture.awayForm)
        if (homeFormScore != null && awayFormScore != null) {
            homeAttack *= (0.88 + 0.24 * homeFormScore)
            awayAttack *= (0.88 + 0.24 * awayFormScore)
            homeDefense *= (1.12 - 0.22 * homeFormScore)
            awayDefense *= (1.12 - 0.22 * awayFormScore)
            completeness += 18
        } else {
            limitations.add("Recent 5-match form records incomplete")
        }

        // 3. League standings relative strength adjustment
        if (fixture.homeStandingPos != null && fixture.awayStandingPos != null) {
            val posDiff = (fixture.awayStandingPos - fixture.homeStandingPos).coerceIn(-18, 18)
            val adj = posDiff * 0.012
            homeAttack *= (1.0 + adj).coerceIn(0.80, 1.24)
            awayAttack *= (1.0 - adj).coerceIn(0.80, 1.24)
            completeness += 14
        } else {
            limitations.add("League standings positions unavailable")
        }

        // 4. Clean sheets & failed-to-score rates
        if (fixture.homeCleanSheetsRate != null && fixture.awayCleanSheetsRate != null) {
            awayAttack *= (1.08 - 0.22 * fixture.homeCleanSheetsRate.coerceIn(0.0, 1.0))
            homeAttack *= (1.08 - 0.22 * fixture.awayCleanSheetsRate.coerceIn(0.0, 1.0))
            completeness += 10
        }

        // 5. Head-to-head and live statistics presence
        if (!fixture.h2hSummary.isNullOrBlank()) {
            completeness += 8
        } else {
            limitations.add("Historical head-to-head record unavailable")
        }

        val homeXg = (BASE_HOME_XG * homeAttack * awayDefense).coerceIn(0.35, 3.80)
        val awayXg = (BASE_AWAY_XG * awayAttack * homeDefense).coerceIn(0.30, 3.50)

        // Build normalized scoreline probability matrix (0..MAX_GOALS)
        val matrix = Array(MAX_GOALS + 1) { DoubleArray(MAX_GOALS + 1) }
        var totalMass = 0.0
        for (h in 0..MAX_GOALS) {
            val ph = poissonPmf(h, homeXg)
            for (a in 0..MAX_GOALS) {
                val pa = poissonPmf(a, awayXg)
                val tau = dixonColesTau(h, a, homeXg, awayXg, DIXON_COLES_RHO)
                val cell = (ph * pa * tau).coerceAtLeast(0.0)
                matrix[h][a] = cell
                totalMass += cell
            }
        }
        val norm = if (totalMass > 0.0) totalMass else 1.0

        var pHome = 0.0
        var pDraw = 0.0
        var pAway = 0.0
        var pOver05 = 0.0
        var pOver15 = 0.0
        var pOver25 = 0.0
        var pOver35 = 0.0
        var pBttsYes = 0.0

        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val p = matrix[h][a] / norm
                when {
                    h > a -> pHome += p
                    h == a -> pDraw += p
                    else -> pAway += p
                }
                val total = h + a
                if (total >= 1) pOver05 += p
                if (total >= 2) pOver15 += p
                if (total >= 3) pOver25 += p
                if (total >= 4) pOver35 += p
                if (h >= 1 && a >= 1) pBttsYes += p
            }
        }

        // Largest-remainder rounding guarantees 1X2 strictly sums to 100
        val (homePct, drawPct, awayPct) = roundToSum100(pHome, pDraw, pAway)

        // Monotonic complementary Over/Under lines
        val over05Pct = (pOver05 * 100.0).roundToInt().coerceIn(0, 100)
        val over15Pct = (pOver15 * 100.0).roundToInt().coerceIn(0, over05Pct)
        val over25Pct = (pOver25 * 100.0).roundToInt().coerceIn(0, over15Pct)
        val over35Pct = (pOver35 * 100.0).roundToInt().coerceIn(0, over25Pct)

        // BTTS strictly sums to 100
        val bttsYesPct = (pBttsYes * 100.0).roundToInt().coerceIn(0, 100)
        val bttsNoPct = 100 - bttsYesPct

        // Double Chance derived strictly from rounded 1X2
        val dc1X = homePct + drawPct
        val dcX2 = awayPct + drawPct
        val dc12 = homePct + awayPct

        val maxProb = maxOf(homePct, drawPct, awayPct)
        val clampedCompleteness = completeness.coerceIn(15, 100)
        val confidence = when {
            clampedCompleteness >= 70 && maxProb >= 52 -> ConfidenceLevel.HIGH
            clampedCompleteness >= 42 && maxProb >= 42 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }

        val limitationsText = if (limitations.isEmpty()) {
            "Core historical and form metrics supplied; football variance still applies."
        } else {
            limitations.joinToString("; ") + "."
        }

        val reasonsText = buildString {
            append("Poisson goal model projects ${fmt(homeXg)} xG for ${fixture.homeTeam} ")
            append("and ${fmt(awayXg)} xG for ${fixture.awayTeam} ")
            append("(${fmt(homeXg + awayXg)} combined xG). ")
            append("Data completeness: $clampedCompleteness%. ")
            if (fixture.homeForm != null && fixture.awayForm != null) {
                append("Recent form: ${fixture.homeForm} vs ${fixture.awayForm}. ")
            }
            if (fixture.homeStandingPos != null && fixture.awayStandingPos != null) {
                append("League positions: #${fixture.homeStandingPos} vs #${fixture.awayStandingPos}.")
            }
        }

        return MatchPrediction(
            fixtureId = fixture.stableId,
            calculatedAtMs = System.currentTimeMillis(),
            homeXg = homeXg,
            awayXg = awayXg,
            homeWinProb = homePct,
            drawProb = drawPct,
            awayWinProb = awayPct,
            over05Prob = over05Pct,
            over15Prob = over15Pct,
            under15Prob = 100 - over15Pct,
            over25Prob = over25Pct,
            under25Prob = 100 - over25Pct,
            over35Prob = over35Pct,
            under35Prob = 100 - over35Pct,
            bttsYesProb = bttsYesPct,
            bttsNoProb = bttsNoPct,
            dc1XProb = dc1X,
            dcX2Prob = dcX2,
            dc12Prob = dc12,
            confidence = confidence,
            dataCompletenessPct = clampedCompleteness,
            modelLimitations = limitationsText,
            statsReasons = reasonsText
        )
    }

    private fun parseFormFactor(form: String?): Double? {
        if (form.isNullOrBlank()) return null
        val chars = form.uppercase(Locale.ROOT).filter { it == 'W' || it == 'D' || it == 'L' }
        if (chars.isEmpty()) return null
        val points = chars.sumOf {
            when (it) {
                'W' -> 3
                'D' -> 1
                else -> 0
            }
        }
        return points.toDouble() / (chars.length * 3.0)
    }

    private fun poissonPmf(k: Int, lambda: Double): Double {
        if (lambda <= 0.0) return if (k == 0) 1.0 else 0.0
        var logFact = 0.0
        for (i in 2..k) logFact += ln(i.toDouble())
        return exp(k * ln(lambda) - lambda - logFact)
    }

    private fun dixonColesTau(x: Int, y: Int, lambda: Double, mu: Double, rho: Double): Double = when {
        x == 0 && y == 0 -> (1.0 - lambda * mu * rho).coerceAtLeast(0.05)
        x == 0 && y == 1 -> (1.0 + lambda * rho).coerceAtLeast(0.05)
        x == 1 && y == 0 -> (1.0 + mu * rho).coerceAtLeast(0.05)
        x == 1 && y == 1 -> (1.0 - rho).coerceAtLeast(0.05)
        else -> 1.0
    }

    private fun roundToSum100(a: Double, b: Double, c: Double): Triple<Int, Int, Int> {
        val raw = listOf(a * 100.0, b * 100.0, c * 100.0)
        val floored = raw.map { it.toInt() }.toMutableList()
        var remainder = 100 - floored.sum()
        val fracIndices = raw.mapIndexed { idx, value -> idx to (value - floored[idx]) }
            .sortedByDescending { it.second }
        var cursor = 0
        while (remainder > 0) {
            floored[fracIndices[cursor % 3].first]++
            remainder--
            cursor++
        }
        while (remainder < 0) {
            val idx = fracIndices[(2 - (cursor % 3)).coerceIn(0, 2)].first
            if (floored[idx] > 0) {
                floored[idx]--
                remainder++
            }
            cursor++
        }
        return Triple(floored[0], floored[1], floored[2])
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
