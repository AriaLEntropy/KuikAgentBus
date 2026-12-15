package com.kuikagentbus.base

import com.kuikagentbus.data.connection.DshRelayModule
import com.kuikagentbus.protocol.OhosRelayBridge
import com.kuikagentbus.protocol.OhosRelayPlatform
import com.kuikagentbus.protocol.ProtocolCrypto
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.Pager

internal actual fun installPlatformRelayRuntime(pager: Pager, relayModule: DshRelayModule) {
    if (OhosRelayPlatform.bridge == null) {
        OhosRelayPlatform.bridge = object : OhosRelayBridge {
            override fun crypto(op: String, args: Map<String, String>, size: Int): Map<String, String> {
                val request = JSONObject().apply {
                    put("op", op)
                    put("size", size)
                    args.forEach { (key, value) -> put(key, value) }
                }
                val raw = relayModule.toNative(false, "protocolCrypto", request.toString(), null, true).toString()
                val result = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
                val out = mutableMapOf<String, String>()
                listOf("value", "private", "public").forEach { key ->
                    val value = result.optString(key)
                    if (value.isNotEmpty()) out[key] = value
                }
                return out
            }
        }
    }
    ProtocolCrypto.available
}
