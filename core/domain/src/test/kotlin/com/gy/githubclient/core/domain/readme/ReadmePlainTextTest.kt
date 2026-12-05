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

    /**
     * 真机投诉原文：fast-anything 这类 Rust 项目的 README 开头是一整面
     * `<picture>` + `<source>` + `<img>` 徽章墙，属性带 srcset / alt / width，单个标签远超 80 字符。
     * 旧正则 `<[^>]{1,80}>` 吃不下这种长标签，界面上直接露出 HTML 源码，用户当成"报错"。
     */
    @Test
    fun longMultiLineHtmlTagsAreRemoved() {
        val raw =
            """
            <picture>
              <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/EL4CTEO/fast-anything/main/docs/assets/wordmark.png">
              <source media="(prefers-color-scheme: light)" srcset="https://raw.githubusercontent.com/EL4CTEO/fast-anything/main/docs/assets/wordmark-light.png">
              <img src="https://raw.githubusercontent.com/EL4CTEO/fast-anything/main/docs/assets/wordmark.png" alt="fast-anything" width="520">
            </picture>

            Don't rewrite it in Rust. Rewrite the 5% that's slow.

            <a href="https://trendshift.io/repositories/371252" target="blank" rel="noopener noreferrer">
              <img src="https://trendshift.io/api/badge/trendshift/repositories/371252/daily?language=Rust" alt="Trendshift" width="250" height="55">
            </a>

            <img src="https://img.shields.io/npm/v/@el4cteo/fast-anything?color=f74c00&label=npm" alt="npm">
            """.trimIndent()
        val plain = ReadmeSummary.toPlainText(raw)
        for (leak in listOf("<picture", "<source", "<img", "<a href", "srcset", "![")) {
            assertTrue("不应出现 HTML 源码片段: " + leak, !plain.contains(leak))
        }
        assertTrue(plain.contains("Don't rewrite it in Rust"))
        // 徽章整块被吃掉后，正文应该成为第一段——卡片摘要也要能落在正文上。
        assertEquals("Don't rewrite it in Rust. Rewrite the 5% that's slow.", ReadmeSummary.summarize(raw, 1200))
    }

    @Test
    fun htmlEntitiesAreDecoded() {
        assertEquals("A & B < C \"quoted\" \u2014 done", ReadmeSummary.toPlainText("A &amp; B &lt; C &quot;quoted&quot; &mdash; done"))
    }

    @Test
    fun genericsAreNotTreatedAsHtml() {
        // `<T>` / `a < b` 不是标签，白名单之外一律原样保留。
        val plain = ReadmeSummary.toPlainText("Returns List<T> when a < b.")
        assertTrue(plain.contains("List<T>"))
        assertTrue(plain.contains("a < b"))
    }

    @Test
    fun plainTextOfEmptyMarkdownIsEmpty() {
        assertEquals("", ReadmeSummary.toPlainText("   "))
    }
}
