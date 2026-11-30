/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.mirror

import com.gy.githubclient.core.data.network.MirrorRewriter
import com.gy.githubclient.core.domain.model.mirror.MirrorConfig
import com.gy.githubclient.core.domain.model.mirror.MirrorStatus
import com.gy.githubclient.core.domain.model.mirror.MirrorType
import com.gy.githubclient.core.domain.model.mirror.TrafficKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 镜像测速：目标推导、并发探测、失败剔除。 */
class MirrorLatencyProbeImplTest {
    private fun mirror(
        id: String,
        template: String?,
    ) = MirrorConfig(
        id = id,
        name = id,
        urlTemplate = template,
        type = MirrorType.COMMUNITY,
        status = MirrorStatus.UNKNOWN,
        latencyMs = null,
        lastCheckedAt = null,
        trafficKinds = setOf(TrafficKind.RELEASE_ASSET, TrafficKind.RAW_FILE),
    )

    @Test
    fun probeTargetsDerivesUrlFromTemplate() {
        val targets =
            probeTargets(
                listOf(
                    mirror("direct", null),
                    mirror("full", "https://ghfast.top/{url}"),
                    mirror("jsd", "https://fastly.jsdelivr.net/gh/{owner}/{repo}@{ref}/{path}"),
                ),
            )
        assertEquals(3, targets.size)
        assertEquals(
            "direct" to MirrorRewriter.mirrorProbeUrl(null),
            targets.first(),
        )
        assertTrue(targets[1].second.contains("ghfast.top"))
    }

    @Test
    fun probeMeasuresSuccessAndSkipsFailures() =
        runTest {
            val client =
                HttpClient(
                    MockEngine { request ->
                        // jsdelivr 探测路径包含 Hello-World；其它一律 500。
                        if (request.url.host.contains("fastly")) {
                            respond("ok", HttpStatusCode.OK, headersOf())
                        } else {
                            respondError(HttpStatusCode.InternalServerError)
                        }
                    },
                )
            val result =
                MirrorLatencyProbeImpl(client).probe(
                    listOf(
                        mirror("fastly", "https://fastly.jsdelivr.net/gh/{owner}/{repo}@{ref}/{path}"),
                        mirror("bad", "https://ghfast.top/{url}"),
                    ),
                )
            assertTrue(result.containsKey("fastly"))
            assertTrue(result["fastly"]!! > 0)
            assertTrue(!result.containsKey("bad"))
        }

    @Test
    fun probeWithoutTemplatesStillProbesFallbackUrl() =
        runTest {
            val client = HttpClient(MockEngine { respond("x") })
            val result = MirrorLatencyProbeImpl(client).probe(listOf(mirror("direct", null)))
            // template=null 时回退到内置探测 URL，direct 也可测。
            assertTrue(result.containsKey("direct"))
            assertTrue(MirrorLatencyProbeImpl(client).probe(emptyList()).isEmpty())
        }
}
