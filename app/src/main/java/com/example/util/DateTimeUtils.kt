package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateTimeUtils {
    fun formatKickoffTime(epochMs: Long, zoneId: String): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone(zoneId)
        }
        return sdf.format(Date(epochMs))
    }

    fun formatMatchDate(epochMs: Long, zoneId: String): String {
        val sdf = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone(zoneId)
        }
        return sdf.format(Date(epochMs))
    }

    fun formatFullDateTime(epochMs: Long, zoneId: String): String {
        val sdf = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone(zoneId)
        }
        return sdf.format(Date(epochMs))
    }

    fun formatRelativeAgo(epochMs: Long, nowMs: Long): String {
        if (epochMs <= 0L) return "Never synced"
        val diffSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 5 -> "just now"
            diffSec < 60 -> "${diffSec}s ago"
            diffSec < 3600 -> "${diffSec / 60}m ago"
            diffSec < 86_400 -> "${diffSec / 3600}h ago"
            else -> "${diffSec / 86_400}d ago"
        }
    }

    val commonTimezones: List<String> = listOf(
        TimeZone.getDefault().id,
        "UTC",
        "Europe/London",
        "Europe/Paris",
        "Europe/Madrid",
        "Europe/Berlin",
        "Africa/Lagos",
        "Africa/Cairo",
        "Africa/Johannesburg",
        "America/New_York",
        "America/Chicago",
        "America/Los_Angeles",
        "America/Sao_Paulo",
        "Asia/Dubai",
        "Asia/Tokyo"
    ).distinct()
}
