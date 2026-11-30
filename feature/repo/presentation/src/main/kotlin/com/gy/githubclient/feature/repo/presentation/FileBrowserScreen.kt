/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.presentation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.repo.domain.model.FileContent
import com.gy.githubclient.feature.repo.domain.model.FileEntry
import com.gy.githubclient.feature.repo.domain.model.RepoTree
import com.gy.githubclient.feature.repo.domain.model.TreeNode
import org.koin.androidx.compose.koinViewModel

/**
 * 文件浏览器（v0.9.0 M18）：以默认分支为 ref，逐级浏览仓库文件树。
 * 点目录入栈、点文件读取纯文本；大文件/二进制引导浏览器打开 download_url。
 */
@Composable
fun FileBrowserScreen(
    owner: String,
    name: String,
    ref: String,
    onBack: () -> Unit = {},
    viewModel: FileBrowserViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 说明文字先在组合期取好：semantics 的 lambda 不是 composable 上下文。
    val goUpDescription = stringResource(R.string.file_browser_go_up_desc)

    LaunchedEffect(owner, name, ref) {
        viewModel.init(owner, name, ref)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        FileBrowserModeRow(
            owner = owner,
            name = name,
            uiState = uiState,
            onBack = onBack,
            viewModel = viewModel,
        )
        FileBrowserPathRow(
            uiState = uiState,
            viewModel = viewModel,
            goUpDescription = goUpDescription,
        )

        uiState.error?.let { error ->
            FileBrowserErrorCard(error = error, onDismiss = { viewModel.dismissError() })
        }

        val openFile = uiState.openFile
        when {
            uiState.treeMode -> {
                TreeView(tree = uiState.tree, isLoading = uiState.isLoading)
            }

            openFile != null -> {
                FileContentView(
                    file = openFile,
                    fileHistory = uiState.fileHistory,
                    onShowHistory = { viewModel.showFileHistory() },
                    onClose = { viewModel.closeFile() },
                )
            }

            else -> {
                DirectoryList(uiState = uiState, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun FileBrowserModeRow(
    owner: String,
    name: String,
    uiState: FileBrowserUiState,
    onBack: () -> Unit,
    viewModel: FileBrowserViewModel,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.file_browser_back)) }
        Text("$owner/$name", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        // v0.16.0 P2-a：在逐级浏览 / 完整文件树之间切换。
        val treeModeDesc =
            stringResource(
                if (uiState.treeMode) {
                    R.string.file_browser_switch_to_tree_desc
                } else {
                    R.string.file_browser_switch_to_list_desc
                },
            )
        TextButton(
            onClick = { viewModel.toggleTreeMode() },
            // 按钮文本是 emoji + 词，朗读时给纯文字说明（含当前处于哪种模式）。
            // stringResource 先在组合期取出再进 semantics（交接报告 5.2 教训）。
            modifier =
                Modifier.semantics {
                    contentDescription = treeModeDesc
                },
        ) {
            Text(stringResource(if (uiState.treeMode) R.string.file_browser_mode_list else R.string.file_browser_mode_tree))
        }
    }
}

@Composable
private fun FileBrowserPathRow(
    uiState: FileBrowserUiState,
    viewModel: FileBrowserViewModel,
    goUpDescription: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { viewModel.navigateUp() },
            enabled = uiState.currentPath.isNotBlank(),
            modifier = Modifier.semantics { contentDescription = goUpDescription },
        ) {
            Text(stringResource(R.string.file_browser_go_up))
        }
        Text(
            uiState.currentPath.ifBlank { stringResource(R.string.file_browser_root) },
            style = MaterialTheme.typography.labelMedium,
            color = LocalFrostColors.current.textTertiary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FileBrowserErrorCard(
    error: FileBrowserError,
    onDismiss: () -> Unit,
) {
    FrostCard {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(
                    when (error.what) {
                        FileBrowserFailure.LOAD_TREE -> R.string.file_browser_tree_load_failed
                        FileBrowserFailure.LOAD_DIRECTORY -> R.string.file_browser_dir_load_failed
                        FileBrowserFailure.READ_FILE -> R.string.file_browser_read_failed
                        FileBrowserFailure.LOAD_HISTORY -> R.string.file_browser_history_load_failed
                    },
                    error.cause.asText(),
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.repo_common_close)) }
        }
    }
}

