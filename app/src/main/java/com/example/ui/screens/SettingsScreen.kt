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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.GoscoraUiState
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyBorder
import com.example.ui.theme.NavyDeepest
import com.example.ui.theme.NavySurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.DateTimeUtils
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    uiState: GoscoraUiState,
    onToggleAutoRefresh: (Boolean) -> Unit,
    onSelectTimezone: (String) -> Unit,
    onClearCache: () -> Unit,
    hasAdminPasscode: suspend () -> Boolean,
    onSetAdminPasscode: suspend (String) -> Boolean,
    onVerifyAdminPasscode: suspend (String) -> Boolean,
    onOpenAdminApiManagement: () -> Unit
) {
    var showTimezoneDialog by remember { mutableStateOf(false) }
    var showAdminDialog by remember { mutableStateOf(false) }
    var isFirstAdminSetup by remember { mutableStateOf(false) }
    var passcodeInput by remember { mutableStateOf("") }
    var passcodeError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    if (showTimezoneDialog) {
        AlertDialog(
            onDismissRequest = { showTimezoneDialog = false },
            containerColor = NavySurface,
            title = { Text("Select Display Timezone", color = TextPrimary) },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(DateTimeUtils.commonTimezones) { tz ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onSelectTimezone(tz)
                                    showTimezoneDialog = false
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(tz, color = if (tz == uiState.timezoneId) EmeraldBright else TextPrimary)
                            if (tz == uiState.timezoneId) {
                                Text("Active", style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimezoneDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    if (showAdminDialog) {
        AlertDialog(
            onDismissRequest = {
                showAdminDialog = false
                passcodeInput = ""
                passcodeError = null
            },
            containerColor = NavySurface,
            title = {
                Text(
                    if (isFirstAdminSetup) "Set Administrator Passcode" else "Administrator Access",
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isFirstAdminSetup) {
                            "Create a passcode (min 4 characters) to protect Settings → Administrator → API Management."
                        } else {
                            "Enter your administrator passcode to manage API connections."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = passcodeInput,
                        onValueChange = {
                            passcodeInput = it
                            passcodeError = null
                        },
                        singleLine = true,
                        label = { Text("Passcode") },
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldPrimary,
                            unfocusedBorderColor = NavyBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_passcode_input")
                    )
                    passcodeError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = CoralAlert)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val ok = if (isFirstAdminSetup) {
                                onSetAdminPasscode(passcodeInput)
                            } else {
                                onVerifyAdminPasscode(passcodeInput)
                            }
                            if (ok) {
                                showAdminDialog = false
                                passcodeInput = ""
                                passcodeError = null
                                onOpenAdminApiManagement()
                            } else {
                                passcodeError = if (isFirstAdminSetup) {
                                    "Passcode must be at least 4 characters."
                                } else {
                                    "Incorrect passcode."
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("admin_passcode_confirm")
                ) {
                    Text(if (isFirstAdminSetup) "Set & Open" else "Unlock", color = EmeraldBright)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAdminDialog = false
                        passcodeInput = ""
                        passcodeError = null
                    }
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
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
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Display, live refresh, and storage preferences",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // User-facing display & refresh preferences
        item {
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Speed, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                            Column {
                                Text("5-Second Live Refresh", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    "Keeps match cards up to date automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = uiState.autoRefreshEnabled,
                            onCheckedChange = onToggleAutoRefresh,
                            colors = SwitchDefaults.colors(checkedThumbColor = NavyDeepest, checkedTrackColor = EmeraldPrimary),
                            modifier = Modifier.testTag("settings_autorefresh_switch")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showTimezoneDialog = true }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Kick-Off Timezone", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(uiState.timezoneId, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
                    }
                }
            }
        }

        // Local cache management
        item {
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Saved Data", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "${uiState.allFixtures.size} cached fixtures stored on device",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedButton(
                        onClick = onClearCache,
                        border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_clear_cache_button")
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, tint = CoralAlert, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Clear Cached Matches", color = CoralAlert)
                    }
                }
            }
        }

        // About Goscora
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Text("About Goscora", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    }
                    Text(
                        text = stringResource(R.string.analytics_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "Goscora v2.0 • com.predict.live",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                }
            }
        }

        // Discreet Administrator section (passcode-protected)
        item {
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        scope.launch {
                            isFirstAdminSetup = !hasAdminPasscode()
                            showAdminDialog = true
                        }
                    }
                    .testTag("settings_admin_entry")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AdminPanelSettings,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Administrator",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "API Management (Passcode Protected)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextTertiary
                    )
                }
            }
        }
    }
}
