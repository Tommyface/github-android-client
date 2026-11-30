/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 回归：Device Flow 网络异常语义分类映射（原 v0.5.2 文案中文化，现迁移为语义枚举 + 资源文案）。 */
class FriendlyDeviceFlowErrorTest {
    @Test
    fun timeoutMapsToSemanticKind() {
        val raw =
            "Socket timeout has expired [url=https://github.com/login/device/code, " +
                "socket_timeout=unknown] ms"
        assertEquals(DeviceFlowNetworkKind.TIMEOUT, classifyDeviceFlowError(raw))
    }

    @Test
    fun dnsFailureMapsToSemanticKind() {
        val text = classifyDeviceFlowError("Unable to resolve host \"github.com\": No address associated")
        assertEquals(DeviceFlowNetworkKind.DNS, text)
    }

    @Test
    fun connectionResetMapsToSemanticKind() {
        val text = classifyDeviceFlowError("unexpected end of stream on https://github.com")
        assertEquals(DeviceFlowNetworkKind.CONNECTION_RESET, text)
    }

    @Test
    fun unknownErrorPassesThroughUnchanged() {
        val raw = "[-3] some opaque failure"
        assertNull(classifyDeviceFlowError(raw))
    }
}
