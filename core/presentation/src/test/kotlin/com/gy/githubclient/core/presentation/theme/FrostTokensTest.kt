/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.presentation.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frost 令牌派生与尺寸常量的单测（交接报告第 1.3 项：设计系统 0 单测的欠账）。 */
class FrostTokensTest {
    @Test
    fun `fill maps each level to the matching glass layer`() {
        assertEquals(FrostLightColors.glassL1, FrostLightColors.fill(FrostLevel.L1))
        assertEquals(FrostLightColors.glassL2, FrostLightColors.fill(FrostLevel.L2))
        assertEquals(FrostLightColors.glassL3, FrostLightColors.fill(FrostLevel.L3))
        assertEquals(FrostDarkColors.glassL1, FrostDarkColors.fill(FrostLevel.L1))
    }

    @Test
    fun `edge maps each level to the matching hairline layer`() {
        assertEquals(FrostLightColors.edgeL1, FrostLightColors.edge(FrostLevel.L1))
        assertEquals(FrostLightColors.edgeL2, FrostLightColors.edge(FrostLevel.L2))
        assertEquals(FrostLightColors.edgeL3, FrostLightColors.edge(FrostLevel.L3))
        assertEquals(FrostDarkColors.edgeL2, FrostDarkColors.edge(FrostLevel.L2))
    }

    @Test
    fun `blur levels are ordered L2 less than L1 and L3 largest`() {
        val l1 = FrostDimens.blur(FrostLevel.L1)
        val l2 = FrostDimens.blur(FrostLevel.L2)
        val l3 = FrostDimens.blur(FrostLevel.L3)
        assertTrue(l2 < l1)
        assertTrue(l3 > l1)
    }

    @Test
    fun `light and dark tokens agree on isDark flag`() {
        assertTrue(!FrostLightColors.isDark)
        assertTrue(FrostDarkColors.isDark)
    }

    @Test
    fun `dark primary stays on the green family`() {
        // 品牌色相锁定：深浅两套令牌都必须落在绿色系，防止后续调色跑偏。
        assertTrue(isGreenish(FrostLightColors.primary))
        assertTrue(isGreenish(FrostDarkColors.primary))
    }

    @Test
    fun `light theme text colors have enough contrast against page gradient`() {
        // 文字必须比页面渐变底色深，保证可读性（近似对比度下限检查）。
        assertTrue(luminanceOf(FrostLightColors.textPrimary) < luminanceOf(FrostLightColors.pageGradientStart))
        assertTrue(luminanceOf(FrostLightColors.textSecondary) < luminanceOf(FrostLightColors.pageGradientStart))
    }

    @Test
    fun `dimens constants keep documented values`() {
        assertEquals(16.dp, FrostDimens.PagePadding)
        assertEquals(56.dp, FrostDimens.TopBarHeight)
        assertEquals(56.dp, FrostDimens.NavBarHeight)
        assertEquals(16.dp, FrostDimens.CardRadius)
    }

    private fun isGreenish(color: Color): Boolean =
        color.green > color.red && color.green > color.blue

    private fun luminanceOf(color: Color): Float =
        0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
}
