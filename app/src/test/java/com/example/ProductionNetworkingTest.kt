package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ConnectionState
import com.example.data.remote.GoscoraBackendClient
import com.example.data.remote.HttpClientProvider
import com.example.data.remote.SportStatsApiClient
import com.example.data.security.SecureKeyStore
import com.example.util.DateTimeUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLException

@RunWith(RobolectricTestRunner::class)
class ProductionNetworkingTest {

    @Test
    fun rejectsLocalhostHttpAndPrivateIpsForProductionBackend() {
        val blocked = listOf(
            "http://api.goscora.example.com",
            "https://localhost:8443",
            "https://127.0.0.1/api",
            "https://10.0.2.2/api",
            "https://192.168.1.5/api",
            "https://10.0.0.1/api",
            "   "
        )
        for (url in blocked) {
            val (clean, err) = GoscoraBackendClient.validateHttpsBackendUrl(url)
            assertNull("Expected rejected URL: $url", clean)
            assertNotNull("Expected error message for: $url", err)
        }

        val (valid, err) = GoscoraBackendClient.validateHttpsBackendUrl("https://api.goscora.example.com/v1/")
        assertNull(err)
        assertEquals("https://api.goscora.example.com/v1", valid)
    }

    @Test
    fun defaultProductionBackendUrlIsValidAndUsedOnFirstLaunch() = runBlocking {
        val (clean, err) = GoscoraBackendClient.validateHttpsBackendUrl(
            GoscoraBackendClient.DEFAULT_PRODUCTION_BACKEND_URL
        )
        assertNull(err)
        assertEquals("https://goscora.onrender.com", clean)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val keyStore = SecureKeyStore(app)
        keyStore.resetBackendToDefault()
        assertEquals("https://goscora.onrender.com", keyStore.getBackendUrl())

        keyStore.clearBackendUrl()
        assertNull(keyStore.getBackendUrl())

        keyStore.resetBackendToDefault()
        assertEquals("https://goscora.onrender.com", keyStore.getBackendUrl())
    }

    @Test
    fun classifiesSportmonksIncludeRestrictionOn400And422() {
        val (s400, _) = HttpClientProvider.classifyHttpCode(
            400,
            "Sportmonks",
            """{"message":"You do not have access to the requested include 'lineups'"}"""
        )
        assertEquals(ConnectionState.PLAN_RESTRICTION, s400)

        val (s422, _) = HttpClientProvider.classifyHttpCode(
            422,
            "Sportmonks",
            """{"message":"include parameter not permitted on your subscription"}"""
        )
        assertEquals(ConnectionState.PLAN_RESTRICTION, s422)
    }

    @Test
    fun classifiesNetworkFailuresAndTimeoutsForRetry() {
        val (offlineState, offlineMsg) = HttpClientProvider.classifyException(
            UnknownHostException("goscora.onrender.com"),
            "Goscora Backend"
        )
        assertEquals(ConnectionState.ERROR, offlineState)
        assertTrue(offlineMsg.contains("internet", ignoreCase = true))

        val (timeoutState, timeoutMsg) = HttpClientProvider.classifyException(
            SocketTimeoutException("Read timed out"),
            "Goscora Backend"
        )
        assertEquals(ConnectionState.UNAVAILABLE, timeoutState)
        assertTrue(timeoutMsg.contains("timed out", ignoreCase = true))
    }

    @Test
    fun parsesNestedEnvelopeAndStringScores() {
        val json = """
            {
              "data": {
                "matches": [
                  {
                    "id": "m42",
                    "home_team": {"name": "Ajax", "score": "2"},
                    "away_team": {"name": "PSV", "score": "1"},
                    "league": {"name": "Eredivisie", "country": "Netherlands"},
                    "utc_date": "2026-12-30T19:00:00Z",
                    "status": "LIVE",
                    "minute": "67"
                  }
                ]
              }
            }
        """.trimIndent()

        val client = SportStatsApiClient()
        val parsed = client.parseNormalizedFixturesJson(json, "2026-12-30", "Goscora Backend")
        assertEquals(1, parsed.size)
        assertEquals("Ajax", parsed[0].homeTeam)
        assertEquals("PSV", parsed[0].awayTeam)
        assertEquals(2, parsed[0].homeScore)
        assertEquals(1, parsed[0].awayScore)
        assertEquals("Eredivisie", parsed[0].competition)
        assertTrue(parsed[0].dataSources.contains("Goscora Backend"))
    }

    @Test
    fun parsesLiveRenderPayloadFormatWithShortUtcBracketedHalfTimeAndCountryPrefix() {
        val json = """
            {
              "data": [
                {
                  "id": "render_101",
                  "home_team": {"name": "Portmore United", "score": 4},
                  "away_team": {"name": "Arnett Gardens", "score": 2},
                  "league": {"id": "l4c", "name": "Jamaica: Premier League", "country": "International"},
                  "utc_date": "2026-12-31T00:00Z",
                  "half_time_score": "[4-1]",
                  "status": "FINISHED"
                },
                {
                  "id": "render_102",
                  "home_team": {"name": "Sydney FC"},
                  "away_team": {"name": "Melbourne Victory"},
                  "league": {"id": "au1", "name": "Australia: A-League", "country": "International"},
                  "utc_date": "2027-01-01T01:05Z",
                  "status": "SCHEDULED"
                }
              ]
            }
        """.trimIndent()

        val client = SportStatsApiClient()
        val parsed = client.parseNormalizedFixturesJson(json, "2026-12-31", "Goscora Backend")
        assertEquals(2, parsed.size)

        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        assertEquals(fmt.parse("2026-12-31T00:00Z")?.time, parsed[0].kickoffEpochMs)
        assertEquals("4-1", parsed[0].halfTimeScore)
        assertEquals("Jamaica", parsed[0].country)
        assertEquals("Premier League", parsed[0].competition)

        assertEquals(fmt.parse("2027-01-01T01:05Z")?.time, parsed[1].kickoffEpochMs)
        assertEquals("Australia", parsed[1].country)
        assertEquals("A-League", parsed[1].competition)
    }

    @Test
    fun retryHelpersClassifyTransientFailuresAccurately() {
        assertTrue(HttpClientProvider.isRetryableHttpCode(502))
        assertTrue(HttpClientProvider.isRetryableHttpCode(503))
        assertTrue(HttpClientProvider.isRetryableHttpCode(504))
        assertTrue(HttpClientProvider.isRetryableHttpCode(408))
        assertFalse(HttpClientProvider.isRetryableHttpCode(400))
        assertFalse(HttpClientProvider.isRetryableHttpCode(401))
        assertFalse(HttpClientProvider.isRetryableHttpCode(403))
        assertFalse(HttpClientProvider.isRetryableHttpCode(404))

        assertTrue(HttpClientProvider.isRetryableException(SocketTimeoutException("Read timed out")))
        assertTrue(HttpClientProvider.isRetryableException(ConnectException("Failed to connect")))
        assertTrue(HttpClientProvider.isRetryableException(IOException("Connection reset")))
        assertFalse(HttpClientProvider.isRetryableException(UnknownHostException("no host")))
        assertFalse(HttpClientProvider.isRetryableException(SSLException("handshake failed")))
    }

    @Test
    fun formatsKickoffTimeInNigeriaLagosTimezone() {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val kickoffUtc = fmt.parse("2027-01-01T15:00Z")!!.time
        assertEquals("16:00", DateTimeUtils.formatKickoffTime(kickoffUtc, "Africa/Lagos"))
        assertTrue(DateTimeUtils.commonTimezones.contains("Africa/Lagos"))
    }
}

