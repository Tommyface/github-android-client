/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.audit

import com.gy.githubclient.core.mutation.AuditEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 进程内假 DAO：按 id 倒序观察 + trimTo + clear（语义与 Room SQL 一致）。 */
private class FakeAuditLogDao : AuditLogDao {
    private val rows = MutableStateFlow(listOf<AuditLogEntity>())

    override suspend fun insert(entity: AuditLogEntity): Long {
        val id = (rows.value.maxOfOrNull { it.id } ?: 0L) + 1
        rows.value = rows.value + entity.copy(id = id)
        return id
    }

    override fun observeRecent(limit: Int): Flow<List<AuditLogEntity>> =
        rows.map { list -> list.sortedByDescending { it.id }.take(limit) }

    override suspend fun trimTo(keep: Int) {
        rows.value = rows.value.sortedByDescending { it.id }.take(keep)
    }

    override suspend fun clear() {
        rows.value = emptyList()
    }
}

private fun entry(
    action: String = "updateRepo",
    success: Boolean = true,
    statusCode: Int? = 200,
    attempts: Int = 1,
    ts: Long,
) = AuditEntry(
    action = action,
    target = "o/r",
    success = success,
    statusCode = statusCode,
    attempts = attempts,
    requestId = "req-$ts",
    message = if (success) null else "failed",
    timestampMillis = ts,
)

/** 审计写入/查询：RoomAuditSink 与 RoomAuditLogRepository 的行为契约。 */
class AuditLogRepositoryTest {
    @Test
    fun sinkWritesAndRepositoryObserves() =
        runTest {
            val dao = FakeAuditLogDao()
            val sink = RoomAuditSink(dao)
            val repository = RoomAuditLogRepository(dao)

            sink.record(entry(ts = 1))
            sink.record(entry(action = "deleteRepo", success = false, statusCode = 422, attempts = 3, ts = 2))

            val records = repository.observeRecent(50).first()
            assertEquals(2, records.size)
            assertEquals("deleteRepo", records.first().action) // 新的在前
            assertEquals("o/r", records.first().target)
            assertTrue(!records.first().success)
            assertEquals(422, records.first().statusCode)
            assertEquals(3, records.first().attempts)
            assertEquals("req-2", records.first().requestId)
            assertEquals("failed", records.first().message)
            assertEquals(2L, records.first().id)
        }

    @Test
    fun sinkTrimsToMaxRows() =
        runTest {
            val dao = FakeAuditLogDao()
            val sink = RoomAuditSink(dao)
            repeat(600) { sink.record(entry(ts = it.toLong())) }

            val repository = RoomAuditLogRepository(dao)
            assertEquals(500, repository.observeRecent(1000).first().size)
            assertEquals(
                599L,
                repository
                    .observeRecent(10)
                    .first()
                    .first()
                    .timestampMillis,
            )
        }

    @Test
    fun defaultLimitAndClear() =
        runTest {
            val dao = FakeAuditLogDao()
            val repository = RoomAuditLogRepository(dao)
            RoomAuditSink(dao).record(entry(ts = 1))

            assertEquals(1, repository.observeRecent(DEFAULT_AUDIT_LIMIT).first().size)
            repository.clear()
            assertTrue(repository.observeRecent(DEFAULT_AUDIT_LIMIT).first().isEmpty())
        }

    @Test
    fun entityToRecordDefaults() =
        runTest {
            val dao = FakeAuditLogDao()
            dao.insert(AuditLogEntity(action = "a", target = "t", success = true, timestampMillis = 5))
            val record = RoomAuditLogRepository(dao).observeRecent(1).first().single()
            assertNull(record.statusCode)
            assertNull(record.message)
            assertNull(record.requestId)
            assertEquals(1, record.attempts)
        }
}
