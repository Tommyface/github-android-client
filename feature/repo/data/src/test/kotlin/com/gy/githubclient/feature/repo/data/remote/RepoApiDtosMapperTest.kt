/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.repo.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Actions / Commits / Tree / Contributors / Labels / Milestones / Forks / Checks DTO 映射。 */
class RepoApiDtosMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    // ---------- Actions ----------

    @Test
    fun workflowRunDtoDecodesAndMaps() {
        val runs =
            json.decodeFromString<WorkflowRunsResponseDto>(
                """
                {"total_count":2,"workflow_runs":[
                  {"id":1,"name":"CI","event":"push","status":"completed","conclusion":"success",
                   "head_branch":"main","head_sha":"abc","run_number":7,"html_url":"https://u",
                   "created_at":"2026-01-01","updated_at":"2026-01-02"},
                  {"id":2,"name":"Nightly","event":"schedule","status":"in_progress","head_branch":"dev","head_sha":"def","run_number":8,"html_url":"https://v"}]}
                """.trimIndent(),
            )
        assertEquals(2, runs.totalCount)
        assertEquals(
            "success",
            runs.workflowRuns
                .first()
                .toDomain()
                .conclusion,
        )
        assertNull(
            runs.workflowRuns
                .last()
                .toDomain()
                .conclusion,
        )

        // 本页 < perPage → 无更多。
        assertFalse(runs.toPage(perPage = 10).hasMore)
        // 本页 >= perPage → 还有下一页。
        val full = WorkflowRunsResponseDto(totalCount = 30, workflowRuns = List(10) { WorkflowRunDto(id = it.toLong()) })
        assertTrue(full.toPage(perPage = 10).hasMore)
        assertEquals(10, full.toPage(perPage = 10).runs.size)
    }

    @Test
    fun workflowJobDtoDecodesAndMaps() {
        val jobs =
            json.decodeFromString<WorkflowJobsResponseDto>(
                """
                {"total_count":1,"jobs":[
                  {"id":11,"name":"build","status":"completed","conclusion":"failure",
                   "started_at":"2026-01-01","completed_at":"2026-01-02"}]}
                """.trimIndent(),
            )
        val job = jobs.jobs.first().toDomain()
        assertEquals("build", job.name)
        assertEquals("failure", job.conclusion)
        assertEquals("2026-01-01", job.startedAt)

        assertTrue(
            WorkflowJobsResponseDto(jobs = List(5) { WorkflowJobDto(id = it.toLong()) })
                .toJobPage(perPage = 5)
                .hasMore,
        )
        assertFalse(jobs.toJobPage(perPage = 30).hasMore)
    }

    // ---------- Commits ----------

    @Test
    fun commitItemDtoMapsSummary() {
        val summary =
            json
                .decodeFromString<CommitItemDto>(
                    """
                    {"sha":"abc","commit":{"message":"fix: bug\n\nbody","author":{"name":"Alice","date":"2026-01-01"}},
                     "html_url":"https://c"}
                    """.trimIndent(),
                ).toSummary()
        assertEquals("abc", summary.sha)
        assertEquals("Alice", summary.authorName)
        assertEquals("2026-01-01", summary.authorDate)
        assertEquals("https://c", summary.htmlUrl)
    }

    @Test
    fun commitDetailDtoMapsFiles() {
        val detail =
            json
                .decodeFromString<CommitDetailDto>(
                    """
                    {"sha":"s","commit":{"message":"m","author":{"name":"A"}},
                     "html_url":"https://d","files":[
                       {"filename":"a.kt","status":"modified","additions":10,"deletions":2,"patch":"@@ -1 +1 @@"},
                       {"filename":"b.kt","status":"added","additions":1,"deletions":0}]}
                    """.trimIndent(),
                ).toDetail()
        assertEquals(2, detail.files.size)
        assertEquals(10, detail.files.first().additions)
        assertEquals("@@ -1 +1 @@", detail.files.first().patch)
        assertNull(detail.files[1].patch)
    }

    // ---------- Tree / Contributors / Languages ----------

    @Test
    fun gitTreeResponseDtoMaps() {
        val tree =
            json
                .decodeFromString<GitTreeResponseDto>(
                    """
                    {"sha":"root","truncated":true,"tree":[
                      {"path":"src","type":"tree","sha":"t1","mode":"040000"},
                      {"path":"src/a.kt","type":"blob","sha":"t2","size":123,"mode":"100644"}]}
                    """.trimIndent(),
                ).toDomain()
        assertTrue(tree.isTruncated)
        assertEquals(2, tree.nodes.size)
        assertEquals(0L, tree.nodes.first().size)
        assertEquals(123L, tree.nodes[1].size)
    }

    @Test
    fun contributorDtoMaps() {
        val c =
            json
                .decodeFromString<ContributorDto>(
                    """{"login":"o","avatar_url":"https://a","html_url":"https://h","contributions":42}""",
                ).toDomain()
        assertEquals("o", c.login)
        assertEquals(42, c.contributions)
    }

    // ---------- Labels / Milestones / Forks ----------

    @Test
    fun labelMilestoneForkMap() {
        val label = json.decodeFromString<LabelDto>("""{"name":"bug","color":"ff0000","description":"d"}""").toDomain()
        assertEquals("bug", label.name)
        assertEquals("ff0000", label.color)

        val milestone =
            json
                .decodeFromString<MilestoneDto>(
                    """{"number":2,"title":"v1","state":"open","description":"dd","open_issues":3,"closed_issues":4,"html_url":"https://m"}""",
                ).toDomain()
        assertEquals(3, milestone.openIssues)
        assertEquals(4, milestone.closedIssues)

        val fork =
            json
                .decodeFromString<ForkRepoDto>(
                    """{"full_name":"o/f","owner":{"login":"o","avatar_url":"https://a"},"stargazers_count":7,"html_url":"https://f","updated_at":"2026-01-01"}""",
                ).toDomain()
        assertEquals("o/f", fork.fullName)
        assertEquals("https://a", fork.avatarUrl)
        assertEquals("2026-01-01", fork.updatedAt)
    }

    // ---------- Checks ----------

    @Test
    fun checkRunsAndStatusesMap() {
        val runs =
            json.decodeFromString<CheckRunsResponseDto>(
                """{"total_count":1,"check_runs":[{"name":"unit","status":"completed","conclusion":"success","html_url":"https://cr"}]}""",
            )
        assertEquals("success", runs.toDomainRuns().first().conclusion)

        val statuses =
            json.decodeFromString<CombinedStatusDto>(
                """{"state":"success","statuses":[{"context":"ci/build","state":"success","target_url":"https://t"}]}""",
            )
        val mapped = statuses.toDomainStatuses()
        assertEquals(1, mapped.size)
        assertEquals("ci/build", mapped.first().context)

        val overview = buildCheckOverview(sha = "abc", runs = runs.toDomainRuns(), statuses = mapped)
        assertEquals("abc", overview.sha)
        assertEquals(1, overview.runs.size)
    }
}
