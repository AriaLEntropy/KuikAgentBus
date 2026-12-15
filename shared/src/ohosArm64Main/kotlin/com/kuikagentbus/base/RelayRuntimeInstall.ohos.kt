package com.kuikagentbus.base

import com.kuikagentbus.data.connection.DshRelayLocal
import com.kuikagentbus.data.connection.DshRelayModule
import com.kuikagentbus.protocol.OhosRelayBridge
import com.kuikagentbus.protocol.OhosRelayPlatform
import com.kuikagentbus.protocol.RelayProtocolRuntime
import com.kuikagentbus.protocol.RelayProtocolSocket
import com.kuikagentbus.protocol.RelayProtocolTransport
import com.kuikagentbus.protocol.RelayStoredProtocol
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.timer.setTimeout

private var socketSequence = 0

internal actual fun installPlatformRelayRuntime(pager: Pager, relayModule: DshRelayModule) {
    if (OhosRelayPlatform.bridge != null) return
    val bridge = object : OhosRelayBridge {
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

        override fun http(method: String, url: String, headers: Map<String, String>, body: String?, onResult: (Int, String) -> Unit) {
            val request = JSONObject().apply {
                put("method", method)
                put("url", url)
                headers.forEach { (key, value) -> put(key, value) }
                if (body != null) put("body", body)
            }
            relayModule.toNative(false, "protocolHttp", request.toString(), { value ->
                onResult(value?.optInt("status") ?: 0, value?.optString("body").orEmpty())
            }, false)
        }

        override fun openSocket(
            url: String,
            headers: Map<String, String>,
            onOpen: () -> Unit,
            onFrame: (String) -> Unit,
            onFailure: (String) -> Unit,
        ): RelayProtocolSocket {
            val id = "protocol-ws-${++socketSequence}"
            val request = JSONObject().apply {
                put("connectionId", id)
                put("url", url)
                headers.forEach { (key, value) -> put(key, value) }
            }
            relayModule.toNative(false, "protocolSocketConnect", request.toString(), { value ->
                when (value?.optString("kind")) {
                    "OPEN" -> onOpen()
                    "FRAME" -> onFrame(value.optString("data"))
                    "ERROR" -> onFailure(value.optString("message"))
                }
            }, false)
            return object : RelayProtocolSocket {
                override fun close() {
                    relayModule.toNative(false, "protocolSocketDisconnect", JSONObject().apply { put("connectionId", id) }.toString(), null, false)
                }
            }
        }

        override fun secretsLoad(): RelayStoredProtocol? {
            val raw = relayModule.toNative(false, "protocolSecrets", JSONObject().apply { put("op", "load") }.toString(), null, true).toString()
            val result = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val relay = result.optString("relay")
            if (relay.isEmpty()) return null
            return RelayStoredProtocol(
                relay = relay,
                pairId = result.optString("pairId"),
                clientToken = result.optString("clientToken"),
                groupKeyBase64 = result.optString("groupKey"),
                agentId = result.optString("agentId"),
            )
        }

        override fun secretsSave(credentials: RelayStoredProtocol) {
            val request = JSONObject().apply {
                put("op", "save")
                put("relay", credentials.relay)
                put("pairId", credentials.pairId)
                put("clientToken", credentials.clientToken)
                put("groupKey", credentials.groupKeyBase64)
                put("agentId", credentials.agentId)
            }
            relayModule.toNative(false, "protocolSecrets", request.toString(), null, true)
        }

        override fun secretsClear() {
            relayModule.toNative(false, "protocolSecrets", JSONObject().apply { put("op", "clear") }.toString(), null, true)
        }

        override fun schedule(delayMs: Long, action: () -> Unit) {
            setTimeout(pager.pagerId, delayMs.toInt()) { action() }
        }

        override fun artifactCached(fileName: String): String? {
            val request = JSONObject().apply { put("op", "cached"); put("fileName", fileName) }
            val raw = relayModule.toNative(false, "protocolArtifacts", request.toString(), null, true).toString()
            val result = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            return result.optString("path").takeIf { it.isNotEmpty() }
        }

        override fun artifactWrite(fileName: String, bytesHex: String): String? {
            val request = JSONObject().apply { put("op", "write"); put("fileName", fileName); put("bytes", bytesHex) }
            val raw = relayModule.toNative(false, "protocolArtifacts", request.toString(), null, true).toString()
            val result = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            return result.optString("path").takeIf { it.isNotEmpty() }
        }
    }
    OhosRelayPlatform.bridge = bridge
    val transport = object : RelayProtocolTransport {
        override fun http(method: String, url: String, headers: Map<String, String>, body: String?, onResult: (Int, String) -> Unit) =
            bridge.http(method, url, headers, body, onResult)

        override fun openSocket(url: String, headers: Map<String, String>, onOpen: () -> Unit, onFrame: (String) -> Unit, onFailure: (String) -> Unit): RelayProtocolSocket =
            bridge.openSocket(url, headers, onOpen, onFrame, onFailure)
    }
    val runtime = RelayProtocolRuntime(
        transport = transport,
        secrets = object : com.kuikagentbus.protocol.RelayProtocolSecretStore {
            override fun load(): RelayStoredProtocol? = bridge.secretsLoad()
            override fun save(credentials: RelayStoredProtocol) = bridge.secretsSave(credentials)
            override fun clear() = bridge.secretsClear()
        },
        schedule = { delay, action -> bridge.schedule(delay, action) },
        nativeCall = { keepCallbackAlive, method, params, callback, sync ->
            val raw = relayModule.toNative(keepCallbackAlive, method, params, callback, sync).toString()
            if (sync) runCatching { JSONObject(raw) }.getOrNull() else null
        },
        artifacts = object : com.kuikagentbus.protocol.RelayArtifactStore {
            override fun cached(fileName: String): String? = bridge.artifactCached(fileName)
            override fun write(fileName: String, bytes: ByteArray): String? =
                bridge.artifactWrite(fileName, com.kuikagentbus.protocol.bytesToHex(bytes))
        },
    )
    DshRelayLocal.handler = runtime
}
