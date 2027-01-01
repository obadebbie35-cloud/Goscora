package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConfidenceLevel
import com.example.data.model.FixtureWithPrediction
import com.example.data.model.MarketCategory
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.ConnectionStatusBanner
import com.example.ui.components.HonestEmptyState
import com.example.ui.components.LoadingFixturesCard
import com.example.ui.components.ProbabilityRow
import com.example.ui.state.GoscoraUiState
import com.example.ui.theme.CyanAccent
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
fun PredictionsScreen(
    uiState: GoscoraUiState,
    onSelectMarket: (MarketCategory) -> Unit,
    onSelectConfidence: (ConfidenceLevel?) -> Unit,
    onGenerateAi: (String) -> Unit,
    onManualRefresh: () -> Unit,
    onMatchClick: (String) -> Unit
) {
    val modeledFixtures = uiState.allFixtures
        .filter { it.prediction != null }
        .filter { uiState.selectedConfidenceFilter == null || it.prediction?.confidence == uiState.selectedConfidenceFilter }
        .sortedBy { it.fixture.kickoffEpochMs }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Predictions",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Poisson goal modelling across all 4 core markets",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // 4 Core Market Tabs
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MarketCategory.entries) { market ->
                    val selected = uiState.selectedMarketTab == market
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectMarket(market) },
                        label = { Text(market.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldContainer,
                            selectedLabelColor = EmeraldBright,
                            containerColor = NavySurface,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            selectedBorderColor = EmeraldPrimary,
                            borderColor = NavyBorder
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("market_tab_${market.name.lowercase()}")
                    )
                }
            }
        }

        // Confidence Filter
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = uiState.selectedConfidenceFilter == null,
                        onClick = { onSelectConfidence(null) },
                        label = { Text("All Confidence") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NavyElevated,
                            selectedLabelColor = CyanAccent,
                            containerColor = NavySurface,
                            labelColor = TextTertiary
                        ),
                        modifier = Modifier.height(48.dp)
                    )
                }
                items(ConfidenceLevel.entries) { level ->
                    val selected = uiState.selectedConfidenceFilter == level
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectConfidence(if (selected) null else level) },
                        label = { Text("${level.label} Conf.") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NavyElevated,
                            selectedLabelColor = CyanAccent,
                            containerColor = NavySurface,
                            labelColor = TextTertiary
                        ),
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        if (!uiState.isOnline) {
            item {
                ConnectionStatusBanner(
                    message = "No internet connection. Showing cached predictions until connectivity returns.",
                    isOffline = true,
                    isRefreshing = uiState.isRefreshing,
                    onRetry = onManualRefresh
                )
            }
        } else if (!uiState.syncNotice.isNullOrBlank()) {
            item {
                ConnectionStatusBanner(
                    message = uiState.syncNotice,
                    isOffline = false,
                    isRefreshing = uiState.isRefreshing,
                    onRetry = onManualRefresh
                )
            }
        }

        if (uiState.isRefreshing && modeledFixtures.isEmpty()) {
            item {
                LoadingFixturesCard(label = "Loading fixtures and Poisson predictions...")
            }
        } else if (modeledFixtures.isEmpty()) {
            item {
                HonestEmptyState(
                    title = "No Predictions Available Yet",
                    message = when {
                        !uiState.isOnline -> "Reconnect to Wi-Fi or mobile data to load football predictions."
                        !uiState.syncNotice.isNullOrBlank() -> uiState.syncNotice
                        uiState.selectedConfidenceFilter != null -> "No fixtures match the selected confidence filter."
                        else -> "Predictions appear automatically as soon as live fixtures finish syncing."
                    },
                    actionLabel = if (uiState.selectedConfidenceFilter != null) "Reset Filter" else "Refresh Matches",
                    onAction = {
                        if (uiState.selectedConfidenceFilter != null) onSelectConfidence(null) else onManualRefresh()
                    },
                    showSetupIcon = false
                )
            }
        } else {
            items(modeledFixtures, key = { it.fixture.stableId }) { item ->
                MarketPredictionCard(
                    item = item,
                    market = uiState.selectedMarketTab,
                    timezoneId = uiState.timezoneId,
                    isGeneratingAi = item.fixture.stableId in uiState.generatingAiIds,
                    hasGroq = uiState.hasGroqConfigured,
                    onGenerateAi = { onGenerateAi(item.fixture.stableId) },
                    onClick = { onMatchClick(item.fixture.stableId) }
                )
            }
        }
    }
}

