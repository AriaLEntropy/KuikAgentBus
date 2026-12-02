package com.kuikagentbus.demo

import com.kuikagentbus.data.connection.DshBusUploadResult
import com.kuikagentbus.protocol.BusCommand
import com.kuikagentbus.protocol.BusCommands
import com.kuikagentbus.protocol.BusStore
import com.kuikagentbus.protocol.busParse
import com.kuikagentbus.ui.chat.BusChatAgentOption
import com.kuikagentbus.ui.chat.BusChatArtifact
import com.kuikagentbus.ui.chat.BusChatArtifactState
import com.kuikagentbus.ui.chat.BusChatArtifactStatus
import com.kuikagentbus.ui.chat.BusChatHistory
import com.kuikagentbus.ui.chat.BusChatPendingRequest
import com.kuikagentbus.ui.chat.BusChatSendOutcome
import com.kuikagentbus.ui.chat.BusChatSkill
import com.kuikagentbus.ui.chat.BusChatSkillContent
import com.kuikagentbus.ui.chat.BusChatStartRequest
import com.kuikagentbus.ui.chat.BusChatTaskInfo
import com.kuikagentbus.ui.chat.BusChatWorkspace
import com.kuikagentbus.ui.chat.ConversationSource
import com.kuikagentbus.ui.chat.busChatAgentSubtitle
import com.kuikagentbus.ui.home.BusHomeModelOption
import com.kuikagentbus.ui.home.BusHomeView
import com.kuikagentbus.ui.home.busAgentAsset
import com.kuikagentbus.ui.home.toHomeView
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 演示对话数据源：任务信息、历史、审批和产物都从进程内演示快照读取。
 *
 * 不发真实命令、不读缓存；审批走演示会话脚本，页面靠既有轮询看到
 * running / completed 的变化。
 */
internal class DemoConversationSource : ConversationSource {

    private var uploadSerial = 0

    override fun isConnected(): Boolean = BusDemoController.active

    override fun taskInfo(taskId: String): BusChatTaskInfo? {
        val view = homeView() ?: return null
        val task = view.tasks.firstOrNull { it.id == taskId } ?: return null
        val connector = view.agents.firstOrNull { it.key == task.agentKey }
        return BusChatTaskInfo(
            title = task.title,
            status = task.status,
            statusLabel = task.statusLabel,
            agentName = task.agent,
            model = task.model,
            effort = task.effort,
            controllable = task.controllable,
            projectName = task.project,
            lastMessage = task.lastMessage,
            canDeleteTasks = connector?.canDeleteTasks == true,
            autoApprove = task.autoApprove,
            canAutoApprove = connector?.canAutoApprove == true,
            request = task.requestId.takeIf { it.isNotBlank() }?.let {
                BusChatPendingRequest(
                    requestId = task.requestId,
                    kind = task.kind,
                    summary = task.summary,
                    detail = task.detail,
                    questions = task.questions,
                )
            },
            authoritative = true,
            updatedAt = task.updatedAt,
        )
    }

    override fun taskMissingFromLiveSnapshot(taskId: String): Boolean = false

    override fun models(agentKey: String): List<BusHomeModelOption>? =
        homeView()?.agents?.firstOrNull { it.key == agentKey }?.models

    override fun agents(): List<BusChatAgentOption> =
        homeView()?.agents.orEmpty()
            .filter { it.canStartTask }
            .map { agent ->
                BusChatAgentOption(
                    key = agent.key,
                    name = agent.name,
                    source = agent.source,
                    connectorId = agent.connectorId,
                    avatarAsset = busAgentAsset(
                        source = agent.source,
                        connectorId = agent.connectorId,
                        agentKey = agent.key,
                        agentName = agent.name,
                    ),
                    subtitle = busChatAgentSubtitle(agent.source),
                    models = agent.models,
                    canAutoApprove = agent.canAutoApprove,
                    canListSkills = agent.canListSkills,
                )
            }

    override fun skills(
        agentKey: String,
        projectPath: String,
        taskId: String,
    ): List<BusChatSkill>? = emptyList()

