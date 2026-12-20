package com.healthtrackai.app.feature.account

import com.healthtrackai.app.TestUiStrings
import com.healthtrackai.app.feature.auth.AuthChallengeDto
import com.healthtrackai.app.feature.auth.AuthFailure
import com.healthtrackai.app.feature.auth.AuthUserDto
import com.healthtrackai.app.feature.auth.FakeAuthRepository
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountVerificationTest {
    @Test
    fun `verification is voluntary and cancellation clears the code while retaining the user`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        assertEquals(0, repository.requests)
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        assertTrue(vm.uiState.value.verification.isOpen)
        vm.onEvent(AccountUiEvent.VerificationCodeChanged("123456"))
        vm.onEvent(AccountUiEvent.CancelVerification)
        assertFalse(vm.uiState.value.verification.isOpen)
        assertEquals("", vm.uiState.value.verification.code)
        assertEquals(repository.user, vm.uiState.value.user)
    }

    @Test
    fun `confirmation refetches user status and clears code`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        vm.onEvent(AccountUiEvent.VerificationCodeChanged("123456"))
        vm.onEvent(AccountUiEvent.ConfirmVerification); advanceUntilIdle()
        assertEquals(repository.now.toString(), vm.uiState.value.user?.emailVerifiedAt)
        assertEquals(2, repository.reads)
        assertEquals("", vm.uiState.value.verification.code)
        assertFalse(vm.uiState.value.verification.isOpen)
        assertEquals(0, repository.registrationResendCount)
    }

    @Test
    fun `cooldown and new-request wait cannot be bypassed by UI events`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        vm.onEvent(AccountUiEvent.ResendVerification); advanceUntilIdle()
        assertEquals(0, repository.resends)
        repeat(3) {
            repository.now = repository.now.plusSeconds(60)
            vm.onEvent(AccountUiEvent.ResendVerification); advanceUntilIdle()
        }
        assertEquals(3, repository.resends)
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        assertEquals(1, repository.requests)
        repository.now = repository.now.plusSeconds(900)
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        assertEquals(2, repository.requests)
    }

    @Test
    fun `provider failure is retryable and does not sign the user out`() = accountTest {
        val repository = AccountRepositoryFake().apply { requestFailure = AuthFailure("AUTH_OTP_UNAVAILABLE", 503) }
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        assertNotNull(vm.uiState.value.user)
        assertNotNull(vm.uiState.value.verification.errorMessage)
        assertFalse(vm.uiState.value.verification.isWorking)
        repository.requestFailure = null
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        assertNotNull(vm.uiState.value.verification.challenge)
    }

    @Test
    fun `invalid code keeps the dialog open and already-verified recovers after a lost response`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        repository.confirmFailure = AuthFailure("AUTH_OTP_INVALID", 422)
        vm.onEvent(AccountUiEvent.VerificationCodeChanged("123456"))
        vm.onEvent(AccountUiEvent.ConfirmVerification); advanceUntilIdle()
        assertTrue(vm.uiState.value.verification.isOpen)
        assertNull(vm.uiState.value.user?.emailVerifiedAt)
        repository.user = repository.user.copy(emailVerifiedAt = repository.now.toString())
        repository.confirmFailure = AuthFailure("AUTH_CONTACT_ALREADY_VERIFIED", 409)
        vm.onEvent(AccountUiEvent.ConfirmVerification); advanceUntilIdle()
        assertNotNull(vm.uiState.value.user?.emailVerifiedAt)
        assertFalse(vm.uiState.value.verification.isOpen)
    }

    @Test
    fun `cancelled in-flight request cannot reopen the dialog`() = accountTest {
        val repository = AccountRepositoryFake().apply { pending = CompletableDeferred() }
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); runCurrent()
        vm.onEvent(AccountUiEvent.CancelVerification)
        repository.pending!!.complete(Unit); advanceUntilIdle()
        assertFalse(vm.uiState.value.verification.isOpen)
        assertNull(vm.uiState.value.verification.challenge)
    }

    @Test
    fun `session expiration clears user and OTP state`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        repository.confirmFailure = AuthFailure("AUTH_REFRESH_INVALID", 401)
        vm.onEvent(AccountUiEvent.VerificationCodeChanged("123456"))
        vm.onEvent(AccountUiEvent.ConfirmVerification); advanceUntilIdle()
        assertNull(vm.uiState.value.user)
        assertEquals("", vm.uiState.value.verification.code)
    }

    @Test
    fun `successful confirmation clears OTP even when profile reload is offline`() = accountTest {
        val repository = AccountRepositoryFake()
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        vm.onEvent(AccountUiEvent.RequestVerification); advanceUntilIdle()
        repository.reloadFailure = AuthFailure("NETWORK_UNAVAILABLE")
        vm.onEvent(AccountUiEvent.VerificationCodeChanged("123456"))
        vm.onEvent(AccountUiEvent.ConfirmVerification); advanceUntilIdle()
        assertEquals("", vm.uiState.value.verification.code)
        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.errorMessage)
        repository.reloadFailure = null
        vm.onEvent(AccountUiEvent.Refresh); advanceUntilIdle()
        assertNotNull(vm.uiState.value.user?.emailVerifiedAt)
    }

    @Test
    fun `offline sign out still clears user and emits SignedOut effect`() = accountTest {
        val repository = AccountRepositoryFake().apply {
            signOutFailure = AuthFailure("NETWORK_UNAVAILABLE")
        }
        val vm = AccountViewModel(repository, TestUiStrings) { repository.now }
        advanceUntilIdle()
        var effect: AccountUiEffect? = null
        val job = launch { effect = vm.effects.first() }

        vm.onEvent(AccountUiEvent.SignOut)
        advanceUntilIdle()
        job.join()

        assertNull(vm.uiState.value.user)
        assertTrue(effect is AccountUiEffect.SignedOut)
        assertNotNull((effect as AccountUiEffect.SignedOut).message)
    }

    private fun accountTest(block: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try { block() } finally { Dispatchers.resetMain() }
    }
}

private class AccountRepositoryFake : FakeAuthRepository() {
    var now = Instant.parse("2026-12-02T03:00:00Z")
    var user = AuthUserDto("owner-id", "Account User", "account@example.test", null, null, null, now.toString(), now.toString())
    var requests = 0
    var resends = 0
    var reads = 0
    var requestFailure: AuthFailure? = null
    var confirmFailure: AuthFailure? = null
    var reloadFailure: AuthFailure? = null
    var signOutFailure: AuthFailure? = null
    var pending: CompletableDeferred<Unit>? = null
    override suspend fun signOut() {
        signOutFailure?.let { throw it }
    }
    override suspend fun currentUser(): AuthUserDto { reads++; reloadFailure?.let { throw it }; return user }
    override suspend fun requestContactVerification(): AuthChallengeDto {
        requests++; requestFailure?.let { throw it }; pending?.await()
        return challenge(3)
    }
    override suspend fun resendContactVerification(challengeId: String): AuthChallengeDto {
        resends++; return challenge(3 - resends)
    }
    override suspend fun confirmContactVerification(challengeId: String, code: String): Boolean {
        confirmFailure?.let { throw it }
        user = user.copy(emailVerifiedAt = now.toString()); return true
    }
    private fun challenge(remaining: Int) = AuthChallengeDto("owned-challenge", now.plusSeconds(300).toString(), now.plusSeconds(60).toString(), remaining)
}
