/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.library.domain

import com.gy.githubclient.core.domain.library.InstalledPackageState
import com.gy.githubclient.feature.library.domain.model.TrackedApp
import com.gy.githubclient.feature.library.domain.model.reconcileInstalledVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * B2/B3：台账记录与系统安装状态的对账规则。
 *
 * 这三条规则错了会直接产生错误结论：把卸载的当成都装着（说「已是最新」），
 * 或者把包名未知的老记录当成卸载（凭空清掉用户的版本号）。
 */
class TrackedAppReconcileTest {
    private fun app(
        version: String = "0.21.0",
        packageName: String = "com.gy.githubclient",
    ) = TrackedApp(
        owner = "Tommyface",
        name = "github-android-client",
        displayName = "ghc",
        installedVersion = version,
        abi = "arm64-v8a",
        addedAt = "2026-01-01T00:00:00Z",
        packageName = packageName,
    )

    @Test
    fun installedVersionWinsOverLedger() {
        val result = reconcileInstalledVersion(app(), InstalledPackageState.Installed("0.21.4"))
        assertEquals("系统里的真实版本必须覆盖台账", "0.21.4", result.installedVersion)
    }

    @Test
    fun installedSameVersionKeepsInstance() {
        val original = app()
        val result = reconcileInstalledVersion(original, InstalledPackageState.Installed("0.21.0"))
        assertSame("一致时不做无意义的写库", original, result)
    }

    @Test
    fun installedWithoutReadableVersionKeepsLedger() {
        val original = app()
        assertSame(original, reconcileInstalledVersion(original, InstalledPackageState.Installed(null)))
        assertSame(original, reconcileInstalledVersion(original, InstalledPackageState.Installed("   ")))
    }

    @Test
    fun notInstalledClearsVersion() {
        val result = reconcileInstalledVersion(app(), InstalledPackageState.NotInstalled)
        assertEquals("本机没有这个包，就不能留着旧版本号让它显示「已是最新」", "", result.installedVersion)
    }

    @Test
    fun notInstalledWithEmptyVersionKeepsInstance() {
        val original = app(version = "")
        assertSame(original, reconcileInstalledVersion(original, InstalledPackageState.NotInstalled))
    }

    @Test
    fun unknownStateLeavesRecordUntouched() {
        val original = app()
        assertSame("包名未知时不能猜，更不能误报已卸载", original, reconcileInstalledVersion(original, null))
    }
}
