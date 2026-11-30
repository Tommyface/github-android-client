/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** AuditLogDao 真实执行：自增主键、倒序 LIMIT、trimTo 只留最近 N 条、clear。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuditLogDaoRealTest {
    private lateinit var db: AuditDatabase
    private lateinit var dao: AuditLogDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, AuditDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.auditLogDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(action: String = "download") =
        AuditLogEntity(
            action = action,
            target = "octo/repo",
            success = true,
            timestampMillis = 1_000L,
        )

    private suspend fun insertMany(n: Int) {
        repeat(n) { dao.insert(entity(action = "a$it")) }
    }

    @Test
    fun insertAutoGeneratesIdsAndObserveRecentIsDescLimited() =
        runTest {
            insertMany(5)
            val recent = dao.observeRecent(3).first()
            assertEquals(3, recent.size)
            assertEquals(listOf("a4", "a3", "a2"), recent.map { it.action })
            assertTrue(recent.all { it.id > 0 })
        }

    @Test
    fun observeRecentWithLargerLimitReturnsAll() =
        runTest {
            insertMany(3)
            assertEquals(3, dao.observeRecent(10).first().size)
        }

    @Test
    fun trimToKeepsNewestRows() =
        runTest {
            insertMany(5)
            dao.trimTo(2)
            val rows = dao.observeRecent(10).first()
            assertEquals(2, rows.size)
            assertEquals(listOf("a4", "a3"), rows.map { it.action })
        }

    @Test
    fun trimToWithLargerKeepIsNoOpAndClearEmpties() =
        runTest {
            insertMany(2)
            dao.trimTo(100)
            assertEquals(2, dao.observeRecent(10).first().size)
            dao.clear()
            assertEquals(0, dao.observeRecent(10).first().size)
        }
}
