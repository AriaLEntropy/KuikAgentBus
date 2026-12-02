package com.kuikagentbus.demo

import com.kuikagentbus.protocol.BusCommandAck
import com.kuikagentbus.protocol.BusCommandOutcome
import com.kuikagentbus.protocol.BusCommands
import com.kuikagentbus.protocol.BusStore
import com.kuikagentbus.protocol.busCommandOutcome
import com.kuikagentbus.protocol.busParse
import com.kuikagentbus.protocol.busTaskStatuses
import com.kuikagentbus.ui.home.toHomeView
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DemoBusSessionTest {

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

    private fun newSession(scheduler: FakeScheduler = FakeScheduler()) = DemoBusSession(
        scheduler = { delay, action -> scheduler.schedule(delay, action) },
    )

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun statusOf(session: DemoBusSession, taskId: String): String? {
        val root = busParse(session.homeJson()!!).jsonObject
        val tasks = root["tasks"] as? kotlinx.serialization.json.JsonArray ?: return null
        return tasks.mapNotNull { it as? JsonObject }
            .firstOrNull { it.string("id") == taskId }
            ?.string("status")
    }

    @Test
    fun snapshotCoversAgentsAndAllTaskStatuses() {
        val home = BusStore().apply {
            bindDescribe(com.kuikagentbus.protocol.DescribeDecision.AgentHost("demo-host", "3.9", true))
            applySnapshot(busParse(newSession().homeJson()!!))
        }.toHomeView()

        assertNotNull(home.device)
        assertEquals(busTaskStatuses, home.tasks.map { it.status }.toSet())

        val sources = home.agents.map { agent ->
            if (agent.source == "acp") "acp:${agent.connectorId}" else agent.source
        }.toSet()
        assertTrue("dsh" in sources)
        assertTrue("codex" in sources)
        assertTrue("acp:claude-code" in sources)
        assertTrue("acp:opencode" in sources)

        val approval = home.tasks.first { it.id == DemoBusData.APPROVAL_TASK_ID }
        assertTrue(approval.pending)
        assertEquals("permission", approval.kind)
        assertTrue(approval.questions.any { question ->
            question.options.any { it.first == "仅这一次" } &&
                question.options.any { it.first == "以后都允许" }
        })
    }

    @Test
    fun subscribeReplaysThenNotifiesOnChange() {
        val session = newSession()
        val updates = mutableListOf<String?>()
        session.subscribeSnapshots { updates += it }

        assertEquals(1, updates.size)
        assertNotNull(updates.single())

        session.sendCommand(approveCommand("cmd-sub")) {}
        assertEquals(2, updates.size)
        assertEquals("running", statusOf(session, DemoBusData.APPROVAL_TASK_ID))
    }

    @Test
    fun unsubscribeStopsNotifications() {
        val session = newSession()
        var count = 0
        val unsubscribe = session.subscribeSnapshots { count++ }
        unsubscribe()

        session.sendCommand(approveCommand("cmd-unsub")) {}

        assertEquals(1, count)
    }

    @Test
    fun approveRunsThenCompletesAfterScheduledDelay() {
        val scheduler = FakeScheduler()
        val session = newSession(scheduler)

        var ack: BusCommandAck? = null
        session.sendCommand(approveCommand("cmd-approve")) { ack = it }

        assertEquals(202, ack?.status)
        assertEquals("running", statusOf(session, DemoBusData.APPROVAL_TASK_ID))
        val outcome = busCommandOutcome(session.homeJson()!!, "cmd-approve")
        assertTrue(outcome is BusCommandOutcome.Success)
        assertEquals(DemoBusData.APPROVAL_TASK_ID, outcome.taskId)

        scheduler.runAll()
        assertEquals("completed", statusOf(session, DemoBusData.APPROVAL_TASK_ID))
    }

    @Test
    fun duplicateCommandIdRunsOnce() {
        val scheduler = FakeScheduler()
        val session = newSession(scheduler)
        val updates = mutableListOf<String?>()
        session.subscribeSnapshots { updates += it }

        val command = approveCommand("cmd-dup")
        session.sendCommand(command) {}
        session.sendCommand(command) {}

        val root = busParse(session.homeJson()!!).jsonObject
        val results = root["recentResults"] as? kotlinx.serialization.json.JsonArray
        val matches = results.orEmpty().count {
            (it as? JsonObject)?.string("commandId") == "cmd-dup"
        }
        assertEquals(1, matches)
        assertEquals(2, updates.size)
        assertEquals("running", statusOf(session, DemoBusData.APPROVAL_TASK_ID))
    }

    @Test
    fun closeStopsPendingScriptAndRejectsCommands() {
        val scheduler = FakeScheduler()
        val session = newSession(scheduler)
        var count = 0
        session.subscribeSnapshots { count++ }

        session.sendCommand(approveCommand("cmd-close")) {}
        assertEquals(2, count)

        session.close()
        assertNull(session.homeJson())
        scheduler.runAll()
        assertEquals(2, count)

        var ack: BusCommandAck? = null
        session.sendCommand(approveCommand("cmd-after-close")) { ack = it }
        assertEquals(410, ack?.status)
    }

    @Test
    fun interruptMarksTaskInterrupted() {
        val session = newSession()
        session.sendCommand(
            BusCommands.interrupt(
                commandId = "cmd-interrupt",
                createdAt = "t0",
                agentId = DemoBusData.HOST_ID,
                taskId = "demo:running",
            ),
        ) {}

        assertEquals("interrupted", statusOf(session, "demo:running"))
    }

    private fun approveCommand(id: String): String = BusCommands.approve(
        commandId = id,
        createdAt = "t0",
        agentId = DemoBusData.HOST_ID,
        taskId = DemoBusData.APPROVAL_TASK_ID,
        requestId = DemoBusData.APPROVAL_REQUEST_ID,
        allow = true,
        answers = mapOf("scope" to listOf("仅这一次")),
    )
}
