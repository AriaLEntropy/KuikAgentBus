package com.kuikagentbus.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private const val MAX_PERSISTED_TASK_MESSAGES = 400
internal const val MAX_TASK_MESSAGE_CACHE_BYTES = 8 * 1024 * 1024

/** 本机任务记录缓存只保存非敏感正文，hostId 用于防止不同电脑的记录串台 */
fun busTaskMessageCacheJson(
    hostId: String,
    entries: List<BusTaskMessageCacheEntry>,
): String {
    val accepted = LinkedHashMap<String, JsonObject>()
    entries.forEach { entry ->
        val item = busTaskMessageCacheEntry(
            current = null,
            taskId = entry.taskId,
            expectedAgentId = entry.agentId,
            payloadJson = entry.json,
        )?.let { acceptedEntry ->
            buildJsonObject {
                put("taskId", JsonPrimitive(acceptedEntry.taskId))
                put("agentId", JsonPrimitive(acceptedEntry.agentId))
                put("json", JsonPrimitive(acceptedEntry.json))
            }
        } ?: return@forEach
        accepted.remove(entry.taskId)
        accepted[entry.taskId] = item
    }
    val emptyEnvelopeBytes = buildJsonObject {
        put("hostId", JsonPrimitive(hostId))
        put("entries", JsonArray(emptyList()))
    }.toString().encodeToByteArray().size
    val keptNewestFirst = ArrayList<JsonObject>(accepted.size)
    var usedBytes = emptyEnvelopeBytes
    for (item in accepted.values.reversed()) {
        val itemBytes = item.toString().encodeToByteArray().size
        val separatorBytes = if (keptNewestFirst.isEmpty()) 0 else 1
        if (usedBytes + itemBytes + separatorBytes > MAX_TASK_MESSAGE_CACHE_BYTES) continue
        keptNewestFirst += item
        usedBytes += itemBytes + separatorBytes
    }
    return buildJsonObject {
        put("hostId", JsonPrimitive(hostId))
        put("entries", JsonArray(keptNewestFirst.asReversed()))
    }.toString()
}

/** 损坏、跨 host 或身份不符的缓存项逐条丢弃，不影响其他任务 */
fun busTaskMessageCacheEntries(hostId: String, json: String): List<BusTaskMessageCacheEntry> {
    if (hostId.isBlank() || json.encodeToByteArray().size > MAX_TASK_MESSAGE_CACHE_BYTES) return emptyList()
    val root = runCatching { busParse(json).jsonObject }.getOrNull() ?: return emptyList()
    if (root.string("hostId") != hostId) return emptyList()
    val items = root["entries"] as? JsonArray ?: return emptyList()
    val accepted = LinkedHashMap<String, BusTaskMessageCacheEntry>()
    items.forEach { item ->
        val entry = item as? JsonObject ?: return@forEach
        val taskId = entry.string("taskId") ?: return@forEach
        val agentId = entry.string("agentId") ?: return@forEach
        val payload = entry.string("json") ?: return@forEach
        val next = busTaskMessageCacheEntry(
            current = accepted[taskId],
            taskId = taskId,
            expectedAgentId = agentId,
            payloadJson = payload,
        ) ?: return@forEach
        accepted[taskId] = next
        if (accepted.size > MAX_PERSISTED_TASK_MESSAGES) {
            accepted.remove(accepted.keys.first())
        }
    }
    return accepted.values.toList()
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull
