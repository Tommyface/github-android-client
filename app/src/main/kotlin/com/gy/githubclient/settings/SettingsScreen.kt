/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.BuildConfig
import com.gy.githubclient.R
import com.gy.githubclient.core.domain.ops.RateLimitInfo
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
import org.koin.androidx.compose.koinViewModel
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
    onOpenDevSettings: () -> Unit = {},
    store: AppSettingsStore = koinInject(),
    systemViewModel: SettingsViewModel = koinViewModel(),
) {
    val settings by store.settings.collectAsStateWithLifecycle()
    val system by systemViewModel.uiState.collectAsStateWithLifecycle()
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
            SectionTitle(stringResource(R.string.settings_section_start_tab))
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.settings_start_tab_hint),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textTertiary,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StartTab.entries.forEach { tab ->
                    SettingsChip(
                        selected = settings.startTab == tab,
                        label = stringResource(tab.labelRes()),
                        onClick = { store.setStartTab(tab) },
                    )
                }
            }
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

        // 开发者设置入口：只放 GitHub 有公开 API 的那部分，网页才有的能力在页面内说明。
        FrostCard {
            SectionTitle(stringResource(R.string.settings_section_dev))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_dev_hint),
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
            )
            Spacer(Modifier.height(8.dp))
            SettingsChip(
                selected = false,
                label = stringResource(R.string.settings_dev_open),
                onClick = onOpenDevSettings,
            )
        }

        CacheCard(
            system = system,
            onClear = { systemViewModel.clearCache() },
        )

        RateLimitCard(
            system = system,
            onQuery = { systemViewModel.refreshRateLimit() },
        )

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

/**
 * 缓存卡（M22）：占用体积 + 清空。
 *
 * 抽成独立 Composable 而不是留在 SettingsScreen 里：
 * 后者已经是一个很长的滚动页，每加一个分区就多几个分支，
 * detekt 的循环复杂度直接压到阈值（16 > 15）。
 */
@Composable
private fun CacheCard(
    system: SettingsSystemUiState,
    onClear: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        SectionTitle(stringResource(R.string.settings_section_cache))
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text =
                    if (system.cacheLoading) {
                        stringResource(R.string.settings_cache_calculating)
                    } else {
                        stringResource(R.string.settings_cache_size, system.cacheText)
                    },
                style = MaterialTheme.typography.bodySmall,
                color = frost.textSecondary,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onClear,
                enabled = !system.cacheLoading && system.cacheBytes > 0L,
            ) {
                Text(stringResource(R.string.settings_cache_clear))
            }
        }
        Text(
            stringResource(R.string.settings_cache_scope),
            style = MaterialTheme.typography.labelSmall,
            color = frost.textTertiary,
        )
        system.clearedBytes?.let { cleared ->
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.settings_cache_cleared, AppCacheManager.formatSize(cleared)),
                style = MaterialTheme.typography.labelSmall,
                color = frost.primaryInk,
            )
        }
    }
}

/** 配额卡（M22）：未查询 / 加载中 / 失败 / 有数据四态。 */
@Composable
private fun RateLimitCard(
    system: SettingsSystemUiState,
    onQuery: () -> Unit,
) {
    val frost = LocalFrostColors.current
    FrostCard {
        SectionTitle(stringResource(R.string.settings_section_rate_limit))
        Spacer(Modifier.height(4.dp))
        when {
            system.rateLimitLoading -> CircularProgressIndicator(modifier = Modifier.height(20.dp))
            system.rateLimitError ->
                Text(
                    stringResource(R.string.settings_rate_limit_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.danger,
                )
            system.rateLimit == null ->
                Text(
                    stringResource(R.string.settings_rate_limit_idle),
                    style = MaterialTheme.typography.bodySmall,
                    color = frost.textTertiary,
                )
            else -> system.rateLimit?.let { RateLimitBody(it) }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = onQuery,
            enabled = !system.rateLimitLoading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (system.rateLimit == null) {
                        R.string.settings_rate_limit_query
                    } else {
                        R.string.settings_rate_limit_refresh
                    },
                ),
            )
        }
    }
}

/** 启动页选项的展示文案（M22）。 */
private fun StartTab.labelRes(): Int =
    when (this) {
        StartTab.Home -> R.string.settings_start_tab_home
        StartTab.Discover -> R.string.settings_start_tab_discover
        StartTab.Notifications -> R.string.settings_start_tab_notifications
        StartTab.Library -> R.string.settings_start_tab_library
    }

/**
 * 配额明细（M22）：剩余/上限 + 进度条 + 重置时间。
 *
 * 重置时间按设备时区格式化，不用相对时间（"3 分钟后"）——用户对着时钟看更直接，
 * 也免得页面停在那里时间不走。
 */
@Composable
private fun RateLimitBody(info: RateLimitInfo) {
    val frost = LocalFrostColors.current
    Text(
        stringResource(R.string.settings_rate_limit_value, info.remaining, info.limit),
        style = MaterialTheme.typography.bodyMedium,
        color = frost.textPrimary,
    )
    Spacer(Modifier.height(6.dp))
    // 自绘进度条：只有一条数据，不值得引入 LinearProgressIndicator 的动画语义。
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(frost.glassL1),
    ) {
        Box(
            Modifier
                .fillMaxWidth(info.remainingRatio)
                .height(6.dp)
                .background(if (info.remainingRatio < 0.2f) frost.danger else frost.primaryInk),
        )
    }
    Spacer(Modifier.height(6.dp))
    val resetText =
        remember(info.resetEpochSeconds) {
            java.text
                .SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(info.resetEpochSeconds * 1000))
        }
    Text(
        stringResource(R.string.settings_rate_limit_reset, resetText),
        style = MaterialTheme.typography.labelSmall,
        color = frost.textTertiary,
    )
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
