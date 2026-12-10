package com.healthtrackai.app.feature.healthdata

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

@Singleton
class HealthDataChangeBus @Inject constructor() {
    private val mutable = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val changes = mutable.asSharedFlow()
    fun changed(owner: String) { mutable.tryEmit(owner) }
}
