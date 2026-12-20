package com.healthtrackai.app.feature.auth

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface AuthSessionEvent {
    data object NeedsSignIn : AuthSessionEvent
    data object SignedIn : AuthSessionEvent
    data object SignedOut : AuthSessionEvent
}

@Singleton
class AuthSessionEventBus @Inject constructor() {
    private val _latestEvent = MutableStateFlow<AuthSessionEvent?>(null)
    val latestEvent: StateFlow<AuthSessionEvent?> = _latestEvent.asStateFlow()
    private val _sessionRevision=MutableStateFlow(0L)
    val sessionRevision:StateFlow<Long> = _sessionRevision.asStateFlow()

    private val _events = MutableSharedFlow<AuthSessionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<AuthSessionEvent> = _events.asSharedFlow()

    fun publish(event: AuthSessionEvent) {
        _sessionRevision.update { it + 1 }
        _latestEvent.value = event
        _events.tryEmit(event)
    }
}
