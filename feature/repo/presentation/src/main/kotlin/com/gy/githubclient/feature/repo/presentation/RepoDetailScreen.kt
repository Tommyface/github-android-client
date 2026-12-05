/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gy.githubclient.core.domain.translate.TranslationFailure
import com.gy.githubclient.core.presentation.components.DangerConfirmRequest
import com.gy.githubclient.core.presentation.components.DangerConfirmSheet
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostLevel
import com.gy.githubclient.core.presentation.theme.FrostSurface
import com.gy.githubclient.core.presentation.theme.FrostTopBar
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.core.presentation.theme.LocalFrostContentInsets
import com.gy.githubclient.feature.repo.domain.model.CheckConclusion
import com.gy.githubclient.feature.repo.domain.model.CheckOverview
import com.gy.githubclient.feature.repo.domain.model.Contributor
import com.gy.githubclient.feature.repo.domain.model.ForkItem
import com.gy.githubclient.feature.repo.domain.model.IssueDetail
import com.gy.githubclient.feature.repo.domain.model.IssueItem
import com.gy.githubclient.feature.repo.domain.model.LanguageShare
import com.gy.githubclient.feature.repo.domain.model.MergeMethod
import com.gy.githubclient.feature.repo.domain.model.Milestone
import com.gy.githubclient.feature.repo.domain.model.PullFile
import com.gy.githubclient.feature.repo.domain.model.RepoLabel
import com.gy.githubclient.feature.repo.domain.model.Repository
import com.gy.githubclient.feature.repo.domain.model.StarHistory
import com.gy.githubclient.feature.repo.domain.model.StarHistoryPoint
import com.gy.githubclient.feature.repo.domain.model.milestoneProgressPercent
import org.koin.androidx.compose.koinViewModel

/** 仓库详情页：信息概览 + README（v0.6.0 M6）+ Star/Fork/ZIP 操作 + 分支列表。 */
@Composable
// 圈复杂度 15：页面本身聚合了 README、分支、Issue/PR、语言占比、贡献者、里程碑、Fork
// 等十余个状态流，真正的分支都在下层的 section composable 里，这里只剩骨架判断。
// 要降下去得把整页拆成 RepoDetailScaffold + 若干 Section 并同步改路由，属独立重构，先留债务。
@Suppress("LongParameterList", "CyclomaticComplexMethod")
fun RepoDetailScreen(
    owner: String,
    name: String,
    onBack: () -> Unit,
    onOpenReleases: () -> Unit = {},
    onOpenFiles: (String) -> Unit = {},
    onOpenCommits: () -> Unit = {},
    onOpenActions: () -> Unit = {},
    onOpenCommunity: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenUpload: () -> Unit = {},
    viewModel: RepoViewModel = koinViewModel(),
) {
    val repo by viewModel.detail.collectAsStateWithLifecycle()
    val branches by viewModel.branches.collectAsStateWithLifecycle()
    val selectedRef by viewModel.selectedRef.collectAsStateWithLifecycle()
    val checkOverview by viewModel.checkOverview.collectAsStateWithLifecycle()
    val readmeState by viewModel.readme.collectAsStateWithLifecycle()
    val starHistory by viewModel.starHistory.collectAsStateWithLifecycle()
    val issues by viewModel.issues.collectAsStateWithLifecycle()
    val issuesTruncated by viewModel.issuesTruncated.collectAsStateWithLifecycle()
    val issueDetail by viewModel.issueDetail.collectAsStateWithLifecycle()
    val pullFiles by viewModel.pullFiles.collectAsStateWithLifecycle()
    val pullFilesError by viewModel.pullFilesError.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    val contributors by viewModel.contributors.collectAsStateWithLifecycle()
    val labels by viewModel.labels.collectAsStateWithLifecycle()
    val milestones by viewModel.milestones.collectAsStateWithLifecycle()
    val forks by viewModel.forks.collectAsStateWithLifecycle()
    val forksTruncated by viewModel.forksTruncated.collectAsStateWithLifecycle()
    val frost = LocalFrostColors.current
    val insets = LocalFrostContentInsets.current

    LaunchedEffect(owner, name) {
        viewModel.openDetail(owner, name)
    }

    // 通栏由本页自绘：本页登记在 AppScaffold 的 selfChromeRoutes 里，外壳既不画通栏
    // 也不补 padding，页面必须自己画、并把通栏高度写进 contentPadding，
    // 否则内容从 y=0 起画，被通栏压住（此前这里是整行一个「返回」按钮顶在最上面）。
    Box(modifier = Modifier.fillMaxSize()) {
        // 单一 LazyColumn：任意高度内容（README/分支）均完整渲染，不发生 Column 嵌套截断（v0.5.1 教训）。
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = FrostDimens.PagePadding,
                    end = FrostDimens.PagePadding,
                    top = insets.top,
                    bottom = insets.bottom,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (repo == null) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 32.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                return@LazyColumn
            }

            val current = repo ?: return@LazyColumn

            item {
                Column {
                    Text(current.fullName, style = MaterialTheme.typography.headlineSmall, color = frost.textPrimary)
                    current.description?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = frost.textSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("★ ${current.stargazersCount}", style = MaterialTheme.typography.labelLarge, color = frost.primaryInk)
                        Text("⑂ ${current.forksCount}", style = MaterialTheme.typography.labelLarge, color = frost.primaryInk)
                        Text("Issues ${current.openIssuesCount}", style = MaterialTheme.typography.labelLarge, color = frost.primaryInk)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.repo_detail_default_branch, current.defaultBranch),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textSecondary,
                    )
                    current.language?.let {
                        Text(
                            stringResource(R.string.repo_detail_language, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = frost.textSecondary,
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.toggleStar(current) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (current.isStarred) R.string.repo_detail_unstar else R.string.repo_detail_star))
                    }
                    Button(onClick = { viewModel.fork(current) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (current.isFork) R.string.repo_detail_is_fork else R.string.repo_detail_fork))
                    }
                    OutlinedButton(onClick = { viewModel.downloadZip(current) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_detail_download_zip, selectedRef))
                    }
                    OutlinedButton(onClick = onOpenReleases, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_detail_releases_entry))
                    }
                    OutlinedButton(onClick = { onOpenFiles(selectedRef) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_detail_browse_files, selectedRef))
                    }
                    OutlinedButton(onClick = onOpenCommits, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_detail_commits))
                    }
                    OutlinedButton(onClick = onOpenActions, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_detail_actions))
                    }
                    OutlinedButton(onClick = onOpenCommunity, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_community_entry))
                    }
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.repo_settings_entry))
                    }
                    OutlinedButton(onClick = onOpenUpload, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.upload_file_entry))
                    }
                }
            }

            item {
                StarTrendCard(starHistory = starHistory)
            }

            item {
                CheckCard(overview = checkOverview, ref = selectedRef)
            }

            item {
                RepoInfoCard(repo = current)
            }

            item {
                LanguageCard(languages = languages)
            }

            item {
                ContributorCard(contributors = contributors)
            }

            item {
                LabelCard(labels = labels)
            }

            item {
                MilestoneCard(milestones = milestones)
            }

            item {
                ForkCard(forks = forks, truncated = forksTruncated)
            }

            item {
                IssueSection(
                    owner = owner,
                    name = name,
                    issues = issues,
                    truncated = issuesTruncated,
                    detail = issueDetail,
                    onOpenIssue = { viewModel.openIssue(it) },
                    onCloseIssue = { viewModel.closeIssue() },
                    onRefreshIssues = { viewModel.refreshIssues() },
                    onReloadIssueDetail = { viewModel.openIssue(it) },
                    pullFiles = pullFiles,
                    pullFilesError = pullFilesError,
                    onRetryPullFiles = { viewModel.retryPullFiles() },
                )
            }

            item {
                Text("README", style = MaterialTheme.typography.titleMedium, color = frost.textPrimary)
            }

            when (readmeState) {
                ReadmeUiState.Loading, ReadmeUiState.Idle -> {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                ReadmeUiState.NotAvailable -> {
                    item {
                        Text(
                            stringResource(R.string.repo_detail_no_readme),
                            style = MaterialTheme.typography.bodySmall,
                            color = frost.textTertiary,
                        )
                    }
                }

                is ReadmeUiState.Loaded -> {
                    val loaded = (readmeState as ReadmeUiState.Loaded).readme
                    items(
                        parseMarkdownBlocks(loaded.content),
                        key = { it.renderKey() },
                        contentType = { it::class.simpleName },
                    ) { block ->
                        MarkdownBlockView(
                            block = block,
                            owner = owner,
                            repo = name,
                            defaultBranch = current.defaultBranch,
                        )
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.repo_detail_branches_title, branches.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = frost.textPrimary,
                )
            }
            items(branches, key = { "branch_${it.name}" }) { branch ->
                val isSelected = branch.name == selectedRef
                FrostSurface(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            // 分支行整体可点，保证最小 48dp 触控高度并声明 Button 角色。
                            .heightIn(min = 48.dp)
                            .semantics { role = Role.Button },
                    level = if (isSelected) FrostLevel.L3 else FrostLevel.L2,
                    onClick = { viewModel.selectBranch(branch.name) },
                ) {
                    Row(Modifier.padding(horizontal = FrostDimens.CardPaddingH, vertical = 12.dp)) {
                        Text(
                            if (isSelected) "✓ ${branch.name}" else branch.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isSelected) frost.primaryInk else frost.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        if (branch.isProtected) {
                            Text(
                                stringResource(R.string.repo_detail_protected),
                                style = MaterialTheme.typography.labelSmall,
                                color = frost.textTertiary,
                            )
                        }
                    }
                }
            }
        }

        FrostTopBar(
            title = repo?.fullName ?: "$owner/$name",
            onBack = onBack,
            largeTitle = false,
        )
    }
}

