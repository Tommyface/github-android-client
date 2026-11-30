/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.core.data.download

import com.gy.githubclient.core.domain.model.installation.DownloadProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** 断点续传命名/元数据/续传决策等纯逻辑（v0.11 M9 断点续传）。 */
class PartialDownloadTest {
    // ---------- PartialNaming ----------

    @Test
    fun namingProducesPartAndMeta() {
        assertEquals("app.apk.part", PartialNaming.part("app.apk"))
        assertEquals("app.apk.part.meta", PartialNaming.meta("app.apk"))
    }

    @Test
    fun partFileClassification() {
        assertTrue(PartialNaming.isPartFile("app.apk.part"))
        assertTrue(PartialNaming.isPartFile("app.apk.part-UxY2z1ab"))
        assertFalse(PartialNaming.isPartFile("app.apk"))
        assertFalse(PartialNaming.isPartFile("app.apk.part.meta"))
    }

    @Test
    fun metaFileClassification() {
        assertTrue(PartialNaming.isMetaFile("app.apk.part.meta"))
        assertFalse(PartialNaming.isMetaFile("app.apk.part"))
    }

    @Test
    fun legacyPartDetection() {
        assertTrue(PartialNaming.isLegacyPartFile("x.part-Abc1234-"))
        assertFalse(PartialNaming.isLegacyPartFile("x.part"))
        assertFalse(PartialNaming.isLegacyPartFile("x.part.meta"))
        assertFalse(PartialNaming.isLegacyPartFile("x"))
    }

    @Test
    fun assetNameOfPartStripsSuffix() {
        assertEquals("app.apk", PartialNaming.assetNameOfPart("app.apk.part"))
        assertEquals("app.apk", PartialNaming.assetNameOfPart("app.apk.part-UxY2z1ab"))
        assertNull(PartialNaming.assetNameOfPart("app.apk"))
        assertNull(PartialNaming.assetNameOfPart("app.apk.part.meta"))
    }

    @Test
    fun assetNameOfMeta() {
        assertEquals("app.apk", PartialNaming.assetNameOfMeta("app.apk.part.meta"))
        assertNull(PartialNaming.assetNameOfMeta("app.apk.part"))
    }

    // ---------- PartialIdentity ----------

    @Test
    fun identitySerializeParseRoundTrip() {
        val id = PartialIdentity(assetId = 42L, digest = "sha256:abc", size = 1024L)
        val parsed = PartialIdentity.parse(id.serialize())
        assertEquals(id, parsed)
    }

    @Test
    fun identityParseToleratesWhitespaceAndMissingDigest() {
        val parsed = PartialIdentity.parse("  assetId = 7 \n digest=\n size = 100 \nnoise\n")
        assertEquals(PartialIdentity(7L, null, 100L), parsed)
    }

    @Test
    fun identityParseRejectsMissingRequiredFields() {
        assertNull(PartialIdentity.parse("size=10\n"))
        assertNull(PartialIdentity.parse("assetId=abc\nsize=10\n"))
        assertNull(PartialIdentity.parse("assetId=1\nsize=notanumber\n"))
        assertNull(PartialIdentity.parse(""))
    }

    // ---------- PartialOwnership ----------

    private fun id(assetId: Long = 1L, digest: String? = null, size: Long = 10L) =
        PartialIdentity(assetId, digest, size)

    @Test
    fun reuseRequiresExistingNonEmptyPart() {
        assertEquals(PartialReuse.DISCARD, PartialOwnership.decideReuse(false, 0L, id(), id()))
        assertEquals(PartialReuse.DISCARD, PartialOwnership.decideReuse(true, 0L, id(), id()))
        assertEquals(PartialReuse.DISCARD, PartialOwnership.decideReuse(true, -1L, id(), id()))
    }

    @Test
    fun reuseRequiresMeta() {
        assertEquals(PartialReuse.DISCARD, PartialOwnership.decideReuse(true, 10L, null, id()))
    }

    @Test
    fun digestMismatchDiscards() {
        assertEquals(
            PartialReuse.REUSE,
            PartialOwnership.decideReuse(true, 10L, id(digest = "a"), id(digest = "a")),
        )
        assertEquals(
            PartialReuse.DISCARD,
            PartialOwnership.decideReuse(true, 10L, id(digest = "a"), id(digest = "b")),
        )
    }

    @Test
    fun assetIdFallbackOnlyWhenBothPositive() {
        assertEquals(
            PartialReuse.REUSE,
            PartialOwnership.decideReuse(true, 10L, id(assetId = 3), id(assetId = 3)),
        )
        assertEquals(
            PartialReuse.DISCARD,
            PartialOwnership.decideReuse(true, 10L, id(assetId = 3), id(assetId = 4)),
        )
        // assetId 缺失（0）时回退到 size 比较。
        assertEquals(
            PartialReuse.REUSE,
            PartialOwnership.decideReuse(true, 10L, id(assetId = 0, size = 9), id(assetId = 0, size = 9)),
        )
        assertEquals(
            PartialReuse.DISCARD,
            PartialOwnership.decideReuse(true, 10L, id(assetId = 0, size = 9), id(assetId = 0, size = 8)),
        )
    }

    @Test
    fun assetIdentityOverloadNullDiscards() {
        assertEquals(
            PartialReuse.DISCARD,
            PartialOwnership.decideReuse(true, 10L, id(), null),
        )
        assertEquals(
            PartialReuse.REUSE,
            PartialOwnership.decideReuse(
                true,
                10L,
                id(assetId = 5),
                com.gy.githubclient.core.domain.network
                    .AssetIdentity(assetId = 5, digest = null, size = 10L),
            ),
        )
    }

