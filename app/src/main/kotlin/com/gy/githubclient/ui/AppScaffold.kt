/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.gy.githubclient.R
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostIcon
import com.gy.githubclient.core.presentation.theme.FrostInsets
import com.gy.githubclient.core.presentation.theme.FrostNavBar
import com.gy.githubclient.core.presentation.theme.FrostNavItem
import com.gy.githubclient.core.presentation.theme.FrostTopBar
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.core.presentation.theme.LocalFrostContentInsets
import com.gy.githubclient.core.presentation.theme.LocalFrostMotion
import com.gy.githubclient.core.presentation.theme.rememberFrostMotionState
import com.gy.githubclient.core.presentation.theme.trackFrostScroll
import com.gy.githubclient.navigation.Route

/** 顶部占位：通栏页 / 自绘通栏页 / 普通页三种情形。 */
private fun computeTopInset(
    showsTopBar: Boolean,
    selfChrome: Boolean,
    statusTop: Dp,
    barBodyHeight: Dp,
): Dp =
    when {
        showsTopBar -> statusTop + barBodyHeight + FrostDimens.TopBarFade
        selfChrome -> statusTop + FrostDimens.TopBarHeight + FrostDimens.TopBarFade
        else -> statusTop + 8.dp
    }

/** 底部占位：Tab 页需要为浮动导航条留位。 */
private fun computeBottomInset(
    hasTab: Boolean,
    navInset: Dp,
): Dp =
    if (hasTab) {
        FrostDimens.NavBarHeight + FrostDimens.NavBarBottomGap + navInset
    } else {
        navInset + 8.dp
    }

/**
 * 离线提示条（P-200 缺口 3）。
 *
 * 断网时**不阻断操作、不清空界面**——Room 缓存仍可读，只是数据可能是旧的；
 * 因此提示条要说清"这是缓存数据"，而不是弹一个错误。
 */
