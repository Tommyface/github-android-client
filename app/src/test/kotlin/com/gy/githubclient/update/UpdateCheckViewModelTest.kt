/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.update

import android.content.ContextWrapper
import android.content.SharedPreferences
import com.gy.githubclient.core.domain.update.SkipKey
import com.gy.githubclient.core.domain.update.UpdateCandidate
import com.gy.githubclient.core.domain.update.UpdateCandidateSource
import com.gy.githubclient.core.domain.update.UpdateCoordinator
import com.gy.githubclient.core.domain.update.UpdateLevel
import com.gy.githubclient.core.domain.update.UpdateOutcome
import com.gy.githubclient.core.domain.update.UpdateSkipLedger
import com.gy.githubclient.feature.download.domain.model.DownloadRequest
import com.gy.githubclient.feature.download.domain.model.ReconcileReport
import com.gy.githubclient.feature.download.domain.repository.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TreeMap

/** 进程内 SharedPreferences（内存 Map），仅覆盖 ViewModel 用到的读写。 */
private class VmPrefs : SharedPreferences {
    val data = mutableMapOf<String, Any>()

    override fun getAll(): MutableMap<String, *> = TreeMap(data)

    override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue

    override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues

    override fun getInt(key: String, defValue: Int) = defValue

    override fun getLong(key: String, defValue: Long) = defValue

    override fun getFloat(key: String, defValue: Float) = defValue

    override fun getBoolean(key: String, defValue: Boolean) = data[key] as? Boolean ?: defValue

    override fun contains(key: String) = data.containsKey(key)

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any>()

            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                if (value != null) pending[key] = value
                return this
            }

            override fun putStringSet(key: String, values: MutableSet<String>?) = this

            override fun putInt(key: String, value: Int) = this

            override fun putLong(key: String, value: Long) = this

            override fun putFloat(key: String, value: Float) = this

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
                pending[key] = value
                return this
            }

            override fun remove(key: String) = this

            override fun clear() = this

            override fun apply() {
                data.putAll(pending)
            }

            override fun commit() = apply().let { true }
        }

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
}

private class VmContext(
    private val prefs: VmPrefs,
) : ContextWrapper(null) {
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
}

private class FakeSource(
    private var candidate: UpdateCandidate?,
) : UpdateCandidateSource {
    override suspend fun fetch(): UpdateCandidate? = candidate
}

private class FakeLedger : UpdateSkipLedger {
    val skips = mutableListOf<SkipKey>()
    var installRequested = false
    var checkRecorded = false

    override fun skippedKeys(): Set<SkipKey> = skips.toSet()

    override fun recordSkip(key: SkipKey) {
        skips.add(key)
    }

    override fun lastInstallRequestedAt(): Long? = if (installRequested) 1L else null

    override fun recordInstallRequested(at: Long) {
        installRequested = true
    }

    override fun lastCheckAt(): Long = 0L

    override fun recordCheckAt(at: Long) {
        checkRecorded = true
    }

    override fun throttleMillis(): Long = 0L
}

private class FakeDownloadManager(
    private val result: Result<String>,
) : DownloadManager {
    val requests = mutableListOf<DownloadRequest>()

    override suspend fun enqueue(request: DownloadRequest): String {
        requests.add(request)
        return result.getOrThrow()
    }

    override fun observeTasks() = throw NotImplementedError()

    override fun observeStats() = throw NotImplementedError()

    override suspend fun getTask(id: String) = throw NotImplementedError()

    override suspend fun reconcile() = ReconcileReport()

    override suspend fun cancel(id: String) = throw NotImplementedError()

    override suspend fun retry(id: String) = throw NotImplementedError()

    override suspend fun remove(id: String) = throw NotImplementedError()

    override suspend fun clearCompleted() = throw NotImplementedError()
}

