/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.model.mirror

sealed interface MirrorPreference {
    data object Direct : MirrorPreference

    /**
     * 默认策略：不锁定单个镜像，全部候选按实测延迟升序排队，最快的先试、失败自动往后切。
     * 此前默认值是 [Direct]（从未存过偏好时），导致下载永远直连 GitHub、镜像系统形同虚设。
     */
    data object Auto : MirrorPreference

    data class Selected(
        val id: String,
    ) : MirrorPreference

    data class Custom(
        val template: String,
    ) : MirrorPreference
}