@Composable
private fun DirectoryList(
    uiState: FileBrowserUiState,
    viewModel: FileBrowserViewModel,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (uiState.isLoading) {
            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (!uiState.isLoading && uiState.entries.isEmpty() && uiState.error == null) {
                item {
                    Text(
                        stringResource(R.string.file_browser_empty_dir),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalFrostColors.current.textTertiary,
                    )
                }
            }
            items(uiState.entries, key = { "entry_${it.path}" }) { entry ->
                FileEntryRow(
                    entry = entry,
                    onClick = {
                        if (entry.isDirectory) viewModel.enterDirectory(entry.name) else viewModel.openFile(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun FileEntryRow(
    entry: FileEntry,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (entry.isDirectory) "📁" else "📄")
        Text(
            entry.name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        if (!entry.isDirectory) {
            Text(
                formatFileSize(entry.size),
                style = MaterialTheme.typography.labelSmall,
                color = LocalFrostColors.current.textTertiary,
            )
        }
    }
}

/** 完整文件树视图（v0.16.0 P2-a）：一次展示递归树全部节点，含截断提示。 */
@Composable
private fun TreeView(
    tree: RepoTree?,
    isLoading: Boolean,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (isLoading && tree == null) {
            Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (tree != null) {
            Text(
                stringResource(R.string.file_browser_tree_summary, tree.fileCount, tree.dirCount),
                style = MaterialTheme.typography.labelMedium,
                color = LocalFrostColors.current.textTertiary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            if (tree.isTruncated) {
                Text(
                    stringResource(R.string.file_browser_tree_truncated),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalFrostColors.current.danger,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                items(tree.nodes, key = { "tree_${it.type}_${it.path}" }) { node ->
                    TreeNodeRow(node = node)
                }
            }
        } else if (!isLoading) {
            Text(stringResource(R.string.file_browser_tree_not_loaded), style = MaterialTheme.typography.bodySmall)
        }
        Text(
            stringResource(R.string.file_browser_tree_source),
            style = MaterialTheme.typography.labelSmall,
            color = LocalFrostColors.current.textTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun TreeNodeRow(node: TreeNode) {
    val depth = node.path.count { it == '/' }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = (depth * 8).dp.coerceAtMost(48.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (node.isDirectory) "📁" else "📄")
        Text(
            node.path.substringAfterLast('/'),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        if (node.isFile) {
            Text(
                formatFileSize(node.size),
                style = MaterialTheme.typography.labelSmall,
                color = LocalFrostColors.current.textTertiary,
            )
        }
    }
}

@Composable
private fun FileContentView(
    file: FileContent,
    fileHistory: List<com.gy.githubclient.feature.repo.domain.model.CommitSummary>?,
    onShowHistory: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.file_browser_back_to_dir)) }
            Text(file.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onShowHistory) { Text(stringResource(R.string.file_browser_history)) }
        }
        // v0.14.0 A4 降级：REST 无公开 blame 端点，改用 commits?path= 展示逐次提交。
        if (fileHistory != null) {
            FrostCard {
                Column(Modifier.padding(12.dp)) {
                    Text(stringResource(R.string.file_browser_history_title, fileHistory.size), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    if (fileHistory.isEmpty()) {
                        Text(
                            stringResource(R.string.file_browser_empty_history),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalFrostColors.current.textTertiary,
                        )
                    } else {
                        fileHistory.take(FILE_HISTORY_LIMIT).forEach { commit ->
                            Text(
                                "${commit.shortSha}  ${commit.title}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.file_browser_history_source),
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalFrostColors.current.textTertiary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (file.isTextUnavailable) {
            FrostCard {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        stringResource(R.string.file_browser_file_too_large, formatFileSize(file.size)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    file.downloadUrl?.let { url ->
                        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) {
                            Text(stringResource(R.string.file_browser_open_in_browser))
                        }
                    }
                }
            }
        } else {
            // v0.11.0 N8：零依赖轻量语法高亮；按扩展名给语言提示，token 着色后等宽展示。
            val languageHint = file.name.substringAfterLast('.', "")
            val annotated = rememberHighlightedCode(file.content, languageHint)
            Text(
                annotated,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private const val FILE_HISTORY_LIMIT = 20

/** 把词法 token 序列着色为 AnnotatedString（缓存到内容/语言不变为止）。 */
@Composable
private fun rememberHighlightedCode(
    content: String,
    languageHint: String,
): AnnotatedString =
    androidx.compose.runtime.remember(content, languageHint) {
        val tokens = tokenizeCode(content, languageHint)
        buildAnnotatedString {
            tokens.forEach { token ->
                val color =
                    when (token.kind) {
                        TokenKind.KEYWORD -> Color(0xFF7B5CD6)
                        TokenKind.STRING -> Color(0xFF2E8B57)
                        TokenKind.COMMENT -> Color(0xFF9E9E9E)
                        TokenKind.NUMBER -> Color(0xFFC67600)
                        TokenKind.FUNCTION -> Color(0xFF1A73E8)
                        TokenKind.PLAIN -> Color.Unspecified
                    }
                if (color == Color.Unspecified) append(token.text) else withStyle(SpanStyle(color = color)) { append(token.text) }
            }
        }
    }
