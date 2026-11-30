/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.model.repo

/*

 * 仓库基础模型（4.3 横向依赖清账）：多个 feature（repo / starred / search / library 等）
 * 都以「仓库」为核心实体，因此下沉到 core:domain，避免 feature 之间互相 import。
 * repo.feature 中保留 typealias 指向此处，存量引用无需改动。
 */

/** 仓库可见性。 */
enum class RepoVisibility {
    PUBLIC,
    PRIVATE,
    INTERNAL,
}

/** 仓库所有者最小画像。 */
data class RepoOwner(
    val login: String,
    val avatarUrl: String?,
    val htmlUrl: String,
)

/** 当前用户对仓库的权限能力。 */
data class RepoPermission(
    val admin: Boolean,
    val maintain: Boolean,
    val push: Boolean,
    val triage: Boolean,
    val pull: Boolean,
)

/** 许可证最小信息。 */
data class LicenseInfo(
    val key: String?,
    val name: String?,
)

/** 仓库领域模型：UI 与缓存共用的最小完备视图。 */
@Suppress("LongParameterList")
data class Repository(
    val id: Long,
    val name: String,
    val fullName: String,
    val owner: RepoOwner,
    val description: String?,
    val htmlUrl: String,
    val isPrivate: Boolean,
    val isFork: Boolean,
    val isArchived: Boolean,
    val defaultBranch: String,
    val language: String?,
    val stargazersCount: Int,
    val forksCount: Int,
    val openIssuesCount: Int,
    val updatedAt: String?,
    val topics: List<String> = emptyList(),
    val visibility: RepoVisibility = RepoVisibility.PUBLIC,
    val license: LicenseInfo? = null,
    val permission: RepoPermission? = null,
    val isStarred: Boolean = false,
)
