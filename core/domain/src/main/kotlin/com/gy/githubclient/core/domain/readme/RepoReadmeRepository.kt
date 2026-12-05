/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.domain.readme

/**
 * 仓库 README 读取（只读，带内存缓存）。
 *
 * 发现页、搜索结果与版本详情都需要"仓库到底在讲什么"，而 GitHub 的 repository.description
 * 常常为空或只有一句话；README 首段才是用户真正想看的简介。
 *
 * 约定：
 * - 仓库不存在或没有 README 时返回 null，不抛异常（列表卡片不应因为一条 README 404 变成错误态）；
 * - 实现必须缓存，避免滚动列表反复请求同一仓库（GitHub 未认证额度只有 60 次/小时）。
 */
interface RepoReadmeRepository {
    /** 返回 README 原文（Markdown），失败或无 README 返回 null。 */
    suspend fun readme(
        owner: String,
        repo: String,
    ): String?
}

/**
 * 把 README 的 Markdown 压成一段可直接塞进卡片的纯文本。
 *
 * 只做与"读起来通顺"有关的处理：去掉图片/徽章/HTML/代码块，链接保留文字，
 * 标题保留标题文字，压缩空白，最后截断到 [maxChars]。
 */
object ReadmeSummary {
    private val IMAGE = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val LINK = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val HTML_TAG = Regex("""<[^>]{1,80}>""")
    private val HTML_COMMENT = Regex("""<!--[\s\S]*?-->""")
    private val CODE_FENCE = Regex("""```[\s\S]*?```""")
    private val INLINE_CODE = Regex("""`([^`]*)`""")
    private val HEADING = Regex("""^#{1,6}\s*""", RegexOption.MULTILINE)
    private val LIST_MARK = Regex("""^\s*([-*+]|\d+\.)\s+""", RegexOption.MULTILINE)
    private val QUOTE = Regex("""^\s*>\s?""", RegexOption.MULTILINE)
    private val EMPHASIS = Regex("""(\*\*|__|\*|_|~~)""")
    private val BADGE_LINE = Regex("""^\[!\[.*$""", RegexOption.MULTILINE)
    private val BLANK_RUN = Regex("""\n{2,}""")
    private val SPACE_RUN = Regex("""[ \t]{2,}""")

    /** 默认截断长度：卡片上大约两行半。 */
    const val DEFAULT_MAX_CHARS: Int = 110

    fun summarize(
        markdown: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): String? {
        val plain =
            markdown
                .replace(HTML_COMMENT, " ")
                .replace(CODE_FENCE, " ")
                .replace(IMAGE, " ")
                .replace(BADGE_LINE, " ")
                .replace(LINK) { it.groupValues[1] }
                .replace(HTML_TAG, " ")
                .replace(INLINE_CODE) { it.groupValues[1] }
                .replace(HEADING, "")
                .replace(LIST_MARK, "")
                .replace(QUOTE, "")
                .replace(EMPHASIS, "")
                .replace(SPACE_RUN, " ")
                .replace(BLANK_RUN, "\n")
        // 首个"像正文"的段落：至少 20 个字符，避免挑到 "Android" 这种单词或分隔线。
        val paragraph =
            plain
                .split('\n')
                .map { it.trim() }
                .firstOrNull { it.length >= MIN_PARAGRAPH_CHARS }
                ?: plain.trim().takeIf { it.isNotBlank() }
                ?: return null
        val normalized = paragraph.replace(Regex("""\s+"""), " ").trim()
        if (normalized.isBlank()) return null
        return if (normalized.length <= maxChars) normalized else normalized.take(maxChars).trimEnd() + "…"
    }

    /**
     * 清理 Markdown 但**保留全部段落与顺序**，不截断、不挑首段。
     *
     * [summarize] 只取第一个像正文的段落并截到 maxChars，那是给卡片用的；
     * 版本详情页的「展开全文」若也用它，展开后内容长度根本不变，用户看到的就是"点了没反应"。
     * 这里把整篇还给调用方：去标记、去图片/代码块、链接留文字，段落之间用空行分隔。
     */
    fun toPlainText(markdown: String): String =
        markdown
            .replace(HTML_COMMENT, " ")
            .replace(CODE_FENCE, "\n")
            .replace(IMAGE, " ")
            .replace(BADGE_LINE, " ")
            .replace(LINK) { it.groupValues[1] }
            .replace(HTML_TAG, " ")
            .replace(INLINE_CODE) { it.groupValues[1] }
            .replace(HEADING, "")
            .replace(LIST_MARK, "· ")
            .replace(QUOTE, "")
            .replace(EMPHASIS, "")
            .replace(SPACE_RUN, " ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            // 保留段落边界：逐行压成一段会让长 README 变成一坨，展开也读不下去。
            .joinToString("\n\n")

    private const val MIN_PARAGRAPH_CHARS = 20
}
