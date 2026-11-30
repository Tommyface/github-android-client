/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain

import com.gy.githubclient.feature.repo.domain.usecase.IssueWriteValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.1：Issue 写操作的纯逻辑校验。 */
class IssueWriteValidatorTest {
    @Test
    fun titleMustNotBeBlank() {
        val result = IssueWriteValidator.validateTitle("   ")
        assertTrue(result is IssueWriteValidator.Result.Invalid)
        assertEquals(
            IssueWriteValidator.InvalidReason.TITLE_EMPTY,
            (result as IssueWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun titleMustNotExceedMaxLength() {
        val result = IssueWriteValidator.validateTitle("x".repeat(IssueWriteValidator.TITLE_MAX_LENGTH + 1))
        assertTrue(result is IssueWriteValidator.Result.Invalid)
        assertEquals(
            IssueWriteValidator.InvalidReason.TITLE_TOO_LONG,
            (result as IssueWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun titleIsTrimmedBeforeValidation() {
        val result = IssueWriteValidator.validateTitle("  Bug: crash  ")
        assertTrue(result is IssueWriteValidator.Result.Valid)
    }

    @Test
    fun commentMustNotBeBlank() {
        val result = IssueWriteValidator.validateComment("")
        assertTrue(result is IssueWriteValidator.Result.Invalid)
        assertEquals(
            IssueWriteValidator.InvalidReason.COMMENT_EMPTY,
            (result as IssueWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun commentMustNotExceedMaxLength() {
        val result = IssueWriteValidator.validateComment("y".repeat(IssueWriteValidator.COMMENT_MAX_LENGTH + 1))
        assertTrue(result is IssueWriteValidator.Result.Invalid)
        assertEquals(
            IssueWriteValidator.InvalidReason.COMMENT_TOO_LONG,
            (result as IssueWriteValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun validCommentPasses() {
        assertTrue(IssueWriteValidator.validateComment("looks good") is IssueWriteValidator.Result.Valid)
    }
}
