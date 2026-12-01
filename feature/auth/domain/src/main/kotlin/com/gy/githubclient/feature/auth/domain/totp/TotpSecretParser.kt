/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.totp

/** 解析结果：标准化后的 Base32 secret 与可选参数。 */
data class TotpSecret(
    val secretBytes: ByteArray,
    val base32: String,
    val digits: Int = TotpGenerator.DEFAULT_DIGITS,
    val periodSeconds: Int = TotpGenerator.DEFAULT_PERIOD_SECONDS,
) {
    override fun equals(other: Any?): Boolean =
        other is TotpSecret && other.base32 == base32

    override fun hashCode(): Int = base32.hashCode()
}

/**
 * TOTP secret 输入解析（扫码得到 otpauth:// URI 或用户手抄裸 secret，两条路共用）。
 *
 * 接受：
 * - otpauth://totp/label?secret=XXXX&digits=6&period=30&algorithm=SHA1
 * - 裸 Base32 secret（如 JBSWY3DPEHPK3PXP）
 * 返回 null 表示输入无法识别，由调用方给出错误提示。
 */
object TotpSecretParser {
    private const val OTPAUTH_SCHEME = "otpauth://"
    private const val MAX_SECRET_LENGTH = 256

    fun parse(raw: String): TotpSecret? {
        val input = raw.trim()
        if (input.isEmpty()) return null
        return if (input.startsWith(OTPAUTH_SCHEME, ignoreCase = true)) {
            parseUri(input)
        } else {
            parseBareSecret(input)
        }
    }

    private fun parseBareSecret(raw: String): TotpSecret? {
        if (raw.length > MAX_SECRET_LENGTH) return null
        val bytes = Base32.decode(raw) ?: return null
        // 太短的熵不足以构成有效 TOTP 密钥（RFC 建议 ≥ 160 bit），
        // 但为兼容个别服务端缩短的 secret，放宽到 ≥ 10 字节。
        if (bytes.size < 10) return null
        return TotpSecret(bytes, Base32.encode(bytes))
    }

    private fun parseUri(uri: String): TotpSecret? {
        val queryStart = uri.indexOf('?')
        if (queryStart < 0) return null
        val params =
            uri
                .substring(queryStart + 1)
                .split('&')
                .mapNotNull {
                    val idx = it.indexOf('=')
                    if (idx <= 0) return@mapNotNull null
                    val key = it.substring(0, idx).lowercase()
                    val value = it.substring(idx + 1)
                    key to value
                }.toMap()
        val secretParam = params["secret"] ?: return null
        val bytes = Base32.decode(secretParam) ?: return null
        if (bytes.size < 10) return null
        val digits = params["digits"]?.toIntOrNull() ?: TotpGenerator.DEFAULT_DIGITS
        val period = params["period"]?.toIntOrNull() ?: TotpGenerator.DEFAULT_PERIOD_SECONDS
        // 仅支持本实现覆盖的组合：HMAC-SHA1 / 6-8 位 / 合理周期；其余一律拒绝。
        val algorithmOk = (params["algorithm"] ?: "SHA1").uppercase() == "SHA1"
        if (!algorithmOk || digits !in 6..8 || period <= 0) return null
        return TotpSecret(bytes, Base32.encode(bytes), digits, period)
    }
}
