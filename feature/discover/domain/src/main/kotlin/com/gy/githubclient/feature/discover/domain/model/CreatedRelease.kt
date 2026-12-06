/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.model

/** 创建 Release 后的结果（只取 App 需要的字段）。 */
data class CreatedRelease(
    /** GitHub 内的 Release 数字 ID；附件上传接口要靠它定位（B4）。 */
    val id: Long,
    /** 最终生效的 tag（GitHub 会把 tag 值规范化，如 v1.2.3 补全前缀）。 */
    val tagName: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
)
