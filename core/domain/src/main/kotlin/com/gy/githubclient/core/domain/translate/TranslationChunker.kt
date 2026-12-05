/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.translate

/**
 * 把长文本切成"翻译引擎能一次吃饱"的块。
 *
 * 为什么必须分块：ML Kit 单次 `translate` 对超长输入会退化（漏译、中途截断、耗时飙升），
 * 早期做法是"只翻前 3000 字"，代价是 README 后半段完全没译——用户看到的就是
 * 「译文只覆盖前 3000 字」。现在改成按块翻完再拼回去，整篇都有译文。
 *
 * 切分优先级：段落边界 > 行边界 > 硬切。宁可块小一点，也不要把一句话拦腰截断
 * （半句话翻出来读着就是错的）。
 */
object TranslationChunker {
    /** 单块目标长度：1200 字符在 ML Kit 上是稳定区间，再大就明显变慢。 */
    const val DEFAULT_CHUNK_CHARS: Int = 1_200

    fun split(
        text: String,
        chunkChars: Int = DEFAULT_CHUNK_CHARS,
    ): List<String> {
        require(chunkChars > 0) { "chunkChars must be positive" }
        if (text.isBlank()) return emptyList()
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (line in text.lines()) {
            // 单行就超限（压缩过的长段、无换行的 HTML 残留）：先把手上这块吐出去，再硬切。
            if (line.length > chunkChars) {
                current
                    .toString()
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { chunks += it }
                current.clear()
                chunks += line.chunked(chunkChars).map { it.trim() }.filter { it.isNotEmpty() }
                continue
            }
            if (current.isNotEmpty() && current.length + line.length + 1 > chunkChars) {
                chunks += current.toString().trim()
                current.clear()
            }
            if (current.isNotEmpty()) current.append('\n')
            current.append(line)
        }
        current
            .toString()
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.let { chunks += it }
        return chunks.filter { it.isNotBlank() }
    }
}
