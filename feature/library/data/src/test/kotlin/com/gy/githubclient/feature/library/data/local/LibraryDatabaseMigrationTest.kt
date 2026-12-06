/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LibraryDatabase 真实迁移测试（B2/B3）。
 *
 * 用 Room 官方 `MigrationTestHelper` + Robolectric 跑真实迁移管线：
 *  1. 按 `schemas/.../1.json` 建 v1 库并插入一条旧记录；
 *  2. 执行 `MIGRATION_1_2`；
 *  3. 按 `2.json` 校验结构，并确认旧行未丢失、`packageName` 为 `''`（未知）。
 *
 * 这条测试拦的是最坏情况：忘了写迁移时 `fallbackToDestructiveMigration`
 * 会静默清空用户的应用库——不崩溃、不报错，用户只会发现"我的应用列表没了"。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryDatabaseMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            LibraryDatabase::class.java,
        )

    @Test
    fun migrate1To2_addsPackageNameAndKeepsRows() {
        val v1 = helper.createDatabase(DB_NAME, 1)
        v1.execSQL(
            """
            INSERT INTO tracked_apps
                (fullName, owner, name, displayName, installedVersion, abi, addedAt)
            VALUES
                ('Tommyface/github-android-client', 'Tommyface', 'github-android-client',
                 'ghc', '0.21.0', 'arm64-v8a', '2026-01-01T00:00:00Z')
            """.trimIndent(),
        )
        v1.close()

        val v2 = helper.runMigrationsAndValidate(DB_NAME, 2, true, MIGRATION_1_2)

        v2
            .query("SELECT packageName FROM tracked_apps WHERE fullName = 'Tommyface/github-android-client'")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("旧记录的包名必须是空（未知），不能猜一个值", "", cursor.getString(0))
            }
        v2.query("SELECT COUNT(*) FROM tracked_apps").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("旧记录一条都不能丢", 1, cursor.getInt(0))
        }
    }

    private companion object {
        const val DB_NAME = "library-migration-test.db"
    }
}
