/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.gy.githubclient.core.domain.link.GitHubLink
import com.gy.githubclient.feature.auth.presentation.LoginScreen
import com.gy.githubclient.feature.auth.presentation.PermissionAuditScreen
import com.gy.githubclient.feature.devsettings.presentation.DevSettingsScreen
import com.gy.githubclient.feature.devsettings.presentation.InstallationDetailScreen
import com.gy.githubclient.feature.devsettings.presentation.ManifestFlowScreen
import com.gy.githubclient.feature.devsettings.presentation.PatTemplatesScreen
import com.gy.githubclient.feature.discover.presentation.DiscoverScreen
import com.gy.githubclient.feature.discover.presentation.ReleaseDetailScreen
import com.gy.githubclient.feature.discover.presentation.ReleaseListScreen
import com.gy.githubclient.feature.download.presentation.DownloadScreen
import com.gy.githubclient.feature.download.presentation.MirrorSettingsScreen
import com.gy.githubclient.feature.library.presentation.LibraryScreen
import com.gy.githubclient.feature.profile.presentation.ActivityScreen
import com.gy.githubclient.feature.profile.presentation.GistScreen
import com.gy.githubclient.feature.profile.presentation.OrgScreen
import com.gy.githubclient.feature.profile.presentation.ProfileScreen
import com.gy.githubclient.feature.repo.presentation.ActionsScreen
import com.gy.githubclient.feature.repo.presentation.CommitScreen
import com.gy.githubclient.feature.repo.presentation.CreateRepositoryScreen
import com.gy.githubclient.feature.repo.presentation.FileBrowserScreen
import com.gy.githubclient.feature.repo.presentation.RepoCommunityScreen
import com.gy.githubclient.feature.repo.presentation.RepoDetailScreen
import com.gy.githubclient.feature.repo.presentation.RepoListScreen
import com.gy.githubclient.feature.repo.presentation.RepoSettingsScreen
import com.gy.githubclient.feature.repo.presentation.RunLogScreen
import com.gy.githubclient.feature.repo.presentation.UploadFileScreen
import com.gy.githubclient.feature.search.presentation.SearchScreen
import com.gy.githubclient.feature.starred.presentation.StarredScreen
import com.gy.githubclient.settings.SettingsScreen

