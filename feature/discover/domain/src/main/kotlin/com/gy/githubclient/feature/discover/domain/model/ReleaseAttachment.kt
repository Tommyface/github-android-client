/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.model

/**
 * 待上传到 Release 的本地文件（B4）。
 *
 * 内容一次性读进内存再上传：自用场景是 APK 一类十几兆的包，够用；
 * 上界由界面层控制（见 `ReleaseAttachmentPicker`），避免大视频把进程撑爆。
 *
 * 不用 data class：`ByteArray` 的 equals 是引用比较，自动生成的 equals 会误导调用方。
 * 列表展示与去重都按 [fileName] 判断，不需要值相等语义。
 */
class ReleaseAttachment(
    val fileName: String,
    /** 上传时的 Content-Type；浏览器选不出类型时回落 `application/octet-stream`。 */
    val contentType: String,
    val content: ByteArray,
) {
    val sizeBytes: Long get() = content.size.toLong()
}

/** 上传成功后 GitHub 回执（只取展示需要的字段）。 */
data class UploadedAsset(
    val name: String,
    val sizeBytes: Long,
    val downloadUrl: String,
)

/** 单个附件上传失败：文件名 + 可行动错误，供界面给出"哪个文件没传上去"。 */
data class AttachmentFailure(
    val fileName: String,
    val error: com.gy.githubclient.core.mutation.MutationError,
)

/**
 * 创建 Release 的完整结果（B4）。
 *
 * 关键语义：**Release 已创建成功、附件可能部分失败**。这两件事必须分开表达，
 * 否则界面只能报"失败"，用户会再点一次创建、撞上 422 tag 已存在的错误。
 */
data class CreateReleaseOutcome(
    val release: CreatedRelease,
    val uploaded: List<UploadedAsset>,
    val failed: List<AttachmentFailure>,
) {
    val hasAttachmentFailures: Boolean get() = failed.isNotEmpty()
}
