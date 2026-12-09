/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DownloadDatabase 真实迁移测试（M4.2）。
 *
 * 使用 Room 官方 `MigrationTestHelper` + Robolectric 在 JVM 上执行真实的迁移路径：
 *  1. 按 `schemas/.../1.json` 创建 v1 库并插入旧数据；
 *  2. 执行 `MIGRATION_1_2`（真实 Room 迁移管线，非模拟）；
 *  3. 按 `schemas/.../2.json` 校验 v2 结构与数据完整性（旧行 `expectedSha256` 必须为 NULL）。
 *
 * 历史 schema JSON 已入库：1.json（新增 expectedSha256 之前）、2.json、3.json（新增 requireOwnSignature）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadDatabaseMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            DownloadDatabase::class.java,
        )

    @Test
    fun migrate1To2_preservesRowsAndNullsExpectedSha256() {
        val v1 = helper.createDatabase(DB_NAME, 1)
        v1.execSQL(
            """
            INSERT INTO download_tasks
                (id, url, fileName, suggestedFileName, repoOwner, repoName, releaseTag,
                 assetId, totalBytes, useMirror, status, bytesDownloaded, totalBytesActual,
                 percent, filePath, error, createdAt, updatedAt, mirrorName)
            VALUES
                ('task-1', 'https://example.com/app.apk', 'app.apk', NULL, 'octocat', 'repo', 'v1.0',
                 42, 1000, 0, 'COMPLETED', 1000, 1000, 100, '/tmp/app.apk', NULL,
                 '2026-01-01T00:00:00Z', '2026-01-01T00:01:00Z', NULL),
                ('task-2', 'https://example.com/b.apk', 'b.apk', NULL, NULL, NULL, NULL,
                 43, 2000, 1, 'PENDING', 0, NULL, NULL, NULL, NULL,
                 '2026-01-02T00:00:00Z', '2026-01-02T00:00:00Z', 'mirror-a')
            """.trimIndent(),
        )
        v1.close()

        val v2 = helper.runMigrationsAndValidate(DB_NAME, 2, true, MIGRATION_1_2)

        // v2 结构：新列存在
        v2.query("SELECT expectedSha256 FROM download_tasks WHERE id = 'task-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertNull("旧行 expectedSha256 必须为 NULL（未校验）", cursor.getString(0))
        }
        // 数据完整性：旧行未丢失、未改写
        v2.query("SELECT COUNT(*) FROM download_tasks").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(2, cursor.getInt(0))
        }
        v2
            .query(
                "SELECT url, status, mirrorName FROM download_tasks WHERE id = 'task-2'",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("https://example.com/b.apk", cursor.getString(0))
                assertEquals("PENDING", cursor.getString(1))
                assertEquals("mirror-a", cursor.getString(2))
            }
        v2.close()
    }

    private fun insertV1Rows(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO download_tasks
                (id, url, fileName, suggestedFileName, repoOwner, repoName, releaseTag,
                 assetId, totalBytes, useMirror, status, bytesDownloaded, totalBytesActual,
                 percent, filePath, error, createdAt, updatedAt, mirrorName)
            VALUES
                ('task-1', 'https://example.com/app.apk', 'app.apk', NULL, 'octocat', 'repo', 'v1.0',
                 42, 1000, 0, 'COMPLETED', 1000, 1000, 100, '/tmp/app.apk', NULL,
                 '2026-01-01T00:00:00Z', '2026-01-01T00:01:00Z', NULL),
                ('task-2', 'https://example.com/b.apk', 'b.apk', NULL, NULL, NULL, NULL,
                 43, 2000, 1, 'PENDING', 0, NULL, NULL, NULL, NULL,
                 '2026-01-02T00:00:00Z', '2026-01-02T00:00:00Z', 'mirror-a')
            """.trimIndent(),
        )
    }

    /**
     * v2 → v3：新增 `requireOwnSignature` 列，旧行必须为 0（false）。
     *
     * 0 的语义是「不要求产物由本 App 签名」——这正是修复前缺的那一维：
     * 当时所有 `.apk` 都按本 App 指纹校验，第三方 APK 一律被删。
     */
    @Test
    fun migrate2To3_defaultsRequireOwnSignatureToFalseAndKeepsRows() {
        val v2 = helper.createDatabase(V23_DB, 2)
        v2.execSQL(
            """
            INSERT INTO download_tasks
                (id, url, fileName, suggestedFileName, repoOwner, repoName, releaseTag,
                 assetId, totalBytes, useMirror, expectedSha256, status, bytesDownloaded,
                 totalBytesActual, percent, filePath, error, createdAt, updatedAt, mirrorName)
            VALUES
                ('t-old', 'https://example.com/other.apk', 'other.apk', NULL, 'bg443', 'JetBird', 'v1.10.0',
                 7, 5000, 1, 'ab12', 'COMPLETED', 5000, 5000, 100, '/tmp/other.apk', NULL,
                 '2026-01-03T00:00:00Z', '2026-01-03T00:01:00Z', NULL)
            """.trimIndent(),
        )
        v2.close()

        val v3 = helper.runMigrationsAndValidate(V23_DB, 3, true, MIGRATION_2_3)
        v3
            .query("SELECT requireOwnSignature, expectedSha256, repoOwner FROM download_tasks WHERE id = 't-old'")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("旧行必须默认 0：第三方 APK 不该被本 App 指纹拦住", 0, cursor.getInt(0))
                assertEquals("ab12", cursor.getString(1))
                assertEquals("bg443", cursor.getString(2))
            }
        v3.query("SELECT COUNT(*) FROM download_tasks").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        v3.close()
    }

    /** v1 直升 v3：两步迁移必须能串起来，中途不丢行。 */
    @Test
    fun migrate1To3_runsBothStepsWithoutLosingRows() {
        val v1 = helper.createDatabase(V13_DB, 1)
        insertV1Rows(v1)
        v1.close()

        val v3 = helper.runMigrationsAndValidate(V13_DB, 3, true, MIGRATION_1_2, MIGRATION_2_3)
        v3.query("SELECT COUNT(*) FROM download_tasks").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(2, cursor.getInt(0))
        }
        v3.query("SELECT requireOwnSignature FROM download_tasks WHERE id = 'task-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        v3.close()
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
        const val V23_DB = "migration-test-23.db"
        const val V13_DB = "migration-test-13.db"
    }
}
