package com.kuikagentbus.protocol

import com.kuikagentbus.data.connection.DshRelayLocalResult
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RelayProtocolRuntimeTest {

    private inner class FakeTransport(
        private val hostPrivate: ByteArray,
        private val hostPublic: ByteArray,
        private val agentId: String,
    ) : RelayProtocolTransport {
        var groupKey: ByteArray? = null
        var snapshotRequested = false
        var commandBody = ""
        var socketUrl = ""
        var socketHeaders: Map<String, String> = emptyMap()
        var lastUploadBody = ""
        var artifactPlain: ByteArray? = null

        override fun http(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
            onResult: (Int, String) -> Unit,
        ) {
            when {
                url.endsWith("/bus/upgrade-offer") -> onResult(
                    200,
                    """{"relay":"http://relay.test","code":"C1","agent":"$agentId","pk":"${busBase64Url(hostPublic)}"}""",
                )
                url.endsWith("/pair/claim") -> {
                    val envelope = Json.parseToJsonElement(body!!).jsonObject["keyEnvelope"]!!.jsonObject
                    groupKey = openKeyEnvelope(
                        KeyEnvelopeData(
                            epk = envelope["epk"]!!.toString().trim('"'),
                            sealed = envelope["sealed"]!!.toString().trim('"'),
                        ),
                        hostPrivate,
                        hostPublic,
                        agentId,
                    )
                    onResult(201, """{"pairId":"p1","clientToken":"ct","agents":[{"agentId":"$agentId"}]}""")
                }
                url.contains("/client/snapshot") -> {
                    snapshotRequested = true
                    onResult(200, sealedSnapshot(groupKey!!, agentId))
                }
                url.endsWith("/client/commands") -> {
                    commandBody = body.orEmpty()
                    onResult(202, """{"accepted":true}""")
                }
                url.endsWith("/pair/clients") -> {
                    val sealedName = ProtocolSealer(groupKey!!).seal(JsonPrimitive("小王的手机"), "client")
                    onResult(200, """{"clients":[{"id":"c1","current":true,"sealedName":"$sealedName"}]}""")
                }
                url.endsWith("/pair/clients/c1") -> onResult(204, "")
                url.endsWith("/pair/revoke") -> onResult(200, "{}")
                url.contains("/client/artifacts/") -> {
                    val id = url.substringAfterLast('/')
                    if (id == "missingmissingmissin") {
                        onResult(404, "{}")
                    } else {
                        val plain = "artifact-bytes".encodeToByteArray()
                        artifactPlain = plain
                        val sealedArtifact = ProtocolSealing.encode(
                            ProtocolSealing.sealRaw(groupKey!!, plain, "artifact:$agentId:$id"),
                        )
                        onResult(200, sealedArtifact)
                    }
                }
                url.contains("/client/uploads/") -> {
                    lastUploadBody = body.orEmpty()
                    onResult(201, "{}")
                }
                else -> onResult(404, "{}")
            }
        }

        override fun openSocket(
            url: String,
            headers: Map<String, String>,
            onOpen: () -> Unit,
            onFrame: (String) -> Unit,
            onFailure: (String) -> Unit,
        ): RelayProtocolSocket {
            socketUrl = url
            socketHeaders = headers
            return object : RelayProtocolSocket {
                override fun close() = Unit
            }
        }
    }

    private class FakeSecrets : RelayProtocolSecretStore {
        var stored: RelayStoredProtocol? = null
        override fun load(): RelayStoredProtocol? = stored
        override fun save(credentials: RelayStoredProtocol) {
            stored = credentials
        }
        override fun clear() {
            stored = null
        }
    }

    private fun sealedSnapshot(groupKey: ByteArray, agentId: String): String {
        val sealer = ProtocolSealer(groupKey)
        return buildJsonObject {
            put("seq", 7)
            put("generatedAt", "2026-12-14T00:00:00Z")
            put(
                "agents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("agentId", agentId)
                            put("online", true)
                            put("lastSeenAt", "2026-12-14T00:00:00Z")
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonObject {
                                        put("agentId", agentId)
                                        put("name", "办公室电脑")
                                        put("platform", "windows")
                                        put("connectors", buildJsonArray {})
                                    },
                                    "agent:$agentId",
                                ),
                            )
                        },
                    )
                },
            )
            put("tasks", buildJsonArray {})
            put("projects", buildJsonArray {})
            put("recentResults", buildJsonArray {})
            put("recentMessages", buildJsonArray {})
        }.toString()
    }

    @Test
    fun tunnel_ready_upgrades_then_loads_snapshot_and_seals_commands() {
        val host = ProtocolCrypto.x25519Generate()
        val transport = FakeTransport(host.privateKey, host.publicKey, "agent-1")
        val secrets = FakeSecrets()
        val keepAlives = mutableListOf<Boolean>()
        val runtime = RelayProtocolRuntime(
            transport = transport,
            secrets = secrets,
            schedule = { _, action -> action() },
            nativeCall = { keep, method, _, callback, _ ->
                keepAlives.add(keep)
                if (method == "subscribe") {
                    val state = JSONObject().apply {
                        put("phase", "READY")
                        put("localPort", 9999)
                        put("localToken", "tunnel-token")
                    }
                    callback?.invoke(state)
                }
                null
            },
        )

        runtime.handle(true, "subscribe", null, {}, false)
        assertTrue(keepAlives.last())

        assertEquals("p1", secrets.stored?.pairId)
        assertTrue(transport.snapshotRequested)
        assertTrue(transport.socketUrl.startsWith("ws://relay.test/client/ws"))
        assertEquals("ct", transport.socketHeaders["Authorization"]?.removePrefix("Bearer "))

        val home = (runtime.handle(false, "busHome", null, null, true) as DshRelayLocalResult.Value).value
        val homeJson = home?.optString("json").orEmpty()
        assertTrue(homeJson.contains("办公室电脑"), homeJson)

        var ackStatus = -1
        val params = JSONObject().apply {
            put("json", """{"id":"cmd1","agentId":"agent-1","type":"interrupt"}""")
        }
        runtime.handle(false, "busCommand", params.toString(), { ack ->
            assertNotNull(ack)
            ackStatus = ack.optInt("status")
        }, false)
        assertEquals(202, ackStatus)
        assertTrue(transport.commandBody.contains("\"sealed\""))
        assertTrue(!transport.commandBody.contains("interrupt"))
    }

    private class FakeArtifacts : RelayArtifactStore {
        val files = mutableMapOf<String, Pair<String, ByteArray>>()
        override fun cached(fileName: String): String? = files[fileName]?.first
        override fun write(fileName: String, bytes: ByteArray): String? {
            files[fileName] = "/cache/$fileName" to bytes
            return "/cache/$fileName"
        }
    }

    @Test
    fun devices_artifacts_and_notify_work_over_the_protocol_relay() {
        val host = ProtocolCrypto.x25519Generate()
        val transport = FakeTransport(host.privateKey, host.publicKey, "agent-1")
        val secrets = FakeSecrets()
        val artifacts = FakeArtifacts()
        var socket: ((String) -> Unit)? = null
        val creds = RelayStoredProtocol(
            relay = "http://relay.test",
            pairId = "p1",
            clientToken = "ct",
            groupKeyBase64 = busBase64Url(ProtocolCrypto.randomBytes(32)),
            agentId = "agent-1",
        )
        secrets.stored = creds
        transport.groupKey = ProtocolSealing.decode(creds.groupKeyBase64)
        val reloaded = RelayProtocolRuntime(
            transport = object : RelayProtocolTransport by transport {
                override fun openSocket(
                    url: String,
                    headers: Map<String, String>,
                    onOpen: () -> Unit,
                    onFrame: (String) -> Unit,
                    onFailure: (String) -> Unit,
                ): RelayProtocolSocket {
                    socket = onFrame
                    return transport.openSocket(url, headers, onOpen, onFrame, onFailure)
                }
            },
            secrets = secrets,
            schedule = { _, action -> action() },
            nativeCall = { _, method, _, callback, _ ->
                if (method == "subscribe") {
                    callback?.invoke(JSONObject().apply {
                        put("phase", "READY")
                        put("localPort", 9999)
                        put("localToken", "tunnel-token")
                    })
                }
                null
            },
            artifacts = artifacts,
        )
        val rt = reloaded
        rt.handle(true, "subscribe", null, {}, false)
        assertTrue(artifacts.files.values.any { it.second.decodeToString() == "artifact-bytes" }.not())

        var clients = ""
        rt.handle(false, "pairClients", null, { res -> clients = res?.optString("json").orEmpty() }, false)
        assertTrue(clients.contains("小王的手机"), clients)

        var removed = -1
        rt.handle(false, "pairRemoveClient", JSONObject().apply { put("clientId", "c1") }.toString(), { res -> removed = res?.optInt("status") ?: -1 }, false)
        assertEquals(204, removed)

        var fetchState = ""
        rt.handle(false, "busFetchArtifact", JSONObject().apply { put("artifactId", "a".repeat(22)); put("contentType", "image/png") }.toString(), { res ->
            fetchState = res?.optString("state").orEmpty()
            assertTrue(res?.optString("path").orEmpty().startsWith("/cache/"))
        }, false)
        assertEquals("ready", fetchState)

        var uploadState = ""
        rt.handle(false, "busUploadArtifact", JSONObject().apply {
            put("dataBase64", "aGVsbG8=")
            put("contentType", "image/png")
        }.toString(), { res -> uploadState = res?.optString("state").orEmpty() }, false)
        assertEquals("uploaded", uploadState)
        assertTrue(transport.lastUploadBody.isNotBlank())

        socket?.invoke("""{"type":"event","event":{"kind":"notify","notify":{"title":"构建完成","body":"任务好了"}}}""")
        val notify = (rt.handle(false, "busTakeNotify", null, null, true) as DshRelayLocalResult.Value).value?.optString("json").orEmpty()
        assertTrue(notify.contains("构建完成"), notify)
    }
}