    // ---------- ContentRange / RangeRequest ----------

    @Test
    fun contentRangeParsing() {
        assertEquals(ContentRange(start = 100L, total = 500L), ContentRange.parse("bytes 100-199/500"))
        assertEquals(ContentRange(start = null, total = 500L), ContentRange.parse("bytes */500"))
        assertNull(ContentRange.parse(null))
        assertNull(ContentRange.parse(""))
        assertNull(ContentRange.parse("not-bytes 1-2/3"))
        assertNull(ContentRange.parse("bytes "))
        assertNull(ContentRange.parse("bytes */abc"))
    }

    @Test
    fun rangeHeaderOnlyForPositivePart() {
        assertEquals("bytes=100-", RangeRequest.headerValue(100L))
        assertNull(RangeRequest.headerValue(0L))
        assertNull(RangeRequest.headerValue(-5L))
    }

    @Test
    fun rangeDecisions() {
        assertEquals(RangeDecision.APPEND, RangeRequest.decide(206, 100L, ContentRange(100L, 500L)))
        assertEquals(RangeDecision.RESTART, RangeRequest.decide(206, 100L, ContentRange(50L, 500L)))
        assertEquals(RangeDecision.RESTART, RangeRequest.decide(206, 100L, null))
        assertEquals(RangeDecision.RESTART, RangeRequest.decide(416, 100L, null))
        assertEquals(RangeDecision.TRUNCATE_REWRITE, RangeRequest.decide(200, 100L, null))
        assertEquals(RangeDecision.APPEND, RangeRequest.decide(200, 0L, null))
        assertEquals(RangeDecision.UNEXPECTED, RangeRequest.decide(500, 0L, null))
    }

    // ---------- OrphanPolicy / PartialDisposal / PartialRetry / FinishedFileReuse ----------

    @Test
    fun orphanClassification() {
        assertEquals(OrphanVerdict.KEEP, OrphanPolicy.classify(false, false, false))
        assertEquals(OrphanVerdict.KEEP, OrphanPolicy.classify(true, true, true))
        assertEquals(OrphanVerdict.KEEP, OrphanPolicy.classify(false, true, true))
        assertEquals(OrphanVerdict.DROP_PART_ONLY, OrphanPolicy.classify(true, false, false))
        assertEquals(OrphanVerdict.DROP_META_ONLY, OrphanPolicy.classify(false, true, false))
        assertEquals(OrphanVerdict.KEEP, OrphanPolicy.classify(true, true, false))
    }

    @Test
    fun disposalRules() {
        assertTrue(PartialDisposal.shouldDiscardPartial(null, explicitDiscard = true))
        assertFalse(PartialDisposal.shouldDiscardPartial(null, explicitDiscard = false))
        assertTrue(PartialDisposal.shouldDiscardPartial(404, explicitDiscard = false))
        assertTrue(PartialDisposal.shouldDiscardPartial(410, explicitDiscard = false))
        assertFalse(PartialDisposal.shouldDiscardPartial(500, explicitDiscard = false))
        assertFalse(PartialDisposal.shouldDiscardPartial(200, explicitDiscard = false))
    }

    @Test
    fun retryAttemptsAndBackoff() {
        assertTrue(PartialRetry.hasAttemptsLeft(0))
        assertTrue(PartialRetry.hasAttemptsLeft(2))
        assertFalse(PartialRetry.hasAttemptsLeft(3))
        assertEquals(1_000L, PartialRetry.backoffMillis(0))
        assertEquals(4_000L, PartialRetry.backoffMillis(1))
        assertEquals(16_000L, PartialRetry.backoffMillis(2))
        assertEquals(1_000L, PartialRetry.backoffMillis(-1))
        assertEquals(16_000L, PartialRetry.backoffMillis(99))
    }

    @Test
    fun finishedFileReuseDigestRules() {
        assertNull(FinishedFileReuse.digestToVerify(destinationExists = false, 100L, "d", 100L))
        assertNull(FinishedFileReuse.digestToVerify(destinationExists = true, 100L, null, 100L))
        assertNull(FinishedFileReuse.digestToVerify(destinationExists = true, 100L, "  ", 100L))
        assertNull(FinishedFileReuse.digestToVerify(destinationExists = true, 99L, "d", 100L))
        assertEquals("d", FinishedFileReuse.digestToVerify(destinationExists = true, 100L, "d", 100L))
        // expectedSize 未知（<=0）时不校验长度。
        assertEquals("d", FinishedFileReuse.digestToVerify(destinationExists = true, 99L, "d", 0L))
    }

    // ---------- ProgressThrottle ----------

    @Test
    fun throttleSupressesSamePercentWithinInterval() {
        val time = TestTimeSource()
        val throttle = ProgressThrottle(minInterval = 100.milliseconds, timeSource = time)
        val p = DownloadProgress(bytesDownloaded = 1, totalBytes = 10, percent = 10)

        assertTrue(throttle.shouldEmit(p))
        assertFalse(throttle.shouldEmit(p.copy(bytesDownloaded = 2))) // 同百分比且未到间隔 → 抑制
        assertFalse(throttle.shouldEmit(p.copy(bytesDownloaded = 3)))
        time += 150.milliseconds
        assertTrue(throttle.shouldEmit(p.copy(bytesDownloaded = 4))) // 间隔到了 → 放行
    }

    @Test
    fun throttleEmitsOnPercentChange() {
        val throttle = ProgressThrottle(minInterval = 10_000.milliseconds)
        val p = DownloadProgress(bytesDownloaded = 1, totalBytes = 10, percent = 10)
        assertTrue(throttle.shouldEmit(p))
        assertTrue(throttle.shouldEmit(p.copy(percent = 20)))
    }
}
