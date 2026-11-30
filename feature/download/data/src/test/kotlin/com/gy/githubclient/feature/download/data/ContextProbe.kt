/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.download.data

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ContextProbe {
    @Test
    fun contextWrapperOverridesFilesDir() {
        val tmp = File(System.getProperty("java.io.tmpdir"), "probe-dir")
        val context =
            object : ContextWrapper(null) {
                override fun getFilesDir(): File = tmp
            }
        assertEquals(tmp, context.filesDir)
    }
}
