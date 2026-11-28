package com.kuikagentbus.protocol

import com.kuikagentbus.platform.currentTimeMillis
import kotlin.random.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Android 侧 taskMessages 缓存的一项；revision 只由本缓存单调推进 */
data class BusTaskMessageCacheEntry(
    val taskId: String,
    val agentId: String,
    val revision: Long,
    val json: String,
)

/**
 * 在 task 维度校验并接受一条 taskMessages，供 host 在同一把锁内调用
 *
 * 上游 payload 有正整数 revision 时沿用；没有时用当前 task 的 revision + 1，
 * 并把生成的 revision 写回缓存 JSON。fetchedAt 只是抓取时间，不参与排序
 * 返回 null 表示身份不符、revision 非法或旧/重复 revision，调用方不得替换缓存
 */
fun busTaskMessageCacheEntry(
    current: BusTaskMessageCacheEntry?,
    taskId: String,
    expectedAgentId: String,
    payloadJson: String,
): BusTaskMessageCacheEntry? {
    if (taskId.isBlank() || expectedAgentId.isBlank()) return null
    val payload = runCatching { busParse(payloadJson).jsonObject }.getOrNull() ?: return null
    if (payload.string("taskId") != taskId || payload.string("agentId") != expectedAgentId) return null
    if (current != null && (current.taskId != taskId || current.agentId != expectedAgentId)) return null

    val hasSuppliedRevision = payload.containsKey("revision")
    val suppliedRevision = (payload["revision"] as? JsonPrimitive)
        ?.takeIf { !it.isString }
        ?.longOrNull
    if (hasSuppliedRevision && (suppliedRevision == null || suppliedRevision <= 0L)) return null

    val revision = suppliedRevision ?: ((current?.revision ?: 0L) + 1L).takeIf { it > 0L } ?: return null
    if (current != null && revision <= current.revision) return null
    val acceptedJson = if (hasSuppliedRevision) {
        payloadJson
    } else {
        JsonObject(payload + ("revision" to JsonPrimitive(revision))).toString()
    }
    return BusTaskMessageCacheEntry(
        taskId = taskId,
        agentId = expectedAgentId,
        revision = revision,
        json = acceptedJson,
    )
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

/** Command payloads that match the BotBus 3.9 plain fixtures key for key. */
object BusCommands {
    fun newCommandId(): String = "cmd-${currentTimeMillis()}-${Random.nextInt(100_000, 999_999)}"

    fun createdAt(): String = currentTimeMillis().toString()

    fun startTask(
        commandId: String,
        createdAt: String,
        agentId: String,
        source: String,
        connectorId: String?,
        projectPath: String,
        prompt: String,
        model: String? = null,
        effort: String? = null,
        autoApprove: Boolean? = null,
        attachments: List<BusUploadAttachment> = emptyList(),
        newProject: String? = null,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("startTask"))
        put("startTask", buildJsonObject {
            put("source", JsonPrimitive(source))
            if (!connectorId.isNullOrBlank()) put("connectorId", JsonPrimitive(connectorId))
            if (!newProject.isNullOrBlank()) put("newProject", JsonPrimitive(newProject))
            put("projectPath", JsonPrimitive(projectPath))
            put("prompt", JsonPrimitive(prompt))
            if (!model.isNullOrBlank()) put("model", JsonPrimitive(model))
            if (!effort.isNullOrBlank()) put("effort", JsonPrimitive(effort))
            if (autoApprove != null) put("autoApprove", JsonPrimitive(autoApprove))
            // FR-9.1：没附件时整个键省略；只发图不带文字时 prompt 就是空串，照旧写出
            if (attachments.isNotEmpty()) put("attachments", busUploadAttachmentsJson(attachments))
        })
    }.toString()

    fun followUp(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
        prompt: String,
        model: String? = null,
        effort: String? = null,
        autoApprove: Boolean? = null,
        attachments: List<BusUploadAttachment> = emptyList(),
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("followUp"))
        put("followUp", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
            put("prompt", JsonPrimitive(prompt))
            if (!model.isNullOrBlank()) put("model", JsonPrimitive(model))
            if (!effort.isNullOrBlank()) put("effort", JsonPrimitive(effort))
            if (autoApprove != null) put("autoApprove", JsonPrimitive(autoApprove))
            if (attachments.isNotEmpty()) put("attachments", busUploadAttachmentsJson(attachments))
        })
    }.toString()

    /**
     * 审批决定。`answers`（协议 2.14 起）回答 `PendingRequest.questions`：
     * 问题 id -> 选中的 label（或自填的文字）。协议规定它只和 `allow` 一起出现，
     * 所以拒绝时整个键省略；空答案同样省略，保持和 2.14 之前的旧客户端一致。
     */
    fun approve(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
        requestId: String,
        allow: Boolean,
        answers: Map<String, List<String>> = emptyMap(),
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("approve"))
        put("approve", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
            put("requestId", JsonPrimitive(requestId))
            put("decision", JsonPrimitive(if (allow) "allow" else "deny"))
            if (allow) {
                val cleaned = answers.filterKeys { it.isNotBlank() }
                    .filterValues { it.isNotEmpty() }
                if (cleaned.isNotEmpty()) {
                    put("answers", buildJsonObject {
                        cleaned.forEach { (questionId, labels) ->
                            put(
                                questionId,
                                JsonArray(labels.map { JsonPrimitive(it) }),
                            )
                        }
                    })
                }
            }
        })
    }.toString()

    /**
     * 只读探测：手机打开 Agent 选择/管理面板时让电脑重新检查一遍可执行文件和已知进程。
     * 不启动任何新进程；host 会合并几秒内的重复请求并推新快照。
     */
    fun probeAgents(commandId: String, createdAt: String, agentId: String): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("probeAgents"))
        put("probeAgents", buildJsonObject {})
    }.toString()

    /**
     * 协议 2.x 起：开关一个 Agent 的启用状态（手机上的「停止」「启动」）。
     * `connector = acp` 时必须带 `connectorId`，其余 kind 必须省略。
     */
    fun setConnectorEnabled(
        commandId: String,
        createdAt: String,
        agentId: String,
        connector: String,
        enabled: Boolean,
        connectorId: String? = null,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("setConnectorEnabled"))
        put("setConnectorEnabled", buildJsonObject {
            put("connector", JsonPrimitive(connector))
            if (!connectorId.isNullOrBlank()) put("connectorId", JsonPrimitive(connectorId))
            put("enabled", JsonPrimitive(enabled))
        })
    }.toString()

    /**
     * 协议 3.9 起：在电脑上重启一个 Agent（先停用、等收尾，再启用）。
     * 只发给报了 `AgentInfo.canRestartConnectors` 的电脑；`connectorId` 规则同上。
     */
    fun restartConnector(
        commandId: String,
        createdAt: String,
        agentId: String,
        connector: String,
        connectorId: String? = null,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("restartConnector"))
        put("restartConnector", buildJsonObject {
            put("connector", JsonPrimitive(connector))
            if (!connectorId.isNullOrBlank()) put("connectorId", JsonPrimitive(connectorId))
        })
    }.toString()

    fun interrupt(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("interrupt"))
        put("interrupt", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
        })
    }.toString()

    /** 协议 3.8：永久删除一条已停止的会话。 */
    fun deleteTask(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("deleteTask"))
        put("deleteTask", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
        })
    }.toString()

    /**
     * 取回对话里提到的一个本机文件（FR-9.4）
     *
     * 形状照上游样本 command-fetch-file.json：电脑读文件、存成产物，然后重发带
     * artifactId 的 taskMessages。path 用消息里那条文件引用的原样值，电脑会校验
     * 它确实在这条对话里、而且没跑出项目目录
     */
    fun fetchFile(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
        messageId: String,
        path: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("fetchFile"))
        put("fetchFile", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
            put("messageId", JsonPrimitive(messageId))
            put("path", JsonPrimitive(path))
        })
    }.toString()

    /** 协议 3.8：把项目从电脑端 BotBus 列表移出；不删除目录或会话记录。 */
    fun removeProject(
        commandId: String,
        createdAt: String,
        agentId: String,
        projectPath: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("removeProject"))
        put("removeProject", buildJsonObject {
            put("projectPath", JsonPrimitive(projectPath))
        })
    }.toString()

    fun fetchMessages(
        commandId: String,
        createdAt: String,
        agentId: String,
        taskId: String,
        limit: Int = 40,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("fetchMessages"))
        put("fetchMessages", buildJsonObject {
            put("taskId", JsonPrimitive(taskId))
            put("limit", JsonPrimitive(limit))
        })
    }.toString()

    /** 协议 3.10：按连接器 / 项目查技能目录；任务态再带 taskId */
    fun fetchSkills(
        commandId: String,
        createdAt: String,
        agentId: String,
        connector: String,
        connectorId: String?,
        projectPath: String,
        taskId: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("fetchSkills"))
        put("fetchSkills", buildJsonObject {
            put("connector", JsonPrimitive(connector))
            if (!connectorId.isNullOrBlank()) put("connectorId", JsonPrimitive(connectorId))
            put("projectPath", JsonPrimitive(projectPath))
            if (taskId.isNotBlank()) put("taskId", JsonPrimitive(taskId))
        })
    }.toString()

    /** 协议 3.10：按 skillId 取正文；上下文和 fetchSkills 一致，电脑端会重新校验 */
    fun readSkill(
        commandId: String,
        createdAt: String,
        agentId: String,
        connector: String,
        connectorId: String?,
        projectPath: String,
        taskId: String,
        skillId: String,
    ): String = buildJsonObject {
        put("id", JsonPrimitive(commandId))
        put("createdAt", JsonPrimitive(createdAt))
        put("agentId", JsonPrimitive(agentId))
        put("kind", JsonPrimitive("readSkill"))
        put("readSkill", buildJsonObject {
            put("connector", JsonPrimitive(connector))
            if (!connectorId.isNullOrBlank()) put("connectorId", JsonPrimitive(connectorId))
            put("projectPath", JsonPrimitive(projectPath))
            if (taskId.isNotBlank()) put("taskId", JsonPrimitive(taskId))
            put("skillId", JsonPrimitive(skillId))
        })
    }.toString()
}
