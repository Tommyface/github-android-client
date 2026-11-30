/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.model.release

/*

 * Release 资产模型（4.3 横向依赖清账）：discover 发布 Release 资产、
 * library 依据资产选择可安装 APK，共享模型下沉 core:domain 避免互相 import。
 * discover:feature 中保留 typealias，存量引用无需改动。
 */
data class ReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long,
    val downloadUrl: String,
    val contentType: String,
    val downloadCount: Long = 0L,
    /** GitHub 官方 sha256 digest（无前缀），下载完成后完整性校验用；缺省表示无法校验。 */
    val sha256: String? = null,
)