/**
 * Issue / PR 区（v0.7.0 M11 列表 / 详情；3.1 写操作）：
 * 列表 + 详情/评论时间线 + 新建 Issue / 评论 / 关闭（二次确认）/ 重开。
 * 正文复用 [renderInline] 轻量渲染。
 *
 * [truncated] 为真表示分页已达页数上限、`Link` 头还有下一页：此时必须显式提示，不能假装看全。
 */
@Suppress("LongParameterList")
@Composable
internal fun IssueSection(
    owner: String,
    name: String,
    issues: List<IssueItem>,
    truncated: Boolean,
    detail: IssueDetail?,
    onOpenIssue: (Int) -> Unit,
    onCloseIssue: () -> Unit,
    onRefreshIssues: () -> Unit,
    onReloadIssueDetail: (Int) -> Unit,
    pullFiles: List<PullFile> = emptyList(),
    pullFilesError: Boolean = false,
    onRetryPullFiles: () -> Unit = {},
) {
    val frost = LocalFrostColors.current
    val writeViewModel: IssueWriteViewModel =
        org.koin.androidx.compose
            .koinViewModel()
    val writeState by writeViewModel.uiState.collectAsStateWithLifecycle()
    // 合并方式选择对话框（本地 UI 状态：选好方式 → 进入二次确认）。
    var showMergeMethodDialog by remember { mutableStateOf(false) }

    LaunchedEffect(writeState.success, writeState.mergeError) {
        issueWriteRefreshEffect(writeState, detail, onRefreshIssues, onReloadIssueDetail)
        if (writeState.success != null) writeViewModel.consumeSuccess()
        if (writeState.mergeError != null) writeViewModel.consumeMergeError()
    }

    // PR 详情合并方式选择：先选 merge / squash / rebase，再进 DangerConfirmSheet 二次确认。
    if (showMergeMethodDialog && detail != null) {
        MergeMethodDialog(
            selected = writeState.mergeMethod,
            onSelect = { writeViewModel.onMergeMethodChange(it) },
            onConfirm = {
                showMergeMethodDialog = false
                writeViewModel.requestMerge(detail.number)
            },
            onDismiss = { showMergeMethodDialog = false },
        )
    }

    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.repo_detail_issues_title, issues.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { writeViewModel.showCreateForm() }) {
                    Text(stringResource(R.string.issue_create_entry))
                }
            }
            Spacer(Modifier.height(4.dp))

            IssueWriteBanner(writeState)

            IssueListBlock(
                issues = issues,
                truncated = truncated,
                onOpenIssue = onOpenIssue,
            )

            if (detail != null) {
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                val translateViewModel: IssueTranslateViewModel =
                    org.koin.androidx.compose
                        .koinViewModel()
                val translation by translateViewModel.state.collectAsStateWithLifecycle()
                IssueDetailView(
                    detail = detail,
                    translation = translation,
                    onTranslate = { translateViewModel.translate(detail.number, detail.body.orEmpty().take(ISSUE_BODY_PREVIEW_CHARS)) },
                    onShowOriginal = { translateViewModel.reset() },
                    onClose = onCloseIssue,
                    onComment = { writeViewModel.showCommentForm() },
                    onRequestCloseIssue = { writeViewModel.requestClose(detail.number) },
                    onReopenIssue = { writeViewModel.reopenIssue(owner, name, detail.number) },
                    onRequestMerge = { showMergeMethodDialog = true },
                    pullFiles = pullFiles,
                    pullFilesError = pullFilesError,
                    onRetryPullFiles = onRetryPullFiles,
                )
                // 模型下载提示必须二次确认（下载是联网大流量操作，正文翻译本身完全离线）。
                (translation as? TranslationUiState.NeedsModel)?.let { pending ->
                    ModelDownloadConfirmDialog(
                        languageCode = pending.languageCode,
                        onConfirm = {
                            translateViewModel.confirmDownload(
                                detail.number,
                                detail.body.orEmpty().take(ISSUE_BODY_PREVIEW_CHARS),
                            )
                        },
                        onDismiss = { translateViewModel.dismissDownload() },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_issues_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }

    // 新建 Issue 表单。
    if (writeState.showCreateForm) {
        CreateIssueDialog(
            writeState = writeState,
            onTitleChange = writeViewModel::onTitleChange,
            onBodyChange = writeViewModel::onBodyChange,
            onDismiss = writeViewModel::dismissCreateForm,
            onSubmit = { writeViewModel.submitCreateIssue(owner, name) },
        )
    }

    // 评论表单（挂当前展开的 Issue / PR 详情）。
    if (writeState.showCommentForm && detail != null) {
        CommentIssueDialog(
            writeState = writeState,
            onCommentChange = writeViewModel::onCommentChange,
            onDismiss = writeViewModel::dismissCommentForm,
            onSubmit = { writeViewModel.submitComment(owner, name, detail.number) },
        )
    }

    // 关闭操作二次确认（DangerConfirmSheet；konsist 规则 8 要求危险操作挂载本组件）。
    writeState.pendingCloseNumber?.let { pendingNumber ->
        DangerConfirmSheet(
            request =
                DangerConfirmRequest(
                    title = stringResource(R.string.issue_close_confirm_title),
                    consequences = stringResource(R.string.issue_close_confirm_body, pendingNumber),
                    confirmLabel = stringResource(R.string.issue_close_confirm_confirm),
                ),
            onConfirm = {
                writeViewModel.confirmCloseIssue(owner, name)
                onRefreshIssues()
            },
            onDismiss = { writeViewModel.dismissClose() },
        )
    }

    // 合并操作二次确认（3.2）：合并是危险操作（不可轻易撤回合并提交）。
    writeState.pendingMergeNumber?.let { pendingNumber ->
        DangerConfirmSheet(
            request =
                DangerConfirmRequest(
                    title = stringResource(R.string.pr_merge_confirm_title),
                    consequences =
                        stringResource(
                            R.string.pr_merge_confirm_body,
                            pendingNumber,
                            writeState.mergeMethod.asLabel(),
                        ),
                    confirmLabel = stringResource(R.string.pr_merge_confirm_confirm),
                ),
            onConfirm = {
                writeViewModel.confirmMergePullRequest(owner, name)
                onRefreshIssues()
            },
            onDismiss = { writeViewModel.dismissMerge() },
        )
    }
}

private fun issueWriteRefreshEffect(
    writeState: IssueWriteUiState,
    detail: IssueDetail?,
    onRefreshIssues: () -> Unit,
    onReloadIssueDetail: (Int) -> Unit,
) {
    // 写操作成功后刷新列表 / 详情。
    when (writeState.success) {
        WriteSuccessKind.ISSUE_CREATED -> onRefreshIssues()

        WriteSuccessKind.ISSUE_COMMENTED -> detail?.let { onReloadIssueDetail(it.number) }

        WriteSuccessKind.ISSUE_CLOSED, WriteSuccessKind.ISSUE_REOPENED -> {
            onRefreshIssues()
            detail?.let { onReloadIssueDetail(it.number) }
        }

        WriteSuccessKind.PR_MERGED -> {
            onRefreshIssues()
            detail?.let { onReloadIssueDetail(it.number) }
        }

        else -> Unit
    }
}

@Composable
private fun CreateIssueDialog(
    writeState: IssueWriteUiState,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.issue_create_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = writeState.title,
                    onValueChange = onTitleChange,
                    label = { Text(stringResource(R.string.issue_create_title_label)) },
                    isError = writeState.titleError != null,
                    supportingText = {
                        writeState.titleError?.let {
                            Text(it.asMessage(), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = writeState.body,
                    onValueChange = onBodyChange,
                    label = { Text(stringResource(R.string.issue_create_body_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
            }
        },
        confirmButton = {
            Button(enabled = !writeState.submitting, onClick = onSubmit) {
                Text(stringResource(R.string.issue_create_submit))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.repo_detail_collapse))
            }
        },
    )
}

@Composable
private fun CommentIssueDialog(
    writeState: IssueWriteUiState,
    onCommentChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.issue_comment_title)) },
        text = {
            OutlinedTextField(
                value = writeState.comment,
                onValueChange = onCommentChange,
                label = { Text(stringResource(R.string.issue_comment_label)) },
                isError = writeState.commentError != null,
                supportingText = {
                    writeState.commentError?.let {
                        Text(it.asMessage(), color = MaterialTheme.colorScheme.error)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )
        },
        confirmButton = {
            Button(enabled = !writeState.submitting, onClick = onSubmit) {
                Text(stringResource(R.string.issue_comment_submit))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.repo_detail_collapse))
            }
        },
    )
}

