package com.example

import com.example.data.model.ConnectionState
import com.example.data.remote.GoscoraBackendClient
import com.example.data.remote.HttpClientProvider
import com.example.data.remote.SportStatsApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
