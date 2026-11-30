/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.platform.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 日志脱敏器：凭据打码、URL 凭据剥离、用户目录打码、幂等性。 */
class RedactorTest {
    @Test
    fun bearerTokenMaskedKeepingPrefix() {
        val out = Redactor.redact("Authorization: Bearer ghp_abcdefghij1234567890")
        assertTrue(out.startsWith("Authorization: Bearer "))
        assertFalse(out.contains("abcdefghij1234567890"))
        // ghp_ 前缀 + maskValue 保留前 4 位。
        assertTrue(out.contains("ghp_"))
    }

    @Test
    fun tokenKeyValueMasked() {
        assertFalse(Redactor.redact("token=ghp_abcdefghijklmnopqrst").contains("abcdefghijklmnopqrst"))
        assertFalse(Redactor.redact("access_token: gho_abcdefghijklmnopqrst").contains("abcdefghijklmnopqrst"))
        assertFalse(Redactor.redact("refresh_token=1234567890abcdef").contains("1234567890abcdef"))
    }

    @Test
    fun secretPasswordMasked() {
        val out = Redactor.redact("password: hunter2secret, pwd=abcdefgh, secret=xyz")
        assertFalse(out.contains("hunter2secret"))
        assertFalse(out.contains("abcdefgh"))
    }

    @Test
    fun githubTokenPatternsMasked() {
        val raw = "ghp_1234567890abcdef1234"
        val out = Redactor.redact("see $raw please")
        assertFalse(out.contains(raw))
        assertTrue(out.contains("ghp_"))

        val pat = "github_pat_1234567890abcdefghij"
        assertFalse(Redactor.redact("use github_pat_1234567890abcdefghij").contains(pat))
    }

    @Test
    fun urlCredentialsStripped() {
        assertEquals(
            "https://***:***@api.example.com/x",
            Redactor.redact("https://user:secret@api.example.com/x"),
        )
    }

    @Test
    fun userHomePathsMasked() {
        assertFalse(Redactor.redact("/home/alice/projects/x").contains("alice"))
        assertFalse(Redactor.redact("/Users/bob/file.txt").contains("bob"))
    }

    @Test
    fun shortValuesFullyMaskedAndIdempotent() {
        val once = Redactor.redact("short pwd=12345678")
        assertFalse(once.contains("12345678"))
        assertEquals(once, Redactor.redact(once))
        assertEquals("***", Redactor.maskValue("12345678"))
        val twice = Redactor.redact(once)
        assertEquals(once, twice)
        // 含 *** 的值原样返回。
        assertEquals("***", Redactor.maskValue("***"))
        assertEquals("abcd***ij", Redactor.maskValue("abcdefghij"))
        assertEquals("***", Redactor.maskValue("12345678"))
    }

    @Test
    fun normalTextUntouched() {
        assertEquals("GET /repos/o/r 200 in 32ms", Redactor.redact("GET /repos/o/r 200 in 32ms"))
    }
}