@Composable
private fun MergeMethodDialog(
    selected: MergeMethod,
    onSelect: (MergeMethod) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pr_merge_method_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MergeMethod.entries.forEach { method ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics { role = Role.Button }
                                .clickable { onSelect(method) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (method == selected) "✓ ${method.asLabel()}" else method.asLabel(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.pr_merge_method_next)) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.repo_detail_collapse))
            }
        },
    )
}

@Composable
private fun IssueWriteBanner(writeState: IssueWriteUiState) {
    val frost = LocalFrostColors.current
    writeState.error?.let { error ->
        Text(
            error.asMessage(),
            style = MaterialTheme.typography.bodySmall,
            color = frost.danger,
        )
        error.detailOrNull()?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
        }
    }
    writeState.mergeError?.let { error ->
        Text(
            error.asMergeMessage(),
            style = MaterialTheme.typography.bodySmall,
            color = frost.danger,
        )
        error.detailOrNull()?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
        }
    }
    writeState.success?.let { kind ->
        val text =
            when (kind) {
                WriteSuccessKind.ISSUE_CREATED -> stringResource(R.string.issue_created)
                WriteSuccessKind.ISSUE_COMMENTED -> stringResource(R.string.issue_comment_added)
                WriteSuccessKind.ISSUE_CLOSED ->
                    stringResource(R.string.issue_closed, writeState.lastChangedNumber)
                WriteSuccessKind.ISSUE_REOPENED ->
                    stringResource(R.string.issue_reopened, writeState.lastChangedNumber)
                WriteSuccessKind.PR_MERGED ->
                    stringResource(R.string.pr_merge_done, writeState.lastChangedNumber)
                else -> ""
            }
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = frost.primaryInk)
        }
    }
}

