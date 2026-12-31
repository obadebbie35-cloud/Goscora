package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FixtureWithPrediction
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.MatchStatusChip
import com.example.ui.components.ProbabilityRow
import com.example.ui.components.TeamCrestBadge
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyBorder
import com.example.ui.theme.NavyDeepest
import com.example.ui.theme.NavyElevated
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.DateTimeUtils
import java.util.Locale

@Composable
fun MatchDetailScreen(
    item: FixtureWithPrediction?,
    timezoneId: String,
    isGeneratingAi: Boolean,
    hasGroqConfigured: Boolean,
    aiFeedbackMessage: String?,
    onBack: () -> Unit,
    onEnrichStats: (String) -> Unit,
    onGenerateAi: (String) -> Unit
) {
    LaunchedEffect(item?.fixture?.stableId) {
        item?.fixture?.stableId?.let(onEnrichStats)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("match_detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Match Analysis",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                item?.let {
                    Text(
                        text = "${it.fixture.country} • ${it.fixture.competition}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        if (item == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Match record not found in local cache.", color = TextSecondary)
            }
            return@Column
        }

        val f = item.fixture
        val p = item.prediction

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Match Banner
            item {
                Surface(
                    color = NavySurface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, NavyBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MatchStatusChip(status = f.status, minuteLabel = f.minuteLabel)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                TeamCrestBadge(name = f.homeTeam, logoUrl = f.homeLogoUrl, size = 56.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = f.homeTeam,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                f.homeForm?.let {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FormDotsRow(it)
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(96.dp)
                            ) {
                                if (f.homeScore != null && f.awayScore != null) {
                                    Text(
                                        text = "${f.homeScore} : ${f.awayScore}",
                                        style = NumericStyle.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
                                        color = TextPrimary
                                    )
                                    f.halfTimeScore?.let {
                                        Text(
                                            text = "HT $it",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextTertiary
                                        )
                                    }
                                } else {
                                    Text(
                                        text = DateTimeUtils.formatKickoffTime(f.kickoffEpochMs, timezoneId),
                                        style = NumericStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                                        color = EmeraldBright
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = DateTimeUtils.formatMatchDate(f.kickoffEpochMs, timezoneId),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                TeamCrestBadge(name = f.awayTeam, logoUrl = f.awayLogoUrl, size = 56.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = f.awayTeam,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                f.awayForm?.let {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FormDotsRow(it)
                                }
                            }
                        }

                        if (f.dataSources.isNotEmpty()) {
                            Text(
                                text = "Sources: ${f.dataSources.joinToString(" + ")} • ${if (f.isFromCache) "Cached" else "Live"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                        }
                    }
                }
            }

            // Available context stats (Standings, H2H, Match stats)
            item {
                Surface(
                    color = NavySurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, NavyBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Context & Available Data",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        DetailInfoRow("League Position", formatPositions(f.homeStandingPos, f.awayStandingPos))
                        DetailInfoRow("Head-to-Head", f.h2hSummary ?: "Not available on current plan/feed")
                        DetailInfoRow("Match Stats", f.statisticsSummary ?: "Pre-match / not yet reported")
                        f.lineupsSummary?.let { DetailInfoRow("Lineups", it) }
                        f.conflictNote?.let { DetailInfoRow("Data Conflict", it) }
                        p?.let {
                            DetailInfoRow(
                                "Expected Goals (xG)",
                                "${String.format(Locale.US, "%.2f", it.homeXg)} vs ${String.format(Locale.US, "%.2f", it.awayXg)}"
                            )
                            DetailInfoRow("Data Completeness", "${it.dataCompletenessPct}%")
                        }
                    }
                }
            }

            if (p != null) {
                // CATEGORY 1 — MATCH WINNER (1X2)
                item {
                    SectionCard(
                        title = "1. Match Winner (1X2)",
                        topSelection = p.strongest1X2Label,
                        confidence = p.confidence
                    ) {
                        ProbabilityRow("1 • ${f.homeTeam} Win", p.homeWinProb, p.homeWinProb == p.strongest1X2Prob)
                        ProbabilityRow("X • Draw", p.drawProb, p.drawProb == p.strongest1X2Prob, CyanAccent)
                        ProbabilityRow("2 • ${f.awayTeam} Win", p.awayWinProb, p.awayWinProb == p.strongest1X2Prob)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = p.aiMatchWinnerReason ?: p.statsReasons,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "Sum check: ${p.homeWinProb + p.drawProb + p.awayWinProb}% (Poisson normalized)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                    }
                }

                // CATEGORY 2 — OVER / UNDER GOALS
                item {
                    SectionCard(
                        title = "2. Over / Under Goals",
                        topSelection = p.strongestOver25Label,
                        confidence = p.confidence
                    ) {
                        ProbabilityRow("Over 0.5 Goals", p.over05Prob, p.over05Prob >= 75)
                        ProbabilityRow("Over 1.5 / Under 1.5", p.over15Prob, p.over15Prob >= p.under15Prob)
                        Text(
                            text = "O1.5: ${p.over15Prob}%  •  U1.5: ${p.under15Prob}%  (sum ${p.over15Prob + p.under15Prob}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        ProbabilityRow("Over 2.5 / Under 2.5", p.over25Prob, p.over25Prob >= p.under25Prob, CyanAccent)
                        Text(
                            text = "O2.5: ${p.over25Prob}%  •  U2.5: ${p.under25Prob}%  (sum ${p.over25Prob + p.under25Prob}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        ProbabilityRow("Over 3.5 / Under 3.5", p.over35Prob, p.over35Prob >= p.under35Prob)
                        Text(
                            text = "O3.5: ${p.over35Prob}%  •  U3.5: ${p.under35Prob}%  (sum ${p.over35Prob + p.under35Prob}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        p.aiGoalsReason?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }

                // CATEGORY 3 — BOTH TEAMS TO SCORE (BTTS)
                item {
                    SectionCard(
                        title = "3. Both Teams to Score (BTTS)",
                        topSelection = "${p.strongestBttsLabel} (${p.strongestBttsProb}%)",
                        confidence = p.confidence
                    ) {
                        ProbabilityRow("BTTS Yes", p.bttsYesProb, p.bttsYesProb >= p.bttsNoProb)
                        ProbabilityRow("BTTS No", p.bttsNoProb, p.bttsNoProb > p.bttsYesProb, CyanAccent)
                        p.aiBttsReason?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Text(
                            text = "Sum check: ${p.bttsYesProb + p.bttsNoProb}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                    }
                }

                // CATEGORY 4 — DOUBLE CHANCE
                item {
                    SectionCard(
                        title = "4. Double Chance",
                        topSelection = p.strongestDoubleChanceLabel,
                        confidence = p.confidence
                    ) {
                        ProbabilityRow("1X (Home Win or Draw)", p.dc1XProb, p.dc1XProb >= p.dcX2Prob && p.dc1XProb >= p.dc12Prob)
                        ProbabilityRow("X2 (Away Win or Draw)", p.dcX2Prob, p.dcX2Prob >= p.dc1XProb && p.dcX2Prob >= p.dc12Prob, CyanAccent)
                        ProbabilityRow("12 (Either Team Wins)", p.dc12Prob, p.dc12Prob >= p.dc1XProb && p.dc12Prob >= p.dcX2Prob)
                        p.aiDoubleChanceReason?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Text(
                            text = "Exact derivation: 1X=1+X (${p.dc1XProb}%), X2=X+2 (${p.dcX2Prob}%), 12=1+2 (${p.dc12Prob}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                    }
                }

                // Model Limitations Transparency
                item {
                    Surface(
                        color = AmberContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Model disclosure: ${p.modelLimitations}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Groq AI Tactical Explanation Card
                item {
                    Surface(
                        color = NavySurface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Groq AI Analysis",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Surface(
                                    color = CyanContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "gpt-oss-120b",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanAccent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            if (!p.aiSummary.isNullOrBlank()) {
                                Text(
                                    text = p.aiSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                                if (p.aiKeyFactors.isNotEmpty()) {
                                    Text(
                                        text = "Key Factors",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = EmeraldBright
                                    )
                                    p.aiKeyFactors.forEach { factor ->
                                        Text(
                                            text = "• $factor",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                p.aiUpsetRisk?.let { risk ->
                                    Surface(
                                        color = NavyElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.WarningAmber,
                                                contentDescription = null,
                                                tint = AmberWarning,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Uncertainty & upset risk: $risk",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = if (hasGroqConfigured) {
                                        "Tap below for a structured AI breakdown of this match's statistical probabilities."
                                    } else {
                                        "Fresh AI insights are temporarily unavailable. All statistical probabilities remain active above."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }

                            if (!p.aiError.isNullOrBlank()) {
                                Text(
                                    text = p.aiError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarning
                                )
                            }
                            if (!aiFeedbackMessage.isNullOrBlank()) {
                                Text(
                                    text = aiFeedbackMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldBright
                                )
                            }

                            if (hasGroqConfigured) {
                                Button(
                                    onClick = { onGenerateAi(f.stableId) },
                                    enabled = !isGeneratingAi,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = Color(0xFF042419)
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("generate_ai_analysis_button")
                                ) {
                                    if (isGeneratingAi) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = Color(0xFF042419),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.size(8.dp))
                                        Text("Generating AI Insight...")
                                    } else {
                                        Text(
                                            text = if (p.aiSummary.isNullOrBlank()) "Generate AI Analysis" else "Refresh AI Analysis",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    topSelection: String,
    confidence: com.example.data.model.ConfidenceLevel,
    content: @Composable () -> Unit
) {
    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                ConfidenceBadge(level = confidence)
            }
            Surface(
                color = EmeraldContainer,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "Strongest Statistical Selection: $topSelection",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBright,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            content()
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun FormDotsRow(form: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        form.takeLast(5).uppercase(Locale.ROOT).forEach { ch ->
            val bg = when (ch) {
                'W' -> EmeraldPrimary
                'D' -> AmberWarning
                else -> Color(0xFFEF4444)
            }
            Surface(
                color = bg.copy(alpha = 0.22f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, bg.copy(alpha = 0.65f))
            ) {
                Text(
                    text = ch.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = bg,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private fun formatPositions(homePos: Int?, awayPos: Int?): String = when {
    homePos != null && awayPos != null -> "#$homePos vs #$awayPos"
    homePos != null -> "Home #$homePos • Away n/a"
    awayPos != null -> "Home n/a • Away #$awayPos"
    else -> "Unavailable from feed"
}
