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
 * 把 README 的 Markdown 压成可直接塞进卡片的纯文本。
 *
 * 只做与"读起来通顺"有关的处理：去掉图片/徽章/HTML 标签/代码块，链接保留文字，
 * 标题保留标题文字，HTML 实体还原成字符，压缩空白，最后截断到 [maxChars]。
 *
 * **HTML 必须清干净**：不少项目的 README 开头是一整面 `<picture>` / `<source>` / `<img>`
 * 徽章墙（fast-anything 这类项目都这么写）。标签一旦漏网就原样显示成
 * `<img src="https://raw.githubusercontent.com/..." width="520">` 源码，
 * 用户看到的就是"项目介绍报错"。
 */
object ReadmeSummary {
    private val IMAGE = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val LINK = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val HTML_COMMENT = Regex("""<!--[\s\S]*?-->""")

    /**
     * 整块丢弃的容器标签：内部只可能是图片 / 播放器 / 内嵌框架，
     * 删标签留内容会剩下一堆 alt 文案，不如整块吃掉。
     */
    private val HTML_DROP_BLOCK =
        Regex("""<(picture|video|audio|iframe)\b[^<>]*>[\s\S]*?</\1\s*>""", RegexOption.IGNORE_CASE)

    /** 换行语义的标签先变成真换行，否则整段会糊成一行。 */
    private val HTML_BREAK =
        Regex(
            """<(br|hr)\b[^<>]*/?>|</(p|div|li|tr|h[1-6]|blockquote|pre|details|summary)\s*>""",
            RegexOption.IGNORE_CASE,
        )

    /**
     * 只认**已知标签名**，属性部分 `[^<>]*` 可跨行、不限长度。
     *
     * 早期实现是 `<[^>]{1,80}>`，本意是别误删正文里的 `<T>`，代价是超过 80 字符的长标签
     * （带 srcset / alt / width 的 img、带 rel 的 a）全部漏网。白名单既能吃掉任意长属性，
     * 又不会把 `List<T>`、`a < b` 当标签删掉。
     */
    private val HTML_TAG =
        Regex(
            """</?($TAG_NAMES)\b[^<>]*/?>""",
            setOf(RegexOption.IGNORE_CASE),
        )

    /** HTML 实体：`&amp;` `&#8217;` `&#x2014;` 一律还原，否则正文会出现 `&amp;` 字面量。 */
    private val ENTITY = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,9});""")

    private val NAMED_ENTITIES =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to " ",
            "ensp" to " ",
            "emsp" to " ",
            "thinsp" to " ",
            "mdash" to "—",
            "ndash" to "–",
            "hellip" to "…",
            "middot" to "·",
            "bull" to "•",
            "copy" to "©",
            "reg" to "®",
            "trade" to "™",
            "times" to "×",
            "divide" to "÷",
            "plusmn" to "±",
            "deg" to "°",
            "laquo" to "«",
            "raquo" to "»",
            "lsquo" to "\u2018",
            "rsquo" to "\u2019",
            "ldquo" to "\u201C",
            "rdquo" to "\u201D",
            "le" to "≤",
            "ge" to "≥",
            "ne" to "≠",
        )

    private val CODE_FENCE = Regex("""```[\s\S]*?```""")
    private val INLINE_CODE = Regex("""`([^`]*)`""")
    private val HEADING = Regex("""^#{1,6}\s*""", RegexOption.MULTILINE)
    private val LIST_MARK = Regex("""^\s*([-*+]|\d+\.)\s+""", RegexOption.MULTILINE)
    private val QUOTE = Regex("""^\s*>\s?""", RegexOption.MULTILINE)
    private val EMPHASIS = Regex("""(\*\*|__|\*|_|~~)""")
    private val BADGE_LINE = Regex("""^\[!\[.*$""", RegexOption.MULTILINE)

    /** 表格分隔行（`|---|:--:|`）没有语义，留着像乱码。 */
    private val TABLE_DIVIDER = Regex("""^\s*\|?[\s:|-]{3,}\|?\s*$""", RegexOption.MULTILINE)
    private val BLANK_RUN = Regex("""\n{2,}""")
    private val SPACE_RUN = Regex("""[ \t]{2,}""")

    /** 默认截断长度：卡片上大约两行半。 */
    const val DEFAULT_MAX_CHARS: Int = 110

    fun summarize(
        markdown: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): String? {
        val plain = clean(markdown).replace(BLANK_RUN, "\n")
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
     * 这里把整篇还给调用方：去标记、去图片/代码块/HTML、链接留文字，段落之间用空行分隔。
     */
    fun toPlainText(markdown: String): String =
        clean(markdown)
            .replace(LIST_MARK, "· ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            // 保留段落边界：逐行压成一段会让长 README 变成一坨，展开也读不下去。
            .joinToString("\n\n")

    /** Markdown + HTML → 纯文本（不含段落重排），两个出口共用同一套清理顺序。 */
    private fun clean(markdown: String): String =
        markdown
            .replace(HTML_COMMENT, " ")
            // 先整块吃掉 picture/video，再处理单个标签；反过来会剩下孤立的 alt 文案。
            .replace(HTML_DROP_BLOCK, "\n")
            .replace(HTML_BREAK, "\n")
            .replace(HTML_TAG, " ")
            .replace(ENTITY) { decodeEntity(it) }
            .replace(CODE_FENCE, "\n")
            .replace(IMAGE, " ")
            .replace(BADGE_LINE, " ")
            .replace(LINK) { it.groupValues[1] }
            .replace(INLINE_CODE) { it.groupValues[1] }
            .replace(HEADING, "")
            .replace(QUOTE, "")
            .replace(TABLE_DIVIDER, "")
            .replace(EMPHASIS, "")
            .replace(SPACE_RUN, " ")

    /** 实体还原；无法识别（自定义实体、非法码点）时原样保留，不吞字符。 */
    private fun decodeEntity(match: MatchResult): String {
        val body = match.groupValues[1]
        if (body.startsWith("#")) return decodeNumericEntity(body) ?: match.value
        return NAMED_ENTITIES[body.lowercase()] ?: match.value
    }

    private fun decodeNumericEntity(body: String): String? {
        val hex = body.length > 2 && (body[1] == 'x' || body[1] == 'X')
        val code = if (hex) body.drop(2).toIntOrNull(16) else body.drop(1).toIntOrNull()
        if (code == null || !Character.isValidCodePoint(code)) return null
        // 控制字符（含 0）会让 Text 渲染出豆腐块，按"无法识别"原样保留。
        if (code < 0x20 && code != 0x09 && code != 0x0A) return null
        return String(Character.toChars(code))
    }

    private const val MIN_PARAGRAPH_CHARS = 20

    /** HTML 标签白名单：漏一个长标签就会在界面上露出源码，宁可多列。 */
    private const val TAG_NAMES =
        "a|abbr|article|aside|audio|b|big|blockquote|br|center|code|dd|del|details|div|dl|dt|em|" +
            "figcaption|figure|font|footer|h[1-6]|header|hr|i|iframe|img|ins|kbd|li|main|nav|ol|p|" +
            "picture|pre|s|section|small|source|span|strike|strong|sub|summary|sup|svg|table|tbody|" +
            "td|tfoot|th|thead|tr|tt|u|ul|video|path|g|use"
}
