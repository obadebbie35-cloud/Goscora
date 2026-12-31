package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ApiProvider
import com.example.data.model.ConnectionState
import com.example.data.model.ProviderStatusInfo
import com.example.data.model.ProviderUsageStats
import com.example.data.remote.GoscoraBackendClient
import com.example.ui.components.ConnectionStatePill
import com.example.util.DateTimeUtils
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
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun ApiSetupScreen(
    providerStatuses: Map<ApiProvider, ProviderStatusInfo>,
    usageStats: List<ProviderUsageStats>,
    lastTickMs: Long,
    isQueueRunning: Boolean,
    backendUrl: String?,
    backendState: ConnectionState,
    backendMessage: String,
    isOnline: Boolean,
    hasInternetPermission: Boolean,
    lastSyncNotice: String?,
    onSaveBackendUrl: (String) -> Unit,
    onTestBackendUrl: (String) -> Unit,
    onClearBackendUrl: () -> Unit,
    onSaveKeyOnly: (ApiProvider, String) -> Unit,
    onTestConnection: (ApiProvider, String) -> Unit,
    onDisconnect: (ApiProvider) -> Unit,
    onTriggerAiQueue: () -> Unit,
    onContinueToApp: () -> Unit,
    showBackButton: Boolean = true
) {
    val context = LocalContext.current

    val sportStatsUrl = stringResource(R.string.url_sportstatsapi)
    val sportStatsDocsUrl = stringResource(R.string.url_sportstatsapi_docs)
    val sportmonksUrl = stringResource(R.string.url_sportmonks)
    val sportmonksDocsUrl = stringResource(R.string.url_sportmonks_docs)
    val groqUrl = stringResource(R.string.url_groq)
    val groqDocsUrl = stringResource(R.string.url_groq_docs)

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val ssStatus = providerStatuses[ApiProvider.SPORTSTATSAPI] ?: ProviderStatusInfo(ApiProvider.SPORTSTATSAPI)
    val smStatus = providerStatuses[ApiProvider.SPORTMONKS] ?: ProviderStatusInfo(ApiProvider.SPORTMONKS)
    val groqStatus = providerStatuses[ApiProvider.GROQ] ?: ProviderStatusInfo(ApiProvider.GROQ)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onContinueToApp,
                        modifier = Modifier.testTag("api_setup_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = TextPrimary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.setup_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.setup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Connection Summary Card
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
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Connection Summary",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    SummaryStatusRow("Production Backend", ProviderStatusInfo(ApiProvider.SPORTSTATSAPI, isConfigured = !backendUrl.isNullOrBlank(), state = backendState))
                    SummaryStatusRow("SportStatsAPI", ssStatus)
                    SummaryStatusRow("Sportmonks v3", smStatus)
                    SummaryStatusRow("Groq AI (openai/gpt-oss-120b)", groqStatus)
                }
            }

            // Production Diagnostics Card (admin-only, zero secrets)
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_diagnostics_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Production Diagnostics",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    DiagnosticRow("Network", if (isOnline) "Online (Validated)" else "Offline", if (isOnline) EmeraldBright else CoralAlert)
                    DiagnosticRow("INTERNET Permission", if (hasInternetPermission) "Granted" else "Missing", if (hasInternetPermission) EmeraldBright else CoralAlert)
                    DiagnosticRow("Active Mode", if (!backendUrl.isNullOrBlank()) "HTTPS Backend Proxy" else "Direct Admin Keys", CyanAccent)
                    if (!lastSyncNotice.isNullOrBlank()) {
                        DiagnosticRow("Last Sync Notice", lastSyncNotice, AmberWarning)
                    }
                }
            }

            // Optional HTTPS Production Backend Proxy Card
            BackendProxyCard(
                savedUrl = backendUrl,
                state = backendState,
                message = backendMessage,
                onSave = onSaveBackendUrl,
                onTest = onTestBackendUrl,
                onClear = onClearBackendUrl
            )

            // CARD 1 — SportStatsAPI
            ProviderCredentialCard(
                provider = ApiProvider.SPORTSTATSAPI,
                title = "1. SportStatsAPI",
                subtitle = "Base: api.sportstatsapi.com/api/v1 • Auth: Bearer token. Supports leagues, matches, live, standings, top-scorers & squads.",
                envLabel = "SPORTSTATSAPI_API_KEY",
                icon = Icons.Outlined.SportsSoccer,
                status = ssStatus,
                registerLabel = "Open Account",
                docsLabel = "API Docs",
                onRegisterClick = { openUrl(sportStatsUrl) },
                onDocsClick = { openUrl(sportStatsDocsUrl) },
                onSaveOnly = { key -> onSaveKeyOnly(ApiProvider.SPORTSTATSAPI, key) },
                onTest = { key -> onTestConnection(ApiProvider.SPORTSTATSAPI, key) },
                onDisconnect = { onDisconnect(ApiProvider.SPORTSTATSAPI) },
                testTagPrefix = "sportstats"
            )

            // CARD 2 — Sportmonks
            ProviderCredentialCard(
                provider = ApiProvider.SPORTMONKS,
                title = "2. Sportmonks Football API v3",
                subtitle = "Base: api.sportmonks.com/v3/football • Auth: raw Authorization header (no Bearer). Supports fixtures, H2H, livescores/latest & standings.",
                envLabel = "SPORTMONKS_API_KEY",
                icon = Icons.Outlined.SportsSoccer,
                status = smStatus,
                registerLabel = "Open Account",
                docsLabel = "API Docs",
                onRegisterClick = { openUrl(sportmonksUrl) },
                onDocsClick = { openUrl(sportmonksDocsUrl) },
                onSaveOnly = { key -> onSaveKeyOnly(ApiProvider.SPORTMONKS, key) },
                onTest = { key -> onTestConnection(ApiProvider.SPORTMONKS, key) },
                onDisconnect = { onDisconnect(ApiProvider.SPORTMONKS) },
                testTagPrefix = "sportmonks"
            )

            // CARD 3 — Groq AI
            ProviderCredentialCard(
                provider = ApiProvider.GROQ,
                title = "3. Groq AI",
                subtitle = "Endpoint: api.groq.com/openai/v1/chat/completions • Model: openai/gpt-oss-120b • Auth: Bearer token.",
                envLabel = "GROQ_API_KEY",
                icon = Icons.Outlined.AutoAwesome,
                status = groqStatus,
                registerLabel = "Manage Keys",
                docsLabel = "API Docs",
                onRegisterClick = { openUrl(groqUrl) },
                onDocsClick = { openUrl(groqDocsUrl) },
                onSaveOnly = { key -> onSaveKeyOnly(ApiProvider.GROQ, key) },
                onTest = { key -> onTestConnection(ApiProvider.GROQ, key) },
                onDisconnect = { onDisconnect(ApiProvider.GROQ) },
                testTagPrefix = "groq"
            )

            // Provider Usage Monitor Card (admin-only)
            Surface(
                color = NavySurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_usage_monitor_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Insights,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Provider Usage Monitor",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }

                    if (usageStats.isEmpty()) {
                        Text(
                            text = "No API requests recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    } else {
                        usageStats.forEach { stat ->
                            ProviderUsageCardRow(stat = stat, lastTickMs = lastTickMs)
                        }
                    }

                    if (groqStatus.isConfigured) {
                        OutlinedButton(
                            onClick = onTriggerAiQueue,
                            enabled = !isQueueRunning,
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_trigger_ai_queue_button")
                        ) {
                            if (isQueueRunning) {
                                CircularProgressIndicator(
                                    color = CyanAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Running AI Prediction Queue...",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyanAccent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Run Upcoming AI Prediction Queue",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyanAccent
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                color = NavyElevated.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.security_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Button(
                onClick = onContinueToApp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = Color(0xFF042419)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("continue_to_goscora_button")
            ) {
                Text(
                    text = "Back to Settings",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ProviderUsageCardRow(stat: ProviderUsageStats, lastTickMs: Long) {
    Surface(
        color = NavyElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stat.provider.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
                Text(
                    text = "Last OK: ${DateTimeUtils.formatRelativeAgo(stat.lastSuccessAtMs, lastTickMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (stat.lastSuccessAtMs > 0L) EmeraldBright else TextTertiary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                UsageMetricPill("Req", stat.totalRequests.toString(), TextPrimary)
                UsageMetricPill("Fail", stat.failedRequests.toString(), if (stat.failedRequests > 0) CoralAlert else TextSecondary)
                UsageMetricPill("429s", stat.rateLimitHits.toString(), if (stat.rateLimitHits > 0) AmberWarning else TextSecondary)
                UsageMetricPill("Cache", stat.cachedResponses.toString(), CyanAccent)
            }
            val quotaText = if (stat.remainingQuota != null) {
                val window = stat.quotaWindowLabel?.let { " ($it)" }.orEmpty()
                "Remaining quota: ${stat.remainingQuota}$window"
            } else {
                "Remaining quota: Not exposed by provider"
            }
            Text(
                text = quotaText,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
    }
}

@Composable
private fun UsageMetricPill(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = valueColor,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

@Composable
private fun BackendProxyCard(
    savedUrl: String?,
    state: ConnectionState,
    message: String,
    onSave: (String) -> Unit,
    onTest: (String) -> Unit,
    onClear: () -> Unit
) {
    var inputUrl by remember(savedUrl) { mutableStateOf(savedUrl.orEmpty()) }

    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (state == ConnectionState.CONNECTED) EmeraldPrimary.copy(alpha = 0.55f) else NavyBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_backend_proxy_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = EmeraldContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Dns,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Production Backend Proxy",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Default: ${GoscoraBackendClient.DEFAULT_PRODUCTION_BACKEND_URL} • Keeps all API keys server-side.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            ConnectionStatePill(state = state)

            OutlinedTextField(
                value = inputUrl,
                onValueChange = { inputUrl = it },
                singleLine = true,
                label = { Text("HTTPS Backend Base URL") },
                placeholder = { Text(GoscoraBackendClient.DEFAULT_PRODUCTION_BACKEND_URL) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = NavyBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = EmeraldBright,
                    unfocusedLabelColor = TextSecondary,
                    cursorColor = EmeraldBright
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backend_url_input")
            )

            if (message.isNotBlank()) {
                val color = when (state) {
                    ConnectionState.CONNECTED -> EmeraldBright
                    ConnectionState.TESTING -> CyanAccent
                    ConnectionState.NOT_CONFIGURED -> TextSecondary
                    else -> CoralAlert
                }
                Text(text = message, style = MaterialTheme.typography.bodySmall, color = color)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onSave(inputUrl) },
                    enabled = inputUrl.isNotBlank() && state != ConnectionState.TESTING,
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("backend_save_button")
                ) {
                    Text("Save", style = MaterialTheme.typography.labelLarge, color = EmeraldBright)
                }
                Button(
                    onClick = { onTest(inputUrl) },
                    enabled = state != ConnectionState.TESTING && (inputUrl.isNotBlank() || !savedUrl.isNullOrBlank()),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color(0xFF042419)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("backend_test_button")
                ) {
                    Text("Test Backend", style = MaterialTheme.typography.labelLarge)
                }
                if (!savedUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            inputUrl = ""
                            onClear()
                        },
                        border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralAlert),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("backend_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Clear backend URL",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatusRow(name: String, status: ProviderStatusInfo) {
    val color = when (status.state) {
        ConnectionState.CONNECTED -> EmeraldBright
        ConnectionState.TESTING -> CyanAccent
        ConnectionState.RATE_LIMITED, ConnectionState.PLAN_RESTRICTION -> AmberWarning
        ConnectionState.NOT_CONFIGURED -> if (status.isConfigured) TextPrimary else TextTertiary
        else -> CoralAlert
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = name, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Text(text = status.state.label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun ProviderCredentialCard(
    provider: ApiProvider,
    title: String,
    subtitle: String,
    envLabel: String,
    icon: ImageVector,
    status: ProviderStatusInfo,
    registerLabel: String,
    docsLabel: String,
    onRegisterClick: () -> Unit,
    onDocsClick: () -> Unit,
    onSaveOnly: (String) -> Unit,
    onTest: (String) -> Unit,
    onDisconnect: () -> Unit,
    testTagPrefix: String
) {
    var inputKey by remember(provider) { mutableStateOf("") }
    var showKey by remember(provider) { mutableStateOf(false) }

    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (status.state == ConnectionState.CONNECTED) EmeraldPrimary.copy(alpha = 0.55f) else NavyBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Surface(
                        color = EmeraldContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = EmeraldBright,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Text(
                            text = envLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanAccent
                        )
                    }
                }
            }

            ConnectionStatePill(state = status.state)

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (status.isConfigured) {
                Surface(
                    color = NavyElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = status.maskedHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = inputKey,
                onValueChange = { inputKey = it },
                singleLine = true,
                label = { Text(if (status.isConfigured) "Update $envLabel" else "Enter $envLabel") },
                placeholder = { Text("Paste key securely") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { showKey = !showKey },
                        modifier = Modifier.testTag("${testTagPrefix}_toggle_visibility")
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = stringResource(R.string.cd_toggle_visibility),
                            tint = TextSecondary
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = NavyBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedLabelColor = EmeraldBright,
                    unfocusedLabelColor = TextSecondary,
                    cursorColor = EmeraldBright
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_key_input")
            )

            if (status.message.isNotBlank()) {
                val msgColor = when (status.state) {
                    ConnectionState.CONNECTED -> EmeraldBright
                    ConnectionState.TESTING -> CyanAccent
                    ConnectionState.RATE_LIMITED, ConnectionState.PLAN_RESTRICTION -> AmberWarning
                    ConnectionState.NOT_CONFIGURED -> TextSecondary
                    else -> CoralAlert
                }
                Text(
                    text = status.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = msgColor
                )
            }

            // Separate Save and Test Connection actions (never marks CONNECTED on Save alone)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        onSaveOnly(inputKey)
                        inputKey = ""
                        showKey = false
                    },
                    enabled = inputKey.trim().length >= 8 && status.state != ConnectionState.TESTING,
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Save,
                        contentDescription = null,
                        tint = EmeraldBright,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Save", style = MaterialTheme.typography.labelLarge, color = EmeraldBright)
                }

                Button(
                    onClick = {
                        val toTest = inputKey
                        onTest(toTest)
                        inputKey = ""
                        showKey = false
                    },
                    enabled = status.state != ConnectionState.TESTING && (inputKey.isNotBlank() || status.isConfigured),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color(0xFF042419)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${testTagPrefix}_test_button")
                ) {
                    if (status.state == ConnectionState.TESTING) {
                        CircularProgressIndicator(
                            color = Color(0xFF042419),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                    }
                    Text(
                        text = if (provider == ApiProvider.GROQ) "Test AI" else "Test Connection",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (status.isConfigured) {
                    OutlinedButton(
                        onClick = {
                            inputKey = ""
                            onDisconnect()
                        },
                        border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralAlert),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("${testTagPrefix}_disconnect_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Disconnect ${provider.displayName}",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onRegisterClick,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_register_link")
                ) {
                    Text(registerLabel, style = MaterialTheme.typography.labelLarge, color = CyanAccent)
                    Spacer(modifier = Modifier.size(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = stringResource(R.string.cd_open_link),
                        tint = CyanAccent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                TextButton(
                    onClick = onDocsClick,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_docs_link")
                ) {
                    Text(docsLabel, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Spacer(modifier = Modifier.size(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open documentation",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
