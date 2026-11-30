/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.profile.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ProfileDao 真实执行：单行 profile 的 upsert/observe/clear（REPLACE 保证只留一行）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileDaoRealTest {
    private lateinit var db: ProfileDatabase
    private lateinit var dao: ProfileDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, ProfileDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.profileDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(login: String = "octocat", id: Long = 1L) =
        ProfileEntity(
            id = id,
            login = login,
            name = "Octo Cat",
            avatarUrl = "https://avatar",
            htmlUrl = "https://github.com/$login",
            bio = null,
            company = null,
            location = null,
            blog = null,
            email = null,
            publicRepos = 8,
            publicGists = 2,
            followers = 100,
            following = 10,
            createdAt = "2020-01-01T00:00:00Z",
        )

    @Test
    fun observeProfileReturnsNullBeforeInsert() =
        runTest {
            assertNull(dao.observeProfile().first())
        }

    @Test
    fun upsertThenObserveReturnsSingleRow() =
        runTest {
            dao.upsert(entity())
            val profile = dao.observeProfile().first()
            assertEquals("octocat", profile?.login)
            assertEquals(100, profile?.followers)
        }

    @Test
    fun upsertReplacesRowKeepingTableSingleRow() =
        runTest {
            dao.upsert(entity())
            dao.upsert(entity(login = "octocat2", id = 1L))
            assertEquals("octocat2", dao.observeProfile().first()?.login)
            dao.clear()
            assertNull(dao.observeProfile().first())
        }
}
