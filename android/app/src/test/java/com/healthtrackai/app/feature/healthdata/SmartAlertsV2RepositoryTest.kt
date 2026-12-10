package com.healthtrackai.app.feature.healthdata

import com.healthtrackai.app.core.network.contract.*
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import com.healthtrackai.app.feature.journals.*
import com.healthtrackai.app.feature.smartalerts.*
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class SmartAlertsV2RepositoryTest {
    private class Store:JournalPendingStore {
        val rows=mutableListOf<Pair<String,PendingJournalOperation>>()
        override suspend fun enqueue(accountId:String,operation:PendingJournalOperation){rows+=accountId to operation}
        override suspend fun pending(accountId:String,kind:String)=rows.filter {it.first==accountId&&it.second.kind==kind}.map {it.second}
        override suspend fun pendingCount(accountId:String,kind:String)=pending(accountId,kind).size
        override suspend fun remove(accountId:String,operationId:String){rows.removeAll {it.first==accountId&&it.second.operationId==operationId}}
    }
    private val auth=object:FakeAuthRepository(){override suspend fun currentAccountId()="account-a";override suspend fun<T> authorizedRequest(request:suspend()->Response<T>)=request()}
    private fun binding()=buildJsonObject {put("sourceType","HEALTH_CONNECT");put("connectionId","13000000-0000-4000-8000-000000000002");put("sourceApp","example.synthetic")}
    private fun rule(source:JsonObject?=null)=SmartAlertRuleDto("rule","heartRateBpm",null,100.0,"bpm",if(source==null)"USER_INPUT" else "HEALTH_CONNECT",false,false,if(source==null)"personal-threshold-info-v1" else "personal-threshold-info-hc-v2",1,"2026-12-08T00:00:00Z","2026-12-08T00:00:00Z","2026-12-08T00:00:00Z",source)
    private inline fun<reified T> api(noinline handler:(String,Array<out Any?>?)->Any?):T=Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)){_,m,args->try{handler(m.name,args)}catch(e:IOException){@Suppress("UNCHECKED_CAST")val continuation=args!!.last() as Continuation<Any?>;continuation.resumeWithException(e);COROUTINE_SUSPENDED}} as T

    @Test fun v2CreateIncludesExplicitSourceAndNeverUsesLegacyRoute()=runTest {
        var body:JsonObject?=null
        val legacy=api<SmartAlertsApi>{_,_->error("No legacy call expected")}
        val v2=api<SmartAlertsV2Api>{name,args->check(name=="createRule");body=args!![1] as JsonObject;Response.success(ApiDataEnvelope(rule(binding())))}
        val result=DefaultSmartAlertsRepository(legacy,auth,Store(),Json,v2).createRule(SmartAlertRuleCreate("heartRateBpm",null,100.0,"personal-threshold-info-hc-v2",false,binding()))
        assertEquals(binding(),body?.get("source"));assertEquals("HEALTH_CONNECT",result.sourceType);assertFalse(result.enabled)
    }
    @Test fun uncertainV2RequestReplaysIdenticallyWhileOldPendingMutationKeepsV1Namespace()=runTest {
        val store=Store();val calls=mutableListOf<Pair<String,JsonObject>>();var loseResponse=true
        val legacyBody=buildJsonObject {put("metric","heartRateBpm");put("policyVersion","personal-threshold-info-v1")}
        store.enqueue("account-a",PendingJournalOperation("old","smart-alert-mutation","legacy-key",buildJsonObject {put("type","CREATE");put("body",legacyBody)}))
        val legacy=api<SmartAlertsApi>{name,args->check(name=="createRule");calls+="v1" to (args!![1] as JsonObject);Response.success(ApiDataEnvelope(rule()))}
        val keys=mutableListOf<String>();val v2=api<SmartAlertsV2Api>{name,args->when(name){"createRule"->{keys+=args!![0] as String;calls+="v2" to (args[1] as JsonObject);if(loseResponse){loseResponse=false;throw IOException("synthetic lost ACK")};Response.success(ApiDataEnvelope(rule(binding())))};"rules"->Response.success(ApiDataEnvelope(listOf(rule(binding()))));else->error(name)}}
        val repository=DefaultSmartAlertsRepository(legacy,auth,store,Json,v2)
        try{repository.createRule(SmartAlertRuleCreate("heartRateBpm",null,100.0,"personal-threshold-info-hc-v2",false,binding()));fail("Expected pending operation")}catch(e:ApiFailure){assertEquals("OPERATION_PENDING",e.code)}
        assertEquals(1,store.pending("account-a","smart-alert-mutation-v2").size)
        repository.rules();assertEquals(keys[0],keys[1]);assertEquals(calls.first {it.first=="v2"}.second,calls.last {it.first=="v2"}.second)
        assertEquals(legacyBody,calls.single {it.first=="v1"}.second);assertFalse(calls.single {it.first=="v1"}.second.containsKey("source"));assertTrue(store.rows.isEmpty())
    }
}
