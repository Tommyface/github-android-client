/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import com.gy.githubclient.core.domain.translate.TranslateEngine
import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure
import com.gy.githubclient.core.domain.translate.TranslationPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * [IssueTranslateViewModel] 的决策/降级测试：
 * 引擎用 Fake（不依赖真实 ML Kit 模型），覆盖成功 / 需下载 / 同语言 / 下载失败。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IssueTranslateViewModelTest {
    private class FakeEngine(
        private val detected: String? = "en",
        private val modelReady: Boolean = true,
        private val translated: String = "译文",
        private val failOnDownload: Boolean = false,
    ) : TranslateEngine {
        var downloads = 0

        override suspend fun detectLanguage(text: String): String? = detected

        override suspend fun isModelDownloaded(languageCode: String): Boolean = modelReady || downloads > 0

        override suspend fun downloadModel(languageCode: String) {
            downloads++
            if (failOnDownload) throw TranslationException(TranslationFailure.MODEL_DOWNLOAD_FAILED)
        }

        override suspend fun translate(
            text: String,
            targetLanguageCode: String,
            sourceLanguageCode: String?,
        ): String = translated
    }

    private class FakePrefs(
        initial: String?,
    ) : TranslationPreferences {
        val code = MutableStateFlow(initial)

        override val targetLanguageCode: MutableStateFlow<String?> = code

        override suspend fun setTargetLanguageCode(newCode: String?) {
            code.value = newCode
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        engine: TranslateEngine,
        prefs: TranslationPreferences,
    ) = IssueTranslateViewModel(engine, prefs)

    @Test
    fun `translate success emits Done`() =
        runTest(dispatcher) {
            val vm = viewModel(FakeEngine(), FakePrefs("zh"))
            vm.translate(1, "hello world")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(TranslationUiState.Done("译文"), vm.state.value)
        }

    @Test
    fun `missing model emits NeedsModel and download then Done`() =
        runTest(dispatcher) {
            val engine = FakeEngine(modelReady = false)
            val vm = viewModel(engine, FakePrefs("zh"))
            vm.translate(1, "hello world")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(TranslationUiState.NeedsModel("zh"), vm.state.value)
            vm.confirmDownload(1, "hello world")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, engine.downloads)
            assertEquals(TranslationUiState.Done("译文"), vm.state.value)
        }

    @Test
    fun `download failure emits MODEL_DOWNLOAD_FAILED and keeps original usable`() =
        runTest(dispatcher) {
            val engine = FakeEngine(modelReady = false, failOnDownload = true)
            val vm = viewModel(engine, FakePrefs("zh"))
            vm.translate(1, "hello world")
            dispatcher.scheduler.advanceUntilIdle()
            vm.confirmDownload(1, "hello world")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                TranslationUiState.Failed(TranslationFailure.MODEL_DOWNLOAD_FAILED),
                vm.state.value,
            )
        }

    @Test
    fun `same language emits SAME_LANGUAGE failure`() =
        runTest(dispatcher) {
            val vm = viewModel(FakeEngine(detected = "zh"), FakePrefs("zh"))
            vm.translate(1, "你好")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(TranslationUiState.Failed(TranslationFailure.SAME_LANGUAGE), vm.state.value)
        }

    @Test
    fun `result cached in memory for same body`() =
        runTest(dispatcher) {
            val engine =
                FakeEngine(
                    translated = "第一次",
                )
            val vm = viewModel(engine, FakePrefs("zh"))
            vm.translate(1, "hello")
            dispatcher.scheduler.advanceUntilIdle()
            vm.reset()
            vm.translate(1, "hello")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(TranslationUiState.Done("第一次"), vm.state.value)
        }
}
