/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.domain

import com.gy.githubclient.feature.repo.domain.usecase.PullRequestMergeValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2：PR 合并参数的纯逻辑校验。 */
class PullRequestMergeValidatorTest {
    @Test
    fun validInputPasses() {
        val result = PullRequestMergeValidator.validate("o", "r", 7)
        assertTrue(result is PullRequestMergeValidator.Result.Valid)
    }

    @Test
    fun blankOwnerOrNameFails() {
        assertTrue(PullRequestMergeValidator.validate("", "r", 7) is PullRequestMergeValidator.Result.Invalid)
        assertTrue(PullRequestMergeValidator.validate("o", "  ", 7) is PullRequestMergeValidator.Result.Invalid)
    }

    @Test
    fun nonPositiveNumberFails() {
        val result = PullRequestMergeValidator.validate("o", "r", 0)
        assertTrue(result is PullRequestMergeValidator.Result.Invalid)
        assertEquals(
            PullRequestMergeValidator.InvalidReason.NUMBER_INVALID,
            (result as PullRequestMergeValidator.Result.Invalid).reason,
        )
    }

    @Test
    fun supportedMethodsCoverAllMergeWays() {
        assertEquals(listOf("merge", "squash", "rebase"), PullRequestMergeValidator.SUPPORTED_METHODS.map { it.apiValue })
    }
}
