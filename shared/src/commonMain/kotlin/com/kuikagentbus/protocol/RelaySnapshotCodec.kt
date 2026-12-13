package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Relay 密封快照 ⇄ Bus Host 明文快照
 *
 * 手机上只有协议这一条路时，把 /client/snapshot 的 SealedSnapshot 解成现有
 * BusStore 认识的明文 JSON；命令则反方向封成 SealedCommand
 */
object RelaySnapshotCodec {
    private const val AGENT_PREFIX = "agent:"
    private const val TASK_PREFIX = "task:"
    private const val PROJECTS_PREFIX = "projects:"
    private const val RESULT_PREFIX = "result:"
    private const val MESSAGES_PREFIX = "messages:"
    private const val COMMAND_PREFIX = "command:"

    fun openSnapshot(sealedJson: String, groupKey: ByteArray): String {
        val sealed = Json.parseToJsonElement(sealedJson).jsonObject
        val sealer = ProtocolSealer(groupKey)
        val fallbackAgentId = sealed["agents"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("agentId")?.jsonPrimitive?.contentOrNull
            ?: ""

        val agents = sealed.array("agents").mapNotNull { outerElement ->
            val outer = outerElement.jsonObject
            val id = outer["agentId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val opened = openObject(sealer, outer["sealed"], "$AGENT_PREFIX$id") ?: return@mapNotNull null
            val openedAgentId = opened["agentId"]?.jsonPrimitive?.contentOrNull
            if (openedAgentId != null && openedAgentId != id) return@mapNotNull null
            buildJsonObject {
                opened.forEach { (key, value) ->
                    if (key != "online" && key != "lastSeenAt") put(key, value)
                }
                outer["online"]?.let { put("online", it) }
                outer["lastSeenAt"]?.let { put("lastSeenAt", it) }
            }
        }

        val tasks = sealed.array("tasks").mapNotNull { outerElement ->
            val outer = outerElement.jsonObject
            val taskId = outer["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val owner = outer["agentId"]?.jsonPrimitive?.contentOrNull ?: fallbackAgentId
            val opened = openObject(sealer, outer["sealed"], "$TASK_PREFIX$owner:$taskId")
                ?: return@mapNotNull null
            val innerId = opened["id"]?.jsonPrimitive?.contentOrNull
            if (innerId != null && innerId != taskId) return@mapNotNull null
            opened
        }

        val projects = sealed.array("projects").flatMap { outerElement ->
            val outer = outerElement.jsonObject
            val owner = outer["agentId"]?.jsonPrimitive?.contentOrNull ?: fallbackAgentId
            val opened = openElement(sealer, outer["sealed"], "$PROJECTS_PREFIX$owner")
                ?: return@flatMap emptyList()
            (opened as? JsonArray)?.toList() ?: emptyList()
        }

        val results = sealed.array("recentResults").mapNotNull { outerElement ->
            val outer = outerElement.jsonObject
            val commandId = outer["commandId"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            openObject(sealer, outer["sealed"], "$RESULT_PREFIX$commandId")
        }

        val messages = sealed.array("recentMessages").mapNotNull { outerElement ->
            val outer = outerElement.jsonObject
            val taskId = outer["taskId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val owner = outer["agentId"]?.jsonPrimitive?.contentOrNull ?: fallbackAgentId
            openObject(sealer, outer["sealed"], "$MESSAGES_PREFIX$owner:$taskId")
        }

        return buildJsonObject {
            put("agents", JsonArray(agents))
            put("tasks", JsonArray(tasks))
            put("projects", JsonArray(projects))
            put("recentResults", JsonArray(results))
            put("recentMessages", JsonArray(messages))
            sealed["seq"]?.let { put("seq", it) }
            sealed["generatedAt"]?.let { put("generatedAt", it) }
        }.toString()
    }

    fun sealCommand(commandJson: String, groupKey: ByteArray): String {
        val command = Json.parseToJsonElement(commandJson).jsonObject
        val id = command["id"]?.jsonPrimitive?.contentOrNull ?: error("command 缺少 id")
        val agentId = command["agentId"]?.jsonPrimitive?.contentOrNull
            ?: error("command 缺少 agentId")
        val createdAt = command["createdAt"]?.jsonPrimitive?.contentOrNull ?: ""
        val sealed = ProtocolSealer(groupKey).seal(command, "$COMMAND_PREFIX$agentId:$id")
        return buildJsonObject {
            put("id", id)
            put("agentId", agentId)
            put("createdAt", createdAt)
            put("sealed", sealed)
        }.toString()
    }

    fun openCommand(sealedCommandJson: String, groupKey: ByteArray): String {
        val sealed = Json.parseToJsonElement(sealedCommandJson).jsonObject
        val id = sealed["id"]?.jsonPrimitive?.contentOrNull ?: error("sealed command 缺少 id")
        val agentId = sealed["agentId"]?.jsonPrimitive?.contentOrNull
            ?: error("sealed command 缺少 agentId")
        val text = sealed["sealed"]?.jsonPrimitive?.contentOrNull
            ?: error("sealed command 缺少 sealed")
        return ProtocolSealer(groupKey).open(text, "$COMMAND_PREFIX$agentId:$id").toString()
    }

    private fun JsonObject.array(key: String): List<JsonElement> =
        (this[key] as? JsonArray)?.toList() ?: emptyList()

    private fun openElement(sealer: ProtocolSealer, value: JsonElement?, aad: String): JsonElement? {
        val text = value?.jsonPrimitive?.contentOrNull ?: return null
        return runCatching { sealer.open(text, aad) }.getOrNull()
    }

    private fun openObject(sealer: ProtocolSealer, value: JsonElement?, aad: String): JsonObject? =
        openElement(sealer, value, aad) as? JsonObject
}
