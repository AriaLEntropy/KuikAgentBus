package com.kuikagentbus.demo

import com.kuikagentbus.ui.chat.BusChatStartRequest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DemoConversationSourceTest {

    private class FakeScheduler {
        private val pending = mutableListOf<Pair<Long, () -> Unit>>()

        fun schedule(delayMs: Long, action: () -> Unit) {
            pending += delayMs to action
        }

        fun runAll() {
            while (pending.isNotEmpty()) {
                pending.removeAt(0).second.invoke()
            }
        }
    }

    private lateinit var scheduler: FakeScheduler

    @BeforeTest
    fun setUp() {
        BusDemoController.stop()
        scheduler = FakeScheduler()
        BusDemoController.start { delay, action -> scheduler.schedule(delay, action) }
    }

    @AfterTest
    fun tearDown() {
        BusDemoController.stop()
    }

    private fun source() = DemoConversationSource()

    @Test
    fun taskInfoExposesPendingApproval() {
        val info = assertNotNull(source().taskInfo(DemoBusData.APPROVAL_TASK_ID))

        assertEquals("waitingApproval", info.status)
        assertEquals(DemoBusData.APPROVAL_REQUEST_ID, info.request?.requestId)
        assertEquals("permission", info.request?.kind)
        assertTrue(
            info.request?.questions?.single()?.options?.map { it.first } ==
                listOf("仅这一次", "以后都允许"),
        )
        assertTrue(info.authoritative)
    }

    @Test
    fun approveMovesTaskToRunningThenCompleted() {
        val source = source()
        var ok: Boolean? = null

        source.approve(
            agentId = DemoBusData.HOST_ID,
            taskId = DemoBusData.APPROVAL_TASK_ID,
            requestId = DemoBusData.APPROVAL_REQUEST_ID,
            allow = true,
            answers = mapOf("scope" to listOf("仅这一次")),
        ) { result, _ -> ok = result }

        assertEquals(true, ok)
        assertEquals("running", source.taskInfo(DemoBusData.APPROVAL_TASK_ID)?.status)
        assertTrue(
            source.history(DemoBusData.HOST_ID, DemoBusData.APPROVAL_TASK_ID)
                ?.messages.orEmpty()
                .any { it.content.contains("已批准") },
        )

        scheduler.runAll()

        assertEquals("completed", source.taskInfo(DemoBusData.APPROVAL_TASK_ID)?.status)
        assertTrue(
            source.history(DemoBusData.HOST_ID, DemoBusData.APPROVAL_TASK_ID)
                ?.messages.orEmpty()
                .any { it.content.contains("演示任务已完成") },
        )
    }

    @Test
    fun startedTaskGetsGenericTimeline() {
        val source = source()
        var created: String? = null

        source.startTask(
            request = BusChatStartRequest(
                agentId = DemoBusData.HOST_ID,
                source = "dsh",
                connectorId = null,
                projectPath = "/demo/agentbus",
                prompt = "演示新任务",
                model = "",
                effort = "",
            ),
        ) { taskId, _ -> created = taskId }

        val taskId = assertNotNull(created)
        assertEquals("running", source.taskInfo(taskId)?.status)
        val running = source.history(DemoBusData.HOST_ID, taskId)?.messages.orEmpty()
        assertTrue(running.any { it.content.contains("演示新任务") })
        assertTrue(running.any { it.content.contains("演示任务已开始") })

        scheduler.runAll()

        assertEquals("completed", source.taskInfo(taskId)?.status)
        assertTrue(
            source.history(DemoBusData.HOST_ID, taskId)?.messages.orEmpty()
                .any { it.content.contains("演示任务已完成") },
        )
    }

    @Test
    fun artifactsCoverImageFileAndLink() {
        val kinds = source()
            .artifacts(DemoBusData.COMPLETED_TASK_ID)
            .map { it.kind }
            .toSet()

        assertEquals(setOf("image", "file", "link"), kinds)
    }

    @Test
    fun agentsAndWorkspacesComeFromDemoSnapshot() {
        val source = source()

        assertEquals(
            setOf("Claude Code", "OpenCode", "Codex", "DeepSeek Harness"),
            source.agents().map { it.name }.toSet(),
        )
        assertEquals(
            listOf("/demo/agentbus", "/demo/ui-kit", "/demo/notes", ""),
            source.workspaces().map { it.path },
        )
    }
}
