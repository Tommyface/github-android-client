/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.presentation.readme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gy.githubclient.core.domain.readme.ReadmeSummary
import com.gy.githubclient.core.domain.readme.RepoReadmeRepository
import org.koin.compose.koinInject

/**
 * 卡片上的"这个仓库在做什么"：优先 README 首段，取不到时回退到调用方给的简介。
 *
 * 为什么要异步：README 需要单独一次 API 请求，不能在列表构建时同步等。
 * 卡片先渲染已有的 tagline/description，读到 README 后再替换，不会出现空白闪烁。
 * 失败（无 README、404、限流）静默保留回退文案 —— 列表不应该因为一条 README 变成错误态。
 *
 * [fullName] 为空时直接返回 [fallback]（搜索结果里的用户条目走这条路径）。
 */
@Composable
fun rememberRepoIntro(
    fullName: String,
    fallback: String,
    maxChars: Int = ReadmeSummary.DEFAULT_MAX_CHARS,
): String {
    val repository = koinInject<RepoReadmeRepository>()
    var intro by remember(fullName) { mutableStateOf<String?>(null) }
    LaunchedEffect(fullName) {
        val owner = fullName.substringBefore('/')
        val name = fullName.substringAfter('/')
        if (owner.isBlank() || name.isBlank() || !fullName.contains('/')) {
            intro = null
        } else {
            intro = repository.readme(owner, name)?.let { ReadmeSummary.summarize(it, maxChars) }
        }
    }
    return intro ?: fallback
}

/**
 * 详情页用的 README 原文（未截断）。取不到时返回 null，由调用方决定是否显示区块。
 * 与 [rememberRepoIntro] 共用同一个带缓存的仓储，列表里已经拉过的仓库不会重复请求。
 */
@Composable
fun rememberRepoReadme(
    owner: String,
    name: String,
): String? {
    val repository = koinInject<RepoReadmeRepository>()
    var text by remember(owner, name) { mutableStateOf<String?>(null) }
    LaunchedEffect(owner, name) {
        if (owner.isNotBlank() && name.isNotBlank()) {
            text = repository.readme(owner, name)
        }
    }
    return text
}
