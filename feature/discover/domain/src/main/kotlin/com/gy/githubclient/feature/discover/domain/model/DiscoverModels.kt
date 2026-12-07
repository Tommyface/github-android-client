/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain.model

/** 商店发现分类，用于筛选精选应用。 */
enum class DiscoverCategory {
    ALL,
    ANDROID,
    DEVELOPER,
    MEDIA,
    UTILITY,
    GAMES,
    ;

    companion object {
        fun fromWire(value: String): DiscoverCategory =
            entries.firstOrNull { it.name == value.uppercase() } ?: ALL
    }
}

/** 精选仓库种子（产品配置，非抓取事实）：owner/name + 分类 + 中文推荐语。 */
data class FeaturedRepo(
    val owner: String,
    val name: String,
    val category: DiscoverCategory,
    val tagline: String,
    val topics: List<String> = emptyList(),
) {
    val fullName: String get() = "$owner/$name"
}

/** Release 资产（可下载产物）：模型已下沉 core:domain（4.3 清账），此处保留 typealias。 */
typealias ReleaseAsset = com.gy.githubclient.core.domain.model.release.ReleaseAsset

/** 一次 Release 发布的信息。 */
@Suppress("LongParameterList")
data class ReleaseInfo(
    val tagName: String,
    val name: String,
    val publishedAt: String?,
    val htmlUrl: String,
    val body: String?,
    val isPrerelease: Boolean,
    val isDraft: Boolean,
    val assets: List<ReleaseAsset> = emptyList(),
)

/** Git Tag（v0.8.0 M14）：tag 名 + 指向的 commit 短 SHA。 */
data class TagInfo(
    val name: String,
    val commitSha: String,
)

/** 发现列表条目：精选仓库 + 其最新 Release（可能未抓取到）。 */
data class DiscoverItem(
    val featured: FeaturedRepo,
    val latestRelease: ReleaseInfo?,
    val fetchedAt: String?,
)

/** 镜像地址解析结果：展示原始直连地址与（可选）加速地址。 */
data class MirrorDownloadLink(
    val originalUrl: String,
    val acceleratedUrl: String?,
    val mirrorName: String?,
    val isAccelerated: Boolean,
)

/**
 * 涨势榜 star 增量（C3）。
 *
 * GitHub 没有 star 历史接口，增量只能靠 App 自己按天存快照再相减。
 * 所以返回值必须允许"还不知道"：快照攒够窗口天数之前返回 null，
 * 界面显示总数，而不是编一个看起来像增量的数。
 *
 * 日期运算不走 kotlinx-datetime 的加减重载（跨版本签名不一致），
 * 直接把 yyyy-MM-dd 换算成公历日序号做整数比较——只比天数差，不需要时区。
 */
object StarDelta {
    /**
     * @param history 该仓库的快照，按日期升序，日期为 yyyy-MM-dd
     * @param today 今天（yyyy-MM-dd）
     * @param windowDays 窗口天数（7 = 看一周涨了多少）
     * @return 增量；快照跨度不足窗口、或日期格式非法时返回 null
     */
    fun compute(
        history: List<Pair<String, Int>>,
        today: String,
        windowDays: Int,
    ): Int? {
        if (history.isEmpty() || windowDays <= 0) return null
        val todayDay = epochDay(today) ?: return null
        val baselineDay = todayDay - windowDays
        // 取"不晚于窗口起点"的最后一条做基准：比它更早的会放大增量口径。
        val baseline =
            history
                .lastOrNull { (date, _) -> (epochDay(date) ?: Long.MAX_VALUE) <= baselineDay }
                ?: return null
        val latest = history.last()
        if (baseline.first >= latest.first) return null
        return latest.second - baseline.second
    }

    /** yyyy-MM-dd → 公历日序号（儒略日算法）；格式非法返回 null，宁可不算也不许算错。 */
    internal fun epochDay(date: String): Long? {
        val parts = date.split("-")
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return (day + (153 * m + 2) / 5 + 365L * y + y / 4 - y / 100 + y / 400 - 32045).toLong()
    }
}
