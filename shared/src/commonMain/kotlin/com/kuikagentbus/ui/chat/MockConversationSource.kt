package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.connection.DshBusUploadResult
import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.protocol.BusCommand
import com.kuikagentbus.protocol.BusUploadAttachment
import com.kuikagentbus.ui.home.BusApprovalQuestion
import com.kuikagentbus.ui.home.BusHomeModelOption
import com.tencent.kuikly.core.timer.setTimeout

internal const val MOCK_CONVERSATION_TASK_ID: String = "guide-mock-task"
internal const val MOCK_CONVERSATION_AGENT_ID: String = "guide-mock-host"

/** 引导页使用的进程内数据源，不连接 Relay，也不读写数据库 */
internal class MockConversationSource(
    private val pagerId: String,
    private val completionDelayMs: Long = 2_000L,
    private val scheduler: (pagerId: String, delayMs: Long, block: () -> Unit) -> Unit =
        { pagerId, delayMs, block ->
            setTimeout(pagerId, delayMs.toInt()) { block() }
        },
) : ConversationSource {
    private val handledRequestIds = mutableSetOf<String>()
    private var historyListener: HistoryListener? = null
    private var generation = 0L
    private var revision = 1L
    private var task = BusChatTaskInfo(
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
    private var messages = listOf(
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
    )

    private data class HistoryListener(
        val onUpdated: (BusChatHistory) -> Unit,
        val onTimeout: () -> Unit,
    )

    override fun isConnected(): Boolean = true

    override fun taskInfo(taskId: String): BusChatTaskInfo? =
        task.takeIf { taskId == MOCK_CONVERSATION_TASK_ID }

    override fun taskMissingFromLiveSnapshot(taskId: String): Boolean = false

    override fun models(agentKey: String): List<BusHomeModelOption> = emptyList()

    override fun agents(): List<BusChatAgentOption> = emptyList()

    override fun skills(
        agentKey: String,
        projectPath: String,
        taskId: String,
    ): List<BusChatSkill>? = null

    override fun refreshSkills(
        agentKey: String,
        projectPath: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        onDone(false, "Mock 数据源不支持刷新技能")
    }

    override fun readSkill(
        agentKey: String,
        projectPath: String,
        taskId: String,
        skillId: String,
        onDone: (content: BusChatSkillContent?, error: String?) -> Unit,
    ) {
        onDone(null, "Mock 数据源不支持读取技能")
    }

    override fun workspaces(): List<BusChatWorkspace> = emptyList()

    override fun artifacts(taskId: String): List<BusChatArtifact> = emptyList()

    override fun history(agentId: String, taskId: String): BusChatHistory? =
        if (agentId == MOCK_CONVERSATION_AGENT_ID && taskId == MOCK_CONVERSATION_TASK_ID) {
            currentHistory()
        } else {
            null
        }

    override fun observeHistory(
        agentId: String,
        taskId: String,
        onUpdated: (BusChatHistory) -> Unit,
        onTimeout: () -> Unit,
    ) {
        if (agentId != MOCK_CONVERSATION_AGENT_ID || taskId != MOCK_CONVERSATION_TASK_ID) return
        historyListener = HistoryListener(onUpdated, onTimeout)
        onUpdated(currentHistory())
    }

    override fun resetHistory() {
        historyListener = null
        generation++
    }

    override fun fetchMessages(agentId: String, taskId: String, newGeneration: Boolean) = Unit

    override fun startTask(
        request: BusChatStartRequest,
        onDone: (taskId: String?, error: String?) -> Unit,
    ) {
        onDone(null, "Mock 数据源不支持创建任务")
    }

    override fun prepareFollowUp(
        agentId: String,
        taskId: String,
        prompt: String,
        model: String,
        effort: String,
        autoApprove: Boolean?,
        attachments: List<BusUploadAttachment>,
    ): BusCommand = BusCommand(
        id = "guide-mock-unsupported",
        createdAt = "0",
        json = "",
    )

    override fun sendFollowUp(command: BusCommand, onDone: (BusChatSendOutcome) -> Unit) {
        onDone(BusChatSendOutcome(false, false, "Mock 数据源不支持发送消息"))
    }

    override fun uploadAttachment(
        dataUrl: String,
        contentType: String,
        name: String,
        onDone: (DshBusUploadResult) -> Unit,
    ) {
        onDone(DshBusUploadResult(state = "rejected", reason = "unsupported"))
    }

    override fun interrupt(
        agentId: String,
        taskId: String,
        runningRound: Long,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        onDone(false, "Mock 数据源不支持中断任务")
    }

    override fun approve(
        agentId: String,
        taskId: String,
        requestId: String,
        allow: Boolean,
        answers: Map<String, List<String>>,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        if (agentId != MOCK_CONVERSATION_AGENT_ID || taskId != MOCK_CONVERSATION_TASK_ID) {
            onDone(false, "Agent 或任务不匹配")
            return
        }
        if (requestId in handledRequestIds) {
            onDone(false, "请求已处理")
            return
        }
        if (requestId != task.request?.requestId) {
            onDone(false, "请求不存在")
            return
        }
        if (!allow) {
            onDone(false, "已拒绝批准请求")
            return
        }
        val scopeQuestion = task.request?.questions?.singleOrNull()
        val selectedScope = answers[scopeQuestion?.id]?.singleOrNull()
        if (scopeQuestion == null || answers.keys != setOf(scopeQuestion.id) ||
            selectedScope == null || selectedScope !in scopeQuestion.options.map { it.first }
        ) {
            onDone(false, "请选择允许范围")
            return
        }

        handledRequestIds += requestId
        task = task.copy(
            status = "running",
            statusLabel = "运行中",
            lastMessage = "已批准，正在检查项目状态",
            request = null,
        )
        messages += DshMessage(
            id = "guide-approved-message",
            role = DshMessageRole.ASSISTANT,
            content = "已批准，正在检查项目状态",
        )
        revision++
        publishHistory()

        val scheduledGeneration = generation
        onDone(true, "")
        scheduler(pagerId, completionDelayMs) {
            completeIfCurrent(scheduledGeneration)
        }
    }

    override fun deleteTask(
        agentId: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        onDone(false, "Mock 数据源不支持删除任务")
    }

    override fun fetchArtifact(
        artifactId: String,
        contentType: String,
        onDone: (BusChatArtifactState) -> Unit,
    ) {
        onDone(
            BusChatArtifactState(
                status = BusChatArtifactStatus.Failed,
                label = "Mock 数据源不支持加载产物",
                reason = "unsupported",
            ),
        )
    }

    override fun fetchFile(
        agentId: String,
        taskId: String,
        messageId: String,
        path: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        onDone(false, "Mock 数据源不支持获取文件")
    }

    override fun openFile(path: String, contentType: String, onDone: (String) -> Unit) {
        onDone("unsupported")
    }

    private fun currentHistory(): BusChatHistory = BusChatHistory(
        messages = messages.toList(),
        hasMore = false,
        taskId = MOCK_CONVERSATION_TASK_ID,
        agentId = MOCK_CONVERSATION_AGENT_ID,
        revision = revision,
    )

    private fun publishHistory() {
        historyListener?.onUpdated(currentHistory())
    }

    private fun completeIfCurrent(scheduledGeneration: Long) {
        if (scheduledGeneration != generation || task.status != "running") return
        task = task.copy(
            status = "completed",
            statusLabel = "已完成",
            lastMessage = "项目状态检查完成",
        )
        messages += DshMessage(
            id = "guide-completed-message",
            role = DshMessageRole.ASSISTANT,
            content = "项目状态检查完成",
        )
        revision++
        publishHistory()
    }
}
