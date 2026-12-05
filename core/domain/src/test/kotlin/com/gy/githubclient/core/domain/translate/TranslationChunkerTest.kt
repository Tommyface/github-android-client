/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分块翻译的切分规则。
 *
 * 背景：早先"只翻前 3000 字"是拿 `body.take(3000)` 一刀切，README 后半段完全没译文。
 * 现在整篇切块翻完——切分必须做到：不丢内容、不超长、不把一句话拦腰截断。
 */
class TranslationChunkerTest {
    @Test
    fun shortTextIsOneChunk() {
        val chunks = TranslationChunker.split("hello world", chunkChars = 1200)
        assertEquals(listOf("hello world"), chunks)
    }

    @Test
    fun longTextIsSplitIntoBoundedChunks() {
        val paragraph = "a".repeat(300) + "\n\n"
        val text = paragraph.repeat(10)
        val chunks = TranslationChunker.split(text, chunkChars = 1000)
        assertTrue("应该切成多块：${chunks.size}", chunks.size > 1)
        assertTrue("每块不得超过上限", chunks.all { it.length <= 1000 })
        // 不丢内容：去掉空白后字符总数应一致（换行在块边界上被规范化）。
        val original = text.filterNot { it.isWhitespace() }
        val joined = chunks.joinToString("").filterNot { it.isWhitespace() }
        assertEquals(original.length, joined.length)
    }

    @Test
    fun splitPrefersLineBoundaries() {
        val line = "x".repeat(40)
        val text = (1..50).joinToString("\n") { line }
        val chunks = TranslationChunker.split(text, chunkChars = 200)
        // 每块都应是完整行的整数倍，不应出现半行。
        assertTrue(chunks.all { chunk -> chunk.lines().all { it.length == 40 } })
    }

    @Test
    fun singleHugeLineIsHardSplit() {
        // HTML 残留压成一行时没有换行可切，只能硬切——但不能丢字。
        val text = "z".repeat(5000)
        val chunks = TranslationChunker.split(text, chunkChars = 1000)
        assertEquals(5, chunks.size)
        assertEquals(5000, chunks.sumOf { it.length })
    }

    @Test
    fun blankTextYieldsNoChunks() {
        assertTrue(TranslationChunker.split("   \n\n  ").isEmpty())
    }

    @Test
    fun everyChunkHasContent() {
        val text = "\n\n\nfirst\n\n\n\nsecond\n\n"
        val chunks = TranslationChunker.split(text, chunkChars = 100)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.all { it.isNotBlank() })
    }
}
