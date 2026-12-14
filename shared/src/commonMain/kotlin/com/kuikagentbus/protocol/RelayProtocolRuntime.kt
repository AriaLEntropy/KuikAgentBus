package com.kuikagentbus.protocol

import com.kuikagentbus.data.connection.DshRelayLocalHandler
import com.kuikagentbus.data.connection.DshRelayLocalResult
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 协议运行时需要的平台边界：异步 HTTP、长连接、协议凭据存储、延迟调度 */
interface RelayProtocolTransport {
    fun http(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        onResult: (status: Int, body: String) -> Unit,
    )

    fun openSocket(
        url: String,
        headers: Map<String, String>,
        onOpen: () -> Unit,
        onFrame: (String) -> Unit,
        onFailure: (String) -> Unit,
    ): RelayProtocolSocket
}

interface RelayProtocolSocket {
    fun close()
}

data class RelayStoredProtocol(
    val relay: String,
    val pairId: String,
    val clientToken: String,
    val groupKeyBase64: String,
    val agentId: String = "",
)

interface RelayProtocolSecretStore {
    fun load(): RelayStoredProtocol?
    fun save(credentials: RelayStoredProtocol)
    fun clear()
}

/**
 * 鸿蒙上的协议 3.x 运行时：隧道连上后升级到协议组，之后按组密钥收快照、发命令。
 *
 * 逻辑在 Shared 里复用 BusStore / ProtocolSealing / RelaySnapshotCodec；
 * 平台调用全部经 RelayProtocolTransport 与模块桥，不直接碰系统 API。
 * 产物拉取/上传还没接，调用返回 offline，避免界面拿到假 ready。
 */