/** 类型安全路由。P3 阶段各 feature 在此注册自己的路由。 */
sealed class Route(
    val path: String,
) {
    data object Home : Route("home")

    data object Discover : Route("discover")

    data object Search : Route("search")

    data object Profile : Route("profile")

    data object Downloads : Route("downloads")

    data object MirrorSettings : Route("mirror_settings")

    data object PermissionAudit : Route("permission_audit")

    data object Starred : Route("starred")

    data object UpdateCheck : Route("update_check")

    data object Notifications : Route("notifications")

    /** 应用库（v0.10.0 N1）：追踪仓库 Release + 批量更新。 */
    data object Library : Route("library")

    /** 个人动态（v0.10.0 N4）：公开事件流。 */
    data object Activity : Route("activity")

    /** 组织信息只读（v0.15.0 A5）。 */
    data object Org : Route("org")

    /** Gist 浏览只读（v0.15.0 A6）。 */
    data object Gists : Route("gists")

    /** 外观与缓存设置（v0.16.0）。 */
    data object Settings : Route("settings")

    /** 开发者设置：SSH / GPG 公钥、已安装 GitHub App。 */
    data object DevSettings : Route("dev_settings")

    /** 细粒度 PAT 模板：预填权限的创建链接 + 对照清单。 */
    data object PatTemplates : Route("pat_templates")

    /** GitHub App Manifest Flow：本机回环端口接住 code，再换凭据。 */
    data object ManifestFlow : Route("manifest_flow")

    /** 单个 GitHub App 安装详情：可访问的仓库与逐个收回。 */
    data object InstallationDetail : Route("installation_detail/{id}?slug={slug}") {
        const val ARG_ID = "id"
        const val ARG_SLUG = "slug"

        /**
         * slug 只用于标题展示，缺省时详情页退回显示 "App #id"。
         * 真正的数据请求只用 id，所以 slug 缺失不影响功能。
         */
        fun route(
            installationId: Long,
            slug: String? = null,
        ): String {
            val base = "installation_detail/$installationId"
            return if (slug.isNullOrBlank()) base else "$base?slug=${Uri.encode(slug)}"
        }
    }

    /** 已登录状态下追加账号：复用登录页，成功后返回设置页。 */
    data object AccountAdd : Route("account_add")

    data object RepoDetail : Route("repo_detail/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "repo_detail/$owner/$name"
    }

    /** 仓库社区页（M21）：标签 / Star 者 / Watch 者，一个页面三个只读 Tab。 */
    data object RepoCommunity : Route("repo_community/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "repo_community/$owner/$name"
    }

    data object ReleaseDetail : Route("release_detail/{owner}/{name}?tag={tag}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"
        const val ARG_TAG = "tag"

        /** tag 为可选 query 参数：不传时详情页回落到该仓库最新版本（发现页入口）。 */
        fun route(
            owner: String,
            name: String,
            tag: String? = null,
        ): String {
            val base = "release_detail/$owner/$name"
            return if (tag.isNullOrBlank()) base else "$base?tag=${Uri.encode(tag)}"
        }
    }

    /** 任意仓库的多版本 Release / Tag 列表（v0.8.0 M15）。 */
    data object ReleaseList : Route("release_list/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "release_list/$owner/$name"
    }

    /** 仓库文件浏览器（v0.9.0 M18）：ref 为分支/tag/sha。 */
    data object FileBrowser : Route("file_browser/{owner}/{name}/{ref}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"
        const val ARG_REF = "ref"

        fun route(
            owner: String,
            name: String,
            ref: String,
        ) = "file_browser/$owner/$name/$ref"
    }

    /** 提交历史与 Diff（v0.12.0 N10）。 */
    data object Commits : Route("commits/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "commits/$owner/$name"
    }

    /** Actions Run 只读列表（v0.14.0 A3）。 */
    data object Actions : Route("actions/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "actions/$owner/$name"
    }

    /** Actions Run 日志（v0.14.0 A5）：某 run 的 job 列表与已脱敏日志。 */
    data object RunLog : Route("actions_log/{owner}/{name}/{runId}/{runNumber}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"
        const val ARG_RUN_ID = "runId"
        const val ARG_RUN_NUMBER = "runNumber"

        fun route(
            owner: String,
            name: String,
            runId: Long,
            runNumber: Int,
        ) = "actions_log/$owner/$name/$runId/$runNumber"
    }

    /** 仓库设置与删除（P-205）：写操作界面。 */
    data object RepoSettings : Route("repo_settings/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "repo_settings/$owner/$name"
    }

    /** 新建仓库（P-205）。 */
    data object CreateRepository : Route("create_repository")

    /** 上传文件（P-205）。 */
    data object UploadFile : Route("upload_file/{owner}/{name}") {
        const val ARG_OWNER = "owner"
        const val ARG_NAME = "name"

        fun route(
            owner: String,
            name: String,
        ) = "upload_file/$owner/$name"
    }
}

