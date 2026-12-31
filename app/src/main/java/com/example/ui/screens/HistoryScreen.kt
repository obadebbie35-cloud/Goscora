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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EvaluationStatus
import com.example.data.model.PredictionHistoryEntry
import com.example.ui.components.EvaluationBadge
import com.example.ui.components.HonestEmptyState
import com.example.ui.state.GoscoraUiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralAlert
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

@Composable
fun HistoryScreen(
    uiState: GoscoraUiState,
    onSelectFilter: (EvaluationStatus?) -> Unit,
    onMatchClick: (String) -> Unit
) {
    val summary = uiState.accuracySummary
    val filtered = uiState.historyEntries.filter {
        uiState.historyFilter == null || it.status1X2 == uiState.historyFilter
    }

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
                    text = "History & Results",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Real post-match evaluation against stored predictions",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Accuracy KPI card
        item {
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatCell("Evaluated", summary.evaluatedCount.toString(), TextPrimary)
                        StatCell("Pending", summary.pendingCount.toString(), CyanAccent)
                        StatCell("Correct", summary.correct1X2.toString(), EmeraldBright)
                        StatCell("Incorrect", summary.incorrect1X2.toString(), CoralAlert)
                    }

                    BoxDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatCell("1X2 Acc.", summary.accuracy1X2Pct?.let { "$it%" } ?: "—", EmeraldBright)
                        StatCell("O/U 2.5", summary.accuracyOver25Pct?.let { "$it%" } ?: "—", CyanAccent)
                        StatCell("BTTS", summary.accuracyBttsPct?.let { "$it%" } ?: "—", EmeraldBright)
                        StatCell("D. Chance", summary.accuracyDcPct?.let { "$it%" } ?: "—", CyanAccent)
                    }

                    if (!summary.hasEnoughSample) {
                        Text(
                            text = if (summary.evaluatedCount == 0) {
                                "Pending matches are never counted as correct or incorrect. Complete predictions will be evaluated automatically once final scores arrive."
                            } else {
                                "Preliminary sample (${summary.evaluatedCount}/20 completed predictions). Avoid drawing accuracy conclusions before a larger sample is evaluated."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = uiState.historyFilter == null,
                        onClick = { onSelectFilter(null) },
                        label = { Text("All (${uiState.historyEntries.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldContainer,
                            selectedLabelColor = EmeraldBright,
                            containerColor = NavySurface,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = uiState.historyFilter == null,
                            selectedBorderColor = EmeraldPrimary,
                            borderColor = NavyBorder
                        ),
                        modifier = Modifier.height(48.dp)
                    )
                }
                items(listOf(EvaluationStatus.CORRECT, EvaluationStatus.INCORRECT, EvaluationStatus.PENDING)) { st ->
                    val selected = uiState.historyFilter == st
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFilter(if (selected) null else st) },
                        label = { Text(st.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NavyElevated,
                            selectedLabelColor = CyanAccent,
                            containerColor = NavySurface,
                            labelColor = TextSecondary
                        ),
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                HonestEmptyState(
                    title = "No Prediction History Yet",
                    message = "Completed and pending predictions will be archived and evaluated automatically as matches conclude.",
                    actionLabel = "Show All",
                    onAction = { onSelectFilter(null) },
                    showSetupIcon = false
                )
            }
        } else {
            items(filtered, key = { it.fixtureId }) { entry ->
                HistoryEntryCard(entry = entry, onClick = { onMatchClick(entry.fixtureId) })
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = NumericStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
    }
}

@Composable
private fun BoxDivider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(NavyBorder)
    )
}

@Composable
private fun HistoryEntryCard(
    entry: PredictionHistoryEntry,
    onClick: () -> Unit
) {
    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "${entry.homeTeam} vs ${entry.awayTeam}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.competition} • ${entry.dateIso}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
                Text(
                    text = if (entry.actualHomeScore != null && entry.actualAwayScore != null) {
                        "${entry.actualHomeScore} - ${entry.actualAwayScore}"
                    } else {
                        entry.matchStatus.label
                    },
                    style = NumericStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    color = if (entry.actualHomeScore != null) TextPrimary else CyanAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EvaluationBadge(entry.status1X2, "1X2")
                EvaluationBadge(entry.statusOver25, "O/U2.5")
                EvaluationBadge(entry.statusBtts, "BTTS")
                EvaluationBadge(entry.statusDc, "DC")
            }

            Text(
                text = "Picks: ${entry.strongest1X2Pick} • ${entry.strongestOver25Pick} • ${entry.strongestBttsPick} • ${entry.strongestDcPick}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
