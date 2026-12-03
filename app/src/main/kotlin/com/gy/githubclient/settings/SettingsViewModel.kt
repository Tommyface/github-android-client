/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.domain.ops.RateLimitInfo
import com.gy.githubclient.core.domain.ops.RateLimitReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 设置页里「系统状态」类的异步数据（M22）：缓存占用、清缓存、API 配额。
 *
 * 外观设置（主题 / 字号 / 翻译语言）仍走 [AppSettingsStore]，
 * 它们是同步的本地开关，没必要也塞进 ViewModel。
 */
data class SettingsSystemUiState(
    val cacheBytes: Long = 0L,
    val cacheLoading: Boolean = true,
    /** 刚清完缓存的提示（字节数）；null 表示没有提示。 */
    val clearedBytes: Long? = null,
    val rateLimit: RateLimitInfo? = null,
    val rateLimitLoading: Boolean = false,
    val rateLimitError: Boolean = false,
) {
    val cacheText: String
        get() = AppCacheManager.formatSize(cacheBytes)
}

/** 设置页系统状态 ViewModel（M22）。 */
class SettingsViewModel(
    private val cacheManager: AppCacheManager,
    private val rateLimitReader: RateLimitReader,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsSystemUiState())
    val uiState: StateFlow<SettingsSystemUiState> = _uiState.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        _uiState.value = _uiState.value.copy(cacheLoading = true)
        viewModelScope.launch {
            val size = cacheManager.sizeBytes()
            _uiState.value = _uiState.value.copy(cacheBytes = size, cacheLoading = false)
        }
    }

    fun clearCache() {
        if (_uiState.value.cacheLoading) return
        _uiState.value = _uiState.value.copy(cacheLoading = true, clearedBytes = null)
        viewModelScope.launch {
            val cleared = cacheManager.clear()
            _uiState.value =
                _uiState.value.copy(
                    cacheBytes = 0L,
                    cacheLoading = false,
                    clearedBytes = cleared,
                )
        }
    }

    fun dismissClearedNotice() {
        _uiState.value = _uiState.value.copy(clearedBytes = null)
    }

    /** 读配额：点「刷新」或首次展开时调用；不做缓存，用户要的就是实时值。 */
    fun refreshRateLimit() {
        if (_uiState.value.rateLimitLoading) return
        _uiState.value = _uiState.value.copy(rateLimitLoading = true, rateLimitError = false)
        viewModelScope.launch {
            when (val result = rateLimitReader.read()) {
                is NetworkResult.Success ->
                    _uiState.value =
                        _uiState.value.copy(
                            rateLimit = result.data,
                            rateLimitLoading = false,
                        )

                is NetworkResult.Failure ->
                    _uiState.value =
                        _uiState.value.copy(
                            rateLimitLoading = false,
                            rateLimitError = true,
                        )
            }
        }
    }
}
