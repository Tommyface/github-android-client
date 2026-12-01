/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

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
 * Issue / PR 正文的离线翻译状态（**语义化**，不含文案）。
 * 翻译结果仅驻留内存（不持久化），退出详情页即失效，避免正文更新后展示过期译文。
 */
sealed interface TranslationUiState {
    data object Idle : TranslationUiState

    /** 正在本机翻译。 */
    data object Translating : TranslationUiState

    /** 正在下载离线模型（经用户二次确认后）。 */
    data object DownloadingModel : TranslationUiState

    /** 模型未下载：等待用户二次确认是否下载。 */
    data class NeedsModel(
        val languageCode: String,
    ) : TranslationUiState

    /** 翻译完成（仅内存缓存）。 */
    data class Done(
        val text: String,
    ) : TranslationUiState

    /** 翻译失败（原文不受影响）。 */
    data class Failed(
        val failure: TranslationFailure,
    ) : TranslationUiState
}

/**
 * Issue / PR 正文离线翻译（ML Kit on-device）：
 * 语言检测（identifyLanguage）→ 动作判定（[TranslationDecider]）→ 本机翻译。
 * 模型未下载时先给 [TranslationUiState.NeedsModel]，由界面弹二次确认再调 [confirmDownload]。
 */
class IssueTranslateViewModel(
    private val engine: TranslateEngine,
    private val preferences: TranslationPreferences,
) : ViewModel() {
    private val _state = MutableStateFlow<TranslationUiState>(TranslationUiState.Idle)
    val state: StateFlow<TranslationUiState> = _state.asStateFlow()

    /** 翻译结果内存缓存：key = "issue编号:目标语言"，同一正文不重复翻译。 */
    private val memoryCache = mutableMapOf<String, String>()

    /** 首次请求触发翻译；正文更新（编号或内容变化）后缓存自然失效。 */
    fun translate(issueNumber: Int, body: String) {
        if (body.isBlank()) return
        viewModelScope.launch {
            _state.value = TranslationUiState.Translating
            runTranslation(issueNumber, body)
        }
    }

    /** 模型下载二次确认后的执行入口（只读加载状态，不走危险操作通道）。 */
    fun confirmDownload(issueNumber: Int, body: String) {
        val pending = (_state.value as? TranslationUiState.NeedsModel)?.languageCode ?: return
        viewModelScope.launch {
            _state.value = TranslationUiState.DownloadingModel
            try {
                engine.downloadModel(pending)
            } catch (error: TranslationException) {
                _state.value = TranslationUiState.Failed(error.failure)
                return@launch
            }
            runTranslation(issueNumber, body)
        }
    }

    /** 用户取消模型下载提示：回到原始展示。 */
    fun dismissDownload() {
        _state.value = TranslationUiState.Idle
    }

    /** 切回原文 / 关闭译文展示。 */
    fun reset() {
        _state.value = TranslationUiState.Idle
    }

    private suspend fun runTranslation(issueNumber: Int, body: String) {
        val target = resolveTarget()
        val cacheKey = "$issueNumber:$target:${body.hashCode()}"
        memoryCache[cacheKey]?.let {
            _state.value = TranslationUiState.Done(it)
            return
        }
        val detected =
            try {
                engine.detectLanguage(body.take(DETECT_SAMPLE_CHARS))
            } catch (error: TranslationException) {
                _state.value = TranslationUiState.Failed(error.failure)
                return
            }
        val modelAvailable = engine.isModelDownloaded(target)
        when (TranslationDecider.decide(detected, target, modelAvailable)) {
            TranslateAction.UNDETECTED -> _state.value = TranslationUiState.Failed(TranslationFailure.UNDETECTED)
            TranslateAction.SAME_LANGUAGE -> _state.value = TranslationUiState.Failed(TranslationFailure.SAME_LANGUAGE)
            TranslateAction.NEEDS_DOWNLOAD -> _state.value = TranslationUiState.NeedsModel(target)
            TranslateAction.TRANSLATE -> {
                try {
                    val translated = engine.translate(body, targetLanguageCode = target)
                    memoryCache[cacheKey] = translated
                    _state.value = TranslationUiState.Done(translated)
                } catch (error: TranslationException) {
                    _state.value = TranslationUiState.Failed(error.failure)
                }
            }
        }
    }

    /** 目标语言：设置项优先，否则跟随系统语言（TranslationDecider 兜底英文）。 */
    private suspend fun resolveTarget(): String {
        val stored = preferences.targetLanguageCode.first()
        return TranslationDecider.resolveTargetCode(stored, Locale.getDefault().language)
    }

    private companion object {
        /** 语言检测只取正文前段采样，避免长文本整段送检测。 */
        const val DETECT_SAMPLE_CHARS = 400
    }
}
