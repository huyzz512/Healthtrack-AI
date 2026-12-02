package com.healthtrackai.app.feature.auth

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthSessionEvent {
    data object NeedsSignIn : AuthSessionEvent
    data object SignedIn : AuthSessionEvent
    data object SignedOut : AuthSessionEvent
}

@Singleton
class AuthSessionEventBus @Inject constructor() {
    private val _latestEvent = MutableStateFlow<AuthSessionEvent?>(null)
    val latestEvent: StateFlow<AuthSessionEvent?> = _latestEvent.asStateFlow()

    fun publish(event: AuthSessionEvent) {
        _latestEvent.value = event
    }
}
