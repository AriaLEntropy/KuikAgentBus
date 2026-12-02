package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.ui.home.BusApprovalQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MockConversationSourceTest {
    private class FakeScheduler {
        data class ScheduledCall(
            val pagerId: String,
            val delayMs: Long,
            val block: () -> Unit,
        )

        val calls = mutableListOf<ScheduledCall>()

        fun schedule(pagerId: String, delayMs: Long, block: () -> Unit) {
            calls += ScheduledCall(pagerId, delayMs, block)
        }
    }

    private fun source(scheduler: FakeScheduler): MockConversationSource = MockConversationSource(
        pagerId = "bus_chat",
        completionDelayMs = 2_000L,
        scheduler = scheduler::schedule,
    )

    private fun taskInfo(source: MockConversationSource): BusChatTaskInfo =
        assertNotNull(source.taskInfo(MOCK_CONVERSATION_TASK_ID))

    private fun history(source: MockConversationSource): BusChatHistory = assertNotNull(
        source.history(MOCK_CONVERSATION_AGENT_ID, MOCK_CONVERSATION_TASK_ID),
    )

    private fun observe(source: MockConversationSource): MutableList<BusChatHistory> {
        val updates = mutableListOf<BusChatHistory>()
        source.observeHistory(
            agentId = MOCK_CONVERSATION_AGENT_ID,
            taskId = MOCK_CONVERSATION_TASK_ID,
            onUpdated = { updates += it },
            onTimeout = { error("Mock 历史不应超时") },
        )
        return updates
    }

    private fun approve(
        source: MockConversationSource,
        allow: Boolean = true,
        agentId: String = MOCK_CONVERSATION_AGENT_ID,
        taskId: String = MOCK_CONVERSATION_TASK_ID,
        requestId: String = "guide-approval-request",
        answers: Map<String, List<String>> = mapOf("guide-approval-scope" to listOf("仅这一次")),
    ): Pair<Boolean, String> {
        var result: Pair<Boolean, String>? = null
        source.approve(
            agentId = agentId,
            taskId = taskId,
            requestId = requestId,
            allow = allow,
            answers = answers,
        ) { ok, error ->
            result = ok to error
        }
        return assertNotNull(result)
    }

    @Test
    fun initialTaskAndHistoryMatchGuideFixture() {
        val source = source(FakeScheduler())
        val expected = BusChatTaskInfo(
            title = "演示审批任务",
            status = "waitingApproval",
            statusLabel = "等待批准",
            agentName = "Guide Agent",
            model = "Mock",
            effort = "standard",
            controllable = true,
            projectName = "agentbus",
            lastMessage = "我需要先查看工作区状态，请批准这次命令",
            request = BusChatPendingRequest(
                requestId = "guide-approval-request",
                kind = "permission",
                summary = "请求执行：git status",
                detail = "这是引导演示数据，不会执行真实命令。",
                questions = listOf(
                    BusApprovalQuestion(
                        id = "guide-approval-scope",
                        question = "允许范围",
                        options = listOf(
                            "仅这一次" to "",
                            "以后都允许" to "",
                        ),
                        multiSelect = false,
                    ),
                ),
            ),
            authoritative = true,
        )

        assertEquals(expected, taskInfo(source))
        val initialHistory = history(source)
        assertEquals(1L, initialHistory.revision)
        assertEquals(MOCK_CONVERSATION_AGENT_ID, initialHistory.agentId)
        assertEquals(MOCK_CONVERSATION_TASK_ID, initialHistory.taskId)
        assertFalse(initialHistory.hasMore)
        assertEquals(
            listOf(
                DshMessage(
                    id = "guide-user-message",
                    role = DshMessageRole.USER,
                    content = "帮我检查项目状态。",
                ),
                DshMessage(
                    id = "guide-assistant-message",
                    role = DshMessageRole.ASSISTANT,
                    content = "我需要先查看工作区状态，请批准这次命令。",
                ),
            ),
            initialHistory.messages,
        )
        assertNull(source.history("other-agent", MOCK_CONVERSATION_TASK_ID))
        assertNull(source.history(MOCK_CONVERSATION_AGENT_ID, "other-task"))
    }

    @Test
    fun observeHistoryImmediatelyPublishesCurrentSnapshot() {
        val source = source(FakeScheduler())
        val updates = mutableListOf<BusChatHistory>()

        source.observeHistory(
            agentId = MOCK_CONVERSATION_AGENT_ID,
            taskId = MOCK_CONVERSATION_TASK_ID,
            onUpdated = { updates += it },
            onTimeout = { error("Mock 历史不应超时") },
        )

        assertEquals(listOf(history(source)), updates)
    }

    @Test
    fun rejectionKeepsTaskAndHistoryUnchanged() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val beforeTask = taskInfo(source)
        val beforeHistory = history(source)
        val updates = observe(source)

        assertEquals(false to "已拒绝批准请求", approve(source, allow = false))

        assertEquals(beforeTask, taskInfo(source))
        assertEquals(beforeHistory, history(source))
        assertEquals(listOf(beforeHistory), updates)
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun approvalValidatesAgentTaskAndRequestIds() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val beforeTask = taskInfo(source)
        val beforeHistory = history(source)
        val updates = observe(source)

        assertEquals(false to "Agent 或任务不匹配", approve(source, agentId = "other-agent"))
        assertEquals(false to "Agent 或任务不匹配", approve(source, taskId = "other-task"))
        assertEquals(false to "请求不存在", approve(source, requestId = "other-request"))

        assertEquals(beforeTask, taskInfo(source))
        assertEquals(beforeHistory, history(source))
        assertEquals(listOf(beforeHistory), updates)
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun approvalRequiresSelectedScope() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val beforeTask = taskInfo(source)
        val beforeHistory = history(source)

        assertEquals(false to "请选择允许范围", approve(source, answers = emptyMap()))
        assertEquals(
            false to "请选择允许范围",
            approve(source, answers = mapOf("guide-approval-scope" to emptyList())),
        )

        assertEquals(beforeTask, taskInfo(source))
        assertEquals(beforeHistory, history(source))
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun approvalRejectsUnknownMultipleOrExtraScopeAnswers() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val beforeTask = taskInfo(source)

        assertEquals(
            false to "请选择允许范围",
            approve(source, answers = mapOf("guide-approval-scope" to listOf("未知范围"))),
        )
        assertEquals(
            false to "请选择允许范围",
            approve(source, answers = mapOf("guide-approval-scope" to listOf("仅这一次", "以后都允许"))),
        )
        assertEquals(
            false to "请选择允许范围",
            approve(
                source,
                answers = mapOf(
                    "guide-approval-scope" to listOf("仅这一次"),
                    "extra-question" to listOf("忽略"),
                ),
            ),
        )

        assertEquals(beforeTask, taskInfo(source))
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun approvalAcceptsPersistentScope() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)

        assertEquals(
            true to "",
            approve(source, answers = mapOf("guide-approval-scope" to listOf("以后都允许"))),
        )
        assertEquals("running", taskInfo(source).status)
        assertEquals(1, scheduler.calls.size)
    }

    @Test
    fun approvalStartsRunningAndPublishesOneHistoryUpdate() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val beforeTask = taskInfo(source)
        val beforeHistory = history(source)
        val updates = observe(source)

        assertEquals(true to "", approve(source))

        assertEquals(
            beforeTask.copy(
                status = "running",
                statusLabel = "运行中",
                lastMessage = "已批准，正在检查项目状态",
                request = null,
            ),
            taskInfo(source),
        )
        val approvedHistory = history(source)
        assertEquals(beforeHistory.revision + 1L, approvedHistory.revision)
        assertEquals(
            beforeHistory.messages + DshMessage(
                id = "guide-approved-message",
                role = DshMessageRole.ASSISTANT,
                content = "已批准，正在检查项目状态",
            ),
            approvedHistory.messages,
        )
        assertEquals(listOf(beforeHistory, approvedHistory), updates)
        assertEquals(1, scheduler.calls.size)
        assertEquals(2_000L, scheduler.calls.single().delayMs)
        assertEquals("bus_chat", scheduler.calls.single().pagerId)
    }

    @Test
    fun repeatedApprovalDoesNotAdvanceAgain() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        approve(source)
        val runningTask = taskInfo(source)
        val runningHistory = history(source)
        val updates = observe(source)
        scheduler.calls.clear()

        assertEquals(false to "请求已处理", approve(source))

        assertEquals(runningTask, taskInfo(source))
        assertEquals(runningHistory, history(source))
        assertEquals(listOf(runningHistory), updates)
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun scheduledCallbackCompletesTaskOnlyOnce() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        val updates = observe(source)
        approve(source)
        val runningHistory = history(source)

        scheduler.calls.single().block()

        val completedHistory = history(source)
        assertEquals("completed", taskInfo(source).status)
        assertEquals("已完成", taskInfo(source).statusLabel)
        assertEquals("项目状态检查完成", taskInfo(source).lastMessage)
        assertEquals(runningHistory.revision + 1L, completedHistory.revision)
        assertEquals(
            runningHistory.messages + DshMessage(
                id = "guide-completed-message",
                role = DshMessageRole.ASSISTANT,
                content = "项目状态检查完成",
            ),
            completedHistory.messages,
        )
        assertEquals(3, updates.size)
        assertEquals(completedHistory, updates.last())

        scheduler.calls.single().block()
        assertEquals(completedHistory, history(source))
        assertEquals(3, updates.size)
    }

    @Test
    fun resetInvalidatesOldTimerAndHistoryCallbacks() {
        val scheduler = FakeScheduler()
        val source = source(scheduler)
        approve(source)
        val runningTask = taskInfo(source)
        val runningHistory = history(source)
        val oldUpdates = observe(source)

        source.resetHistory()
        val newUpdates = observe(source)
        scheduler.calls.single().block()

        assertEquals(runningTask, taskInfo(source))
        assertEquals(runningHistory, history(source))
        assertEquals(listOf(runningHistory), oldUpdates)
        assertEquals(listOf(runningHistory), newUpdates)
    }

    @Test
    fun mockSourceWorksWithoutRelay() {
        val source = source(FakeScheduler())

        assertTrue(source.isConnected())
        assertFalse(source.taskMissingFromLiveSnapshot(MOCK_CONVERSATION_TASK_ID))
        assertTrue(source.agents().isEmpty())
        assertTrue(source.models(MOCK_CONVERSATION_AGENT_ID).isEmpty())
        assertTrue(source.workspaces().isEmpty())
        assertTrue(source.artifacts(MOCK_CONVERSATION_TASK_ID).isEmpty())
        assertNull(
            source.skills(
                agentKey = MOCK_CONVERSATION_AGENT_ID,
                projectPath = "agentbus",
                taskId = MOCK_CONVERSATION_TASK_ID,
            ),
        )
    }
}
