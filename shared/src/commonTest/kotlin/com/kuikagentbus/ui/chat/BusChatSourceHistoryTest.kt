package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusChatSourceHistoryTest {
    private val key = BusChatHistoryKey(agentId = "agent-1", taskId = "task-1")

    private fun history(
        revision: Long,
        taskId: String = "task-1",
        agentId: String = "agent-1",
    ) = BusChatHistory(
        messages = listOf(
            DshMessage(
                id = "m-$revision",
                role = DshMessageRole.USER,
                content = "message-$revision",
            ),
        ),
        hasMore = false,
        taskId = taskId,
        agentId = agentId,
        revision = revision,
    )

    private fun payload(
        taskId: String = "task-1",
        agentId: String = "agent-1",
        revision: String = "7",
        fetchedAt: String = "2026-11-01T00:00:00Z",
        messageCount: Int = 1,
    ): String {
        val messages = (1..messageCount).joinToString(",") {
            """{"id":"m$it","role":"user","text":"text-$it"}"""
        }
        return """{"taskId":"$taskId","agentId":"$agentId","revision":$revision,"messages":[$messages],"hasMore":true,"fetchedAt":"$fetchedAt"}"""
    }

    @Test
    fun historyAcceptsOnlyMatchingTaskAndAgentWithPositiveRevision() {
        val parsed = busChatHistoryPayload(payload(), "agent-1", "task-1")
        assertEquals(7L, parsed?.revision)
        assertEquals("task-1", parsed?.taskId)
        assertEquals("agent-1", parsed?.agentId)
        assertNull(busChatHistoryPayload(payload(), "agent-2", "task-1"))
        assertNull(busChatHistoryPayload(payload(), "agent-1", "task-2"))
        assertNull(busChatHistoryPayload(payload(revision = "0"), "agent-1", "task-1"))
        assertNull(busChatHistoryPayload(payload(revision = "-1"), "agent-1", "task-1"))
        assertNull(busChatHistoryPayload(payload(agentId = ""), "agent-1", "task-1"))
    }

    @Test
    fun fetchedAtIsNotUsedAsARevision() {
        val withoutRevision = payload().replace("\"revision\":7,", "")
        assertNull(busChatHistoryPayload(withoutRevision, "agent-1", "task-1"))
        assertNull(busChatHistoryPayload(payload(revision = "\"not-a-number\""), "agent-1", "task-1"))
    }

    @Test
    fun historyKeepsToolRowsWithoutCountingThemAgainstConversationLimit() {
        val messages = (1..45).joinToString(",") {
            val role = if (it <= 30) "user" else "tool"
            """{"id":"m$it","role":"$role","text":"text-$it"}"""
        }
        val json = """{"taskId":"task-1","agentId":"agent-1","revision":7,"messages":[$messages],"hasMore":true,"fetchedAt":"2026-11-01T00:00:00Z"}"""
        val parsed = busChatHistoryPayload(json, "agent-1", "task-1")

        assertEquals(45, parsed?.messages?.size)
        assertEquals("m1", parsed?.messages?.first()?.id)
        assertEquals(DshMessageRole.USER, parsed?.messages?.first()?.role)
        assertEquals("m45", parsed?.messages?.last()?.id)
        assertEquals(DshMessageRole.TOOL, parsed?.messages?.last()?.role)
    }

    @Test
    fun firstCachedHistoryBecomesBaselineWithoutReportingAnUpdate() {
        val tracker = BusChatHistoryTracker()
        val cached = history(5)
        val read = tracker.accept(cached, nowMs = 0)
        assertEquals(cached, read.history)
        assertNull(read.event)
        assertNull(tracker.accept(history(5), nowMs = 1).history)
        assertNull(tracker.accept(history(4), nowMs = 1).history)
    }

    @Test
    fun ordinaryReadsDoNotMoveTheFifteenSecondDeadline() {
        val tracker = BusChatHistoryTracker()
        tracker.accept(history(5), nowMs = 0)
        val generation = tracker.begin(key, nowMs = 1_000)

        for (now in listOf(1_000L, 2_500L, 4_000L, 7_500L, 11_000L, 14_000L)) {
            assertNull(tracker.accept(history(5), nowMs = now).history)
            assertTrue(tracker.isWaiting(key, generation))
        }
        assertTrue(!tracker.timeout(key, generation, nowMs = 15_999))
        assertTrue(tracker.timeout(key, generation, nowMs = 16_000))
        assertTrue(!tracker.timeout(key, generation, nowMs = 16_001))
    }

    @Test
    fun newerMatchingRevisionCompletesTheWaitAndInvalidatesItsTimer() {
        val tracker = BusChatHistoryTracker()
        tracker.accept(history(5), nowMs = 0)
        val generation = tracker.begin(key, nowMs = 0)
        val updated = history(6)

        val read = tracker.accept(updated, nowMs = 14_999)
        assertEquals(updated, read.history)
        assertEquals(BusChatHistoryEvent.Updated(updated), read.event)
        assertTrue(!tracker.isWaiting(key, generation))
        assertTrue(!tracker.timeout(key, generation, nowMs = 15_000))
        assertNull(tracker.accept(history(5), nowMs = 15_001).history)
    }

    @Test
    fun aRecordArrivingAtTheDeadlineIsLateAndDoesNotApply() {
        val tracker = BusChatHistoryTracker()
        tracker.accept(history(5), nowMs = 0)
        val generation = tracker.begin(key, nowMs = 0)
        val late = history(6)

        val read = tracker.accept(late, nowMs = 15_000)
        assertNull(read.history)
        assertEquals(BusChatHistoryEvent.TimedOut, read.event)
        assertTrue(!tracker.isWaiting(key, generation))
        assertNull(tracker.accept(late, nowMs = 15_001).history)
    }

    @Test
    fun retryStartsANewGenerationButKeepsTheLastAppliedBaseline() {
        val tracker = BusChatHistoryTracker()
        tracker.accept(history(5), nowMs = 0)
        val firstGeneration = tracker.begin(key, nowMs = 0)
        assertTrue(tracker.timeout(key, firstGeneration, nowMs = 15_000))
        assertNull(tracker.accept(history(6), nowMs = 15_100).history)

        val retryGeneration = tracker.begin(key, nowMs = 16_000)
        assertNotEquals(firstGeneration, retryGeneration)
        assertTrue(!tracker.timeout(key, firstGeneration, nowMs = 31_000))
        assertTrue(tracker.isWaiting(key, retryGeneration))

        val updated = history(6)
        assertEquals(
            BusChatHistoryEvent.Updated(updated),
            tracker.accept(updated, nowMs = 16_100).event,
        )
        assertTrue(!tracker.timeout(key, retryGeneration, nowMs = 31_000))
    }

    @Test
    fun reconnectionStartsSameTaskHistoryFromANewBaseline() {
        val tracker = BusChatHistoryTracker()
        tracker.bind(key)
        tracker.accept(history(12), nowMs = 0)

        tracker.invalidate()
        tracker.bind(key)
        val generation = tracker.begin(key, nowMs = 20_000)
        val refreshed = history(1)

        assertEquals(
            BusChatHistoryEvent.Updated(refreshed),
            tracker.accept(refreshed, nowMs = 20_100).event,
        )
        assertTrue(!tracker.timeout(key, generation, nowMs = 35_000))
    }

    @Test
    fun taskSwitchInvalidatesTheOldGenerationAndBaseline() {
        val tracker = BusChatHistoryTracker()
        tracker.accept(history(3), nowMs = 0)
        val oldGeneration = tracker.begin(key, nowMs = 0)

        tracker.invalidate()
        assertTrue(!tracker.timeout(key, oldGeneration, nowMs = 15_000))
        assertNull(tracker.accept(history(4), nowMs = 15_001).history)

        val nextKey = BusChatHistoryKey(agentId = "agent-1", taskId = "task-2")
        val nextGeneration = tracker.begin(nextKey, nowMs = 20_000)
        val firstForNextTask = history(1, taskId = "task-2")
        assertEquals(
            BusChatHistoryEvent.Updated(firstForNextTask),
            tracker.accept(firstForNextTask, nowMs = 20_100).event,
        )
        assertTrue(!tracker.timeout(key, oldGeneration, nowMs = 35_000))
        assertTrue(!tracker.timeout(nextKey, nextGeneration, nowMs = 35_000))
    }
}