@Composable
fun AppNavigation(
    navController: NavHostController,
    startDestination: String = Route.Home.path,
    startLink: GitHubLink? = null,
    onLinkConsumed: () -> Unit = {},
) {
    val openLink = rememberDeepLinkAction(navController)
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Route.Home.path) {
            RepoListScreen(
                onOpenDetail = { owner, name ->
                    navController.navigate(Route.RepoDetail.route(owner, name))
                },
                onCreateRepository = { navController.navigate(Route.CreateRepository.path) },
            )
        }
        composable(
            Route.RepoDetail.path,
            arguments =
                listOf(
                    navArgument(Route.RepoDetail.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.RepoDetail.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.RepoDetail.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.RepoDetail.ARG_NAME).orEmpty()
            RepoDetailScreen(
                owner = owner,
                name = name,
                onBack = { navController.popBackStack() },
                onOpenReleases = { navController.navigate(Route.ReleaseList.route(owner, name)) },
                onOpenFiles = { ref -> navController.navigate(Route.FileBrowser.route(owner, name, ref)) },
                onOpenCommits = { navController.navigate(Route.Commits.route(owner, name)) },
                onOpenActions = { navController.navigate(Route.Actions.route(owner, name)) },
                onOpenCommunity = { navController.navigate(Route.RepoCommunity.route(owner, name)) },
                onOpenSettings = { navController.navigate(Route.RepoSettings.route(owner, name)) },
                onOpenUpload = { navController.navigate(Route.UploadFile.route(owner, name)) },
            )
        }
        composable(
            Route.Commits.path,
            arguments =
                listOf(
                    navArgument(Route.Commits.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.Commits.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.Commits.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.Commits.ARG_NAME).orEmpty()
            CommitScreen(
                owner = owner,
                name = name,
            )
        }
        composable(
            Route.Actions.path,
            arguments =
                listOf(
                    navArgument(Route.Actions.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.Actions.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.Actions.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.Actions.ARG_NAME).orEmpty()
            ActionsScreen(
                owner = owner,
                name = name,
                onOpenRunLog = { runId, runNumber ->
                    navController.navigate(Route.RunLog.route(owner, name, runId, runNumber))
                },
            )
        }
        composable(
            Route.RepoCommunity.path,
            arguments =
                listOf(
                    navArgument(Route.RepoCommunity.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.RepoCommunity.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.RepoCommunity.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.RepoCommunity.ARG_NAME).orEmpty()
            RepoCommunityScreen(
                owner = owner,
                name = name,
            )
        }
        composable(
            Route.RunLog.path,
            arguments =
                listOf(
                    navArgument(Route.RunLog.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.RunLog.ARG_NAME) { type = NavType.StringType },
                    navArgument(Route.RunLog.ARG_RUN_ID) { type = NavType.LongType },
                    navArgument(Route.RunLog.ARG_RUN_NUMBER) { type = NavType.IntType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.RunLog.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.RunLog.ARG_NAME).orEmpty()
            val runId = backStackEntry.arguments?.getLong(Route.RunLog.ARG_RUN_ID) ?: 0L
            val runNumber = backStackEntry.arguments?.getInt(Route.RunLog.ARG_RUN_NUMBER) ?: 0
            RunLogScreen(
                owner = owner,
                name = name,
                runId = runId,
                runNumber = runNumber,
            )
        }
        composable(
            Route.FileBrowser.path,
            arguments =
                listOf(
                    navArgument(Route.FileBrowser.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.FileBrowser.ARG_NAME) { type = NavType.StringType },
                    navArgument(Route.FileBrowser.ARG_REF) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.FileBrowser.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.FileBrowser.ARG_NAME).orEmpty()
            val ref = backStackEntry.arguments?.getString(Route.FileBrowser.ARG_REF).orEmpty()
            FileBrowserScreen(
                owner = owner,
                name = name,
                ref = ref,
            )
        }
        composable(
            Route.RepoSettings.path,
            arguments =
                listOf(
                    navArgument(Route.RepoSettings.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.RepoSettings.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.RepoSettings.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.RepoSettings.ARG_NAME).orEmpty()
            RepoSettingsScreen(
                owner = owner,
                name = name,
                onDeleted = { navController.popBackStack() },
            )
        }
        composable(Route.CreateRepository.path) {
            CreateRepositoryScreen(
                onCreated = { fullName ->
                    val parts = fullName.split("/")
                    val owner = parts.getOrNull(0).orEmpty()
                    val repo = parts.getOrNull(1).orEmpty()
                    navController.popBackStack()
                    if (owner.isNotBlank() && repo.isNotBlank()) {
                        navController.navigate(Route.RepoDetail.route(owner, repo))
                    }
                },
            )
        }
        composable(
            Route.UploadFile.path,
            arguments =
                listOf(
                    navArgument(Route.UploadFile.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.UploadFile.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.UploadFile.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.UploadFile.ARG_NAME).orEmpty()
            UploadFileScreen(
                owner = owner,
                name = name,
            )
        }
        composable(
            Route.ReleaseList.path,
            arguments =
                listOf(
                    navArgument(Route.ReleaseList.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.ReleaseList.ARG_NAME) { type = NavType.StringType },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.ReleaseList.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.ReleaseList.ARG_NAME).orEmpty()
            ReleaseListScreen(
                owner = owner,
                name = name,
                onOpenRelease = { tag ->
                    navController.navigate(Route.ReleaseDetail.route(owner, name, tag))
                },
            )
        }
        composable(Route.Discover.path) {
            DiscoverScreen(
                onOpenRelease = { owner, name ->
                    navController.navigate(Route.ReleaseDetail.route(owner, name))
                },
            )
        }
        composable(
            Route.ReleaseDetail.path,
            arguments =
                listOf(
                    navArgument(Route.ReleaseDetail.ARG_OWNER) { type = NavType.StringType },
                    navArgument(Route.ReleaseDetail.ARG_NAME) { type = NavType.StringType },
                    navArgument(Route.ReleaseDetail.ARG_TAG) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { backStackEntry ->
            val owner = backStackEntry.arguments?.getString(Route.ReleaseDetail.ARG_OWNER).orEmpty()
            val name = backStackEntry.arguments?.getString(Route.ReleaseDetail.ARG_NAME).orEmpty()
            val tag = backStackEntry.arguments?.getString(Route.ReleaseDetail.ARG_TAG)
            ReleaseDetailScreen(
                owner = owner,
                name = name,
                tag = tag,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Route.Search.path) {
            // 搜索页的"结果点击跳转"与"深链跳转"依赖 frost-ui 的关注/收藏写能力
            // （core:permission + profile/repo 写用例），待写操作里程碑一并接入；
            // 本轮先保持原行为，不阻塞其余外壳改造。
            SearchScreen(
                onOpenRepo = { owner, name -> navController.navigate(Route.RepoDetail.route(owner, name)) },
                // 搜索框里粘进 GitHub 链接会被识别成卡片，点它走与外部分享同一条分发逻辑：
                // 仓库/文件/Release/提交/Actions 进站内页，资产直链直接进下载队列。
                onOpenLink = openLink,
            )
        }
        composable(Route.Profile.path) {
            ProfileScreen(
                onOpenStarred = { navController.navigate(Route.Starred.path) },
                onOpenDownloads = { navController.navigate(Route.Downloads.path) },
                onOpenMirrorSettings = { navController.navigate(Route.MirrorSettings.path) },
                onOpenPermissionAudit = { navController.navigate(Route.PermissionAudit.path) },
                onOpenNotifications = { navController.navigate(Route.Notifications.path) },
                onOpenUpdateCheck = { navController.navigate(Route.UpdateCheck.path) },
                onOpenLibrary = { navController.navigate(Route.Library.path) },
                onOpenActivity = { navController.navigate(Route.Activity.path) },
                onOpenOrg = { navController.navigate(Route.Org.path) },
                onOpenGists = { navController.navigate(Route.Gists.path) },
                onOpenSettings = { navController.navigate(Route.Settings.path) },
            )
        }
        composable(Route.Settings.path) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onAddAccount = { navController.navigate(Route.AccountAdd.path) },
                onOpenDevSettings = { navController.navigate(Route.DevSettings.path) },
            )
        }
        composable(Route.DevSettings.path) {
            DevSettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenPatTemplates = { navController.navigate(Route.PatTemplates.path) },
                onOpenInstallation = { id, slug -> navController.navigate(Route.InstallationDetail.route(id, slug)) },
                onOpenManifestFlow = { navController.navigate(Route.ManifestFlow.path) },
            )
        }
        composable(
            Route.InstallationDetail.path,
            arguments =
                listOf(
                    navArgument(Route.InstallationDetail.ARG_ID) { type = NavType.StringType },
                    navArgument(Route.InstallationDetail.ARG_SLUG) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { entry ->
            InstallationDetailScreen(
                installationId = entry.arguments?.getString(Route.InstallationDetail.ARG_ID)?.toLongOrNull() ?: 0L,
                appSlug = entry.arguments?.getString(Route.InstallationDetail.ARG_SLUG) ?: "GitHub App",
                onBack = { navController.popBackStack() },
            )
        }
        composable(Route.PatTemplates.path) {
            PatTemplatesScreen(onBack = { navController.popBackStack() })
        }
        composable(Route.ManifestFlow.path) {
            ManifestFlowScreen(onBack = { navController.popBackStack() })
        }
        composable(Route.AccountAdd.path) {
            // 已登录时追加账号：登录成功后新账号直接入列并设为活跃，返回设置页。
            LoginScreen(onLoginSuccess = { navController.popBackStack() })
        }
        composable(Route.Activity.path) {
            ActivityScreen()
        }
        composable(Route.Org.path) {
            OrgScreen()
        }
        composable(Route.Gists.path) {
            GistScreen()
        }
        composable(Route.Library.path) {
            LibraryScreen(
                onOpenRelease = { owner, name ->
                    navController.navigate(Route.ReleaseList.route(owner, name))
                },
            )
        }
        composable(Route.Starred.path) {
            StarredScreen(
                onOpenDetail = { owner, name ->
                    navController.navigate(Route.RepoDetail.route(owner, name))
                },
            )
        }
        composable(Route.Downloads.path) {
            DownloadScreen(
                onOpenMirrorSettings = { navController.navigate(Route.MirrorSettings.path) },
            )
        }
        composable(Route.MirrorSettings.path) {
            MirrorSettingsScreen()
        }
        composable(Route.PermissionAudit.path) {
            PermissionAuditScreen()
        }
        composable(Route.UpdateCheck.path) {
            com.gy.githubclient.update.UpdateCheckScreen(
                onOpenDownloads = { navController.navigate(Route.Downloads.path) },
            )
        }
        composable(Route.Notifications.path) {
            com.gy.githubclient.feature.profile.presentation
                .NotificationsScreen()
        }
    }

    // 启动/分享链接在导航图就绪后消费；同一条链接只会触发一次。
    DeepLinkHandler(link = startLink, openLink = openLink, onConsumed = onLinkConsumed)
}
