package com.kuikagentbus.protocol

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 协议 3.x 密封层：只能在提供系统加密实现的平台执行
 *
 * JS / iOS 当前 available = false，测试直接跳过；Android 单元测试会真正覆盖加密路径
 */
class ProtocolSealingTest {

    @Test
    fun fingerprintMatchesProtocolVector() {
        if (!ProtocolCrypto.available) return
        val key = ByteArray(32) { it.toByte() }
        assertEquals("630dcd29", ProtocolSealing.fingerprint(key))
    }

    @Test
    fun canonicalJsonSortsKeysRecursively() {
        val element = buildJsonObject {
            put("b", 1)
            put(
                "a",
                buildJsonObject {
                    put("d", 2)
                    put("c", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(3)) })
                },
            )
        }
        assertEquals("{\"a\":{\"c\":[3],\"d\":2},\"b\":1}", ProtocolSealing.canonicalJson(element))
    }

    @Test
    fun roundTripAndTamperDetection() {
        if (!ProtocolCrypto.available) return
        val key = ProtocolCrypto.randomBytes(32)
        val sealer = ProtocolSealer(key)
        val sealed = sealer.seal(buildJsonObject { put("taskId", "t1") }, "task:agent:t1")
        val opened = sealer.open(sealed, "task:agent:t1")
        assertEquals("{\"taskId\":\"t1\"}", opened.toString())

        assertFailsWith<Exception> { sealer.open(sealed, "task:agent:t2") }

        val raw = ProtocolSealing.decode(sealed)
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 0xff).toByte()
        assertFailsWith<Exception> { sealer.open(ProtocolSealing.encode(raw), "task:agent:t1") }
    }

    @Test
    fun keyEnvelopeRoundTripsThroughX25519() {
        if (!ProtocolCrypto.available) return
        val master = ProtocolCrypto.randomBytes(32)
        val mac = ProtocolCrypto.x25519Generate()
        val envelope = sealKeyEnvelope(master, busBase64Url(mac.publicKey), "agent_x")
        val opened = openKeyEnvelope(envelope, mac.privateKey, mac.publicKey, "agent_x")
        assertTrue(opened.contentEquals(master))
    }
}