/**
 * UpdateCheckViewModel 纯 JVM 测试：领域结论 → UI 状态映射、跳过记指纹、下载入队、
 * 错误分类（CHECK_FAILED / NO_APK_ASSET / ENQUEUE_FAILED）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateCheckViewModelTest {
    private val candidate =
        UpdateCandidate(
            version = "0.20.0",
            // 不能写死具体 code：BuildConfig.VERSION_CODE 随发版 bump，写死会在下次
            // bump 后变成"本地 >= 候选"而误判无更新（v0.19.4 bump 时 CI 实证）。
            versionCode = Int.MAX_VALUE,
            fingerprint = "abc123",
            downloadUrl = "https://d/app.apk",
            assetSize = 2048L,
        )

    private fun viewModel(
        source: UpdateCandidateSource,
        ledger: FakeLedger = FakeLedger(),
        downloadManager: DownloadManager = FakeDownloadManager(Result.success("task-1")),
    ): UpdateCheckViewModel = UpdateCheckViewModel(VmContext(VmPrefs()), downloadManager, UpdateCoordinator(source, ledger))

    private fun outcome(level: UpdateLevel, candidate: UpdateCandidate?, reason: String = "r") =
        UpdateOutcome(level = level, candidate = candidate, reason = reason, currentVersion = "0.19.0")

    @Test
    fun toUiStateMapsEveryLevel() {
        val vm = viewModel(FakeSource(null))
        // NONE + 无候选 → UpToDate；NONE + 有候选 → Skipped。
        assertTrue(vm.toUiState(outcome(UpdateLevel.NONE, null)) is UpdateCheckUiState.UpToDate)
        val skipped = vm.toUiState(outcome(UpdateLevel.NONE, candidate))
        assertTrue(skipped is UpdateCheckUiState.Skipped)
        assertEquals("0.20.0", (skipped as UpdateCheckUiState.Skipped).version)
        // OPTIONAL / FORCED → Available（forced 标志不同）。
        val optional = vm.toUiState(outcome(UpdateLevel.OPTIONAL, candidate)) as UpdateCheckUiState.Available
        assertEquals(false, optional.forced)
        assertEquals("0.20.0", optional.info.tagName)
        assertEquals("abc123", optional.info.sha256)
        val forced = vm.toUiState(outcome(UpdateLevel.FORCED, candidate)) as UpdateCheckUiState.Available
        assertEquals(true, forced.forced)
        // OPTIONAL 但候选为 null → 回落 UpToDate。
        assertTrue(vm.toUiState(outcome(UpdateLevel.OPTIONAL, null)) is UpdateCheckUiState.UpToDate)
        assertTrue(vm.toUiState(outcome(UpdateLevel.FORCED, null)) is UpdateCheckUiState.UpToDate)
        // UNKNOWN → Silent。
        assertTrue(vm.toUiState(outcome(UpdateLevel.UNKNOWN, null)) is UpdateCheckUiState.Silent)
    }

    @Test
    fun checkNowSuccessRecordsCheckAndPublishesAvailable() {
        val ledger = FakeLedger()
        val vm = viewModel(FakeSource(candidate), ledger)
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it !is UpdateCheckUiState.Idle && it !is UpdateCheckUiState.Checking } }
                done.join()
            }
            val state = vm.uiState.value as UpdateCheckUiState.Available
            assertEquals("0.20.0", state.info.tagName)
            assertTrue(ledger.checkRecorded)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun checkNowFailureMapsToCheckFailed() {
        val vm =
            viewModel(
                object : UpdateCandidateSource {
                    override suspend fun fetch(): UpdateCandidate? = error("boom")
                },
            )
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Error } }
                done.join()
            }
            val state = vm.uiState.value as UpdateCheckUiState.Error
            assertEquals(UpdateErrorKind.CHECK_FAILED, state.kind)
            assertEquals("boom", state.detail)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun skipCurrentVersionRecordsFingerprintAndUpdatesState() {
        val ledger = FakeLedger()
        val vm = viewModel(FakeSource(candidate), ledger)
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Available } }
                done.join()
            }
            vm.skipCurrentVersion()
            assertEquals(1, ledger.skips.size)
            assertEquals("0.20.0", ledger.skips.single().version)
            assertEquals("abc123", ledger.skips.single().fingerprint)
            assertTrue(vm.uiState.value is UpdateCheckUiState.Skipped)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun downloadWithoutAssetUrlSetsNoApkAssetError() {
        val noAsset = candidate.copy(downloadUrl = null)
        val vm = viewModel(FakeSource(noAsset))
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Available } }
                done.join()
            }
            vm.download((vm.uiState.value as UpdateCheckUiState.Available).info.copy(downloadUrl = null))
            assertEquals(UpdateErrorKind.NO_APK_ASSET, (vm.uiState.value as UpdateCheckUiState.Error).kind)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun downloadEnqueuesRequestAndQueuesState() {
        val manager = FakeDownloadManager(Result.success("task-9"))
        val vm = viewModel(FakeSource(candidate), downloadManager = manager)
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Available } }
                done.join()
            }
            vm.download((vm.uiState.value as UpdateCheckUiState.Available).info)
            runBlocking {
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Queued } }
            }
            val queued = vm.uiState.value as UpdateCheckUiState.Queued
            assertEquals("task-9", queued.taskId)
            assertEquals("github-android-client-0.20.0.apk", queued.fileName)
            assertEquals(1, manager.requests.size)
            assertEquals("https://d/app.apk", manager.requests.single().url)
            assertEquals("0.20.0", manager.requests.single().releaseTag)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun downloadEnqueueFailureMapsToEnqueueFailed() {
        val manager = FakeDownloadManager(Result.failure(IllegalStateException("disk full")))
        val vm = viewModel(FakeSource(candidate), downloadManager = manager)
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            runBlocking {
                val done = launch { vm.checkNow() }
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Available } }
                done.join()
            }
            vm.download((vm.uiState.value as UpdateCheckUiState.Available).info)
            runBlocking {
                withTimeout(5_000) { vm.uiState.first { it is UpdateCheckUiState.Error } }
            }
            val state = vm.uiState.value as UpdateCheckUiState.Error
            assertEquals(UpdateErrorKind.ENQUEUE_FAILED, state.kind)
            assertEquals("disk full", state.detail)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun includePrereleaseToggleRoundTripsAndResetsState() {
        val vm = viewModel(FakeSource(null))
        assertEquals(false, vm.includePrerelease)
        vm.setIncludePrerelease(true)
        assertEquals(true, vm.includePrerelease)
        assertEquals(UpdateCheckUiState.Idle, vm.uiState.value)
    }
}