@Composable
private fun IssueListBlock(
    issues: List<IssueItem>,
    truncated: Boolean,
    onOpenIssue: (Int) -> Unit,
) {
    val frost = LocalFrostColors.current
    if (issues.isEmpty()) {
        Text(
            stringResource(R.string.repo_detail_no_issues),
            style = MaterialTheme.typography.bodySmall,
            color = frost.textTertiary,
        )
    } else {
        issues.take(ISSUE_PREVIEW_LIMIT).forEach { issue ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        // 触控目标不足 48dp 且读屏没有角色：补高度与 Button 语义，
                        // 否则弱视/运动障碍用户难以精确点中这一行。
                        .heightIn(min = 48.dp)
                        .semantics { role = Role.Button }
                        .clickable(onClickLabel = stringResource(R.string.repo_detail_open_issue_desc)) {
                            onOpenIssue(issue.number)
                        }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (issue.isPullRequest) "⑂" else "◉",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.padding(start = 6.dp))
                Text(
                    "#${issue.number} ${issue.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(issue.state, style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    if (truncated) {
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.repo_issues_truncated, issues.size),
            style = MaterialTheme.typography.labelSmall,
            color = frost.danger,
        )
    }
}

@Suppress("LongParameterList")
@Composable
internal fun IssueDetailView(
    detail: IssueDetail,
    translation: TranslationUiState,
    onTranslate: () -> Unit,
    onShowOriginal: () -> Unit,
    onClose: () -> Unit,
    onComment: () -> Unit,
    onRequestCloseIssue: () -> Unit,
    onReopenIssue: () -> Unit,
    onRequestMerge: () -> Unit,
    pullFiles: List<PullFile> = emptyList(),
    pullFilesError: Boolean = false,
    onRetryPullFiles: () -> Unit = {},
) {
    val frost = LocalFrostColors.current
    Column {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "#${detail.number} ${detail.title}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onComment) { Text(stringResource(R.string.issue_comment_entry)) }
            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.repo_detail_collapse)) }
        }
        Text(
            "${if (detail.isPullRequest) "PR" else "Issue"} · ${detail.state} · by ${detail.author}",
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(4.dp))
        if (detail.state == "open") {
            // 关闭是可逆但敏感的操作：不直接执行，先请求二次确认。
            OutlinedButton(onClick = onRequestCloseIssue) {
                Text(stringResource(R.string.issue_close_button), color = frost.danger)
            }
            // PR 专属：合并入口（3.2）——先选合并方式，再二次确认。
            if (detail.isPullRequest) {
                OutlinedButton(onClick = onRequestMerge) {
                    Text(stringResource(R.string.pr_merge_button))
                }
            }
        } else {
            OutlinedButton(onClick = onReopenIssue) {
                Text(stringResource(R.string.issue_reopen_button))
            }
        }
        detail.body?.let { body ->
            if (body.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                IssueBodyWithTranslation(
                    body = body.take(ISSUE_BODY_PREVIEW_CHARS),
                    translation = translation,
                    onTranslate = onTranslate,
                    onShowOriginal = onShowOriginal,
                )
            }
        }
        if (detail.comments.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.repo_detail_comments_title, detail.comments.size), style = MaterialTheme.typography.labelLarge)
            detail.comments.forEach { comment ->
                FrostCard(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Text("${comment.author} · ${comment.createdAt.orEmpty()}", style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            remember(comment.body) { renderInline(comment.body.take(ISSUE_BODY_PREVIEW_CHARS)) },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        // PR 专属：变更文件与 diff（v0.20.0 M19）。Issue 不显示。
        if (detail.isPullRequest) {
            PullFilesBlock(
                files = pullFiles,
                failed = pullFilesError,
                onRetry = onRetryPullFiles,
            )
        }
    }
}

/**
 * PR 变更文件区块（v0.20.0 M19）。
 *
 * 渲染约束：
 * - 每个文件先给一行「状态 + 文件名 + +N −M」，再给 patch；
 * - patch 按行着色：`+` 绿、`-` 红、`@@` 用次要色，其余默认色，**不做语法高亮**（diff 里做语法高亮反而干扰阅读）；
 * - 二进制 / 仅改名（`patch` 为空）显示"无可显示的文本差异"，不能显示成加载失败；
 * - 单文件 patch 超过 [PULL_PATCH_PREVIEW_LINES] 行时截断，避免超长 diff 拖垮首屏。
 */
@Composable
private fun PullFilesBlock(
    files: List<PullFile>,
    failed: Boolean,
    onRetry: () -> Unit,
) {
    val frost = LocalFrostColors.current
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(
            stringResource(R.string.pr_files_title, files.size),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        if (failed) {
            OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.pr_files_retry)) }
        }
    }
    if (failed) {
        Text(
            stringResource(R.string.pr_files_failed),
            style = MaterialTheme.typography.labelSmall,
            color = frost.danger,
        )
        return
    }
    if (files.isEmpty()) {
        Text(
            stringResource(R.string.pr_files_empty),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        return
    }
    files.forEach { file ->
        FrostCard(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(8.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        file.filename,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "+${file.additions} −${file.deletions}",
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.textTertiary,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    file.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textTertiary,
                )
                if (!file.hasTextDiff) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.pr_file_no_text_diff),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )
                } else {
                    val lines = file.patch.orEmpty().lines()
                    val shown = lines.take(PULL_PATCH_PREVIEW_LINES)
                    Spacer(Modifier.height(4.dp))
                    shown.forEach { line ->
                        Text(
                            text = line.ifEmpty { " " },
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                when {
                                    line.startsWith("+++") || line.startsWith("---") -> frost.textTertiary
                                    line.startsWith("+") -> PullAddColor
                                    line.startsWith("-") -> PullDelColor
                                    line.startsWith("@@") -> frost.textTertiary
                                    else -> frost.textPrimary
                                },
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        )
                    }
                    if (lines.size > shown.size) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(R.string.pr_file_truncated, lines.size - shown.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                        )
                    }
                }
            }
        }
    }
}

