package com.healthtrackai.app.ui.product

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

sealed interface ProductEvent {
    data class Tab(val value: ProductTab): ProductEvent
    data class Status(val value: ProductStatus): ProductEvent
    data class Date(val value: LocalDate): ProductEvent
    data class Check(val index: Int): ProductEvent
    data class Period(val index: Int): ProductEvent
    data class Metric(val index: Int): ProductEvent
    data class Consent(val enabled: Boolean): ProductEvent
    data class Draft(val text: String): ProductEvent
    data class Send(val text: String): ProductEvent
    data class Save(val kind: String, val amount: Double?, val detail: String): ProductEvent
    data object Refresh: ProductEvent
    data object Replay: ProductEvent
    data object Next: ProductEvent
    data object Finish: ProductEvent
    data object ConsentPage: ProductEvent
    data object Chat: ProductEvent
    data object Back: ProductEvent
    data object Add: ProductEvent
    data object Dismiss: ProductEvent
}
class ProductViewModel : ViewModel() {
    private var replyJob: Job? = null
    private val mutable = MutableStateFlow(ProductState())
    val state = mutable.asStateFlow()
    fun event(event: ProductEvent) {
        when(event) {
            is ProductEvent.Tab -> mutable.update { it.copy(tab=event.value, chat=false) }
            is ProductEvent.Status -> {
                mutable.update { it.copy(status=event.value) }
                if(event.value==ProductStatus.LOADING)viewModelScope.launch {delay(900);mutable.update {it.copy(status=ProductStatus.READY)}}
            }
            is ProductEvent.Date -> mutable.update { it.copy(selectedDate=event.value) }
            is ProductEvent.Period -> mutable.update { it.copy(period=event.index) }
            is ProductEvent.Metric -> mutable.update { it.copy(metric=event.index) }
            is ProductEvent.Check -> mutable.update { it.copy(checked=if(event.index in it.checked) it.checked-event.index else it.checked+event.index) }
            is ProductEvent.Consent -> { if(!event.enabled)replyJob?.cancel(); mutable.update { it.copy(consent=event.enabled, consentScreen=false, typing=false, messages=if(event.enabled)it.messages else emptyList()) } }
            ProductEvent.Replay -> mutable.update {it.copy(welcomed=false,onboarding=0,chat=false,consentScreen=false)}
            ProductEvent.Next -> mutable.update { it.copy(onboarding=(it.onboarding+1).coerceAtMost(2)) }
            ProductEvent.Finish -> mutable.update { it.copy(welcomed=true, consentScreen=true) }
            ProductEvent.ConsentPage -> mutable.update { it.copy(consentScreen=true) }
            ProductEvent.Chat -> mutable.update { it.copy(chat=true) }
            ProductEvent.Back -> mutable.update { it.copy(chat=false, consentScreen=false) }
            ProductEvent.Add -> mutable.update { it.copy(sheet=true) }
            ProductEvent.Dismiss -> mutable.update { it.copy(sheet=false) }
            ProductEvent.Refresh -> viewModelScope.launch {
                if(mutable.value.status==ProductStatus.LOADING)return@launch
                mutable.update { it.copy(status=ProductStatus.LOADING) }; delay(650)
                mutable.update { it.copy(status=ProductStatus.READY, updatedAt=now()) }
            }
            is ProductEvent.Draft -> mutable.update {it.copy(draft=event.text.take(1000))}
            is ProductEvent.Send -> {
                if(!mutable.value.consent || mutable.value.typing || event.text.isBlank())return
                mutable.update { it.copy(draft="",messages=it.messages+DemoMessage(System.nanoTime(),event.text.take(1000),true),typing=true) }
                replyJob = viewModelScope.launch {
                    delay(1100)
                    mutable.update { if(!it.consent)it.copy(typing=false) else it.copy(typing=false,messages=it.messages+DemoMessage(System.nanoTime(),ProductMock.replyFor(event.text),false)) }
                }
            }
            is ProductEvent.Save -> {
                val amount=event.amount
                if(!validDemoRecord(event.kind, amount, event.detail))return
                mutable.update { current ->
                    val metrics=current.metrics.map { metric ->
                        if(metric.id!=event.kind)metric else {
                            val nextValue=if(event.kind=="water") (metric.value?:0.0)+(amount?:0.0) else amount
                            metric.copy(value=nextValue,
                                trend=if(nextValue!=null && metric.trend.isNotEmpty())metric.trend.dropLast(1)+nextValue.toFloat() else metric.trend,
                                unit=if(event.kind=="mood")event.detail else metric.unit)
                        }
                    }
                    current.copy(selectedDate=LocalDate.now(), metrics=metrics, weight=if(event.kind=="weight")amount!! else current.weight, sheet=false, status=ProductStatus.READY, updatedAt=now(),
                        events=current.events+DemoEvent(UUID.randomUUID().toString(),now(),event.detail,event.amount?.let { com.healthtrackai.app.core.presentation.formatHealthNumber(it)+" "+ProductMock.recordUnits[event.kind].orEmpty() }.orEmpty(),HealthIcon.Plus))
                }
            }
        }
    }
    private fun now()=LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
}
internal fun validDemoRecord(kind: String, amount: Double?, detail: String): Boolean {
    if(kind=="mood")return detail.isNotBlank()
    if(amount==null || !amount.isFinite())return false
    return when(kind) {
        "steps" -> amount in 1.0..100000.0 && amount % 1.0 == 0.0
        "sleep" -> amount in 0.1..24.0
        "water" -> amount in 1.0..5000.0
        "weight" -> amount in 5.0..300.0
        else -> false
    }
}
