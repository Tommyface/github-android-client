/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.translate.TranslateAction
import com.gy.githubclient.core.domain.translate.TranslateEngine
import com.gy.githubclient.core.domain.translate.TranslationDecider
import com.gy.githubclient.core.domain.translate.TranslationException
import com.gy.githubclient.core.domain.translate.TranslationFailure
import com.gy.githubclient.core.domain.translate.TranslationPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 项目介绍的翻译态（**语义化**，不含文案）。
 *
 * 与 Issue 正文翻译同一套纪律：完全走本机 ML Kit，正文不外传；
 * 目标语言模型没下载时先要用户二次确认（下载是联网的大流量操作）。
 * 结果只驻留内存，退出页面即失效——README 变了还展示旧译文比不翻译更糟。
 */
sealed interface ReadmeTranslation {
    /** 原文态。 */
    data object Idle : ReadmeTranslation

    /** 识别语言 / 逐段翻译中。 */
    data object Translating : ReadmeTranslation

    /** 下载目标语言离线模型。 */
    data object DownloadingModel : ReadmeTranslation

    /** 模型未下载，等用户确认。 */
    data class NeedsModel(
        val languageCode: String,
    ) : ReadmeTranslation

    /**
     * 有译文了。
     *
     * [truncated] 表示原文超过单次翻译上限、只译了前面一段——界面必须标出来，
     * 否则用户会以为"译文缺了半截"是 bug。
     */
    data class Done(
        val text: String,
        val truncated: Boolean = false,
    ) : ReadmeTranslation

    /** 翻译失败。 */
    data class Failed(
        val failure: TranslationFailure,
    ) : ReadmeTranslation
}

/**
 * 版本详情「项目介绍」的离线翻译（通栏右上角按钮）。
 *
 * 与 [com.gy.githubclient.feature.repo.presentation.IssueTranslateViewModel] 同构而不共用：
 * 那边的缓存键是 issue 编号，语义绑死；跨 feature 共用还会让 discover 反向依赖 repo 的 presentation。
 */
class ReadmeTranslateViewModel(
    private val engine: TranslateEngine,
    private val preferences: TranslationPreferences,
) : ViewModel() {
    private val _state = MutableStateFlow<ReadmeTranslation>(ReadmeTranslation.Idle)
    val state: StateFlow<ReadmeTranslation> = _state.asStateFlow()

    /** key = "仓库全名:源→目标:正文摘要"，同一篇 README 不重复翻译。 */
    private val memoryCache = mutableMapOf<String, ReadmeTranslation.Done>()

    /** 首次点击触发翻译。 */
    fun translate(
        repoFullName: String,
        body: String,
    ) {
        if (body.isBlank()) {
            // 正文为空时不能静默返回：用户会以为按钮坏了。
            _state.value = ReadmeTranslation.Failed(TranslationFailure.EMPTY_SOURCE)
            return
        }
        viewModelScope.launch {
            _state.value = ReadmeTranslation.Translating
            run(repoFullName, body)
        }
    }

    /** 模型下载确认后的执行入口。 */
    fun confirmDownload(
        repoFullName: String,
        body: String,
    ) {
        val pending = (_state.value as? ReadmeTranslation.NeedsModel)?.languageCode ?: return
        viewModelScope.launch {
            _state.value = ReadmeTranslation.DownloadingModel
            try {
                engine.downloadModel(pending)
            } catch (error: TranslationException) {
                _state.value = ReadmeTranslation.Failed(error.failure)
                return@launch
            }
            run(repoFullName, body)
        }
    }

    /** 用户拒绝下载模型：回到原文。 */
    fun dismissDownload() {
        _state.value = ReadmeTranslation.Idle
    }

    /** 切回原文。 */
    fun reset() {
        _state.value = ReadmeTranslation.Idle
    }

    private suspend fun run(
        repoFullName: String,
        body: String,
    ) {
        val target = resolveTarget()
        val cacheKey = "$repoFullName:$target:${body.hashCode()}"
        memoryCache[cacheKey]?.let {
            _state.value = it
            return
        }
        val detected =
            try {
                engine.detectLanguage(body.take(DETECT_SAMPLE_CHARS))
            } catch (error: TranslationException) {
                _state.value = ReadmeTranslation.Failed(error.failure)
                return
            }
        val modelAvailable = engine.isModelDownloaded(target)
        when (TranslationDecider.decide(detected, target, modelAvailable)) {
            TranslateAction.UNDETECTED -> _state.value = ReadmeTranslation.Failed(TranslationFailure.UNDETECTED)
            TranslateAction.SAME_LANGUAGE -> _state.value = ReadmeTranslation.Failed(TranslationFailure.SAME_LANGUAGE)
            TranslateAction.NEEDS_DOWNLOAD -> _state.value = ReadmeTranslation.NeedsModel(target)
            TranslateAction.TRANSLATE ->
                try {
                    // ML Kit 对超长文本会退化，截到一次能译完的长度；超出部分由界面标注"仅前部分"。
                    val truncated = body.length > MAX_TRANSLATE_CHARS
                    val source = body.take(MAX_TRANSLATE_CHARS)
                    // 源语言必须显式传：ML Kit 缺源语言时 getClient 直接抛异常。
                    val translated = engine.translate(source, targetLanguageCode = target, sourceLanguageCode = detected)
                    val done = ReadmeTranslation.Done(translated, truncated)
                    memoryCache[cacheKey] = done
                    _state.value = done
                } catch (error: TranslationException) {
                    _state.value = ReadmeTranslation.Failed(error.failure)
                }
        }
    }

    private suspend fun resolveTarget(): String {
        val stored = preferences.targetLanguageCode.first()
        return TranslationDecider.resolveTargetCode(stored, Locale.getDefault().language)
    }

    private companion object {
        const val DETECT_SAMPLE_CHARS = 400

        /** 单次翻译上限：README 动辄数千字，超出部分不翻（界面会标"仅前部分"）。 */
        const val MAX_TRANSLATE_CHARS = 3_000
    }
}
