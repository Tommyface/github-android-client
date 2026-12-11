/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.data.manifest

import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallback
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallbackOutcome
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFailure
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFlowUrl
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * 只服务一次 GitHub 回调的极简 HTTP server。
 *
 * 不用 Ktor server / NanoHTTPD 的理由：这里只需要读一行请求行、回一段固定 HTML，
 * 引入一个 server 框架换来的只是几十 KB 的方法数和混淆成本。
 *
 * 只绑 `127.0.0.1`，不监听外部网卡，局域网内其他设备连不上。
 */
internal class LoopbackCallbackServer {
    private var server: ServerSocket? = null

    @Volatile
    private var cancelled = false

    /** 从候选端口里挑第一个能绑上的，返回实际端口；全部被占用返回 null。 */
    fun bind(candidates: List<Int>): Int? {
        candidates.forEach { port ->
            val socket =
                runCatching {
                    ServerSocket(port, BACKLOG, InetAddress.getByName(LOOPBACK))
                }.getOrNull()
            if (socket != null) {
                server = socket
                cancelled = false
                return port
            }
        }
        return null
    }

    /**
     * 阻塞等待回调（调用方负责放到 IO 线程）。
     *
     * `soTimeout` 设成 1 秒是为了能周期性检查截止时间与取消标志——`accept()` 本身不响应协程取消。
     */
    fun await(
        expectedState: String,
        timeoutMillis: Long,
    ): ManifestCallbackOutcome {
        val socket = server ?: return ManifestCallbackOutcome.Failed(ManifestFailure.PORT_UNAVAILABLE)
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!cancelled) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0L) return ManifestCallbackOutcome.Timeout
            socket.soTimeout = remaining.coerceAtMost(POLL_INTERVAL_MILLIS).toInt()
            val client =
                try {
                    socket.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: IOException) {
                    return if (cancelled) {
                        ManifestCallbackOutcome.Failed(ManifestFailure.CANCELLED)
                    } else {
                        ManifestCallbackOutcome.Failed(ManifestFailure.NETWORK)
                    }
                }
            val outcome = client.use { connection -> handle(connection, expectedState) }
            if (outcome != null) return outcome
        }
        return ManifestCallbackOutcome.Failed(ManifestFailure.CANCELLED)
    }

    fun close() {
        cancelled = true
        runCatching { server?.close() }
        server = null
    }

    /** 返回 null 表示这是一条与回调无关的请求（favicon、探测等），继续等。 */
    private fun handle(
        connection: Socket,
        expectedState: String,
    ): ManifestCallbackOutcome? {
        val reader = BufferedReader(InputStreamReader(connection.getInputStream(), Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return null
        val target = requestLine.split(' ').getOrNull(1) ?: return null
        if (!target.startsWith(ManifestFlowUrl.CALLBACK_PATH)) {
            respond(connection, HTTP_NOT_FOUND, NOT_FOUND_PAGE)
            return null
        }
        val query = parseQuery(target)
        if (query["error"] != null) {
            respond(connection, HTTP_OK, DENIED_PAGE)
            return ManifestCallbackOutcome.Failed(ManifestFailure.AUTHORIZATION_DENIED)
        }
        val code = query["code"]
        if (code.isNullOrEmpty()) {
            respond(connection, HTTP_BAD_REQUEST, BAD_REQUEST_PAGE)
            return null
        }
        val state = query["state"].orEmpty()
        if (state != expectedState) {
            respond(connection, HTTP_BAD_REQUEST, STATE_MISMATCH_PAGE)
            return ManifestCallbackOutcome.Failed(ManifestFailure.STATE_MISMATCH)
        }
        respond(connection, HTTP_OK, DONE_PAGE)
        return ManifestCallbackOutcome.Received(callback = ManifestCallback(code = code, state = state))
    }

    private fun respond(
        connection: Socket,
        status: Int,
        page: String,
    ) {
        runCatching {
            val payload = page.toByteArray(Charsets.UTF_8)
            val header =
                buildString {
                    append("HTTP/1.1 ").append(status).append(" OK\r\n")
                    append("Content-Type: text/html; charset=utf-8\r\n")
                    append("Content-Length: ").append(payload.size).append("\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
            connection.getOutputStream().apply {
                write(header.toByteArray(Charsets.UTF_8))
                write(payload)
                flush()
            }
        }
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val BACKLOG = 8
        const val POLL_INTERVAL_MILLIS = 1_000L
        const val HTTP_OK = 200
        const val HTTP_BAD_REQUEST = 400
        const val HTTP_NOT_FOUND = 404

        const val DONE_PAGE =
            "<!doctype html><meta charset=\"utf-8\"><title>完成</title>" +
                "<body style=\"font-family:sans-serif;padding:24px;line-height:1.6\">" +
                "<h2>授权已完成</h2><p>凭据已交给 GitHub 工作台，可以关掉这个页面回到应用。</p>"

        const val DENIED_PAGE =
            "<!doctype html><meta charset=\"utf-8\"><title>已取消</title>" +
                "<body style=\"font-family:sans-serif;padding:24px;line-height:1.6\">" +
                "<h2>已取消创建</h2><p>回到应用可以重试。</p>"

        const val STATE_MISMATCH_PAGE =
            "<!doctype html><meta charset=\"utf-8\"><title>校验失败</title>" +
                "<body style=\"font-family:sans-serif;padding:24px\"><h2>state 不匹配</h2>" +
                "<p>这次回调不是本机发起的，已忽略。</p>"

        const val BAD_REQUEST_PAGE =
            "<!doctype html><meta charset=\"utf-8\"><title>缺少 code</title>" +
                "<body style=\"font-family:sans-serif;padding:24px\"><h2>回调缺少 code</h2>"

        const val NOT_FOUND_PAGE =
            "<!doctype html><meta charset=\"utf-8\"><title>404</title>" +
                "<body style=\"font-family:sans-serif;padding:24px\"><h2>404</h2>"
    }
}

/**
 * 解析请求行里的 query。
 *
 * 不做 percent 解码：GitHub 回传的 `code` / `state` 都是十六进制串，
 * 而 `java.net.URLDecoder` 的 Charset 重载在 minSdk 24 上不可用。
 */
internal fun parseQuery(target: String): Map<String, String> {
    val raw = target.substringAfter('?', "")
    if (raw.isEmpty()) return emptyMap()
    return raw
        .split('&')
        .mapNotNull { pair ->
            val separator = pair.indexOf('=')
            if (separator <= 0) {
                null
            } else {
                pair.substring(0, separator) to pair.substring(separator + 1)
            }
        }.toMap()
}
