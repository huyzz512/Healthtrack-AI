package com.healthtrackai.app.ui.product

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProductViewModelTest {
    @Test fun offlineRetainsObservationsAndRefreshRestoresReady() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm=ProductViewModel()
            val data=vm.state.value.metrics
            vm.event(ProductEvent.Status(ProductStatus.OFFLINE))
            assertEquals(data,vm.state.value.metrics)
            vm.event(ProductEvent.Refresh)
            advanceUntilIdle()
            assertEquals(ProductStatus.READY,vm.state.value.status)
            assertEquals(data,vm.state.value.metrics)
        } finally { Dispatchers.resetMain() }
    }
    @Test fun revokingDemoConsentPreventsAnInFlightReply() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm=ProductViewModel()
            vm.event(ProductEvent.Send("Hello"))
            assertTrue(vm.state.value.messages.isEmpty())
            vm.event(ProductEvent.Consent(true))
            vm.event(ProductEvent.Send("Hello"))
            assertTrue(vm.state.value.typing)
            vm.event(ProductEvent.Consent(false))
            advanceUntilIdle()
            assertFalse(vm.state.value.typing)
            assertTrue(vm.state.value.messages.isEmpty())
        } finally { Dispatchers.resetMain() }
    }
    @Test fun recordValidationRejectsUnknownUnitsAndImpossibleMeasurements() {
        assertFalse(validDemoRecord("sleep",25.0,"sleep"))
        assertFalse(validDemoRecord("water",Double.NaN,"water"))
        assertFalse(validDemoRecord("steps",2.5,"steps"))
        assertFalse(validDemoRecord("unknown",1.0,"unknown"))
        assertTrue(validDemoRecord("water",250.0,"water"))
        val vm=ProductViewModel()
        vm.event(ProductEvent.Save("weight",62.0,"weight"))
        assertEquals(62.0,vm.state.value.weight,0.0)
        vm.event(ProductEvent.Save("water",250.0,"water"))
        val water=vm.state.value.metrics.first {it.id=="water"}
        assertEquals(1750.0,water.value!!,0.0)
        assertEquals(1750f,water.trend.last(),0f)
        assertEquals("250 ml",vm.state.value.events.last().detail)
    }
}
