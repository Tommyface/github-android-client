/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.discover.domain

import com.gy.githubclient.feature.discover.domain.usecase.ReleaseWriteValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.3：Release 写参数的纯逻辑校验。 */
class ReleaseWriteValidatorTest {
    @Test
    fun validTagPasses() {
        assertTrue(ReleaseWriteValidator.validateTag("v1.2.3") is ReleaseWriteValidator.Result.Valid)
        assertTrue(ReleaseWriteValidator.validateTag("  v2  ") is ReleaseWriteValidator.Result.Valid)
    }

    @Test
    fun emptyTagFails() {
        val result = ReleaseWriteValidator.validateTag("   ")
        assertTrue(result is ReleaseWriteValidator.Result.Invalid)
        assertEquals(
            ReleaseWriteValidator.InvalidReason.TAG_EMPTY,
            (result as ReleaseWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun whitespaceInsideTagFails() {
        val result = ReleaseWriteValidator.validateTag("v1 2.3")
        assertTrue(result is ReleaseWriteValidator.Result.Invalid)
        assertEquals(
            ReleaseWriteValidator.InvalidReason.TAG_HAS_WHITESPACE,
            (result as ReleaseWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun tooLongTagFails() {
        val result = ReleaseWriteValidator.validateTag("v".repeat(ReleaseWriteValidator.TAG_MAX_LENGTH + 1))
        assertTrue(result is ReleaseWriteValidator.Result.Invalid)
        assertEquals(
            ReleaseWriteValidator.InvalidReason.TAG_TOO_LONG,
            (result as ReleaseWriteValidator.Result.Invalid).reason,
        )
    }
}