/** diff 增行 / 删行配色：用低饱和绿红，深色主题下也不刺眼。 */
private val PullAddColor =
    androidx.compose.ui.graphics
        .Color(0xFF2E7D32)
private val PullDelColor =
    androidx.compose.ui.graphics
        .Color(0xFFC62828)

/** 单文件 patch 首屏最多显示的行数。 */
private const val PULL_PATCH_PREVIEW_LINES = 120

private const val ISSUE_PREVIEW_LIMIT = 20
private const val ISSUE_BODY_PREVIEW_CHARS = 2000

/**
 * Issue / PR 正文区（含离线翻译入口）：
 * - 默认原文；「翻译正文」进入本机翻译（ML Kit on-device，译文不出本机）；
 * - 译文与原文可来回切换；翻译失败 / 语言不可识别时仅提示，原文展示不受影响。
 */
@Composable
private fun IssueBodyWithTranslation(
    body: String,
    translation: TranslationUiState,
    onTranslate: () -> Unit,
    onShowOriginal: () -> Unit,
) {
    val frost = LocalFrostColors.current
    var showTranslation by remember(body) { mutableStateOf(true) }
    val original = remember(body) { renderInline(body) }

    when (val state = translation) {
        is TranslationUiState.Done -> {
            if (showTranslation) {
                Text(
                    remember(state.text) { renderInline(state.text) },
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.primaryInk,
                )
            } else {
                Text(original, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = {
                if (showTranslation) onShowOriginal() else showTranslation = true
            }) {
                Text(
                    stringResource(
                        if (showTranslation) R.string.issue_translate_show_original else R.string.issue_translate_show_translation,
                    ),
                )
            }
        }

        is TranslationUiState.Failed -> {
            Text(original, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(translationFailureLabelRes(state.failure)),
                style = MaterialTheme.typography.bodySmall,
                color = frost.danger,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onShowOriginal) {
                Text(stringResource(R.string.issue_translate_show_original))
            }
        }

        TranslationUiState.Translating, TranslationUiState.DownloadingModel -> {
            Text(original, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.padding(start = 6.dp))
                Text(
                    stringResource(
                        if (translation == TranslationUiState.Translating) {
                            R.string.issue_translate_translating
                        } else {
                            R.string.issue_translate_downloading
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textSecondary,
                )
            }
        }

        is TranslationUiState.NeedsModel, TranslationUiState.Idle -> {
            Text(original, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onTranslate) {
                Text(stringResource(R.string.issue_translate_button))
            }
        }
    }
}

/** 模型下载二次确认弹窗：说明用途与隐私边界（译文在本机生成，正文不上传）。 */
@Composable
private fun ModelDownloadConfirmDialog(
    languageCode: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.issue_translate_download_title)) },
        text = {
            Text(stringResource(R.string.issue_translate_download_body, languageCode))
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.issue_translate_download_confirm))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.issue_translate_download_cancel))
            }
        },
    )
}

