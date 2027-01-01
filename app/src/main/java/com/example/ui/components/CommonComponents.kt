package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ConfidenceLevel
import com.example.data.model.ConnectionState
import com.example.data.model.EvaluationStatus
import com.example.data.model.FixtureWithPrediction
import com.example.data.model.MatchStatus
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyBorder
import com.example.ui.theme.NavyElevated
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.DateTimeUtils
import java.util.Locale

@Composable
fun GoscoraBrandMark(size: Dp = 32.dp) {
    val preview = if (LocalInspectionMode.current) painterResource(R.drawable.ic_goscora_logo) else null
    AsyncImage(
        model = R.drawable.ic_goscora_logo,
        contentDescription = stringResource(R.string.cd_goscora_logo),
        placeholder = preview,
        error = preview,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .border(1.dp, EmeraldPrimary.copy(alpha = 0.45f), RoundedCornerShape(size * 0.28f))
    )
}

@Composable
fun TeamCrestBadge(
    name: String,
    logoUrl: String?,
    size: Dp = 36.dp
) {
    val initials = name.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { "FC" }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(NavyElevated)
            .border(1.dp, NavyBorder, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!logoUrl.isNullOrBlank() && logoUrl.startsWith("https://")) {
            AsyncImage(
                model = logoUrl,
                contentDescription = "$name crest",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(size * 0.72f)
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = initials,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.31f).sp
                ),
                color = EmeraldBright,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ConfidenceBadge(level: ConfidenceLevel) {
    val (bg, fg) = when (level) {
        ConfidenceLevel.HIGH -> EmeraldContainer to EmeraldBright
        ConfidenceLevel.MEDIUM -> AmberContainer to AmberWarning
        ConfidenceLevel.LOW -> CoralContainer to CoralAlert
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Text(
            text = "${level.label} Conf.",
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ConnectionStatePill(state: ConnectionState) {
    val (bg, fg) = when (state) {
        ConnectionState.CONNECTED -> EmeraldContainer to EmeraldBright
        ConnectionState.TESTING -> CyanContainer to CyanAccent
        ConnectionState.RATE_LIMITED, ConnectionState.PLAN_RESTRICTION -> AmberContainer to AmberWarning
        ConnectionState.NOT_CONFIGURED -> NavyElevated to TextSecondary
        else -> CoralContainer to CoralAlert
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = state.label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EvaluationBadge(status: EvaluationStatus, labelPrefix: String? = null) {
    val (bg, fg) = when (status) {
        EvaluationStatus.CORRECT -> EmeraldContainer to EmeraldBright
        EvaluationStatus.INCORRECT -> CoralContainer to CoralAlert
        EvaluationStatus.PENDING -> NavyElevated to TextSecondary
        EvaluationStatus.VOID -> AmberContainer to AmberWarning
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.30f))
    ) {
        Text(
            text = if (labelPrefix != null) "$labelPrefix: ${status.label}" else status.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun MatchStatusChip(status: MatchStatus, minuteLabel: String? = null) {
    val transition = rememberInfiniteTransition(label = "live_pulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulse_alpha"
    )
    val (bg, fg) = when {
        status.isLive -> CoralContainer to CoralAlert
        status.isFinished -> NavyElevated to TextSecondary
        status == MatchStatus.POSTPONED || status == MatchStatus.CANCELLED -> AmberContainer to AmberWarning
        else -> CyanContainer to CyanAccent
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (status.isLive) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .alpha(pulse)
                        .clip(CircleShape)
                        .background(CoralAlert)
                )
            }
            Text(
                text = if (status.isLive && !minuteLabel.isNullOrBlank()) "LIVE $minuteLabel" else status.label,
                style = MaterialTheme.typography.labelMedium,
                color = fg
            )
        }
    }
}

@Composable
fun LastUpdatedStrip(
    lastExternalSyncMs: Long,
    nowMs: Long,
    autoRefreshEnabled: Boolean,
    isRefreshing: Boolean,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = if (autoRefreshEnabled) EmeraldBright else TextTertiary,
                    modifier = Modifier.size(16.dp)
                )
                Column {
                    Text(
                        text = when {
                            isRefreshing && lastExternalSyncMs <= 0L -> "Syncing live football data..."
                            lastExternalSyncMs > 0L -> "Data synced ${DateTimeUtils.formatRelativeAgo(lastExternalSyncMs, nowMs)} (cached)"
                            else -> "Tap Refresh to sync live football data"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (autoRefreshEnabled) "Auto-refresh UI: every 5s • Quota-safe" else "Auto-refresh paused",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextTertiary,
                        maxLines = 1
                    )
                }
            }
            IconButton(
                onClick = onRefreshClick,
                enabled = !isRefreshing,
                modifier = Modifier.testTag("manual_refresh_button")
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = EmeraldBright
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh),
                        tint = EmeraldBright,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ProbabilityRow(
    label: String,
    percent: Int,
    highlight: Boolean = false,
    accentColor: Color = EmeraldPrimary
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (highlight) TextPrimary else TextSecondary
            )
            Text(
                text = "$percent%",
                style = NumericStyle.copy(fontSize = 14.sp),
                color = if (highlight) accentColor else TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(NavyElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent.coerceIn(0, 100) / 100f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (highlight) accentColor else TextTertiary.copy(alpha = 0.55f))
            )
        }
    }
}

@Composable
fun FixturePredictionCard(
    item: FixtureWithPrediction,
    timezoneId: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val f = item.fixture
    val p = item.prediction

    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("match_card_${f.stableId}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Competition + status row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${f.country} • ${f.competition}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                MatchStatusChip(status = f.status, minuteLabel = f.minuteLabel)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Teams and score/time
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamCrestBadge(name = f.homeTeam, logoUrl = f.homeLogoUrl, size = 40.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = f.homeTeam,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(86.dp)
                ) {
                    if (f.homeScore != null && f.awayScore != null) {
                        Text(
                            text = "${f.homeScore} - ${f.awayScore}",
                            style = NumericStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                    } else {
                        Text(
                            text = DateTimeUtils.formatKickoffTime(f.kickoffEpochMs, timezoneId),
                            style = NumericStyle.copy(fontSize = 18.sp),
                            color = EmeraldBright
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = DateTimeUtils.formatMatchDate(f.kickoffEpochMs, timezoneId),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextTertiary,
                        maxLines = 1
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamCrestBadge(name = f.awayTeam, logoUrl = f.awayLogoUrl, size = 40.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = f.awayTeam,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (p != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(NavyBorder.copy(alpha = 0.65f))
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Top Pick: ${p.strongest1X2Label} ${p.strongest1X2Prob}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldBright
                            )
                            if (!p.aiSummary.isNullOrBlank()) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = "AI explanation ready",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "xG ${String.format(Locale.US, "%.2f", p.homeXg)} - ${String.format(Locale.US, "%.2f", p.awayXg)} • ${p.strongestOver25Label} • ${p.strongestBttsLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    ConfidenceBadge(level = p.confidence)
                }
            }
        }
    }
}

@Composable
fun HonestEmptyState(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    showSetupIcon: Boolean = false,
    modifier: Modifier = Modifier
) {
    val preview = if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_pitch) else null
    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsyncImage(
                model = R.drawable.img_empty_pitch,
                contentDescription = stringResource(R.string.cd_empty_pitch),
                placeholder = preview,
                error = preview,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.height(16.dp))
            Icon(
                imageVector = if (showSetupIcon) Icons.Outlined.Settings else Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color(0xFF042419)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionStatusBanner(
    message: String,
    isOffline: Boolean,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (isOffline) CoralAlert else AmberWarning
    val container = if (isOffline) CoralContainer else AmberContainer
    Surface(
        color = container.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("connection_status_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onRetry,
                enabled = !isRefreshing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent.copy(alpha = 0.22f),
                    contentColor = accent
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("connection_retry_button")
            ) {
                Text(
                    text = if (isRefreshing) "..." else "Retry",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun LoadingFixturesCard(
    label: String = "Loading football fixtures...",
    modifier: Modifier = Modifier
) {
    Surface(
        color = NavySurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NavyBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("loading_fixtures_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = EmeraldBright,
                strokeWidth = 3.dp,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}
