package com.healthtrackai.app.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class EncryptedSessionStoreCancellationTest {
    @Test fun cancellationFromDataStoreIsPropagatedWithoutStorageFailureWrapping() = runTest {
        val cancellation = CancellationException("screen left")
        val store = EncryptedSessionStore(TestPreferencesStore(cancellation))
        val operations: List<suspend () -> Any?> = listOf({ store.read() }, { store.readAccountId() }, { store.writeAccountId("account-a") }, { store.clear() })
        operations.forEach { operation ->
            assertSame(cancellation, runCatching { operation() }.exceptionOrNull())
        }
    }

    @Test fun alreadyCancelledOperationsDoNotReadWriteOrEncryptSessionData() = runTest {
        val preferences = TestPreferencesStore()
        val store = EncryptedSessionStore(preferences)
        val operations: List<suspend () -> Any?> = listOf(
            { store.read() }, { store.readAccountId() }, { store.writeAccountId("account-a") }, { store.clear() },
            { store.write(StoredSession("test-access", "test-refresh", "2026-12-13T00:00:00Z", "2026-12-14T00:00:00Z")) },
        )
        operations.forEach { operation ->
            var observed: Exception? = null
            val worker = launch {
                currentCoroutineContext().cancel()
                try { operation() } catch (failure: Exception) { observed = failure }
            }
            worker.join()
            assertTrue(observed is CancellationException)
        }
        assertEquals(0, preferences.reads)
        assertEquals(0, preferences.updates)
    }

    @Test fun genuineStorageIoFailuresRemainStorageFailures() = runTest {
        val io = IOException("disk unavailable")
        val store = EncryptedSessionStore(TestPreferencesStore(io))
        val failure = runCatching { store.read() }.exceptionOrNull()
        assertTrue(failure is SessionStorageException)
        assertSame(io, failure?.cause)
    }
}

private class TestPreferencesStore(private val failure: Exception? = null) : DataStore<Preferences> {
    var reads = 0
    var updates = 0
    override val data: Flow<Preferences> = flow {
        reads++
        failure?.let { throw it }
        emit(emptyPreferences())
    }
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        updates++
        failure?.let { throw it }
        return transform(emptyPreferences())
    }
}
