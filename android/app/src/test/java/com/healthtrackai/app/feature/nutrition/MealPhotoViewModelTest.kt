package com.healthtrackai.app.feature.nutrition

import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.healthtrackai.app.core.network.ServerTimeProvider
import com.healthtrackai.app.feature.auth.*
import com.healthtrackai.app.feature.healthdata.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class MealPhotoViewModelTest {
    @Test fun encoderIccAndExifAreRemovedWithoutChangingScanOrFrame(){
        val frame=byteArrayOf(255.toByte(),192.toByte(),0,4,1,2)
        val scan=byteArrayOf(255.toByte(),218.toByte(),0,6,1,2,3,4,9,8,7,255.toByte(),217.toByte())
        val soi=byteArrayOf(255.toByte(),216.toByte())
        val icc=byteArrayOf(255.toByte(),226.toByte(),0,5,5,6,7)
        val exif=byteArrayOf(255.toByte(),225.toByte(),0,5,8,9,10)
        assertArrayEquals(soi+frame+scan,stripMealJpegMetadata(soi+icc+frame+exif+scan))
        assertArrayEquals(soi+frame+scan,stripMealJpegMetadata(soi+frame+scan))
        try{stripMealJpegMetadata(soi+byteArrayOf(255.toByte(),226.toByte(),127,127));fail("Truncated metadata accepted")}catch(_:IllegalArgumentException){}
    }
    private class Store:DataStore<Preferences>{private val value=MutableStateFlow(emptyPreferences());override val data=value;override suspend fun updateData(transform:suspend(Preferences)->Preferences):Preferences=transform(value.value).also{value.value=it}}
    private class Auth:FakeAuthRepository(){var owner:String?="account-a";override suspend fun currentAccountId()=owner}
    private class Data:MealPhotoData {
        val writes=mutableListOf<Pair<String,FoodEntryCreateRequest>>();var pending=false;var wait:CompletableDeferred<Unit>?=null
        override suspend fun options()=buildJsonObject{}
        override suspend fun recognize(image:String,providerPolicy:String,policy:String,key:String):JsonObject=error("Recognition should not run in manual/consent tests")
        override suspend fun search(query:String,policy:String):JsonObject=error("Lookup should not run without consent")
        override suspend fun image(uri:Uri):String=error("No photo selected in unit fixture")
        override suspend fun save(key:String,body:FoodEntryCreateRequest,fence:Pair<String,Long>):FoodEntryDto {
            writes+=key to body;wait?.await();if(pending){pending=false;throw NutritionFailure("OPERATION_PENDING")}
            return FoodEntryDto(key,1,body.consumedAt,body.consumedAt,body.foodName,body.portion,body.portionUnit,body.caloriesKcal,body.mealType,body.consumedAt)
        }
    }
    private suspend fun TestScope.fixture():Triple<MealPhotoViewModel,Data,Pair<Auth,HealthDataContext>> {
        val auth=Auth();val context=HealthDataContext(Store(),auth,AuthSessionEventBus(),HealthDataChangeBus(),backgroundScope);context.load()
        val data=Data();val vm=MealPhotoViewModel(data,context,ServerTimeProvider());vm.open(LocalDate.now().minusDays(1));advanceUntilIdle()
        return Triple(vm,data,auth to context)
    }
    private fun fill(vm:MealPhotoViewModel):String {vm.add();val id=vm.state.value.items.last().id;vm.change(id,"name","Món thử");vm.change(id,"grams","150");vm.change(id,"kcal","195");return id}

    @Test fun kcalUsesConfirmedGramsAndReferenceWithDecimalHalfUpAndNoMissingToZero(){
        assertEquals("195",portionCalories("150","130"));assertEquals("0.01",portionCalories("0.5","1"))
        assertEquals("65.25",portionCalories("50,00","130.5"));assertNull(portionCalories("","130"));assertNull(portionCalories("-5","130"))
    }
    @Test fun addingReviewingAndRejectingInvalidDraftNeverWritesUntilConfirmed()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler));try{
            val(vm,data,_)=fixture();vm.add();assertTrue(data.writes.isEmpty());vm.save{};advanceUntilIdle();assertTrue(data.writes.isEmpty());assertNotNull(vm.state.value.error)
            val row=vm.state.value.items.single();vm.change(row.id,"name","Món thử");vm.change(row.id,"grams","150");vm.change(row.id,"kcal","195");assertTrue(data.writes.isEmpty())
            vm.save{};advanceUntilIdle();assertEquals(1,data.writes.size);assertEquals(LocalDate.now().minusDays(1),java.time.Instant.parse(data.writes.single().second.consumedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
            assertTrue(vm.state.value.items.single().saved);vm.save{};advanceUntilIdle();assertEquals(1,data.writes.size)
        }finally{Dispatchers.resetMain()}
    }
    @Test fun pendingConfirmedDishKeepsItsKeyAndIsExcludedFromLaterPartialSave()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler));try{
            val(vm,data,_)=fixture();val first=fill(vm);val second=fill(vm);data.pending=true
            vm.save{};advanceUntilIdle();assertEquals(listOf(first),data.writes.map{it.first});assertTrue(vm.state.value.items.first().pending)
            vm.change(first,"name","Must not mutate queued payload");assertEquals("Món thử",vm.state.value.items.first().name)
            vm.save{};advanceUntilIdle();assertEquals(listOf(first,second),data.writes.map{it.first});assertTrue(vm.state.value.items.last().saved)
        }finally{Dispatchers.resetMain()}
    }
    @Test fun accountSwitchDuringSaveClearsSensitiveDraftAndPreventsRemainingWrites()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler));try{
            val(vm,data,session)=fixture();fill(vm);fill(vm);data.wait=CompletableDeferred();vm.save{};runCurrent();assertEquals(1,data.writes.size)
            session.first.owner="account-b";session.second.load();runCurrent();data.wait!!.complete(Unit);advanceUntilIdle()
            assertTrue(vm.state.value.items.isEmpty());assertNull(vm.state.value.image);assertFalse(vm.state.value.accepted);assertEquals(1,data.writes.size)
        }finally{Dispatchers.resetMain()}
    }
    @Test fun portionChangesRecomputeSelectedReferenceAndNameChangesRequireNewReference()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler));try{
            val(vm,_,_)=fixture();val id=fill(vm);vm.reference(id,MealReference("123","Rice, cooked","130"));vm.change(id,"grams","200");assertEquals("260",vm.state.value.items.single().kcal)
            assertTrue(confirmedFoodName(vm.state.value.items.single()).contains("Ước tính USDA"))
            vm.change(id,"name","Món khác");assertNull(vm.state.value.items.single().reference);assertEquals("",vm.state.value.items.single().kcal)
            vm.lookup(id);advanceUntilIdle();assertNotNull(vm.state.value.error) // No external lookup without explicit acceptance.
        }finally{Dispatchers.resetMain()}
    }
}
