/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.model

/** SSH 公钥（`GET /user/keys`）：只保留展示与删除所需字段，私钥永不进入本应用。 */
data class SshKey(
    val id: Long,
    val title: String,
    /** 公钥指纹，形如 `ssh-ed25519 AAAAC3… user@host`。 */
    val publicKey: String,
    val createdAt: String?,
)

/** GPG 公钥（`GET /user/gpg_keys`）。 */
data class GpgKey(
    val id: Long,
    val keyId: String,
    val name: String?,
    val emails: List<String>,
    val createdAt: String?,
)

/**
 * 已安装的 GitHub App（`GET /user/installations`）。
 *
 * 注意这里拿不到 App 的展示名——该端点的 installation 对象只带 `app_slug`，
 * 名字要用 slug 去换，自用场景没必要多打一次请求，直接用 slug 展示。
 */
data class AppInstallation(
    val id: Long,
    val appSlug: String,
    val accountLogin: String,
    val repositorySelection: String,
    /** 该 App 被授予的权限，形如 `contents -> read`；来自 installation 对象本身。 */
    val permissions: Map<String, String> = emptyMap(),
)

/** 某次安装可访问的仓库（`GET /user/installations/{id}/repositories`）。 */
data class InstalledRepo(
    val id: Long,
    val fullName: String,
    val isPrivate: Boolean,
)

/**
 * 可以加给某个安装的仓库候选（`GET /user/repos` 减去已授权的部分）。
 *
 * GitHub 没有「列出未授权仓库」的端点，只能拉用户自己的仓库再在本地做差集。
 */
data class RepoCandidate(
    val id: Long,
    val fullName: String,
    val isPrivate: Boolean,
)
