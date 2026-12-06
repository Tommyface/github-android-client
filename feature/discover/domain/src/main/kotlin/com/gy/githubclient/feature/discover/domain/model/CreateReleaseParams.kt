/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.model

/**
 * 创建 Release 的载荷（3.3 / B4）。
 *
 * 参数对象：tag 必填，标题 / 说明可选，预发布开关单独传，附件列表默认为空，
 * 避免用例与仓库接口出现超长参数列表（detekt LongParameterList）。
 */
data class CreateReleaseParams(
    val tag: String,
    val title: String?,
    val body: String?,
    val prerelease: Boolean,
    /** 创建成功后依次上传的本地文件（B4）；GitHub 不支持建 Release 时直接带文件。 */
    val attachments: List<ReleaseAttachment> = emptyList(),
)
