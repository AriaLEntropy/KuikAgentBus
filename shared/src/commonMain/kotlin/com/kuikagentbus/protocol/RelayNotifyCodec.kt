package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 推送载荷：外层只有路由字段，完整 Notify 用 K_notify 封在 sealed 里
 *
 * 解密后还要核对内外 taskId / agentId，防止把别的任务的通知塞进这条
 */
object RelayNotifyCodec {
    fun open(sealedNotifyJson: String, groupKey: ByteArray): JsonObject? {
        val outer = runCatching { Json.parseToJsonElement(sealedNotifyJson).jsonObject }
            .getOrNull() ?: return null
        val taskId = outer["taskId"]?.jsonPrimitive?.contentOrNull ?: return null
        val agentId = outer["agentId"]?.jsonPrimitive?.contentOrNull ?: return null
        val sealed = outer["sealed"]?.jsonPrimitive?.contentOrNull ?: return null
        val notify = runCatching {
            ProtocolSealer(groupKey, ProtocolSealing.NOTIFY_INFO)
                .open(sealed, "notify:$agentId:$taskId")
                .jsonObject
        }.getOrNull() ?: return null
        val innerTaskId = notify["taskId"]?.jsonPrimitive?.contentOrNull
        val innerAgentId = notify["agentId"]?.jsonPrimitive?.contentOrNull
        if (innerTaskId != null && innerTaskId != taskId) return null
        if (innerAgentId != null && innerAgentId != agentId) return null
        return notify
    }
}