    override fun refreshSkills(
        agentKey: String,
        projectPath: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        onDone(false, "演示模式不支持技能")
    }

    override fun readSkill(
        agentKey: String,
        projectPath: String,
        taskId: String,
        skillId: String,
        onDone: (content: BusChatSkillContent?, error: String?) -> Unit,
    ) {
        onDone(null, "演示模式不支持技能")
    }

    override fun workspaces(): List<BusChatWorkspace> =
        homeView()?.projects.orEmpty().map { BusChatWorkspace(path = it.path, name = it.name) } +
            BusChatWorkspace(path = "", name = "不在项目中")

    override fun artifacts(taskId: String): List<BusChatArtifact> {
        val root = root() ?: return emptyList()
        val task = (root["tasks"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.string("id") == taskId }
            ?: return emptyList()
        val artifacts = task["artifacts"] as? JsonArray ?: return emptyList()
        return artifacts.mapNotNull { item ->
            val objectItem = item as? JsonObject ?: return@mapNotNull null
            val id = objectItem.string("id").orEmpty()
            if (id.isEmpty()) return@mapNotNull null
            BusChatArtifact(
                id = id,
                kind = objectItem.string("kind").orEmpty(),
                title = objectItem.string("title").orEmpty(),
                size = objectItem.string("size").orEmpty().toLongOrNull() ?: 0L,
                contentType = objectItem.string("contentType").orEmpty(),
                url = objectItem.string("url").orEmpty(),
            )
        }
    }

    override fun history(agentId: String, taskId: String): BusChatHistory? {
        if (taskId.isBlank()) return null
        val root = root() ?: return null
        val task = (root["tasks"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.string("id") == taskId }
            ?: return null
        val status = task.string("status").orEmpty()
        val title = task.string("title").orEmpty()
        val lastMessage = task.string("lastMessage").orEmpty()
        val seq = root.string("seq")?.toLongOrNull() ?: 0L
        return BusChatHistory(
            messages = DemoChatMessages.forTask(taskId, status, title, lastMessage),
            hasMore = false,
            taskId = taskId,
            agentId = agentId,
            revision = seq,
        )
    }

    override fun observeHistory(
        agentId: String,
        taskId: String,
        onUpdated: (BusChatHistory) -> Unit,
        onTimeout: () -> Unit,
    ) {
        history(agentId, taskId)?.let(onUpdated)
    }

    override fun resetHistory() = Unit

    override fun fetchMessages(agentId: String, taskId: String, newGeneration: Boolean) = Unit

    override fun startTask(
        request: BusChatStartRequest,
        onDone: (taskId: String?, error: String?) -> Unit,
    ) {
        val commandId = BusCommands.newCommandId()
        val json = BusCommands.startTask(
            commandId = commandId,
            createdAt = BusCommands.createdAt(),
            agentId = request.agentId,
            source = request.source,
            connectorId = request.connectorId,
            projectPath = request.projectPath,
            prompt = request.prompt,
            model = request.model,
            effort = request.effort,
            autoApprove = request.autoApprove,
            attachments = request.attachments,
            newProject = request.newProject,
        )
        if (!BusDemoController.sendCommand(json) { ack ->
                if (ack.status !in 200..299) {
                    onDone(null, "演示命令未接受")
                    return@sendCommand
                }
                val createdTaskId = demoTaskIdFor(commandId)
                if (createdTaskId.isEmpty()) {
                    onDone(null, "演示任务未创建")
                } else {
                    onDone(createdTaskId, null)
                }
            }
        ) {
            onDone(null, "演示会话已结束")
        }
    }

    override fun prepareFollowUp(
        agentId: String,
        taskId: String,
        prompt: String,
        model: String,
        effort: String,
        autoApprove: Boolean?,
        attachments: List<com.kuikagentbus.protocol.BusUploadAttachment>,
    ): BusCommand {
        val id = BusCommands.newCommandId()
        val createdAt = BusCommands.createdAt()
        return BusCommand(
            id = id,
            createdAt = createdAt,
            json = BusCommands.followUp(
                commandId = id,
                createdAt = createdAt,
                agentId = agentId,
                taskId = taskId,
                prompt = prompt,
                model = model,
                effort = effort,
                autoApprove = autoApprove,
                attachments = attachments,
            ),
        )
    }

    override fun sendFollowUp(command: BusCommand, onDone: (BusChatSendOutcome) -> Unit) {
        if (!BusDemoController.sendCommand(command.json) { ack ->
                onDone(
                    if (ack.status in 200..299) {
                        BusChatSendOutcome(ok = true, hostRejected = false, message = "")
                    } else {
                        BusChatSendOutcome(ok = false, hostRejected = false, message = "演示命令未接受")
                    },
                )
            }
        ) {
            onDone(BusChatSendOutcome(false, false, "演示会话已结束"))
        }
    }

    override fun uploadAttachment(
        dataUrl: String,
        contentType: String,
        name: String,
        onDone: (DshBusUploadResult) -> Unit,
    ) {
        uploadSerial += 1
        onDone(
            DshBusUploadResult(
                state = "uploaded",
                artifactId = "demo-upload-$uploadSerial",
                size = dataUrl.length.toLong(),
            ),
        )
    }

    override fun interrupt(
        agentId: String,
        taskId: String,
        runningRound: Long,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        val json = BusCommands.interrupt(
            commandId = BusCommands.newCommandId(),
            createdAt = BusCommands.createdAt(),
            agentId = agentId,
            taskId = taskId,
        )
        if (!BusDemoController.sendCommand(json) {
                onDone(it.status in 200..299, if (it.status in 200..299) "" else "演示命令未接受")
            }
        ) {
            onDone(false, "演示会话已结束")
        }
    }

    override fun approve(
        agentId: String,
        taskId: String,
        requestId: String,
        allow: Boolean,
        answers: Map<String, List<String>>,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        if (!allow) {
            onDone(false, "演示模式只支持批准")
            return
        }
        val info = taskInfo(taskId)
        if (info?.request?.requestId != requestId) {
            onDone(false, "请求已处理")
            return
        }
        val json = BusCommands.approve(
            commandId = BusCommands.newCommandId(),
            createdAt = BusCommands.createdAt(),
            agentId = agentId,
            taskId = taskId,
            requestId = requestId,
            allow = true,
            answers = answers,
        )
        if (!BusDemoController.sendCommand(json) {
                onDone(it.status in 200..299, if (it.status in 200..299) "" else "演示命令未接受")
            }
        ) {
            onDone(false, "演示会话已结束")
        }
    }

    override fun deleteTask(
        agentId: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        val json = BusCommands.deleteTask(
            commandId = BusCommands.newCommandId(),
            createdAt = BusCommands.createdAt(),
            agentId = agentId,
            taskId = taskId,
        )
        if (!BusDemoController.sendCommand(json) {
                onDone(it.status in 200..299, if (it.status in 200..299) "" else "演示命令未接受")
            }
        ) {
            onDone(false, "演示会话已结束")
        }
    }

    override fun fetchArtifact(
        artifactId: String,
        contentType: String,
        onDone: (BusChatArtifactState) -> Unit,
    ) {
        onDone(
            BusChatArtifactState(
                status = BusChatArtifactStatus.Ready,
                label = "演示产物，不下载",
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
        onDone(false, "演示模式不支持取文件")
    }

    override fun openFile(path: String, contentType: String, onDone: (String) -> Unit) {
        onDone("opened")
    }

    private fun root(): JsonObject? =
        BusDemoController.snapshotJson()?.let {
            runCatching { busParse(it).jsonObject }.getOrNull()
        }

    private fun homeView(): BusHomeView? = root()?.let { root ->
        runCatching {
            BusStore().apply { applySnapshot(root) }.toHomeView()
        }.getOrNull()
    }

    private fun demoTaskIdFor(commandId: String): String {
        val root = root() ?: return ""
        val results = root["recentResults"] as? JsonArray ?: return ""
        return results.mapNotNull { it as? JsonObject }
            .firstOrNull { it.string("commandId") == commandId }
            ?.string("taskId")
            .orEmpty()
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull
}
