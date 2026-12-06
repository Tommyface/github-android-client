/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.presentation

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gy.githubclient.feature.discover.domain.model.ReleaseAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * 系统文件选择器的读取结果（B4）。
 *
 * 三个计数分开传：界面要能分别说"这个文件超大了""选太多了""这个文件读不出来"，
 * 而不是笼统一句"添加失败"。
 */
internal data class PickedAttachments(
    val accepted: List<ReleaseAttachment>,
    val rejectedTooLarge: Int,
    val rejectedUnreadable: Int,
)

/** URI 读取的三种结局。超限与失败必须区分，否则文案没法给准。 */
private sealed interface ReadOutcome {
    data class Ok(
        val bytes: ByteArray,
    ) : ReadOutcome

    data object TooLarge : ReadOutcome

    data object Failed : ReadOutcome
}

/**
 * 把用户选中的文档 URI 读成可上传的 [ReleaseAttachment]。
 *
 * 在 IO 线程逐个读取；超过 [maxBytes] 的文件提前中断，不会把内存读爆。
 * URI 可能来自任何 DocumentProvider，读不出来只跳过该文件，不影响其余。
 */
internal suspend fun readPickedAttachments(
    context: Context,
    uris: List<Uri>,
    maxBytes: Long,
): PickedAttachments =
    withContext(Dispatchers.IO) {
        var tooLarge = 0
        var unreadable = 0
        val accepted = mutableListOf<ReleaseAttachment>()
        uris.forEach { uri ->
            val resolver = context.contentResolver
            val name = resolver.displayName(uri) ?: uri.lastPathSegment ?: FALLBACK_FILE_NAME
            val mime = resolver.getType(uri) ?: FALLBACK_MIME
            when (val outcome = resolver.readLimited(uri, maxBytes)) {
                is ReadOutcome.Ok ->
                    accepted +=
                        ReleaseAttachment(
                            fileName = name,
                            contentType = mime,
                            content = outcome.bytes,
                        )

                ReadOutcome.TooLarge -> tooLarge++
                ReadOutcome.Failed -> unreadable++
            }
        }
        PickedAttachments(accepted = accepted, rejectedTooLarge = tooLarge, rejectedUnreadable = unreadable)
    }

/** 取文档显示名（DocumentProvider 的标准列，取不到时由调用方回落路径末段）。 */
private fun ContentResolver.displayName(uri: Uri): String? =
    runCatching {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

/**
 * 读取整个文档，但一旦读满 [maxBytes] 就判为超限并丢弃已读内容。
 * 先读后判体积的做法在大文件上会直接 OOM，所以边读边卡。
 */
private fun ContentResolver.readLimited(
    uri: Uri,
    maxBytes: Long,
): ReadOutcome {
    // 打不开就等于读不出来：权限被回收、文件被删、Provider 进程挂了都会走到这里。
    val stream =
        try {
            openInputStream(uri)
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } ?: return ReadOutcome.Failed
    return stream.use { input -> copyLimited(input, maxBytes) }
}

/** 边读边计数，超过上限立刻放弃，不在内存里留下半个大文件。 */
private fun copyLimited(
    input: InputStream,
    maxBytes: Long,
): ReadOutcome {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(READ_CHUNK_BYTES)
    var total = 0L
    while (true) {
        val read = input.read(chunk)
        if (read <= 0) break
        total += read
        if (total > maxBytes) return ReadOutcome.TooLarge
        buffer.write(chunk, 0, read)
    }
    return ReadOutcome.Ok(buffer.toByteArray())
}

private const val FALLBACK_MIME = "application/octet-stream"
private const val FALLBACK_FILE_NAME = "attachment"
private const val READ_CHUNK_BYTES = 64 * 1024
