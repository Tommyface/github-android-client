/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostPageBackground
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.feature.devsettings.domain.pat.PatTemplate
import com.gy.githubclient.feature.devsettings.domain.pat.PatTemplateCatalog

/**
 * 细粒度 PAT 模板页。
 *
 * GitHub 没有创建 token 的 API，但创建页支持 query 参数预填（2025-08 上线），
 * 所以这里做两件事：把权限拼成可直接打开的链接，以及给一份可对照勾选的清单。
 */
@Composable
fun PatTemplatesScreen(
    onBack: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    var copiedKey by remember { mutableStateOf<String?>(null) }
    val copiedText = stringResource(R.string.pat_copied)

    LaunchedEffect(copiedKey) {
        if (copiedKey != null) {
            snackbarHostState.showSnackbar(copiedText)
            copiedKey = null
        }
    }

    FrostPageBackground {
        Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
            PatTemplatesHeader(onBack = onBack)
            Spacer(Modifier.height(FrostDimens.SectionGap))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
                contentPadding = PaddingValues(bottom = FrostDimens.PagePadding),
            ) {
                item { PatHint() }
                items(PatTemplateCatalog.all, key = { it.id }) { template ->
                    PatTemplateCard(
                        template = template,
                        onCopy = {
                            clipboard.setText(AnnotatedString(template.toChecklist()))
                            copiedKey = template.id
                        },
                        onCreate = { uriHandler.openUri(template.toUrl()) },
                    )
                }
            }
        }
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            SnackbarHost(hostState = snackbarHostState)
        }
    }
}

@Composable
private fun PatTemplatesHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.devsettings_back))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.pat_title),
                style = MaterialTheme.typography.titleLarge,
                color = LocalFrostColors.current.textPrimary,
            )
            Text(
                text = stringResource(R.string.pat_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFrostColors.current.textSecondary,
            )
        }
    }
}

@Composable
private fun PatHint() {
    Text(
        text = stringResource(R.string.pat_hint),
        style = MaterialTheme.typography.bodySmall,
        color = LocalFrostColors.current.textSecondary,
        modifier = Modifier.padding(bottom = FrostDimens.CardGap),
    )
}

@Composable
private fun PatTemplateCard(
    template: PatTemplate,
    onCopy: () -> Unit,
    onCreate: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        Text(
            text = template.titleText(),
            style = MaterialTheme.typography.titleSmall,
            color = frost.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = template.descriptionText(),
            style = MaterialTheme.typography.bodySmall,
            color = frost.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        template.permissions.forEach { permission ->
            Text(
                text = "${permission.label} · ${permission.level}",
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.pat_expires, template.expiresInDays),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(FrostDimens.CardGap)) {
            TextButton(onClick = onCopy) {
                Text(stringResource(R.string.pat_copy))
            }
            TextButton(onClick = onCreate) {
                Text(stringResource(R.string.pat_create))
            }
        }
    }
}

@Composable
private fun PatTemplate.titleText(): String =
    when (id) {
        "readonly" -> stringResource(R.string.pat_readonly_title)
        "developer" -> stringResource(R.string.pat_developer_title)
        else -> stringResource(R.string.pat_workbench_title)
    }

@Composable
private fun PatTemplate.descriptionText(): String =
    when (id) {
        "readonly" -> stringResource(R.string.pat_readonly_desc)
        "developer" -> stringResource(R.string.pat_developer_desc)
        else -> stringResource(R.string.pat_workbench_desc)
    }
