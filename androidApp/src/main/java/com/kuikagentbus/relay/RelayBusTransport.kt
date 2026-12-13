package com.kuikagentbus.relay

import com.kuikagentbus.protocol.BusHttpResult
import com.kuikagentbus.protocol.BusSocket
import com.kuikagentbus.protocol.BusTransport
import com.kuikagentbus.protocol.RelayCredentials
import com.kuikagentbus.protocol.RelaySnapshotCodec
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * 协议 3.x 的手机侧 BusTransport：HTTP 与 WebSocket 直连 Relay
 *
 * 对上层保持 Bus Host 的明文形状；快照在这里解封，命令在这里封装
 */
class RelayBusTransport(
    private val credentials: RelayCredentials,
) : BusTransport {
    private val json = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    private val relayBase = credentials.relayUrl.trimEnd('/')
    private val authHeaders = mapOf(
        "Authorization" to "Bearer ${credentials.clientToken}",
        "X-Pair-Id" to credentials.pairId,
        "X-Protocol-Version" to "3.1",
    )

    override suspend fun request(method: String, path: String, body: String?): BusHttpResult {
        val pathname = path.substringBefore('?')
        return when {
            method.equals("GET", true) && pathname == "/bus/snapshot" -> fetchSnapshot(path.substringAfter('?', ""))
            method.equals("POST", true) && pathname == "/bus/commands" ->
                sendCommand(body ?: return BusHttpResult.Failure("empty command"))
            else -> BusHttpResult.Failure("relay transport does not implement $method $path")
        }
    }

    override fun openSocket(
        path: String,
        onOpen: () -> Unit,
        onFrame: (String) -> Unit,
        onFailure: (String) -> Unit,
    ): BusSocket {
        val since = path.substringAfter("since=", "-1").substringBefore('&')
        val url = "${relayBase.replaceFirst("http", "ws")}/client/ws?since=$since"
        val request = Request.Builder().url(url).apply {
            authHeaders.forEach { (key, value) -> header(key, value) }
        }.build()
        val socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onOpen()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val frame = Json.parseToJsonElement(text).jsonObject
                        when (frame["type"]?.jsonPrimitive?.content) {
                            "snapshot" -> {
                                val sealed = frame["snapshot"]?.toString()
                                    ?: return@runCatching
                                val plain = RelaySnapshotCodec.openSnapshot(sealed, credentials.groupKey)
                                onFrame(snapshotFrame(plain))
                            }

                            "changed" -> {
                                val snapshot = fetchSnapshot("")
                                if (snapshot is BusHttpResult.Http && snapshot.status == 200) {
                                    onFrame(snapshotFrame(snapshot.body))
                                }
                            }
                        }
                    }.onFailure { onFailure(it.message ?: "relay frame invalid") }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onFailure("${t.message ?: "relay socket failed"} (${response?.code ?: 0})")
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (code != 1000) onFailure("relay socket closed $code $reason")
                }
            },
        )
        return object : BusSocket {
            override fun close() {
                socket.close(1000, "client closed")
                socket.cancel()
            }
        }
    }

    private fun fetchSnapshot(query: String): BusHttpResult {
        val suffix = if (query.isBlank()) "" else "?$query"
        val request = Request.Builder()
            .url("$relayBase/client/snapshot$suffix")
            .apply { authHeaders.forEach { (key, value) -> header(key, value) } }
            .get()
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (response.code == 304) return BusHttpResult.Http(304, "")
                val body = response.body?.string().orEmpty()
                if (response.code != 200) return BusHttpResult.Http(response.code, body)
                BusHttpResult.Http(200, RelaySnapshotCodec.openSnapshot(body, credentials.groupKey))
            }
        }.getOrElse { BusHttpResult.Failure(it.message ?: "relay snapshot failed") }
    }

    private fun sendCommand(commandJson: String): BusHttpResult {
        val sealed = runCatching {
            RelaySnapshotCodec.sealCommand(commandJson, credentials.groupKey)
        }.getOrElse { return BusHttpResult.Failure(it.message ?: "command seal failed") }
        val request = Request.Builder()
            .url("$relayBase/client/commands")
            .apply { authHeaders.forEach { (key, value) -> header(key, value) } }
            .post(sealed.toRequestBody(json))
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                BusHttpResult.Http(response.code, response.body?.string().orEmpty())
            }
        }.getOrElse { BusHttpResult.Failure(it.message ?: "relay command failed") }
    }

    private fun snapshotFrame(plainSnapshot: String): String = buildJsonObject {
        put("type", "snapshot")
        put("snapshot", Json.parseToJsonElement(plainSnapshot))
    }.toString()
}
