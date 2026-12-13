package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayNotifyCodecTest {

    @Test
    fun pushPayloadDecryptsWithTheNotifyKey() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val notifySealer = ProtocolSealer(groupKey, ProtocolSealing.NOTIFY_INFO)
        val sealed = notifySealer.seal(
            buildJsonObject {
                put("taskId", "t1")
                put("agentId", "agent_x")
                put("category", "TASK_APPROVAL")
                put("title", "需要审批")
                put("body", "任务 1 在等你")
            },
            "notify:agent_x:t1",
        )
        val outer = buildJsonObject {
            put("taskId", "t1")
            put("agentId", "agent_x")
            put("category", "TASK_APPROVAL")
            put("requestId", "r1")
            put("sealed", sealed)
        }.toString()
        val opened = RelayNotifyCodec.open(outer, groupKey)
        assertEquals("需要审批", opened?.get("title")?.jsonPrimitive?.content)
        assertEquals("t1", opened?.get("taskId")?.jsonPrimitive?.content)
    }

    @Test
    fun taskMismatchOrWrongKeyIsRejected() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val sealed = ProtocolSealer(groupKey, ProtocolSealing.NOTIFY_INFO).seal(
            buildJsonObject {
                put("taskId", "t1")
                put("agentId", "agent_x")
            },
            "notify:agent_x:t1",
        )
        val moved = buildJsonObject {
            put("taskId", "t2")
            put("agentId", "agent_x")
            put("sealed", sealed)
        }.toString()
        assertNull(RelayNotifyCodec.open(moved, groupKey))
        assertNull(RelayNotifyCodec.open(moved, ProtocolCrypto.randomBytes(32)))
    }

    @Test
    fun deviceRegistrationRequestSealsTheNameAndParsesStatus() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val body = buildDeviceRequest(
            phoneName = "我的手机",
            groupKey = groupKey,
            token = "fcm-token",
            platform = "android",
            environment = "production",
        )
        val sent = Json.parseToJsonElement(body).jsonObject
        assertEquals("fcm-token", sent["token"]!!.jsonPrimitive.content)
        assertEquals("android", sent["platform"]!!.jsonPrimitive.content)
        assertEquals(
            "\"我的手机\"",
            ProtocolSealer(groupKey).open(sent["sealedName"]!!.jsonPrimitive.content, "client").toString(),
        )
        assertTrue(parseDeviceResponse(204, "") is RelayDeviceResult.Registered)
        val failed = parseDeviceResponse(409, """{"error":"device_limit"}""")
        assertTrue(failed is RelayDeviceResult.Failed)
        assertEquals("device_limit", (failed as RelayDeviceResult.Failed).error)
    }
}
