package com.healthtrackai.app.feature.healthdata

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.auth.*
import java.lang.reflect.Proxy
import java.time.ZonedDateTime
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class HealthDataContextTest {
    private class Store:DataStore<Preferences>{private val value=MutableStateFlow(emptyPreferences());override val data=value;override suspend fun updateData(transform:suspend(Preferences)->Preferences):Preferences{val next=transform(value.value);value.value=next;return next}}
    private class Auth:FakeAuthRepository(){var owner:String?="account-a";override suspend fun currentAccountId()=owner;override suspend fun<T> authorizedRequest(request:suspend()->Response<T>)=request()}
    private fun source(status:String="ACTIVE")=buildJsonObject {put("sourceType","HEALTH_CONNECT");put("connectionId","13000000-0000-4000-8000-000000000002");put("sourceApp","example.synthetic");put("connectionStatus",status);put("supportedSections",buildJsonArray {add("BODY_METRICS");add("VITAL_SIGNS")})}
    private fun api(handler:(String,Array<out Any?>?)->Any?):PhaseApi=Proxy.newProxyInstance(PhaseApi::class.java.classLoader,arrayOf(PhaseApi::class.java)){_,method,args->handler(method.name,args)} as PhaseApi

    @Test fun approvedManualBodyBindingReplacesOnlyBodyPreferenceAndSurvivesRestart()=runTest {
        val store=Store();val auth=Auth()
        store.updateData {it.toMutablePreferences().apply {this[stringPreferencesKey("health_query_account-a")]=buildJsonObject {put("sources",buildJsonObject {put("BODY_METRICS",source());put("VITAL_SIGNS",source())})}.toString()}}
        val context=HealthDataContext(store,auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope)
        val selection=context.load()
        assertEquals(MANUAL_BODY_SOURCE,selection.sources["BODY_METRICS"])
        assertEquals(source(),selection.sources["VITAL_SIGNS"])
        assertEquals(MANUAL_BODY_SOURCE,selection.analyticsBody(setOf("BODY_METRICS"))["bodySource"])
        try {context.select("BODY_METRICS",source());fail("Current body values must remain manual under CCR-015")}catch(_:IllegalArgumentException){}
        val restarted=HealthDataContext(store,auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope).load()
        assertEquals(selection.sources,restarted.sources)
    }

    @Test fun preferencesAreAccountScopedAndReturningAccountRestoresItsExplicitSource()=runTest {
        val auth=Auth();val store=Store();val context=HealthDataContext(store,auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope)
        runCurrent();assertTrue(context.load().sources.keys == setOf("BODY_METRICS"));context.select("VITAL_SIGNS",source());context.dates("2026-11-29","2026-12-08")
        auth.owner="account-b";val other=context.load();assertTrue(other.sources.keys == setOf("BODY_METRICS"));assertNotEquals("2026-11-29",other.startDate)
        context.select("VITAL_SIGNS",buildJsonObject {put("sourceType","USER_INPUT")})
        auth.owner="account-a";val restored=context.load();assertEquals(source(),restored.sources["VITAL_SIGNS"]);assertEquals(java.time.LocalDate.now().minusDays(6).toString(),restored.startDate);assertEquals(java.time.LocalDate.now().toString(),restored.endDate)
    }
    @Test fun legacySavedDatesAreIgnoredButExplicitSourcesSurviveRestart()=runTest {
        val store=Store();val auth=Auth();val now=ZonedDateTime.parse("2026-12-08T10:00:00+07:00[Asia/Ho_Chi_Minh]")
        store.updateData { it.toMutablePreferences().apply {
            this[stringPreferencesKey("health_query_account-a")] = buildJsonObject {
                put("startDate","2026-11-29");put("endDate","2026-12-07");put("timezone","UTC")
                put("sources",buildJsonObject {put("VITAL_SIGNS",source())})
            }.toString()
        } }
        val context=HealthDataContext(store,auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope){now}
        val selection=context.load()
        assertEquals("2026-12-02",selection.startDate);assertEquals("2026-12-08",selection.endDate)
        assertEquals("Asia/Ho_Chi_Minh",selection.timezone);assertEquals(source(),selection.sources["VITAL_SIGNS"])
        context.dates("2026-12-01","2026-12-07")
        assertEquals("2026-12-01",context.load().startDate)
        val restarted=HealthDataContext(store,auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope){now}.load()
        assertEquals("2026-12-02",restarted.startDate);assertEquals("2026-12-08",restarted.endDate);assertEquals(source(),restarted.sources["VITAL_SIGNS"])
    }
    @Test fun midnightAndTimezoneChangesResetHistoricalWindowWithoutChangingSource()=runTest {
        var now=ZonedDateTime.parse("2026-12-08T23:59:59+07:00[Asia/Ho_Chi_Minh]")
        val context=HealthDataContext(Store(),Auth(),AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope){now}
        context.select("VITAL_SIGNS",source());context.dates("2026-12-01","2026-12-07")
        val before=context.load().revision
        now=now.plusSeconds(1)
        val next=context.load()
        assertEquals("2026-12-03",next.startDate);assertEquals("2026-12-09",next.endDate)
        assertEquals(source(),next.sources["VITAL_SIGNS"]);assertTrue(next.revision>before)
        assertEquals(next.revision,context.load().revision)
        now=now.withZoneSameInstant(java.time.ZoneId.of("America/Los_Angeles"))
        val shifted=context.load()
        assertEquals("2026-12-02",shifted.startDate);assertEquals("2026-12-08",shifted.endDate);assertEquals("America/Los_Angeles",shifted.timezone)
        assertEquals(source(),shifted.sources["VITAL_SIGNS"])
    }
    @Test fun recentDaysButtonRestoresCurrentWindowAndKeepsSelectedSources()=runTest {
        val now=ZonedDateTime.parse("2026-12-08T10:00:00+07:00[Asia/Ho_Chi_Minh]")
        val context=HealthDataContext(Store(),Auth(),AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope){now}
        context.select("VITAL_SIGNS",source());context.dates("2026-11-29","2026-12-07");context.recentDays()
        val selection=context.load()
        assertEquals("2026-12-02",selection.startDate);assertEquals("2026-12-08",selection.endDate)
        assertEquals(source(),selection.sources["VITAL_SIGNS"])
    }
    @Test fun mutationInvalidationOnlyRefreshesItsOwningAccount()=runTest {
        val bus=HealthDataChangeBus();val context=HealthDataContext(Store(),Auth(),AuthSessionEventBus(),bus,backgroundScope);runCurrent();context.load();val before=context.state.value.revision
        bus.changed("account-b");runCurrent();assertEquals(before,context.state.value.revision)
        bus.changed("account-a");runCurrent();assertEquals(before+1,context.state.value.revision)
    }
    @Test fun evenConflatedSignOutAndSignInFenceOldResponsesForSameAccount()=runTest {
        val events=AuthSessionEventBus();val context=HealthDataContext(Store(),Auth(),events,HealthDataChangeBus(),backgroundScope);runCurrent();val old=context.fence()
        events.publish(AuthSessionEvent.SignedOut);events.publish(AuthSessionEvent.SignedIn);runCurrent();assertFalse(context.isCurrent(old));assertEquals("account-a",context.load().accountId)
    }
    @Test fun accountSwitchWhileReadingDropsOldHealthResponse()=runTest {
        val auth=Auth();val context=HealthDataContext(Store(),auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope);runCurrent()
        val server=api {name,_->check(name=="healthDataOptions");auth.owner="account-b";Response.success(ApiDataEnvelope(buildJsonObject {put("privateOldOwner",true)}))}
        val repository=HealthDataRepository(server,auth,context,Json)
        try {repository.options();fail("Old account response must be cancelled")}catch(_:CancellationException){}
    }
    @Test fun disconnectedSelectionIsUnavailableAndNeverFallsBackToManual()=runTest {
        val auth=Auth();val context=HealthDataContext(Store(),auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope);runCurrent();context.select("VITAL_SIGNS",source())
        val choices=listOf(source("DISCONNECTED"),buildJsonObject {put("sourceType","USER_INPUT");put("supportedSections",buildJsonArray {add("VITAL_SIGNS")})})
        val server=api {_,_->Response.success(ApiDataEnvelope(buildJsonObject {put("sources",JsonArray(choices))}))}
        try {HealthDataRepository(server,auth,context,Json).validate(context.load(),setOf("VITAL_SIGNS"));fail("Disconnected source cannot be replaced")}catch(e:IllegalStateException){assertTrue(e.message.orEmpty().contains("không khả dụng"))}
        assertEquals("HEALTH_CONNECT",context.state.value.sources["VITAL_SIGNS"]?.text("sourceType"))
    }
    @Test fun aiScopeUsesSelectedSourcesAndRejectsPeriodsLongerThan31Days() {
        val selected=HealthQuerySelection(startDate="2026-12-01",endDate="2026-12-08",sources=mapOf("VITAL_SIGNS" to source()))
        val body=selected.analyticsBody(setOf("VITAL_SIGNS"),maxDays=31);assertEquals(source().sourcePolicy(),body["vitalsSource"]);assertNull((body["vitalsSource"] as JsonObject)["connectionStatus"])
        try {selected.copy(startDate="2026-10-01").analyticsBody(setOf("VITAL_SIGNS"),maxDays=31);fail("Do not silently trim AI period")}catch(_:IllegalArgumentException){}
        try {selected.copy(sources=emptyMap()).analyticsBody(setOf("VITAL_SIGNS"));fail("No implicit manual source")}catch(_:IllegalStateException){}
    }
    @Test fun manualPolicyOmitsNullConnectionMetadataAndHistoryPreservesWeightPrecision()=runTest {
        assertEquals(buildJsonObject {put("sourceType","USER_INPUT")},buildJsonObject {put("sourceType","USER_INPUT");put("connectionId",JsonNull);put("sourceApp",JsonNull)}.sourcePolicy())
        val auth=Auth();val context=HealthDataContext(Store(),auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope);runCurrent();context.dates("2026-12-01","2026-12-08")
        val row=HealthObservation("synthetic","HC_WEIGHT",ObservationSource("HEALTH_CONNECT","connection","example.synthetic"),ObservationEvent(time="2026-12-01T00:00:00.123456789Z"),"2026-12-01T00:00:00.123456789Z",buildJsonObject {put("weightKg",65.125)},false,1,"VALID","/api/v1/health-sync/records/synthetic")
        val server=api {name,args->check(name=="healthHistory");assertEquals("body-metrics",args!![0]);val query=args[1] as Map<*,*>;assertEquals("HEALTH_CONNECT",query["sourceType"]);assertEquals("example.synthetic",query["sourceApp"]);Response.success(ApiPageEnvelope(listOf(row),ApiPageMeta(1,20,1)))}
        val result=HealthDataRepository(server,auth,context,Json).history("body-metrics","BODY_METRICS",context.load().copy(sources=context.load().sources+("BODY_METRICS" to source())),false)
        assertEquals(65.125,result.data.single().summary["weightKg"]?.jsonPrimitive?.doubleOrNull);assertFalse(result.data.single().editable);assertEquals(row.observedAt,result.data.single().observedAt)
    }
}
