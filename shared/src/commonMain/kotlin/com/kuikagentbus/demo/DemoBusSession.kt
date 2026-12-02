package com.kuikagentbus.demo

import com.kuikagentbus.protocol.BusCommandAck
import com.kuikagentbus.protocol.busParse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 进程内演示会话：持有一份快照，按命令脚本推进任务状态并通知订阅者。
 *
 * 不读 Relay、不写真实缓存；定时器由外部注入，页面销毁后 [close] 使
 * 未执行的脚本失效。
 */
internal class DemoBusSession(
    private val completedMs: Long = DemoBusData.COMPLETION_DELAY_MS,
    private val scheduler: (delayMs: Long, action: () -> Unit) -> Unit,
) : BusDemoSession {

    override val id: String = DemoBusData.SESSION_ID

    private var root: JsonObject = busParse(DEMO_SNAPSHOT_JSON).jsonObject
    private var closed = false
    private val listeners = mutableListOf<(String?) -> Unit>()
    private val handledCommands = mutableSetOf<String>()
    private var seq = root.string("seq")?.toLongOrNull() ?: 1L
    private var taskSerial = 0
    private var stampSerial = 0

    override fun homeJson(): String? = if (closed) null else root.toString()

    override fun subscribeSnapshots(listener: (String?) -> Unit): () -> Unit {
        if (closed) {
            listener(null)
            return {}
        }
        listeners += listener
        listener(root.toString())
        return { listeners -= listener }
    }

    override fun sendCommand(json: String, onAck: (BusCommandAck) -> Unit) {
        if (closed) {
            onAck(BusCommandAck(410, "演示模式已退出"))
            return
        }
        val command = runCatching { busParse(json).jsonObject }.getOrNull()
        val commandId = command?.string("id").orEmpty()
        if (command == null || commandId.isEmpty()) {
            onAck(BusCommandAck(400, "命令格式不合法"))
            return
        }
        if (!handledCommands.add(commandId)) {
            // Host 按 id 去重：重复命令只确认，不再执行
            onAck(BusCommandAck(202))
            return
        }
        val taskId = when (command.string("kind").orEmpty()) {
            "approve" -> approve(command)
            "interrupt" -> interrupt(command)
            "startTask" -> startTask(command)
            "deleteTask" -> deleteTask(command)
            "followUp" -> payloadTaskId(command, "followUp")
            else -> ""
        }
        addResult(commandId, taskId)
        commit()
        onAck(BusCommandAck(202))
    }

    override fun schedule(delayMs: Long, action: () -> Unit) {
        if (closed) return
        scheduler(delayMs) {
            if (!closed) action()
        }
    }

    override fun close() {
        closed = true
        listeners.clear()
    }

    private fun approve(command: JsonObject): String {
        val payload = command["approve"] as? JsonObject ?: return ""
        val taskId = payload.string("taskId").orEmpty()
        if (taskId.isEmpty()) return ""
        val allow = payload.string("decision") == "allow"
        if (allow && statusOf(taskId) == "waitingApproval") {
            transformTask(taskId) { task ->
                JsonObject(
                    (task +
                        ("status" to JsonPrimitive("running")) +
                        ("lastMessage" to JsonPrimitive("已批准，开始执行演示命令")) +
                        ("updatedAt" to JsonPrimitive(nextStamp()))) - "pendingRequest",
                )
            }
            schedule(completedMs) { completeTask(taskId) }
        }
        return taskId
    }

    private fun interrupt(command: JsonObject): String {
        val taskId = payloadTaskId(command, "interrupt")
        val status = statusOf(taskId)
        if (taskId.isNotEmpty() && status != null &&
            status in setOf("running", "waitingApproval", "waitingInput")
        ) {
            transformTask(taskId) { task ->
                JsonObject(
                    (task +
                        ("status" to JsonPrimitive("interrupted")) +
                        ("lastMessage" to JsonPrimitive("已中断")) +
                        ("updatedAt" to JsonPrimitive(nextStamp()))) - "pendingRequest",
                )
            }
        }
        return taskId
    }

    private fun startTask(command: JsonObject): String {
        val payload = command["startTask"] as? JsonObject ?: return ""
        taskSerial += 1
        val taskId = "demo:task-$taskSerial"
        val source = payload.string("source").orEmpty().ifBlank { "dsh" }
        val connectorId = payload.string("connectorId")
        val projectPath = payload.string("projectPath").orEmpty()
        val prompt = payload.string("prompt").orEmpty()
        val title = prompt.lineSequence().firstOrNull().orEmpty().trim().take(24)
            .ifBlank { "演示任务" }
        val task = buildJsonObject {
            put("id", JsonPrimitive(taskId))
            put("agentId", JsonPrimitive(DemoBusData.HOST_ID))
            put("source", JsonPrimitive(source))
            if (source == "acp" && !connectorId.isNullOrBlank()) {
                put("connectorId", JsonPrimitive(connectorId))
            }
            put("title", JsonPrimitive(title))
            put("projectPath", JsonPrimitive(projectPath))
            put("projectName", JsonPrimitive(projectPath.substringAfterLast('/').ifBlank { "demo" }))
            put("status", JsonPrimitive("running"))
            put("lastMessage", JsonPrimitive("演示任务已开始"))
            put("origin", JsonPrimitive("phone"))
            put("controllable", JsonPrimitive(true))
            put("startedAt", JsonPrimitive(nextStamp()))
            put("updatedAt", JsonPrimitive(nextStamp()))
            put("taskType", JsonPrimitive("code"))
        }
        val tasks = (root["tasks"] as? JsonArray)?.toList().orEmpty()
        root = JsonObject(root + ("tasks" to JsonArray(listOf(task) + tasks)))
        schedule(completedMs) { completeTask(taskId) }
        return taskId
    }

    private fun deleteTask(command: JsonObject): String {
        val taskId = payloadTaskId(command, "deleteTask")
        if (taskId.isEmpty()) return ""
        val tasks = (root["tasks"] as? JsonArray)?.toList().orEmpty()
        root = JsonObject(
            root + ("tasks" to JsonArray(tasks.filter { (it as? JsonObject)?.string("id") != taskId })),
        )
        return taskId
    }

    private fun completeTask(taskId: String) {
        if (closed || statusOf(taskId) != "running") return
        transformTask(taskId) { task ->
            JsonObject(
                task +
                    ("status" to JsonPrimitive("completed")) +
                    ("lastMessage" to JsonPrimitive("演示任务已完成")) +
                    ("updatedAt" to JsonPrimitive(nextStamp())),
            )
        }
        commit()
    }

    private fun transformTask(taskId: String, transform: (JsonObject) -> JsonObject): Boolean {
        val tasks = root["tasks"] as? JsonArray ?: return false
        var found = false
        val next = tasks.map { element ->
            val task = element as? JsonObject ?: return@map element
            if (task.string("id") != taskId) {
                task
            } else {
                found = true
                transform(task)
            }
        }
        if (found) root = JsonObject(root + ("tasks" to JsonArray(next)))
        return found
    }

    private fun statusOf(taskId: String): String? {
        val tasks = root["tasks"] as? JsonArray ?: return null
        return tasks.mapNotNull { it as? JsonObject }
            .firstOrNull { it.string("id") == taskId }
            ?.string("status")
    }

    private fun addResult(commandId: String, taskId: String) {
        val previous = (root["recentResults"] as? JsonArray)?.toList().orEmpty()
        val result = buildJsonObject {
            put("commandId", JsonPrimitive(commandId))
            put("ok", JsonPrimitive(true))
            if (taskId.isNotEmpty()) put("taskId", JsonPrimitive(taskId))
        }
        root = JsonObject(
            root + ("recentResults" to JsonArray((listOf(result) + previous).take(MAX_RESULTS))),
        )
    }

    private fun commit() {
        if (closed) return
        seq += 1
        root = JsonObject(
            root +
                ("seq" to JsonPrimitive(seq)) +
                ("generatedAt" to JsonPrimitive(nextStamp())),
        )
        listeners.toList().forEach { it(root.toString()) }
    }

    private fun nextStamp(): String {
        stampSerial += 1
        val seconds = (stampSerial % 60).toString().padStart(2, '0')
        return "2026-12-02T00:00:${seconds}Z"
    }

    private fun payloadTaskId(command: JsonObject, key: String): String =
        (command[key] as? JsonObject)?.string("taskId").orEmpty()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val MAX_RESULTS = 20
    }
}
