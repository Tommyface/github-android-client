/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.translate.TranslateAction
import com.gy.githubclient.core.domain.translate.TranslateEngine
import com.gy.githubclient.core.domain.translate.TranslationChunker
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

    /**
     * 逐块翻译中。
     *
     * 带进度而不是一个空状态：长 README 要分十几块、耗时几十秒，
     * 没有进度的话用户只会看到"翻译中"三个字不动，还是会以为卡死。
     */
    data class Translating(
        val completed: Int,
        val total: Int,
    ) : ReadmeTranslation

    /** 下载目标语言离线模型。 */
    data object DownloadingModel : ReadmeTranslation

    /** 模型未下载，等用户确认。 */
    data class NeedsModel(
        val languageCode: String,
    ) : ReadmeTranslation

    /**
     * 有译文了。
     *
     * [truncated] 只在原文超过 [MAX_TOTAL_CHARS] 这种极端长度时才为 true——
     * 正常 README（几千到一万多字）会分块翻完，整篇都有译文。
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
            _state.value = ReadmeTranslation.Translating(completed = 0, total = 0)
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
            TranslateAction.TRANSLATE -> translateAll(cacheKey, body, target, detected)
        }
    }

    /**
     * 分块翻完整篇再拼回去。
     *
     * 原来这里 `body.take(3000)` 一刀切，README 后半段永远没有译文。ML Kit 单次输入
     * 过长确实会退化，但解法是分段而不是砍掉——每块 1200 字符，边界优先落在段落/换行上。
     */
    private suspend fun translateAll(
        cacheKey: String,
        body: String,
        target: String,
        detected: String?,
    ) {
        val clipped = body.take(MAX_TOTAL_CHARS)
        val truncated = body.length > MAX_TOTAL_CHARS
        val chunks = TranslationChunker.split(clipped)
        if (chunks.isEmpty()) {
            _state.value = ReadmeTranslation.Failed(TranslationFailure.EMPTY_SOURCE)
            return
        }
        val out = StringBuilder()
        try {
            chunks.forEachIndexed { index, chunk ->
                _state.value = ReadmeTranslation.Translating(completed = index, total = chunks.size)
                // 源语言必须显式传：ML Kit 缺源语言时 getClient 直接抛异常。
                val part = engine.translate(chunk, targetLanguageCode = target, sourceLanguageCode = detected)
                if (out.isNotEmpty()) out.append('\n')
                out.append(part)
            }
        } catch (error: TranslationException) {
            _state.value = ReadmeTranslation.Failed(error.failure)
            return
        }
        val done = ReadmeTranslation.Done(out.toString(), truncated)
        memoryCache[cacheKey] = done
        _state.value = done
    }

    private suspend fun resolveTarget(): String {
        val stored = preferences.targetLanguageCode.first()
        return TranslationDecider.resolveTargetCode(stored, Locale.getDefault().language)
    }

    private companion object {
        const val DETECT_SAMPLE_CHARS = 400

        /**
         * 总长上限：只防"贴了一本书"这种极端情况。
         * 普通 README（几千到一万多字）会整篇分块翻完，不触发截断。
         */
        const val MAX_TOTAL_CHARS = 20_000
    }
}