class RelayProtocolRuntime(
    private val transport: RelayProtocolTransport,
    private val secrets: RelayProtocolSecretStore,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val nativeCall: (method: String, params: String?, callback: ((JSONObject?) -> Unit)?, sync: Boolean) -> JSONObject?,
    private val phoneName: String = "HarmonyOS",
) : DshRelayLocalHandler {
    private var credentials: RelayStoredProtocol? = null
    private var groupKey: ByteArray? = null
    private val store = BusStore()
    private var homeJson: String? = null
    private var hostKind: String = ""
    private var socket: RelayProtocolSocket? = null
    private var connecting = false
    private var upgrading = false
    private var tunnelPort = 0
    private var tunnelToken = ""
    private val taskMessages = mutableMapOf<String, Pair<String, String>>()
    private val notifyQueue = ArrayDeque<String>()

    init {
        credentials = secrets.load()
        groupKey = credentials?.let { runCatching { ProtocolSealing.decode(it.groupKeyBase64) }.getOrNull() }
    }

    override fun handle(
        method: String,
        params: String?,
        callback: ((JSONObject?) -> Unit)?,
        sync: Boolean,
    ): DshRelayLocalResult = when (method) {
        // 隧道、扫码仍由 ArkTS 处理；connect / subscribe 只旁听状态里的 loopback 端口和 token
        "scanAndPair", "retryNow", "disconnect", "status" -> DshRelayLocalResult.Unhandled
        "connect", "subscribe" -> {
            val wrapped: (JSONObject?) -> Unit = { state ->
                observeTunnel(state)
                callback?.invoke(state)
            }
            DshRelayLocalResult.Value(nativeCall(method, params, wrapped, false))
        }

        "forget" -> {
            clearProtocol()
            DshRelayLocalResult.Value(
                nativeCall("forget", params, { ok ->
                    clearRuntime()
                    callback?.invoke(ok)
                }, false),
            )
        }

        "busHome" -> value(mapOf("json" to (homeJson ?: "")))
        "busHostKind" -> value(mapOf("kind" to hostKind))
        "busTakeNotify" -> value(mapOf("json" to (notifyQueue.removeFirstOrNull() ?: "")))
        "busTaskMessages" -> {
            val args = jsonParams(params)
            val taskId = args.optString("taskId")
            val agentId = args.optString("agentId")
            val hit = taskMessages[taskId]?.takeIf { it.first == agentId }?.second ?: ""
            value(mapOf("json" to hit))
        }

        "busSkillList" -> value(mapOf("json" to (store.skillList(jsonParams(params).optString("key"))?.toString() ?: "")))
        "busSkillContent" -> value(mapOf("json" to (store.skillContent(jsonParams(params).optString("skillId"))?.toString() ?: "")))
        "switchTo" -> value(mapOf("ok" to false))

        "busCommand" -> {
            val json = jsonParams(params).optString("json")
            if (json.isBlank()) {
                callback?.invoke(obj("status" to 0, "body" to ""))
            } else {
                command(json) { status, body -> callback?.invoke(obj("status" to status, "body" to body)) }
            }
            DshRelayLocalResult.Value(null)
        }

        "pairClients" -> {
            val creds = credentials
            if (creds == null) {
                callback?.invoke(obj("status" to 0, "json" to ""))
            } else {
                transport.http("GET", "${creds.relay.trimEnd('/')}/pair/clients", authHeaders(creds), null) { status, body ->
                    val key = groupKey
                    val clients = if (key != null) decodeProtocolClientList(key, status, body) else null
                    val text = if (clients != null) {
                        obj("clients" to clients.joinToString(",", "[", "]") { c ->
                            "{\"id\":${quote(c.id)},\"name\":${quote(c.name)},\"current\":${c.current}}"
                        }).toString()
                    } else body
                    callback?.invoke(obj("status" to status, "json" to text))
                }
            }
            DshRelayLocalResult.Value(null)
        }

        "pairRemoveClient" -> {
            val id = jsonParams(params).optString("clientId")
            protocolStatus(callback, id.takeIf { it.isNotBlank() }?.let { "DELETE" to "/pair/clients/$it" })
            DshRelayLocalResult.Value(null)
        }

        "pairRevokeGroup" -> {
            val creds = credentials
            if (creds == null) {
                callback?.invoke(obj("status" to 0))
            } else {
                transport.http("POST", "${creds.relay.trimEnd('/')}/pair/revoke", authHeaders(creds), "{}") { status, _ ->
                    if (status in 200..299) clearProtocol()
                    callback?.invoke(obj("status" to status))
                }
            }
            DshRelayLocalResult.Value(null)
        }

        "pairRemoveAgent" -> {
            val id = jsonParams(params).optString("agentId")
            protocolStatus(callback, id.takeIf { it.isNotBlank() }?.let { "DELETE" to "/pair/agents/$it" })
            DshRelayLocalResult.Value(null)
        }

        "busDevices" -> {
            tunnelHttp("GET", "/bus/devices", null) { status, body ->
                callback?.invoke(obj("json" to if (status == 200) body else ""))
            }
            DshRelayLocalResult.Value(null)
        }

        "busRemoveDevice" -> {
            val id = jsonParams(params).optString("clientId")
            tunnelStatus(callback, if (id.isBlank()) null else "/bus/devices/$id/revoke")
            DshRelayLocalResult.Value(null)
        }

        "busRevokeGroup" -> {
            tunnelStatus(callback, "/bus/group/revoke")
            DshRelayLocalResult.Value(null)
        }

        "busFetchArtifact" -> {
            callback?.invoke(obj("state" to "offline", "reason" to "not_wired"))
            DshRelayLocalResult.Value(null)
        }

        "busUploadArtifact" -> {
            callback?.invoke(obj("state" to "offline", "reason" to "not_wired"))
            DshRelayLocalResult.Value(null)
        }

        "busOpenFile" -> {
            callback?.invoke(obj("state" to "failed"))
            DshRelayLocalResult.Value(null)
        }

        else -> DshRelayLocalResult.Unhandled
    }

    private fun value(fields: Map<String, Any?>): DshRelayLocalResult =
        DshRelayLocalResult.Value(JSONObject().apply { fields.forEach { (k, v) -> put(k, v) } })

    private fun obj(vararg pairs: Pair<String, Any?>): JSONObject =
        JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }

    private fun quote(text: String): String =
        "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun jsonParams(params: String?): JSONObject =
        runCatching { JSONObject(params ?: "{}") }.getOrElse { JSONObject() }

    private fun authHeaders(creds: RelayStoredProtocol): Map<String, String> = mapOf(
        "Authorization" to "Bearer ${creds.clientToken}",
        "X-Pair-Id" to creds.pairId,
        "X-Protocol-Version" to "3.1",
    )

    private fun observeTunnel(state: JSONObject?) {
        val phase = state?.optString("phase").orEmpty()
        val port = state?.optInt("localPort") ?: 0
        val token = state?.optString("localToken").orEmpty()
        if (phase == "READY" && port > 0 && token.isNotBlank()) {
            tunnelPort = port
            tunnelToken = token
            onTunnelReady()
        } else {
            tunnelPort = 0
            tunnelToken = ""
        }
    }

    private fun onTunnelReady() {
        if (credentials == null) attemptUpgrade(attempt = 0) else connect()
    }

    private fun attemptUpgrade(attempt: Int) {
        if (upgrading || credentials != null || tunnelPort <= 0) return
        upgrading = true
        transport.http(
            "GET",
            "http://127.0.0.1:$tunnelPort/bus/upgrade-offer",
            mapOf("Authorization" to "Bearer $tunnelToken"),
            null,
        ) { status, body ->
            upgrading = false
            when {
                status == 200 -> claimUpgradeOffer(body)
                status == 404 && attempt < 14 -> schedule(1000L) { attemptUpgrade(attempt + 1) }
            }
        }
    }

    private fun claimUpgradeOffer(body: String) {
        val offer = runCatching { busParse(body).jsonObject }.getOrNull() ?: return
        val relay = offer["relay"]?.jsonPrimitive?.contentOrNull ?: return
        val code = offer["code"]?.jsonPrimitive?.contentOrNull ?: return
        val agentId = offer["agent"]?.jsonPrimitive?.contentOrNull ?: return
        val publicKey = offer["pk"]?.jsonPrimitive?.contentOrNull ?: return
        val key = ProtocolCrypto.randomBytes(ProtocolSealing.PAIR_KEY_BYTES)
        val request = buildClaimRequest(agentId, code, publicKey, phoneName, key)
        val base = relay.trimEnd('/')
        transport.http(
            "POST",
            "$base/pair/claim",
            mapOf("x-protocol-version" to "3.1", "content-type" to "application/json"),
            request,
        ) { status, responseBody ->
            when (val result = parseClaimResponse(base, status, responseBody, key)) {
                is RelayClaimResult.Claimed -> {
                    val saved = RelayStoredProtocol(
                        relay = result.credentials.relayUrl,
                        pairId = result.credentials.pairId,
                        clientToken = result.credentials.clientToken,
                        groupKeyBase64 = busBase64Url(result.credentials.groupKey),
                        agentId = result.credentials.agentId,
                    )
                    credentials = saved
                    groupKey = result.credentials.groupKey
                    secrets.save(saved)
                    connect()
                }

                is RelayClaimResult.Failed -> Unit
            }
        }
    }

    private fun connect() {
        val creds = credentials ?: return
        val key = groupKey ?: return
        if (connecting || socket != null) return
        connecting = true
        val base = creds.relay.trimEnd('/')
        transport.http("GET", "$base/client/snapshot?since=-1", authHeaders(creds), null) { status, body ->
            connecting = false
            when (status) {
                200 -> applySealedSnapshot(body, key)
                401 -> clearProtocol()
                412, 400 -> Unit
                else -> Unit
            }
            if (credentials != null) openSocket(creds)
        }
    }

    private fun openSocket(creds: RelayStoredProtocol) {
        if (socket != null) return
        val base = creds.relay.trimEnd('/').replaceFirst("http", "ws")
        val key = groupKey ?: return
        var failed = false
        socket = transport.openSocket(
            url = "$base/client/ws?since=-1",
            headers = authHeaders(creds),
            onOpen = {},
            onFrame = { text -> handleFrame(text, key) },
            onFailure = { failed = true },
        )
        if (failed) {
            socket = null
            schedule(2000L) { if (credentials != null && tunnelPort > 0) connect() }
        }
    }

    private fun handleFrame(text: String, key: ByteArray) {
        val frame = runCatching { busParse(text).jsonObject }.getOrNull() ?: return
        when (frame["type"]?.jsonPrimitive?.contentOrNull) {
            "snapshot" -> frame["snapshot"]?.let { applySealedSnapshot(it.toString(), key) }
            "event" -> frame["event"]?.let { event ->
                runCatching { store.applyEvent(event) }
                syncTaskMessages()
                if (event is JsonObject) {
                    val payload = event["notify"] as? JsonObject ?: return
                    notifyQueue.addLast(payload.toString())
                }
            }
        }
    }

    private fun applySealedSnapshot(sealedJson: String, key: ByteArray) {
        val plain = runCatching { RelaySnapshotCodec.openSnapshot(sealedJson, key) }.getOrNull() ?: return
        val receipt = runCatching { store.applySnapshot(busParse(plain)) }.getOrNull() ?: return
        hostKind = "agent-host"
        homeJson = store.snapshotJson()
        syncTaskMessages()
        if (receipt.seq >= 0 && credentials?.agentId.isNullOrBlank()) {
            // agentId 由密文快照的 agents 决定，无需在这里回写
        }
    }

    private fun syncTaskMessages() {
        val alive = store.tasks.mapNotNull { (it["id"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }.toSet()
        taskMessages.keys.retainAll(alive)
        store.recentMessages.forEach { payload ->
            val taskId = (payload["taskId"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: return@forEach
            val agentId = (store.taskById(taskId)?.get("agentId") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                ?: return@forEach
            val accepted = busTaskMessageCacheEntry(null, taskId, agentId, payload.toString()) ?: return@forEach
            taskMessages[taskId] = agentId to accepted.json
        }
    }

    private fun command(json: String, onDone: (Int, String) -> Unit) {
        val creds = credentials
        val key = groupKey
        if (creds == null || key == null) {
            onDone(0, "")
            return
        }
        val sealed = runCatching { RelaySnapshotCodec.sealCommand(json, key) }.getOrNull()
        if (sealed == null) {
            onDone(0, "")
            return
        }
        transport.http(
            "POST",
            "${creds.relay.trimEnd('/')}/client/commands",
            authHeaders(creds) + ("content-type" to "application/json"),
            sealed,
        ) { status, body -> onDone(status, body) }
    }

    private fun protocolStatus(callback: ((JSONObject?) -> Unit)?, call: Pair<String, String>?) {
        val creds = credentials
        if (creds == null || call == null) {
            callback?.invoke(obj("status" to 0))
            return
        }
        transport.http(call.first, "${creds.relay.trimEnd('/')}${call.second}", authHeaders(creds), "{}") { status, _ ->
            callback?.invoke(obj("status" to status))
        }
    }

    private fun tunnelHttp(
        method: String,
        path: String,
        body: String?,
        onDone: (Int, String) -> Unit,
    ) {
        if (tunnelPort <= 0 || tunnelToken.isBlank()) {
            onDone(0, "")
            return
        }
        transport.http(
            method,
            "http://127.0.0.1:$tunnelPort$path",
            mapOf("Authorization" to "Bearer $tunnelToken", "content-type" to "application/json"),
            body,
        ) { status, response -> onDone(status, response) }
    }

    private fun tunnelStatus(callback: ((JSONObject?) -> Unit)?, path: String?) {
        if (path == null) {
            callback?.invoke(obj("status" to 0))
            return
        }
        tunnelHttp("POST", path, "{}") { status, _ -> callback?.invoke(obj("status" to status)) }
    }

    private fun clearProtocol() {
        credentials = null
        groupKey = null
        secrets.clear()
        socket?.close()
        socket = null
    }

    private fun clearRuntime() {
        homeJson = null
        hostKind = ""
        taskMessages.clear()
        notifyQueue.clear()
    }
}
