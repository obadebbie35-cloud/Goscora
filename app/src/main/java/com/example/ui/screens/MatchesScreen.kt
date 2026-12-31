package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DateScope
import com.example.data.model.FixtureWithPrediction
import com.example.ui.components.ConnectionStatusBanner
import com.example.ui.components.FixturePredictionCard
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
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchesScreen(
    uiState: GoscoraUiState,
    filteredFixtures: List<FixtureWithPrediction>,
    onSearchChange: (String) -> Unit,
    onSelectScope: (DateScope, String?) -> Unit,
    onSelectCountry: (String) -> Unit,
    onSelectCompetition: (String) -> Unit,
    onManualRefresh: () -> Unit,
    onMatchClick: (String) -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            onSelectScope(DateScope.CUSTOM, sdf.format(Date(millis)))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Apply", color = EmeraldBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Matches",
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "Global fixture discovery across connected providers",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    border = BorderStroke(1.dp, NavyBorder),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("matches_pick_date_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = "Select match date",
                        tint = EmeraldBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = if (uiState.selectedDateScope == DateScope.CUSTOM) uiState.customDateIso else "Date",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                singleLine = true,
                placeholder = { Text("Search team, competition, or country...") },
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
                    .testTag("matches_search_input")
            )
        }

        item {
            LastUpdatedStrip(
                lastExternalSyncMs = uiState.lastExternalSyncMs,
                nowMs = uiState.lastUiTickMs,
                autoRefreshEnabled = uiState.autoRefreshEnabled,
                isRefreshing = uiState.isRefreshing,
                onRefreshClick = onManualRefresh
            )
        }

        if (!uiState.isOnline) {
            item {
                ConnectionStatusBanner(
                    message = "Offline. Showing cached matches until internet returns.",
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

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DateScope.entries.filter { it != DateScope.CUSTOM }) { scope ->
                    val selected = uiState.selectedDateScope == scope
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectScope(scope, null) },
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
                        modifier = Modifier.height(48.dp)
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

        item {
            Text(
                text = if (uiState.selectedDateScope == DateScope.CUSTOM) {
                    "${filteredFixtures.size} matches on ${uiState.customDateIso}"
                } else {
                    "${filteredFixtures.size} ${uiState.selectedDateScope.label.lowercase()} matches"
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }

        if (uiState.isRefreshing && filteredFixtures.isEmpty()) {
            item {
                LoadingFixturesCard(label = "Loading football fixtures...")
            }
        } else if (filteredFixtures.isEmpty()) {
            item {
                HonestEmptyState(
                    title = if (!uiState.isOnline) "Offline — No Cached Matches" else "No Matches Found",
                    message = when {
                        !uiState.isOnline -> "Reconnect to the internet to load live fixtures."
                        !uiState.hasAnyDataProvider -> "Match data connection is not configured on this device yet."
                        !uiState.syncNotice.isNullOrBlank() -> uiState.syncNotice
                        else -> "No fixtures match your current date, country, competition, or search selection."
                    },
                    actionLabel = "Refresh Fixtures",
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
    }
}
