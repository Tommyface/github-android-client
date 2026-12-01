/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.totp

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * RFC 6238 TOTP 纯逻辑实现（HMAC-SHA1 / 6 位 / 30 秒窗口）。
 *
 * 不依赖任何 Android 框架与第三方库，可在 JVM 单测中直接验证。
 * 密钥以字节传入；Base32 编解码见 [Base32]，secret 解析见 [TotpSecretParser]。
 */
object TotpGenerator {
    const val DEFAULT_PERIOD_SECONDS = 30
    const val DEFAULT_DIGITS = 6
    const val DEFAULT_WINDOW = 1

    private const val HMAC_SHA1 = "HmacSHA1"
    private const val MILLIS_PER_SECOND = 1000L
    private const val POW10_LIMIT = 10

    /** RFC 4226 附录 D 的动态截断：取最后一个字节的低 4 位做偏移，拼 31 位整数。 */
    internal fun dynamicTruncate(hmac: ByteArray, digits: Int): Int {
        val offset = hmac[hmac.size - 1].toInt() and 0x0F
        var binary =
            ((hmac[offset].toInt() and 0x7F) shl 24) or
                ((hmac[offset + 1].toInt() and 0xFF) shl 16) or
                ((hmac[offset + 2].toInt() and 0xFF) shl 8) or
                (hmac[offset + 3].toInt() and 0xFF)
        var mod = 1
        repeat(digits) {
            if (mod < Int.MAX_VALUE / POW10_LIMIT) mod *= POW10_LIMIT
        }
        binary %= mod
        return binary
    }

    /**
     * 计算 [timeMillis] 对应的 TOTP 码（左补零到固定位数）。
     * RFC 6238 的计数器为毫秒时间戳整除 [periodSeconds] 后得到的秒级步数。
     */
    fun codeAt(
        secret: ByteArray,
        timeMillis: Long,
        periodSeconds: Int = DEFAULT_PERIOD_SECONDS,
        digits: Int = DEFAULT_DIGITS,
    ): String {
        require(secret.isNotEmpty()) { "TOTP secret must not be empty" }
        require(periodSeconds > 0) { "TOTP period must be positive" }
        require(digits in 6..8) { "TOTP digits must be 6..8" }
        val counter = timeMillis / MILLIS_PER_SECOND / periodSeconds
        val message = ByteArray(8)
        var value = counter
        for (i in 7 downTo 0) {
            message[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        val mac = Mac.getInstance(HMAC_SHA1)
        mac.init(SecretKeySpec(secret, HMAC_SHA1))
        val hmac = mac.doFinal(message)
        return dynamicTruncate(hmac, digits).toString().padStart(digits, '0')
    }

    /**
     * 校验用户输入：允许 ±[window] 个时间步的时钟漂移容错（默认 ±1，即前后各 30 秒）。
     * 采用常量时间比较，避免逐字符短路造成的时序侧信道。
     *
     * RFC 6238 验证签名天然携带 secret/code/time + 三个协议参数（窗口/周期/位数），
     * 调用方全部走默认值；拆参数对象反而增加无谓间接层，故按规范签名保留并豁免。
     */
    @Suppress("LongParameterList")
    fun verify(
        secret: ByteArray,
        code: String,
        timeMillis: Long,
        window: Int = DEFAULT_WINDOW,
        periodSeconds: Int = DEFAULT_PERIOD_SECONDS,
        digits: Int = DEFAULT_DIGITS,
    ): Boolean {
        val trimmed = code.trim()
        if (trimmed.length != digits || trimmed.any { !it.isDigit() }) return false
        for (drift in -window..window) {
            val candidate =
                codeAt(secret, timeMillis + drift * periodSeconds * MILLIS_PER_SECOND, periodSeconds, digits)
            if (constantTimeEquals(candidate, trimmed)) return true
        }
        return false
    }

    private fun constantTimeEquals(
        a: String,
        b: String,
    ): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}
