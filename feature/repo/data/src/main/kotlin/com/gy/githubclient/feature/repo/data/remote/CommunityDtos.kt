/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import com.gy.githubclient.feature.repo.domain.model.RepoTag
import com.gy.githubclient.feature.repo.domain.model.RepoUser
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Tag DTO（M21）：`GET /repos/{o}/{r}/tags` 单条。
 *
 * GitHub 把 sha 嵌在 `commit.sha` 里，不是顶层字段——直接按顶层读会永远拿到空串，
 * 界面就变成"一堆 tag 名没有提交"，所以这里必须多套一层。
 */
@Serializable
data class TagDto(
    val name: String = "",
    val commit: TagCommitDto = TagCommitDto(),
) {
    fun toDomain(): RepoTag = RepoTag(name = name, sha = commit.sha)
}

@Serializable
data class TagCommitDto(
    val sha: String = "",
)

/**
 * 用户 DTO（M21）：stargazers 与 watchers 共用。
 *
 * 两个端点返回的用户对象字段一致；缺字段全部给默认值，
 * 因为 GitHub 在某些精简表示下会省略 html_url。
 */
@Serializable
data class RepoUserDto(
    val login: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
) {
    fun toDomain(): RepoUser =
        RepoUser(
            login = login,
            avatarUrl = avatarUrl,
            htmlUrl = htmlUrl,
        )
}