@Composable
private fun MarketPredictionCard(
    item: FixtureWithPrediction,
    market: MarketCategory,
    timezoneId: String,
    isGeneratingAi: Boolean,
    hasGroq: Boolean,
    onGenerateAi: () -> Unit,
    onClick: () -> Unit
) {
    val f = item.fixture
    val p = item.prediction ?: return

    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "${f.homeTeam} vs ${f.awayTeam}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${f.competition} • ${DateTimeUtils.formatMatchDate(f.kickoffEpochMs, timezoneId)} ${DateTimeUtils.formatKickoffTime(f.kickoffEpochMs, timezoneId)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ConfidenceBadge(level = p.confidence)
            }

            when (market) {
                MarketCategory.MATCH_WINNER -> {
                    ProbabilityRow("1 • ${f.homeTeam}", p.homeWinProb, p.homeWinProb == p.strongest1X2Prob)
                    ProbabilityRow("X • Draw", p.drawProb, p.drawProb == p.strongest1X2Prob, CyanAccent)
                    ProbabilityRow("2 • ${f.awayTeam}", p.awayWinProb, p.awayWinProb == p.strongest1X2Prob)
                }
                MarketCategory.OVER_UNDER -> {
                    p.overUnderLines.forEach { line ->
                        ProbabilityRow(
                            label = if (line.threshold == 0.5) "Over 0.5 Goals" else "${line.recommendedSide} Goals (${line.overProb}% O / ${line.underProb}% U)",
                            percent = if (line.threshold == 0.5) line.overProb else line.recommendedProb,
                            highlight = line.recommendedProb >= 60,
                            accentColor = if (line.overProb >= line.underProb) EmeraldPrimary else CyanAccent
                        )
                    }
                }
                MarketCategory.BTTS -> {
                    ProbabilityRow("BTTS Yes (Both Score)", p.bttsYesProb, p.bttsYesProb >= p.bttsNoProb)
                    ProbabilityRow("BTTS No (At least one blank)", p.bttsNoProb, p.bttsNoProb > p.bttsYesProb, CyanAccent)
                }
                MarketCategory.DOUBLE_CHANCE -> {
                    ProbabilityRow("1X (Home Win or Draw)", p.dc1XProb, p.dc1XProb >= p.dcX2Prob && p.dc1XProb >= p.dc12Prob)
                    ProbabilityRow("X2 (Away Win or Draw)", p.dcX2Prob, p.dcX2Prob >= p.dc1XProb && p.dcX2Prob >= p.dc12Prob, CyanAccent)
                    ProbabilityRow("12 (Either Team Wins)", p.dc12Prob, p.dc12Prob >= p.dc1XProb && p.dc12Prob >= p.dcX2Prob)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "xG ${String.format(Locale.US, "%.2f", p.homeXg)} - ${String.format(Locale.US, "%.2f", p.awayXg)} • Data ${p.dataCompletenessPct}%",
                    style = NumericStyle.copy(fontSize = 11.sp),
                    color = TextTertiary
                )
                if (p.aiSummary.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onGenerateAi,
                        enabled = !isGeneratingAi && hasGroq,
                        border = BorderStroke(1.dp, if (hasGroq) CyanAccent.copy(alpha = 0.5f) else NavyBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        if (isGeneratingAi) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = if (hasGroq) CyanAccent else TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (hasGroq) "AI Insight" else "Insight N/A",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasGroq) CyanAccent else TextTertiary
                        )
                    }
                } else {
                    Text(
                        text = "AI Insight Ready →",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent
                    )
                }
            }
        }
    }
}
