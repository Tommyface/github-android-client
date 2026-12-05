/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gy.githubclient.core.domain.model.mirror.MirrorPreference
import com.gy.githubclient.core.domain.model.mirror.MirrorType
import com.gy.githubclient.core.presentation.theme.FrostCard
import com.gy.githubclient.core.presentation.theme.FrostDimens
import com.gy.githubclient.core.presentation.theme.LocalFrostColors
import org.koin.androidx.compose.koinViewModel

/** 镜像设置页：直连 / 内置镜像 / 自定义模板 + 测速。 */
@Composable
fun MirrorSettingsScreen(
    viewModel: MirrorSettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val view = uiState.view
    val frost = LocalFrostColors.current
    var customTemplate by remember { mutableStateOf("") }
    // 测速后按延迟升序展示；最快者在 UI 上打标记（v0.6.0 M9）。
    val sortedMirrors = remember(view.mirrors, view.latencies) { sortMirrorsByLatency(view.mirrors, view.latencies) }
    val fastestId = sortedMirrors.firstOrNull { view.latencies.containsKey(it.id) }?.id

    Column(modifier = Modifier.fillMaxSize().padding(FrostDimens.PagePadding)) {
        // 标题与返回由外壳通栏统一绘制（本页已由 AppScaffold 提供 nav_title_mirror + 返回键）。
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.privacy_warning),
            style = MaterialTheme.typography.labelSmall,
            color = frost.danger,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = viewModel::onMeasure, enabled = !uiState.isMeasuring, modifier = Modifier.fillMaxWidth()) {
            Text(if (uiState.isMeasuring) stringResource(R.string.measuring) else stringResource(R.string.measure_and_pick))
        }
        uiState.message?.let { message ->
            // 语义消息在 composable 上下文里映射成 strings.xml 文案。
            val text =
                when (message) {
                    is MirrorMessage.Measured -> stringResource(R.string.measure_done, message.available)
                    is MirrorMessage.MeasureFailed ->
                        stringResource(R.string.measure_failed, message.detail ?: stringResource(R.string.unknown_error))
                }
            Spacer(Modifier.height(4.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = frost.textSecondary,
                // 测速/选择镜像的结果消息是状态更新，主动朗读。
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(FrostDimens.SectionGap)) {
            item {
                MirrorOption(
                    name = stringResource(R.string.auto_name),
                    subtitle = stringResource(R.string.auto_subtitle),
                    selected = view.preference is MirrorPreference.Auto,
                    latency = fastestId?.let { view.latencies[it] },
                    isFastest = false,
                    hasMeasured = view.latencies.isNotEmpty(),
                    onSelect = viewModel::onSelectAuto,
                )
            }
            item {
                MirrorOption(
                    name = stringResource(R.string.direct_name),
                    subtitle = stringResource(R.string.direct_subtitle),
                    selected = view.preference is MirrorPreference.Direct,
                    latency = null,
                    isFastest = false,
                    hasMeasured = view.latencies.isNotEmpty(),
                    onSelect = viewModel::onSelectDirect,
                )
            }
            items(sortedMirrors, key = { it.id }) { mirror ->
                MirrorOption(
                    name = mirror.name,
                    subtitle =
                        if (mirror.type ==
                            MirrorType.OFFICIAL
                        ) {
                            stringResource(R.string.type_official)
                        } else {
                            stringResource(R.string.type_community)
                        },
                    selected = (view.preference as? MirrorPreference.Selected)?.id == mirror.id,
                    latency = view.latencies[mirror.id],
                    isFastest = mirror.id == fastestId,
                    hasMeasured = view.latencies.isNotEmpty(),
                    onSelect = { viewModel.onSelectMirror(mirror.id) },
                )
            }
            item {
                FrostCard {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.custom_template_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = frost.textPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.custom_template_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = frost.textTertiary,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customTemplate,
                            onValueChange = { customTemplate = it },
                            label = { Text(stringResource(R.string.custom_template_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = { viewModel.onSetCustom(customTemplate) },
                            enabled = customTemplate.isNotBlank(),
                        ) { Text(stringResource(R.string.use_custom)) }
                    }
                }
            }
        }
    }
}

@Suppress("LongParameterList") // 镜像选项卡片字段语义各不相同，逐一显式传参优于聚合对象
@Composable
private fun MirrorOption(
    name: String,
    subtitle: String,
    selected: Boolean,
    latency: Int?,
    isFastest: Boolean,
    hasMeasured: Boolean,
    onSelect: () -> Unit,
) {
    val frost = LocalFrostColors.current
    // 文案必须在 composable 上下文里取：stringResource 不能在 semantics 块里调用。
    val baseDesc = stringResource(R.string.option_desc_base, name, subtitle)
    val latencyDesc = stringResource(R.string.option_desc_latency, latency ?: 0)
    val timeoutDesc = stringResource(R.string.option_desc_timeout)
    val notMeasuredDesc = stringResource(R.string.option_desc_not_measured)
    val fastestDesc = stringResource(R.string.option_desc_fastest)
    val selectedDesc = stringResource(R.string.option_desc_selected)
    val unselectedDesc = stringResource(R.string.option_desc_unselected)
    val selectedSuffix = if (selected) selectedDesc else unselectedDesc
    val fullDesc =
        buildString {
            append(baseDesc)
            if (latency != null) {
                append(latencyDesc)
            } else if (hasMeasured) {
                append(timeoutDesc)
            } else {
                append(notMeasuredDesc)
            }
            if (isFastest) append(fastestDesc)
            append(selectedSuffix)
        }
    FrostCard(onClick = onSelect) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // 卡片整体可点：读屏时朗读名称 + 子标题 + 测速结果，并声明选中态。
            modifier =
                Modifier.semantics {
                    contentDescription = fullDesc
                },
        ) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(Modifier.weight(1f)) {
                Text(
                    if (isFastest) stringResource(R.string.fastest_marker, name) else name,
                    style = MaterialTheme.typography.titleSmall,
                    color = frost.textPrimary,
                )
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = frost.textTertiary)
            }
            when {
                latency != null ->
                    Text(
                        "$latency ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = frost.primaryInk,
                    )

                // 测速过但缺席 = 探测失败（超时/不可达），与「尚未测速」区分展示。
                hasMeasured -> Text(stringResource(R.string.timeout), style = MaterialTheme.typography.labelMedium, color = frost.danger)

                else ->
                    Text(
                        stringResource(R.string.not_measured),
                        style = MaterialTheme.typography.labelMedium,
                        color = frost.textTertiary,
                    )
            }
        }
    }
}
