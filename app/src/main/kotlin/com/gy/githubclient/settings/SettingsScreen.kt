/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.BuildConfig
import com.gy.githubclient.R
import com.gy.githubclient.core.domain.share.ShareManager
import com.gy.githubclient.core.domain.translate.TranslationDecider
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.FrostLevel
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import com.gy.githubclient.core.presentation.theme.LocalFrostContentInsets
import com.gy.githubclient.core.presentation.theme.ThemeMode
import com.gy.githubclient.feature.auth.presentation.AccountManagerSection
import com.gy.githubclient.platform.diagnostics.CrashLogExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/**
 * 外观与缓存设置（v0.16.0，v0.19.0 换 Frost 外观）：
 * - 主题三态（跟随系统/浅色/深色）即时生效并持久化；
 * - 代码字号影响 README 代码块与文件浏览；
 * - 译文缓存的清理待翻译能力并入后补充。
 *
 * v0.19.0：标题与返回按钮交给外壳的 Frost 顶部通栏，页面本身只排内容；
 * 滚动时内容从通栏下方穿过，通栏的实时模糊有真实内容可折射。
 *
 * @param onBack 返回上一页；由外壳通栏的返回按钮承担，保留参数以稳定调用契约。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAddAccount: () -> Unit = {},
    store: AppSettingsStore = koinInject(),
) {
    val settings by store.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val frost = LocalFrostColors.current
    val insets = LocalFrostContentInsets.current

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = FrostDimens.PagePadding,
                    end = FrostDimens.PagePadding,
                    top = insets.top,
                    bottom = insets.bottom,
                ),
        verticalArrangement = Arrangement.spacedBy(FrostDimens.CardGap),
    ) {
        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_theme))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    SettingsChip(
                        selected = settings.themeMode == mode,
                        label = themeModeLabel(mode),
                        onClick = { store.setThemeMode(mode) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_theme_hint),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
        }

        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_code_font))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSettingsStore.CODE_FONT_SIZES.forEach { size ->
                    SettingsChip(
                        selected = settings.codeFontSizeSp == size,
                        label = "${size}sp",
                        onClick = { store.setCodeFontSize(size) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "fun main() { println(\"Hello, README\") }",
                style =
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = settings.codeFontSizeSp.sp,
                    ),
                color = frost.textPrimary,
            )
        }

        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_translation))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_translation_target_hint),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsChip(
                    selected = settings.translationTargetLanguage == null,
                    label = stringResource(R.string.settings_translation_follow_system),
                    onClick = { store.setTranslationTargetLanguage(null) },
                )
                TranslationDecider.supportedLanguages.forEach { code ->
                    SettingsChip(
                        selected = settings.translationTargetLanguage == code,
                        label = translationLanguageLabel(code),
                        onClick = { store.setTranslationTargetLanguage(code) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.settings_translation_privacy),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
        }

        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_crash))
            Spacer(Modifier.height(4.dp))
            val shareManager = koinInject<ShareManager>()
            var crashEmpty by remember { mutableStateOf(false) }
            Text(
                text = stringResource(R.string.settings_crash_hint, CrashLogExporter.DEFAULT_MAX_RECORDS),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
            Spacer(Modifier.height(8.dp))
            SettingsChip(
                selected = false,
                label = stringResource(R.string.settings_crash_export),
                onClick = {
                    scope.launch {
                        // 导出在 IO 线程落盘，成功后走系统分享（ACTION_SEND）。
                        val file =
                            withContext(Dispatchers.IO) {
                                CrashLogExporter(context.applicationContext).export()
                            }
                        if (file == null) {
                            crashEmpty = true
                        } else {
                            crashEmpty = false
                            runCatching {
                                shareManager.shareFile(file.name, file.readText(), "text/plain")
                            }
                        }
                    }
                },
            )
            if (crashEmpty) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_crash_empty),
                    style = MaterialTheme.typography.labelSmall,
                    color = frost.textTertiary,
                )
            }
        }

        FrostCard {
            // 卡片标题在 AccountManagerSection 内部（字符串属于 auth presentation 模块）。
            AccountManagerSection(onAddAccount = onAddAccount)
        }

        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_cache))
            Spacer(Modifier.height(4.dp))
        }

        Text(
            text =
                stringResource(
                    R.string.settings_version_footer,
                    BuildConfig.VERSION_NAME,
                    BuildConfig.VERSION_CODE.toString(),
                ),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = LocalFrostColors.current.textPrimary,
    )
}

/** 设置项胶囊：静态玻璃填充 + 选中主绿，不使用任何模糊。 */
@Composable
private fun SettingsChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = frost.fill(FrostLevel.L2),
                labelColor = frost.textSecondary,
                selectedContainerColor = frost.primaryFill.copy(alpha = 0.18f),
                selectedLabelColor = frost.primaryInk,
            ),
    )
}

/** 主题三态的显示文案（来自资源，可被本地化）。 */
@Composable
private fun themeModeLabel(mode: ThemeMode): String =
    when (mode) {
        ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
        ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
        ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
    }

/** 离线翻译目标语言的显示文案（来自资源，可被本地化）。 */
@Composable
private fun translationLanguageLabel(code: String): String =
    when (code) {
        "zh" -> stringResource(R.string.settings_lang_zh)
        "en" -> stringResource(R.string.settings_lang_en)
        "ja" -> stringResource(R.string.settings_lang_ja)
        "ko" -> stringResource(R.string.settings_lang_ko)
        "fr" -> stringResource(R.string.settings_lang_fr)
        "de" -> stringResource(R.string.settings_lang_de)
        "es" -> stringResource(R.string.settings_lang_es)
        "ru" -> stringResource(R.string.settings_lang_ru)
        else -> code
    }
