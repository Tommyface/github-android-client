/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.domain.manifest

/**
 * Manifest Flow 的地址拼装。
 *
 * GitHub 只接受 **form POST** 到 `settings/apps/new`，浏览器里没法从一个 Android Intent 直接发 POST，
 * 所以在 GitHub Pages 上放了一个静态页 `launch.html`：它把 fragment 里的 manifest 填进隐藏表单再自动提交。
 * 创建完成后 GitHub 跳回 `http://127.0.0.1:<port>/cb`，由 App 内的回环 server 接住 code。
 */
object ManifestFlowUrl {
    /** GitHub Pages 上的静态中转页（公开仓库的 gh-pages 分支）。 */
    const val LAUNCH_PAGE = "https://tommyface.github.io/github-android-client/launch.html"

    /** 回环回调路径，必须与 manifest 里的 redirect_url 路径一致。 */
    const val CALLBACK_PATH = "/cb"

    /** 首选端口按常用度排序；被占用就顺延，实际端口会写进 manifest。 */
    val PORT_CANDIDATES: List<Int> = listOf(8747, 8748, 8749, 8750)

    fun callbackUrl(port: Int): String = "http://127.0.0.1:$port$CALLBACK_PATH"

    /** App 主页：manifest 的 `url` 是必填项，指向同一个静态站即可。 */
    fun homepageUrl(): String = LAUNCH_PAGE.substringBefore("launch.html")

    /**
     * 打开浏览器的入口地址。
     *
     * manifest 走 fragment（`#` 之后不会被发到服务器，也不进 Referer），
     * 先做 base64url 再放进去，避免 JSON 里的 `&`、`#` 把 URL 截断。
     */
    fun launchUrl(
        state: String,
        manifest: AppManifest,
    ): String {
        val encoded = base64Url(manifest.toJson().encodeToByteArray())
        return "$LAUNCH_PAGE#state=$state&manifest=$encoded"
    }

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /**
     * 手写 base64url（无填充）：`java.util.Base64` 要 API 26，`android.util.Base64` 又不能在域层用，
     * minSdk 24 下只能在纯 Kotlin 里实现这十几行。
     */
    fun base64Url(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var index = 0
        while (index + 2 < bytes.size) {
            val chunk =
                ((bytes[index].toInt() and 0xFF) shl 16) or
                    ((bytes[index + 1].toInt() and 0xFF) shl 8) or
                    (bytes[index + 2].toInt() and 0xFF)
            out.append(ALPHABET[(chunk ushr 18) and 0x3F])
            out.append(ALPHABET[(chunk ushr 12) and 0x3F])
            out.append(ALPHABET[(chunk ushr 6) and 0x3F])
            out.append(ALPHABET[chunk and 0x3F])
            index += 3
        }
        when (bytes.size - index) {
            1 -> {
                val chunk = (bytes[index].toInt() and 0xFF) shl 16
                out.append(ALPHABET[(chunk ushr 18) and 0x3F])
                out.append(ALPHABET[(chunk ushr 12) and 0x3F])
            }
            2 -> {
                val chunk =
                    ((bytes[index].toInt() and 0xFF) shl 16) or
                        ((bytes[index + 1].toInt() and 0xFF) shl 8)
                out.append(ALPHABET[(chunk ushr 18) and 0x3F])
                out.append(ALPHABET[(chunk ushr 12) and 0x3F])
                out.append(ALPHABET[(chunk ushr 6) and 0x3F])
            }
        }
        return out.toString()
    }
}
