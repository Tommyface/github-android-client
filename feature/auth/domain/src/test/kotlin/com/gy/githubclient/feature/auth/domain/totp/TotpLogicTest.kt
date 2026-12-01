/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RFC 6238 TOTP 纯逻辑测试：附录 B 测试向量（HMAC-SHA1）。 */
class TotpGeneratorTest {
    // RFC 6238 附录 B：ASCII secret "12345678901234567890"（20 字节），8 位向量截取前 6 位。
    private val secret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    private fun millis(seconds: Long) = seconds * 1000L

    @Test
    fun rfc6238AppendixBVectors() {
        val cases =
            listOf(
                59L to "287082",
                1111111109L to "081804",
                1111111111L to "050471",
                1234567890L to "005924",
                2000000000L to "279037",
                20000000000L to "353130",
            )
        for ((time, expected) in cases) {
            assertEquals("t=$time", expected, TotpGenerator.codeAt(secret, millis(time)))
        }
    }

    @Test
    fun codeIsSixDigitsLeftPadded() {
        val code = TotpGenerator.codeAt(secret, millis(1234567890))
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
    }

    @Test
    fun verifyAcceptsCurrentWindow() {
        val t = millis(59L)
        assertEquals("287082", TotpGenerator.codeAt(secret, t))
        assertTrue(TotpGenerator.verify(secret, "287082", t))
    }

    @Test
    fun verifyAcceptsPlusMinusOneWindow() {
        val t = millis(1111111109L)
        // 当前窗口码
        assertTrue(TotpGenerator.verify(secret, TotpGenerator.codeAt(secret, t), t))
        // 前一窗口（时钟慢 30s）与后一窗口（时钟快 30s）
        assertTrue(TotpGenerator.verify(secret, TotpGenerator.codeAt(secret, t - 30_000L), t))
        assertTrue(TotpGenerator.verify(secret, TotpGenerator.codeAt(secret, t + 30_000L), t))
        // ±2 窗口超出容错范围
        assertFalse(TotpGenerator.verify(secret, TotpGenerator.codeAt(secret, t - 60_000L), t))
        assertFalse(TotpGenerator.verify(secret, TotpGenerator.codeAt(secret, t + 60_000L), t))
    }

    @Test
    fun verifyRejectsNonNumericOrWrongLength() {
        val t = millis(59L)
        assertFalse(TotpGenerator.verify(secret, "28708", t))
        assertFalse(TotpGenerator.verify(secret, "2870821", t))
        assertFalse(TotpGenerator.verify(secret, "28708a", t))
        assertFalse(TotpGenerator.verify(secret, "", t))
    }

    @Test
    fun verifyIsWhitespaceTolerant() {
        assertTrue(TotpGenerator.verify(secret, " 287082 ", millis(59L)))
    }

    @Test
    fun base32RoundTrip() {
        val bytes = "12345678901234567890".toByteArray(Charsets.US_ASCII)
        val encoded = Base32.encode(bytes)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", encoded)
        assertTrue(Base32.decode(encoded)!!.contentEquals(bytes))
    }

    @Test
    fun base32DecodeIsTolerantToSpacingCaseAndPadding() {
        val expected = "12345678901234567890".toByteArray(Charsets.US_ASCII)
        val sloppy = "gezd gnbv gy3t qojq gezd gnbv gy3t qojq======"
        assertTrue(Base32.decode(sloppy)!!.contentEquals(expected))
        assertNull(Base32.decode(""))
        assertNull(Base32.decode("!!!!"))
    }
}

/** secret 解析（otpauth:// URI 与裸 Base32 两条输入路）测试。 */
class TotpSecretParserTest {
    @Test
    fun parsesOtpauthUri() {
        val uri = "otpauth://totp/GitHub:gy?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&digits=6&period=30&algorithm=SHA1"
        val parsed = TotpSecretParser.parse(uri)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.digits)
        assertEquals(30, parsed.periodSeconds)
        assertEquals(10, parsed.secretBytes.size)
        assertEquals("JBSWY3DPEHPK3PXP", parsed.base32)
    }

    @Test
    fun parsesBareSecretWithNoise() {
        val parsed = TotpSecretParser.parse(" jbsw-y3dp ehpk 3pxp ")
        assertNotNull(parsed)
        assertEquals(10, parsed!!.secretBytes.size)
    }

    @Test
    fun rejectsGarbageAndTooShortSecrets() {
        assertNull(TotpSecretParser.parse(""))
        assertNull(TotpSecretParser.parse("   "))
        assertNull(TotpSecretParser.parse("otpauth://totp/x?issuer=GitHub"))
        assertNull(TotpSecretParser.parse("otpauth://totp/x?secret=AAAA")) // 太短
        assertNull(TotpSecretParser.parse("1234")) // 非纯 Base32 后太短
        assertNull(TotpSecretParser.parse("!!!!-!!!!"))
    }

    @Test
    fun rejectsUnsupportedAlgorithmsAndParams() {
        assertNull(
            TotpSecretParser.parse(
                "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&algorithm=SHA256",
            ),
        )
        assertNull(
            TotpSecretParser.parse(
                "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&period=0",
            ),
        )
    }

    @Test
    fun parsedSecretProducesValidCodes() {
        val secret = TotpSecretParser.parse("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")!!
        val fromBytes = "12345678901234567890".toByteArray(Charsets.US_ASCII)
        assertEquals(TotpGenerator.codeAt(fromBytes, 59_000L), TotpGenerator.codeAt(secret.secretBytes, 59_000L))
    }
}

/** 验证失败次数限制测试。 */
class TotpAttemptGuardTest {
    private val empty = TotpAttemptState()

    @Test
    fun locksAfterMaxAttempts() {
        var state = empty
        repeat(TotpAttemptGuard.MAX_ATTEMPTS - 1) { state = TotpAttemptGuard.onFailure(state, 0L) }
        assertFalse(TotpAttemptGuard.isLocked(state, 0L))
        state = TotpAttemptGuard.onFailure(state, 0L)
        assertTrue(TotpAttemptGuard.isLocked(state, 0L))
        assertTrue(TotpAttemptGuard.isLocked(state, TotpAttemptGuard.LOCK_MILLIS - 1))
        // 锁定窗口过后解锁
        assertFalse(TotpAttemptGuard.isLocked(state, TotpAttemptGuard.LOCK_MILLIS))
    }

    @Test
    fun successResetsCounterAndLock() {
        var state = TotpAttemptGuard.onFailure(TotpAttemptGuard.onFailure(empty, 0L), 0L)
        state = TotpAttemptGuard.onSuccess(state)
        assertEquals(0, state.consecutiveFailures)
        assertEquals(0L, state.lockedUntilMillis)
    }

    @Test
    fun lockWindowStartsFreshAfterExpiry() {
        var state = empty
        repeat(TotpAttemptGuard.MAX_ATTEMPTS) { state = TotpAttemptGuard.onFailure(state, 0L) }
        // 锁定期满后计数已清零，需要重新累计
        assertEquals(0, state.consecutiveFailures)
    }
}
