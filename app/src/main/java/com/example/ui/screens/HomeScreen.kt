package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.DateScope
import com.example.data.model.FixtureWithPrediction
import com.example.ui.components.ConnectionStatusBanner
import com.example.ui.components.FixturePredictionCard
import com.example.ui.components.GoscoraBrandMark
import com.example.ui.components.HonestEmptyState
import com.example.ui.components.LastUpdatedStrip
import com.example.ui.components.LoadingFixturesCard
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

@Composable
fun HomeScreen(
    uiState: GoscoraUiState,
    filteredFixtures: List<FixtureWithPrediction>,
    onSearchChange: (String) -> Unit,
    onSelectScope: (DateScope) -> Unit,
    onSelectCountry: (String) -> Unit,
    onSelectCompetition: (String) -> Unit,
    onManualRefresh: () -> Unit,
    onMatchClick: (String) -> Unit
) {
    var searchExpanded by remember { mutableStateOf(false) }
    val heroPreview = if (LocalInspectionMode.current) painterResource(R.drawable.img_hero_stadium) else null

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Clean Header Bar — no API setup gear or configuration clutter
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GoscoraBrandMark(size = 38.dp)
                    Column {
                        Text(
                            text = "GOSCORA",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp
                            ),
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.tagline),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldBright
                        )
                    }
                }
                IconButton(
                    onClick = { searchExpanded = !searchExpanded },
                    modifier = Modifier.testTag("home_search_toggle")
                ) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.cd_search),
                        tint = TextPrimary
                    )
                }
            }
        }

        // Expandable search bar
        item {
            AnimatedVisibility(visible = searchExpanded) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    placeholder = { Text("Search team, league or country...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = EmeraldBright) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = NavyBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }
        }

        // Stadium hero card with KPI counters
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NavySurface)
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_stadium,
                    contentDescription = stringResource(R.string.cd_home_hero),
                    placeholder = heroPreview,
                    error = previewPainterFallback(heroPreview),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    NavyDeepest.copy(alpha = 0.92f),
                                    NavyDeepest.copy(alpha = 0.58f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE MATCH INTELLIGENCE",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldBright
                        )
                        Surface(
                            color = NavyDeepest.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = uiState.timezoneId.substringAfterLast('/'),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        HeroMetric("Fixtures", uiState.allFixtures.size.toString(), TextPrimary)
                        HeroMetric("Live Now", uiState.liveCount.toString(), if (uiState.liveCount > 0) EmeraldBright else TextSecondary)
                        HeroMetric("Predicted", uiState.predictedCount.toString(), CyanAccent)
                        HeroMetric("AI Insights", uiState.aiAnalyzedCount.toString(), EmeraldBright)
                    }
                }
            }
        }

        // 5-second auto-refresh status bar
        item {
            LastUpdatedStrip(
                lastExternalSyncMs = uiState.lastExternalSyncMs,
                nowMs = uiState.lastUiTickMs,
                autoRefreshEnabled = uiState.autoRefreshEnabled,
                isRefreshing = uiState.isRefreshing,
                onRefreshClick = onManualRefresh
            )
        }

        // Calm, non-intrusive offline / connection error banner with Retry
        if (!uiState.isOnline) {
            item {
                ConnectionStatusBanner(
                    message = "No internet connection. Showing cached matches until connectivity returns.",
                    isOffline = true,
                    isRefreshing = uiState.isRefreshing,
                    onRetry = onManualRefresh
                )
            }
        } else if (!uiState.syncNotice.isNullOrBlank() && uiState.hasAnyDataProvider) {
            item {
                ConnectionStatusBanner(
                    message = uiState.syncNotice,
                    isOffline = false,
                    isRefreshing = uiState.isRefreshing,
                    onRetry = onManualRefresh
                )
            }
        }

        // Date scope strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val scopes = listOf(
                    DateScope.LIVE,
                    DateScope.TODAY,
                    DateScope.TOMORROW,
                    DateScope.UPCOMING,
                    DateScope.YESTERDAY,
                    DateScope.COMPLETED
                )
                items(scopes) { scope ->
                    val selected = uiState.selectedDateScope == scope
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectScope(scope) },
                        label = { Text(scope.label) },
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
                            .testTag("home_scope_${scope.name.lowercase()}")
                    )
                }
            }
        }

        if (uiState.availableCountries.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.availableCountries) { country ->
                        val selected = uiState.selectedCountry == country
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCountry(country) },
                            label = { Text(country) },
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
        }

        if (uiState.availableCompetitions.size > 2) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.availableCompetitions) { comp ->
                        val selected = uiState.selectedCompetition == comp
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCompetition(comp) },
                            label = { Text(comp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldContainer,
                                selectedLabelColor = EmeraldBright,
                                containerColor = NavySurface,
                                labelColor = TextTertiary
                            ),
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }
        }

        // Section heading
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${uiState.selectedDateScope.label} Fixtures",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "${filteredFixtures.size} matches",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        if (uiState.isRefreshing && filteredFixtures.isEmpty()) {
            item {
                LoadingFixturesCard(label = "Loading ${uiState.selectedDateScope.label.lowercase()} fixtures...")
            }
        } else if (filteredFixtures.isEmpty()) {
            item {
                HonestEmptyState(
                    title = if (!uiState.isOnline) "Offline — No Cached Matches" else "No Matches Right Now",
                    message = when {
                        !uiState.isOnline -> "Reconnect to the internet to fetch the latest football fixtures."
                        !uiState.hasAnyDataProvider -> "Live match data is not connected on this device yet. No sample fixtures are shown."
                        !uiState.syncNotice.isNullOrBlank() -> uiState.syncNotice
                        else -> "No ${uiState.selectedDateScope.label.lowercase()} fixtures are available yet. Matches update automatically as live feeds arrive."
                    },
                    actionLabel = if (!uiState.hasAnyDataProvider) "Retry Connection" else "Refresh Matches",
                    onAction = onManualRefresh,
                    showSetupIcon = false
                )
            }
        } else {
            items(filteredFixtures, key = { it.fixture.stableId }) { item ->
                FixturePredictionCard(
                    item = item,
                    timezoneId = uiState.timezoneId,
                    onClick = { onMatchClick(item.fixture.stableId) }
                )
            }
        }

        // Subtle AI status card — calm, zero API jargon
        item {
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "AI Match Analysis",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = if (uiState.hasGroqConfigured) {
                            "AI match insights are active. Tap any fixture for detailed 1X2, Over/Under, BTTS, and Double Chance breakdowns."
                        } else {
                            "Statistical probabilities update automatically. Fresh AI commentary is temporarily unavailable."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.analytics_disclaimer),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextTertiary
                    )
                }
            }
        }
    }
}

private fun previewPainterFallback(p: androidx.compose.ui.graphics.painter.Painter?) = p

@Composable
private fun HeroMetric(label: String, value: String, color: Color) {
    Column {
        Text(
            text = value,
            style = NumericStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
    }
}