/** 翻译失败类别 → 文案资源（helper：避免 Composable 内大 when）。 */
private fun translationFailureLabelRes(failure: TranslationFailure): Int =
    when (failure) {
        TranslationFailure.MODEL_DOWNLOAD_FAILED -> R.string.issue_translate_error_download
        TranslationFailure.NETWORK -> R.string.issue_translate_error_network
        TranslationFailure.UNDETECTED -> R.string.issue_translate_error_undetected
        TranslationFailure.SAME_LANGUAGE -> R.string.issue_translate_error_same
        TranslationFailure.FAILED -> R.string.issue_translate_error_failed
        // 这两个只可能出现在 discover 的 README 翻译（构建未内置引擎 / 正文为空），
        // issue 正文不会走到这里；归到通用失败文案，避免 when 不穷尽。
        TranslationFailure.UNAVAILABLE -> R.string.issue_translate_error_failed
        TranslationFailure.EMPTY_SOURCE -> R.string.issue_translate_error_failed
    }

/**
 * 星标趋势卡片（v0.7.0 M10）：
 * - 数据来自 GitHub stargazers/history（按周增量，客户端累加成累计曲线）；
 * - null=加载中；空列表=无历史；单点/全零也能稳定绘制；
 * - 页脚标注来源，遵循「每条数据可溯源」纪律。
 */
