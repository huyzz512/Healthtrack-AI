package com.healthtrackai.app.feature.healthdata

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class HealthMetricSnapshotTest {
    private fun bucket(value:Int, state:String="AVAILABLE",time:String?="2026-12-08T03:44:00Z")=buildJsonObject {
        put("state",state);put("value",value);if(time!=null)put("observedTo",time)
    }
    private fun result(state:String,current:JsonObject,previous:JsonObject?=null)=buildJsonObject {
        put("asOf","2026-12-08T07:00:00Z")
        put("sections",buildJsonArray {add(buildJsonObject {
            put("section","ACTIVITY");put("series",buildJsonArray {add(buildJsonObject {
                put("metric","steps");put("state",state);put("summary",current)
                if(previous!=null)put("lastKnownSummary",previous)
            })})
        })})
    }
    @Test fun currentConfirmedValueTakesPriorityAndPreservesZero() {
        val value=healthMetricSnapshot(result("AVAILABLE",bucket(0),bucket(3200)),"ACTIVITY","steps")!!
        assertEquals("0",value.summary.text("value"));assertEquals("2026-12-08T03:44:00Z",value.updatedAt)
    }
    @Test fun partialUsesOnlyServerConfirmedSnapshotAndItsActualCutoff() {
        val data=result("PARTIAL",bucket(999,"PARTIAL"),bucket(3200))
        val value=healthMetricSnapshot(data,"ACTIVITY","steps")!!
        assertEquals("3200",value.summary.text("value"));assertEquals("2026-12-08T03:44:00Z",value.updatedAt)
        assertNull(healthMetricSnapshot(data,"SLEEP","elapsedMinutes"))
    }
    @Test fun unavailableConflictedAndUnconfirmedValuesNeverBecomeFallbackTotals() {
        for(state in listOf("SOURCE_UNAVAILABLE","CONFLICTED","NO_DATA","OUTSIDE_RANGE"))assertNull(healthMetricSnapshot(result(state,bucket(99,state),bucket(3200)),"ACTIVITY","steps"))
        assertNull(healthMetricSnapshot(result("PARTIAL",bucket(99,"PARTIAL"),bucket(3200,"PARTIAL")),"ACTIVITY","steps"))
        assertNull(healthMetricSnapshot(result("PARTIAL",bucket(99,"PARTIAL"),bucket(3200,time=null)),"ACTIVITY","steps"))
        assertNull(healthMetricSnapshot(result("PARTIAL",bucket(99,"PARTIAL")),"ACTIVITY","steps"))
    }
    @Test fun refreshRetainsOnlyIdenticalAccountSourceDateAndTimezoneScope() {
        val source=buildJsonObject {put("sourceType","USER_INPUT")}
        val selection=HealthQuerySelection(accountId="account-a",sources=mapOf("ACTIVITY" to source))
        assertTrue(sameHealthOverviewQuery(selection,selection.copy(revision=20)))
        assertFalse(sameHealthOverviewQuery(selection,selection.copy(accountId="account-b")))
        assertFalse(sameHealthOverviewQuery(selection,selection.copy(sources=emptyMap())))
        assertFalse(sameHealthOverviewQuery(selection,selection.copy(startDate="2026-11-01")))
        assertFalse(sameHealthOverviewQuery(selection,selection.copy(timezone="Pacific/Honolulu")))
        assertFalse(sameHealthOverviewQuery(null,selection))
    }
}
