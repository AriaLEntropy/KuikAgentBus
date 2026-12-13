package com.kuikagentbus.relay

import android.os.Build
import android.util.Log
import com.kuikagentbus.protocol.RelayClaimResult
import com.kuikagentbus.protocol.RelayDeviceResult
import com.kuikagentbus.protocol.registerRelayDevice
import com.kuikagentbus.protocol.claimRelayPair
import com.kuikagentbus.protocol.busBase64Url
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 隧道已连上电脑端程序后，尝试无感升级到协议组：
 * 取 /bus/upgrade-offer → /pair/claim 拿协议凭据 → 组密钥和 token 存进 Keystore 封装
 */
internal object RelayUpgrade {
    private const val TAG = "RelayUpgrade"
    private val attempted = ConcurrentHashMap.newKeySet<String>()
    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

    fun attempt(
        port: Int,
        token: String,
        hostId: String,
        notes: DshRelaySecrets,
    ) {
        if (port <= 0 || token.isBlank()) return
        if (notes.protocol() != null) return
        val key = "$hostId|$port|$token"
        if (!attempted.add(key)) return
        thread(name = "relay-upgrade", isDaemon = true) {
            val completed = runCatching { run(port, token, notes) }
                .onFailure { Log.w(TAG, "protocol upgrade failed: ${it.message}") }
                .getOrDefault(false)
            if (!completed) attempted.remove(key)
        }
    }

    private fun run(port: Int, tunnelToken: String, notes: DshRelaySecrets): Boolean {
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/bus/upgrade-offer")
            .header("Authorization", "Bearer $tunnelToken")
            .get()
            .build()
        var offerJson: kotlinx.serialization.json.JsonObject? = null
        for (attempt in 0 until 15) {
            val code = client.newCall(request).execute().use { response ->
                if (response.code == 200) {
                    offerJson = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
                }
                response.code
            }
            if (offerJson != null) break
            if (code != 404) return false
            Thread.sleep(1000)
        }
        val offer = offerJson ?: return false
        val relay = offer["relay"]?.jsonPrimitive?.content ?: return false
        val code = offer["code"]?.jsonPrimitive?.content ?: return false
        val agentId = offer["agent"]?.jsonPrimitive?.content ?: return false
        val publicKey = offer["pk"]?.jsonPrimitive?.content ?: return false

        val phoneName = runCatching { Build.MODEL.ifBlank { "Android" } }.getOrDefault("Android")
        val result = runBlocking {
            claimRelayPair(
                relayUrl = relay,
                agentId = agentId,
                code = code,
                offerPublicKeyBase64url = publicKey,
                phoneName = phoneName,
                http = OkHttpRelayHttpClient,
            )
        }
        when (result) {
            is RelayClaimResult.Claimed -> {
                val credentials = result.credentials
                notes.saveProtocol(
                    relay = credentials.relayUrl,
                    pairId = credentials.pairId,
                    clientToken = credentials.clientToken,
                    groupKeyBase64 = busBase64Url(credentials.groupKey),
                    agentId = credentials.agentId,
                )
                Log.i(TAG, "protocol pair claimed")
                val pushToken = PushTokenProvider.token
                if (!pushToken.isNullOrBlank()) {
                    runBlocking {
                        val result = registerRelayDevice(
                            credentials = credentials,
                            pushToken = pushToken,
                            platform = "android",
                            environment = "production",
                            phoneName = phoneName,
                            http = OkHttpRelayHttpClient,
                        )
                        if (result !is RelayDeviceResult.Registered) {
                            Log.w(TAG, "push device registration failed: $result")
                        }
                    }
                }
                return true
            }

            is RelayClaimResult.Failed -> {
                Log.w(TAG, "claim failed ${result.status} ${result.error}")
                return false
            }
        }
    }
}