@Composable
internal fun StarTrendCard(starHistory: StarHistory?) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_star_trend_title, STAR_TREND_WEEKS), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            when {
                starHistory == null ->
                    Text(
                        stringResource(R.string.repo_detail_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )

                starHistory.points.isEmpty() ->
                    Text(
                        stringResource(R.string.repo_detail_no_star_history),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )

                else -> {
                    val last = starHistory.currentTotal
                    Text(stringResource(R.string.repo_detail_star_trend_last, last), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    StarTrendCanvas(points = starHistory.points)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_star_trend_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/**
 * CI 检查卡片（v0.13.0 A2）：只读展示当前 ref 的 check runs + statuses。
 * 全部来自 REST，结论归一化后着色；无数据明示「该分支暂无 CI 记录」，不臆造。
 */
@Composable
internal fun CheckCard(
    overview: CheckOverview?,
    ref: String,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_checks_title, ref), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            when {
                overview == null ->
                    Text(
                        stringResource(R.string.repo_detail_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )

                overview.isEmpty ->
                    Text(
                        stringResource(R.string.repo_detail_no_checks),
                        style = MaterialTheme.typography.bodySmall,
                        color = frost.textTertiary,
                    )

                else -> {
                    Text(
                        stringResource(R.string.repo_detail_checks_overall, stringResource(checkConclusionLabelRes(overview.overall))),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(4.dp))
                    overview.runs.forEach { run -> CheckLine(name = run.name, conclusion = run.normalized) }
                    overview.statuses.forEach { status -> CheckLine(name = status.context, conclusion = status.normalized) }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_checks_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/**
 * 仓库信息卡（v0.15.0 A7，只读）：复用详情已加载的 [Repository] 字段做只读展示，
 * 不引入任何 PATCH 写操作，保持「发现–评估–下载」定位。
 */
@Composable
internal fun RepoInfoCard(repo: Repository) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_info_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.repo_detail_visibility),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(
                        if (repo.isPrivate) R.string.repo_settings_visibility_private else R.string.repo_settings_visibility_public,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            InfoLine(label = stringResource(R.string.repo_detail_info_default_branch), value = repo.defaultBranch)
            InfoLine(
                label = stringResource(R.string.repo_detail_info_language),
                value = repo.language ?: stringResource(R.string.repo_detail_no_language),
            )
            InfoLine(
                label = stringResource(R.string.repo_detail_info_license),
                value = repo.license?.name ?: stringResource(R.string.repo_detail_none),
            )
            InfoLine(
                label = stringResource(R.string.repo_detail_info_fork),
                value = stringResource(if (repo.isFork) R.string.repo_detail_yes else R.string.repo_detail_no),
            )
            InfoLine(
                label = stringResource(R.string.repo_detail_info_archived),
                value = stringResource(if (repo.isArchived) R.string.repo_detail_yes else R.string.repo_detail_no),
            )
            if (repo.topics.isNotEmpty()) {
                InfoLine(label = "Topics", value = repo.topics.joinToString(", "))
            }
            repo.permission?.let { perm ->
                InfoLine(
                    label = stringResource(R.string.repo_detail_my_permissions),
                    value =
                        buildList {
                            if (perm.admin) add(stringResource(R.string.repo_detail_perm_admin))
                            if (perm.push) add(stringResource(R.string.repo_detail_perm_push))
                            if (perm.pull) add(stringResource(R.string.repo_detail_perm_pull))
                        }.ifEmpty { listOf(stringResource(R.string.repo_detail_perm_pull)) }.joinToString("/"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_info_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

@Composable
private fun InfoLine(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

/** 语言构成卡（v0.16.0 P2-b，只读）：按字节占比排序，逐条显示语言与百分比。 */
@Composable
private fun LanguageCard(languages: List<LanguageShare>) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_languages_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (languages.isEmpty()) {
                Text(
                    stringResource(R.string.repo_detail_no_languages),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textTertiary,
                )
            } else {
                // 占比条：每段宽度按 percent 加权，颜色在主题主色系内循环区分。
                Row(Modifier.fillMaxWidth().height(8.dp)) {
                    languages.forEachIndexed { index, share ->
                        Spacer(
                            Modifier
                                .weight(share.percent.coerceAtLeast(0.1).toFloat())
                                .height(8.dp)
                                .background(languageBarColor(index)),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                languages.forEach { share ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(share.language, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("${share.percent}%", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_languages_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

@Composable
private fun languageBarColor(index: Int): androidx.compose.ui.graphics.Color {
    val frost = LocalFrostColors.current
    return listOf(frost.primary, frost.stateInfo, frost.stateWarning, frost.stateSuccess, frost.stateNeutral)[
        index % 5,
    ]
}

/** 贡献者卡（v0.16.0 P2-c，只读）：头像 + login + 贡献数。 */
@Composable
private fun ContributorCard(contributors: List<Contributor>) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_contributors_title, contributors.size), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (contributors.isEmpty()) {
                Text(
                    stringResource(R.string.repo_detail_no_contributors),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textTertiary,
                )
            } else {
                contributors.take(20).forEach { contributor ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        val avatarUrl = contributor.avatarUrl
                        if (avatarUrl.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.size(32.dp).clip(CircleShape),
                                color = frost.glowMint,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        contributor.login.take(1).uppercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = frost.textPrimary,
                                    )
                                }
                            }
                        } else {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = contributor.login,
                                modifier = Modifier.size(32.dp).clip(CircleShape),
                            )
                        }
                        Spacer(Modifier.padding(4.dp))
                        Text("@${contributor.login}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(R.string.repo_detail_contributions, contributor.contributions),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_contributors_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/** 仓库标签卡（v0.17.0 P3-a，只读）：颜色 chip + 标签名，无标签时明示。 */
@Composable
private fun LabelCard(labels: List<RepoLabel>) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_labels_title, labels.size), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (labels.isEmpty()) {
                Text(stringResource(R.string.repo_detail_no_labels), style = MaterialTheme.typography.bodySmall, color = frost.textTertiary)
            } else {
                labels.take(LABEL_PREVIEW_LIMIT).forEach { label ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(12.dp).clip(CircleShape),
                            color = parseLabelColor(label.color),
                        ) {}
                        Spacer(Modifier.padding(4.dp))
                        Text(label.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        label.description?.let {
                            if (it.isNotBlank()) {
                                Text(
                                    it.take(24),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = frost.textTertiary,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_labels_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/** 里程碑卡（v0.17.0 P3-b，只读）：状态 + 完成度进度条 + closed/open issue 计数。 */
@Composable
private fun MilestoneCard(milestones: List<Milestone>) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repo_detail_milestones_title, milestones.size), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (milestones.isEmpty()) {
                Text(
                    stringResource(R.string.repo_detail_no_milestones),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textTertiary,
                )
            } else {
                milestones.take(MILESTONE_PREVIEW_LIMIT).forEach { ms ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            stringResource(
                                R.string.repo_detail_milestone_item,
                                ms.number,
                                ms.title,
                                stringResource(
                                    if (ms.isOpen) {
                                        R.string.repo_detail_milestone_open
                                    } else {
                                        R.string.repo_detail_milestone_closed
                                    },
                                ),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        val progress = milestoneProgressPercent(ms.openIssues, ms.closedIssues)
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                        Text(
                            stringResource(R.string.repo_detail_milestone_progress, progress, ms.closedIssues, ms.totalIssues),
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_milestones_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/**
 * Fork 列表卡（v0.17.0 P3-c，只读）：派生仓库全名 + owner + star 数，最多显示 10 位。
 *
 * [truncated] 为真表示分页还有下一页：预览本身只显示 10 个，但必须说明"不是全部"。
 */
@Composable
private fun ForkCard(
    forks: List<ForkItem>,
    truncated: Boolean,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Column(Modifier.fillMaxWidth()) {
            Text("Fork（${forks.size}）", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            if (forks.isEmpty()) {
                Text(stringResource(R.string.repo_detail_no_forks), style = MaterialTheme.typography.bodySmall, color = frost.textTertiary)
            } else {
                forks.take(FORK_PREVIEW_LIMIT).forEach { fork ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(fork.fullName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("★ ${fork.stargazersCount}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (truncated) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.repo_forks_truncated, forks.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = frost.danger,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.repo_detail_forks_source),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
        }
    }
}

/** 把标签 6 位十六进制色解析为 Compose 颜色；非法值回退到主色容器色。 */
@Composable
private fun parseLabelColor(hex: String): androidx.compose.ui.graphics.Color {
    val frost = LocalFrostColors.current
    val fallback = frost.glowMint
    val raw = hex.trim().removePrefix("#")
    return if (raw.length == 6) {
        runCatching {
            androidx.compose.ui.graphics
                .Color(0xFF000000L or raw.toLong(16))
        }.getOrDefault(fallback)
    } else {
        fallback
    }
}

private const val LABEL_PREVIEW_LIMIT = 30
private const val MILESTONE_PREVIEW_LIMIT = 10
private const val FORK_PREVIEW_LIMIT = 10

@Composable
private fun CheckLine(
    name: String,
    conclusion: CheckConclusion,
) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(
            "${conclusionIcon(conclusion)} $name",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(stringResource(checkConclusionLabelRes(conclusion)), style = MaterialTheme.typography.labelSmall)
    }
}

internal fun conclusionIcon(conclusion: CheckConclusion): String =
    when (conclusion) {
        CheckConclusion.SUCCESS -> "✓"
        CheckConclusion.FAILURE -> "✕"
        CheckConclusion.NEUTRAL -> "–"
        CheckConclusion.PENDING -> "◷"
        CheckConclusion.UNKNOWN -> "?"
    }

/** 用 Compose Canvas 自绘累计折线，零第三方图表依赖。 */
@Composable
private fun StarTrendCanvas(points: List<StarHistoryPoint>) {
    val frost = LocalFrostColors.current
    val lineColor = frost.primary
    val baselineColor = frost.hairline
    Canvas(modifier = Modifier.fillMaxWidth().height(96.dp)) {
        val projected = projectTrend(points, canvasHeightPx = size.height - 8f, canvasWidthPx = size.width)
        if (projected.size < 2) return@Canvas
        val path =
            Path().apply {
                moveTo(projected.first().first, projected.first().second)
                projected.drop(1).forEach { lineTo(it.first, it.second) }
            }
        drawPath(path = path, color = lineColor, style = Stroke(width = 3f))
        projected.forEach { (x, y) ->
            drawCircle(color = lineColor, radius = 3f, center = Offset(x, y))
        }
        // 轴上基线，避免全零曲线贴边不可见。
        drawLine(
            color = baselineColor,
            start = Offset(0f, size.height - 4f),
            end = Offset(size.width, size.height - 4f),
            strokeWidth = 1f,
        )
    }
}

/**
 * 把累计序列投影到 [0,width]×[0,height] 的归一化坐标（纯函数，可单测）。
 * 纵坐标按最大值缩放；全零时统一落在底部，不会出现除零。
 * 横坐标按索引等距分布；单点时置于中线。
 */
internal fun projectTrend(
    points: List<StarHistoryPoint>,
    canvasHeightPx: Float,
    canvasWidthPx: Float = 1000f,
): List<Pair<Float, Float>> {
    if (points.isEmpty()) return emptyList()
    val maxY = points.maxOf { it.cumulativeStars }.coerceAtLeast(0)
    if (points.size == 1) return listOf(canvasWidthPx / 2f to canvasHeightPx)
    return points.mapIndexed { index, point ->
        val x = (index.toFloat() / (points.size - 1)) * canvasWidthPx
        val y = if (maxY == 0) canvasHeightPx else canvasHeightPx - (point.cumulativeStars.toFloat() / maxY) * canvasHeightPx
        x to y
    }
}

private const val STAR_TREND_WEEKS = 30

/** 块序列 key：同一 README 块列表稳定去重，避免 LazyColumn key 冲突。 */
private fun MdBlock.renderKey(): String =
    when (this) {
        is MdBlock.Heading -> "h$level-$text"
        is MdBlock.Paragraph -> "p-$text"
        is MdBlock.ListItem -> "li-$text"
        is MdBlock.CodeBlock -> "code-$code"
        is MdBlock.Image -> "img-$url"
        MdBlock.Rule -> "rule"
    }

/** 单块渲染：按块类型分派（README 卡片区域内，不再嵌套滚动）。 */
@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    owner: String,
    repo: String,
    defaultBranch: String,
) {
    val frost = LocalFrostColors.current
    // 主题令牌在 Composable 上下文取一次，再传入纯函数 renderInline
    // （renderInline / buildAnnotatedString 不是 @Composable，不能直接读 MaterialTheme）。
    val codeBackground = frost.fill(FrostLevel.L2)
    when (block) {
        is MdBlock.Heading ->
            Text(
                block.text,
                style =
                    when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
            )

        is MdBlock.Paragraph ->
            Text(
                remember(block.text, codeBackground) { renderInline(block.text, codeBackground) },
                style = MaterialTheme.typography.bodyMedium,
            )

        is MdBlock.ListItem ->
            Row(Modifier.padding(start = 8.dp)) {
                Text("• ", style = MaterialTheme.typography.bodyMedium)
                Text(
                    remember(block.text, codeBackground) { renderInline(block.text, codeBackground) },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

        is MdBlock.CodeBlock ->
            FrostCard {
                Text(
                    block.code,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(12.dp),
                )
            }

        is MdBlock.Image -> {
            val url =
                remember(block.url, owner, repo, defaultBranch) {
                    rewriteReadmeImageUrl(block.url, owner, repo, defaultBranch)
                }
            FrostCard {
                AsyncImage(
                    model = url,
                    contentDescription = block.alt,
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
            }
        }

        MdBlock.Rule ->
            androidx.compose.material3.HorizontalDivider()
    }
}

/**
 * 行内格式渲染（v0.6.0 M6）：`code` 等宽、**粗体**、[链接](url) 可点开。
 * 纯函数，可单测（返回 AnnotatedString 断言文本即可）。
 */
internal fun renderInline(
    text: String,
    codeBackground: androidx.compose.ui.graphics.Color? = null,
): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val codeStart = text.indexOf('`', index)
            val linkMatch = LINK_REGEX.matchAt(text, index)
            when {
                linkMatch != null -> {
                    val (label, url) = linkMatch.destructured
                    append(label)
                    append(" ($url)")
                    index = linkMatch.range.last + 1
                }

                codeStart >= 0 -> {
                    val codeEnd = text.indexOf('`', codeStart + 1)
                    if (codeEnd > codeStart) {
                        append(text, index, codeStart)
                        pushStyle(spanCode(codeBackground))
                        append(text.substring(codeStart + 1, codeEnd))
                        pop()
                        index = codeEnd + 1
                    } else {
                        append(text, index, text.length)
                        index = text.length
                    }
                }

                else -> {
                    val boldStart = text.indexOf("**", index)
                    if (boldStart >= 0) {
                        val boldEnd = text.indexOf("**", boldStart + 2)
                        if (boldEnd > boldStart) {
                            append(text, index, boldStart)
                            pushStyle(SPAN_BOLD)
                            append(text.substring(boldStart + 2, boldEnd))
                            pop()
                            index = boldEnd + 2
                        } else {
                            append(text, index, text.length)
                            index = text.length
                        }
                    } else {
                        append(text, index, text.length)
                        index = text.length
                    }
                }
            }
        }
    }

private val LINK_REGEX = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")

private val SPAN_BOLD = SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)

/**
 * 代码片段样式：背景由调用方传入**主题令牌**（不写死色值，见 konsist 规则 14）。
 *
 * 之所以不直接在这里取 MaterialTheme：调用点在 `buildAnnotatedString` 内（非 @Composable 上下文），
 * 因此颜色由 Composable 侧取好后传入。
 */
private fun spanCode(background: androidx.compose.ui.graphics.Color?): SpanStyle =
    if (background == null) {
        SpanStyle(fontFamily = FontFamily.Monospace)
    } else {
        SpanStyle(
            fontFamily = FontFamily.Monospace,
            background = background,
        )
    }
