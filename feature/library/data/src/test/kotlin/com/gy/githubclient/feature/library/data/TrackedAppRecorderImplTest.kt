/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.data

import com.gy.githubclient.feature.library.data.local.LibraryDao
import com.gy.githubclient.feature.library.data.local.TrackedAppEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B1：下载完成后回写台账版本号。
 *
 * 这一层只测判定逻辑（新建 / 更新 / 跳过），版本读取用注入的假函数，
 * 真实 APK 解析在 DI 装配处由 ApkInspector 承担。
 */
class TrackedAppRecorderImplTest {
    private class FakeDao : LibraryDao {
        val rows = linkedMapOf<String, TrackedAppEntity>()
        var upsertCount = 0

        override fun observeAll(): Flow<List<TrackedAppEntity>> = flowOf(rows.values.toList())

        override suspend fun upsert(app: TrackedAppEntity) {
            rows[app.fullName] = app
            upsertCount++
        }

        override suspend fun byFullName(fullName: String): TrackedAppEntity? = rows[fullName]

        override suspend fun remove(fullName: String) {
            rows.remove(fullName)
        }
    }

    private fun entity(
        fullName: String,
        version: String,
        abi: String = "arm64-v8a",
        displayName: String = "旧名字",
    ) = TrackedAppEntity(
        fullName = fullName,
        owner = fullName.substringBefore('/'),
        name = fullName.substringAfter('/'),
        displayName = displayName,
        installedVersion = version,
        abi = abi,
        addedAt = "2026-01-01T00:00:00Z",
    )

    @Test
    fun recordsNewAppWithVersionAndInferredAbi() =
        runTest {
            val dao = FakeDao()
            val recorder = TrackedAppRecorderImpl(dao) { ApkSnapshot(null, "0.21.4") }

            recorder.recordDownloadedApk("Tommyface", "github-android-client", "/tmp/app-arm64-v8a.apk")

            val row = dao.rows["Tommyface/github-android-client"]
            assertNotNull("下载完成后应自动登记，不需要用户手填", row)
            assertEquals("0.21.4", row?.installedVersion)
            assertEquals("arm64-v8a", row?.abi)
            assertEquals("github-android-client", row?.displayName)
            assertTrue("addedAt 必须写入，列表按它排序", row?.addedAt?.isNotBlank() == true)
        }

    @Test
    fun updatesVersionButKeepsUserPreferences() =
        runTest {
            val dao = FakeDao()
            dao.upsert(entity("Tommyface/github-android-client", version = "0.21.0", abi = "armeabi-v7a"))
            val recorder = TrackedAppRecorderImpl(dao) { ApkSnapshot(null, "0.21.4") }

            recorder.recordDownloadedApk("Tommyface", "github-android-client", "/tmp/app.apk")

            val row = dao.rows.getValue("Tommyface/github-android-client")
            assertEquals("版本号必须跟着产物走", "0.21.4", row.installedVersion)
            assertEquals("用户设置的 ABI 偏好不能被覆盖", "armeabi-v7a", row.abi)
            assertEquals("用户改过的显示名不能被覆盖", "旧名字", row.displayName)
            assertEquals("不能重复插入", "2026-01-01T00:00:00Z", row.addedAt)
            assertEquals("同一仓库只应有一条记录", 2, dao.upsertCount)
        }

    @Test
    fun skipsWhenVersionCannotBeRead() =
        runTest {
            val dao = FakeDao()
            for (bad in listOf(null, "", "   ")) {
                TrackedAppRecorderImpl(dao) { ApkSnapshot(null, bad) }
                    .recordDownloadedApk("Tommyface", "github-android-client", "/tmp/app.apk")
            }
            assertTrue("读不到版本时宁可不写，也不能记一个空版本", dao.rows.isEmpty())
        }

    @Test
    fun skipsWhenRepoCoordinatesAreBlank() =
        runTest {
            val dao = FakeDao()
            val recorder = TrackedAppRecorderImpl(dao) { ApkSnapshot(null, "0.21.4") }

            recorder.recordDownloadedApk("", "repo", "/tmp/app.apk")
            recorder.recordDownloadedApk("owner", " ", "/tmp/app.apk")
            recorder.recordDownloadedApk("owner", "repo", "")

            assertTrue(dao.rows.isEmpty())
        }

    @Test
    fun recordsPackageNameSoReconcileCanFindTheApp() =
        runTest {
            val dao = FakeDao()
            val recorder =
                TrackedAppRecorderImpl(dao) {
                    ApkSnapshot(packageName = "com.gy.githubclient", versionName = "0.21.4")
                }

            recorder.recordDownloadedApk("Tommyface", "github-android-client", "/tmp/app.apk")

            assertEquals(
                "没有包名就无法用 PackageManager 对账，B3 的「已卸载」判定全靠它",
                "com.gy.githubclient",
                dao.rows.getValue("Tommyface/github-android-client").packageName,
            )
        }

    @Test
    fun keepsExistingPackageNameWhenNewApkHasNone() =
        runTest {
            val dao = FakeDao()
            dao.upsert(
                entity("Tommyface/github-android-client", version = "0.21.0")
                    .copy(packageName = "com.gy.githubclient"),
            )
            val recorder = TrackedAppRecorderImpl(dao) { ApkSnapshot(packageName = null, versionName = "0.21.4") }

            recorder.recordDownloadedApk("Tommyface", "github-android-client", "/tmp/app.apk")

            assertEquals(
                "新包解析不出包名时不能把已知包名抹掉",
                "com.gy.githubclient",
                dao.rows.getValue("Tommyface/github-android-client").packageName,
            )
        }

    @Test
    fun abiInferencePrefersLongerToken() {
        assertEquals("x86_64", abiFromApkPath("/tmp/app-x86_64.apk"))
        assertEquals("x86", abiFromApkPath("/tmp/app-x86.apk"))
        assertEquals("arm64-v8a", abiFromApkPath("/tmp/app-arm64-v8a.apk"))
        assertEquals("推断不出时不猜，留空表示不限", "", abiFromApkPath("/tmp/app-universal.apk"))
    }
}