@Composable
private fun OfflineBanner(modifier: Modifier = Modifier) {
    val frost = LocalFrostColors.current
    Surface(
        modifier = modifier.padding(top = 8.dp),
        color = frost.stateWarning.copy(alpha = 0.16f),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = stringResource(R.string.offline_banner),
            style = MaterialTheme.typography.labelMedium,
            color = frost.stateWarning,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/**
 * 底部 Tab 定义。
 *
 * [title] 为空表示该 Tab 不画顶部通栏（内容自己带头部，避免双标题）：
 * 「我的」页沿用原有的大标题布局，其余三个列表页统一走 Frost 通栏。
 */
private data class TabSpec(
    val route: Route,
    val label: String,
    val icon: FrostIcon,
    val title: String?,
    val subtitle: String? = null,
)

@Composable
private fun bottomTabs(): List<TabSpec> =
    listOf(
        TabSpec(
            Route.Home,
            stringResource(R.string.nav_tab_repo),
            FrostIcon.GRID,
            stringResource(R.string.nav_tab_repo_title),
            stringResource(R.string.nav_tab_repo_subtitle),
        ),
        TabSpec(
            Route.Discover,
            stringResource(R.string.nav_tab_discover),
            FrostIcon.COMPASS,
            stringResource(R.string.nav_tab_discover_title),
            stringResource(R.string.nav_tab_discover_subtitle),
        ),
        TabSpec(
            Route.Search,
            stringResource(R.string.nav_tab_search),
            FrostIcon.SEARCH,
            stringResource(R.string.nav_tab_search_title),
            stringResource(R.string.nav_tab_search_subtitle),
        ),
        TabSpec(
            Route.Profile,
            stringResource(R.string.nav_tab_profile),
            FrostIcon.USER,
            // 四个 Tab 统一走外壳通栏：原先「我的」页自带大标题，与通栏并存时
            // 顶部会出现两层「我的」，且页面内容要自己算状态栏高度，常常压到通知栏下面。
            stringResource(R.string.nav_tab_profile),
        ),
    )

/** 通栏带副标题时比单行标题高出的量（与 FrostTopBar 内部一致）。 */
private val SubtitleExtraHeight = 12.dp

/**
 * 自己绘制 Frost 通栏的二级页面：外壳不再替它们加内边距，而是把通栏 / 导航占位
 * 通过 [LocalFrostContentInsets] 下发，由页面写进 LazyColumn / Column 的内边距，
 * 于是滚动内容可以穿到玻璃通栏下方（与四个 Tab 页一致）。
 *
 * 未登记的路由继续由外壳统一加 padding，避免内容压到系统栏。
 */
private val selfChromeRoutes: Set<String> =
    setOf(
        // 只有仓库详情页自绘通栏（标题是仓库名，外壳拿不到）。
        // 其余二级页改为外壳统一画「标题 + 返回」，否则它们的返回入口只能放在
        // 列表第一项里，滚下去就回不去。
        Route.RepoDetail.path,
    )

/**
 * 二级页标题：路由 → 字符串资源。
 *
 * 用表而不是 `when` —— 分支已经二十条，写成 when 会先顶爆圈复杂度阈值；
 * 表还有个好处：新增二级页时只加一行，不用改任何函数体。
 */
private val SECONDARY_BAR_TITLES: Map<String, Int> =
    mapOf(
        Route.Downloads.path to R.string.nav_title_downloads,
        Route.MirrorSettings.path to R.string.nav_title_mirror,
        Route.PermissionAudit.path to R.string.nav_title_permission,
        Route.ReleaseList.path to R.string.nav_title_release_list,
        Route.ReleaseDetail.path to R.string.nav_title_release_detail,
        Route.Starred.path to R.string.nav_title_starred,
        Route.Notifications.path to R.string.nav_title_notifications,
        Route.Library.path to R.string.nav_title_library,
        Route.Activity.path to R.string.nav_title_activity,
        Route.Gists.path to R.string.nav_title_gist,
        Route.Org.path to R.string.nav_title_org,
        Route.UpdateCheck.path to R.string.nav_title_update,
        Route.Actions.path to R.string.nav_title_actions,
        Route.Commits.path to R.string.nav_title_commit,
        Route.FileBrowser.path to R.string.nav_title_file_browser,
        Route.RepoCommunity.path to R.string.nav_title_community,
        Route.RepoSettings.path to R.string.nav_title_repo_settings,
        Route.RunLog.path to R.string.nav_title_run_log,
        Route.UploadFile.path to R.string.nav_title_upload,
        Route.CreateRepository.path to R.string.nav_title_create_repo,
    )

@Composable
private fun secondaryBarTitle(route: String?): String? {
    val res = route?.let { SECONDARY_BAR_TITLES[it] } ?: return null
    return stringResource(res)
}

/**
 * 自己把 [LocalFrostContentInsets] 写进滚动容器 contentPadding 的 Tab 页。
 *
 * 只有登记在这里的页面才能免除外壳 padding —— 反过来说，**没登记就必须由外壳加**。
 * 此前判定写成「有通栏就免 padding」，结果 Home / Discover 两个页面并没有消费
 * insets，内容从 y=0 起画，页面自己的大标题被半透明通栏盖住透出来，
 * 屏幕上同时出现两行"我的仓库"，看起来像文字重影。
 */
private val consumingTabRoutes: Set<String> =
    setOf(
        Route.Search.path,
        // 设置页自己把 LocalFrostContentInsets 写进了滚动容器，外壳再加一层就是双倍留白。
        Route.Settings.path,
    )

/** 通栏标题优先级：设置页 > 二级页专名 > Tab 名。 */
@Composable
private fun resolveBarTitle(
    isSettings: Boolean,
    secondaryTitle: String?,
    tabTitle: String?,
): String? =
    when {
        isSettings -> stringResource(R.string.nav_settings)
        secondaryTitle != null -> secondaryTitle
        else -> tabTitle
    }

/**
 * 应用外壳（v0.19.0 Frost）：
 * - 顶部通栏自 y=0 起、含状态栏区域，底部 18dp 渐变收尾，无分割线；
 * - 底部使用浮动玻璃导航胶囊，仅 4 个 Tab 页显示；
 * - 全屏只有这 2 个动态模糊层，滚动时通过 [LocalFrostMotion] 统一下发降级信号；
 * - 通过 [LocalFrostContentInsets] 把通栏 / 导航占位下发给页面：
 *   Frost 页面自己把占位写进 LazyColumn 的 contentPadding，内容可以滚到通栏下方；
 *   其余未改造的老页面仍由外壳统一加 padding，避免内容压到系统栏。
 */
@Composable
fun AppScaffold(
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val tabs = bottomTabs()
    val tab = tabs.firstOrNull { it.route.path == currentRoute }
    val isSettings = currentRoute == Route.Settings.path
    val motion = rememberFrostMotionState()
    // 离线态（P-200 缺口 3）：断网时给出提示条，但**不清空界面**——Room 缓存仍可用。
    val online by rememberOnlineState()

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val secondaryTitle = secondaryBarTitle(currentRoute)
    // 标题决策单独成函数：三路分支留在 AppScaffold 里会把圈复杂度顶到阈值。
    val barTitle = resolveBarTitle(isSettings = isSettings, secondaryTitle = secondaryTitle, tabTitle = tab?.title)
    val showsTopBar = barTitle != null
    // 通栏只留一行标题：原先第二行是「GitHub · 磨砂玻璃」这类设计说明文案，
    // 属于给开发者看的注释，不该出现在产品界面里，也把标题区撑成了两行。
    val barSubtitle: String? = null
    val barBodyHeight = FrostDimens.TopBarHeight + if (barSubtitle != null) SubtitleExtraHeight else 0.dp

    // 二级页面自己画通栏（返回键在通栏左侧），外壳只下发占位高度。
    val selfChrome = currentRoute != null && currentRoute in selfChromeRoutes

    val topInset = computeTopInset(showsTopBar, selfChrome, statusTop, barBodyHeight)
    val bottomInset = computeBottomInset(tab != null, navInset)

    // Frost 页面自己消费 LocalFrostContentInsets；老页面由外壳兜底加 padding。
    // 只有「自己画通栏」或「已登记消费 insets」的页面才免 padding，其余一律由外壳加，
    // 否则内容会顶到 y=0 被通栏盖住（重影）。
    val consumesInsets =
        selfChrome || (currentRoute != null && currentRoute in consumingTabRoutes)

    CompositionLocalProvider(
        LocalFrostMotion provides motion,
        LocalFrostContentInsets provides FrostInsets(top = topInset, bottom = bottomInset),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (consumesInsets) {
                                Modifier
                            } else {
                                Modifier.padding(top = topInset, bottom = bottomInset)
                            },
                        ).trackFrostScroll(motion),
            ) {
                content()
            }

            // 离线提示条（P-200 缺口 3）：断网时明确告知"当前是缓存数据"。
            if (!online) {
                OfflineBanner(modifier = Modifier.align(Alignment.TopCenter))
            }

            if (barTitle != null) {
                FrostTopBar(
                    title = barTitle,
                    subtitle = barSubtitle,
                    onBack = if (isSettings || secondaryTitle != null) ({ navController.popBackStack() }) else null,
                    largeTitle = false,
                )
            }

            if (tab != null) {
                FrostNavBar(
                    items = tabs.map { FrostNavItem(label = it.label, icon = it.icon) },
                    selectedIndex = tabs.indexOf(tab),
                    onSelect = { index ->
                        val target = tabs[index].route
                        if (target.path != currentRoute) {
                            navController.navigate(target.path) {
                                popUpTo(Route.Home.path) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
