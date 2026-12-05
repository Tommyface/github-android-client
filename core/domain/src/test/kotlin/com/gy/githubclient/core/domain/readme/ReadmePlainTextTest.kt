/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.readme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * README 纯文本化的两条路径必须给出**不同**的结果：
 * 卡片摘要取首段并截断，详情页"展开全文"保留全部段落。
 *
 * 0.21.0 之前的 bug 就出在这里：展开也调 summarize()，首段本来就短的仓库
 * 展开前后内容长度完全一样，用户感知是"点了没反应"。
 */
class ReadmePlainTextTest {
    private val readme =
        """
        # Javalin

        A simple and modern Java and Kotlin web framework.

        ![Build](https://example.com/badge.svg)

        ## Installation

        ```gradle
        implementation("io.javalin:javalin:6")
        ```

        ## Features

        - Lightweight
        - [WebSocket support](https://javalin.io/websocket)
        """.trimIndent()

    @Test
    fun summaryKeepsOnlyFirstParagraph() {
        val summary = ReadmeSummary.summarize(readme, 1200)
        assertEquals("A simple and modern Java and Kotlin web framework.", summary)
    }

    @Test
    fun plainTextKeepsEveryParagraph() {
        val full = ReadmeSummary.toPlainText(readme)
        // 展开态必须比摘要长：这是"展开"这个动作有意义的前提。
        assertTrue(full.length > (ReadmeSummary.summarize(readme, 1200)?.length ?: 0))
        assertTrue(full.contains("Installation"))
        assertTrue(full.contains("WebSocket support"))
        // 代码块与图片既不该原样出现，也不该留下围栏符号。
        assertTrue(!full.contains("```"))
        assertTrue(!full.contains("!["))
        assertTrue(!full.contains("https://example.com/badge.svg"))
    }

    @Test
    fun plainTextSeparatesParagraphsWithBlankLine() {
        val full = ReadmeSummary.toPlainText(readme)
        assertTrue(full.contains("\n\n"))
    }

    @Test
    fun plainTextOfEmptyMarkdownIsEmpty() {
        assertEquals("", ReadmeSummary.toPlainText("   "))
    }
}
