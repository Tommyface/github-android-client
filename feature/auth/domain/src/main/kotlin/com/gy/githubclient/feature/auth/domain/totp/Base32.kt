/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.domain.totp

/**
 * RFC 4648 Base32 编解码（TOTP secret 的标准载体，纯 Kotlin）。
 *
 * 解码宽容处理：忽略空格、连字符、小写与末尾 padding，方便用户手动誊抄 secret。
 */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decode(input: String): ByteArray? {
        val cleaned =
            input
                .uppercase()
                .filter { it in ALPHABET }
        if (cleaned.isEmpty()) return null
        val output = ByteArray(cleaned.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (ch in cleaned) {
            buffer = (buffer shl 5) or ALPHABET.indexOf(ch)
            bits += 5
            if (bits >= 8) {
                output[index++] = ((buffer ushr (bits - 8)) and 0xFF).toByte()
                bits -= 8
            }
        }
        return output
    }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer ushr (bits - 5)) and 0x1F])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        return sb.toString()
    }
}
