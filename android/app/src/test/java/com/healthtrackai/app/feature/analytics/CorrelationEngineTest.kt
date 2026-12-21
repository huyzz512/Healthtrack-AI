package com.healthtrackai.app.feature.analytics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrelationEngineTest {
    @Test
    fun `detects personal baseline shift and sleep-vs-heart-rate co-occurrence from real buckets`() {
        val payload = Json.parseToJsonElement(
            """
            {
              "sections": [
                {
                  "section": "VITAL_SIGNS",
                  "series": [
                    {
                      "metric": "heartRateBpm",
                      "buckets": [
                        {"date":"2026-12-01","state":"AVAILABLE","value":66},
                        {"date":"2026-12-02","state":"AVAILABLE","value":65},
                        {"date":"2026-12-03","state":"AVAILABLE","value":67},
                        {"date":"2026-12-04","state":"AVAILABLE","value":66},
                        {"date":"2026-12-05","state":"AVAILABLE","value":76},
                        {"date":"2026-12-06","state":"AVAILABLE","value":78},
                        {"date":"2026-12-07","state":"AVAILABLE","value":79}
                      ]
                    }
                  ]
                },
                {
                  "section": "SLEEP",
                  "series": [
                    {
                      "metric": "elapsedMinutes",
                      "buckets": [
                        {"date":"2026-12-01","state":"AVAILABLE","value":450},
                        {"date":"2026-12-02","state":"AVAILABLE","value":440},
                        {"date":"2026-12-03","state":"AVAILABLE","value":460},
                        {"date":"2026-12-04","state":"AVAILABLE","value":430},
                        {"date":"2026-12-05","state":"AVAILABLE","value":300},
                        {"date":"2026-12-06","state":"AVAILABLE","value":310},
                        {"date":"2026-12-07","state":"AVAILABLE","value":295}
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        ).jsonObject

        val insights = computeAnalyticsInsights(payload)
        assertTrue(insights.any { it.id == "baseline-heartRateBpm" })
        assertTrue(insights.any { it.id == "corr-sleep-hr" })
        // Must use cautious correlation wording, never medical causation.
        assertTrue(insights.any { it.title.contains("thường đi kèm") })
    }

    @Test
    fun `returns empty insights when sample size is too small`() {
        val sparse = Json.parseToJsonElement(
            """{"sections":[{"section":"VITAL_SIGNS","series":[{"metric":"heartRateBpm","buckets":[{"date":"2026-12-01","state":"AVAILABLE","value":70}]}]}]}""",
        ).jsonObject
        assertTrue(computeAnalyticsInsights(sparse).isEmpty())
    }
}
