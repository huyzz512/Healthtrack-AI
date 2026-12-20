package com.healthtrackai.app.core.security

interface SessionStore {
    suspend fun read(): StoredSession?
    suspend fun write(session: StoredSession)
    suspend fun readAccountId(): String?
    suspend fun writeAccountId(accountId: String)
    suspend fun clearAccountId() = Unit
    suspend fun clear()
}
