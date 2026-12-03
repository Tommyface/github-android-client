/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain.model

/**
 * 仓库 tag（M21）：`GET /repos/{o}/{r}/tags` 的轻量条目。
 *
 * 只保留三个字段：tag 页要区分「同一个 tag 指向不同提交」（tag 被移动过），
 * 所以 sha 必须展示，且取**短 sha**——完整 40 位在移动端一行放不下。
 */
data class RepoTag(
    val name: String,
    val sha: String,
) {
    /** 短 sha（7 位）；长度不足时原样返回，避免把异常数据截成空串。 */
    val shortSha: String
        get() = sha.take(7)
}

/**
 * 仓库社区里的一个用户（M21）：stargazers 与 watchers 共用。
 *
 * GitHub 的 `/stargazers` 与 `/subscribers` 返回的都是用户对象，
 * 字段足够一致，没必要为两者各建一个模型——差别只在调用哪个端点。
 */
data class RepoUser(
    val login: String,
    val avatarUrl: String?,
    val htmlUrl: String,
) {
    companion object {
        /** 头像尺寸：与 Contributor 保持一致，避免列表里两处头像大小不一。 */
        const val AVATAR_SIZE = 80
    }
}
