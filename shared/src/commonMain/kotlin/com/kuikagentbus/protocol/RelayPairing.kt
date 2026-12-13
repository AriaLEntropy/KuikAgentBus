package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Relay 的极简 HTTP 边界，Android 用 OkHttp 实现，测试用假客户端 */
data class RelayHttpResponse(val status: Int, val body: String)

interface RelayHttpClient {
    suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): RelayHttpResponse
}

data class RelayCredentials(
    val relayUrl: String,
    val pairId: String,
    val clientToken: String,
    val groupKey: ByteArray,
    val agentId: String = "",
)

sealed interface RelayClaimResult {
    data class Claimed(val credentials: RelayCredentials) : RelayClaimResult
    data class Failed(val status: Int, val error: String) : RelayClaimResult
}

/**
 * 手机用电脑 offer 里的注册码建组：生成组密钥 K，封给 offer.publicKey，
 * 把自己的名字也封好，一起交给 /pair/claim
 */
suspend fun claimRelayPair(
    relayUrl: String,
    agentId: String,
    code: String,
    offerPublicKeyBase64url: String,
    phoneName: String,
    http: RelayHttpClient,
): RelayClaimResult {
    val groupKey = ProtocolCrypto.randomBytes(ProtocolSealing.PAIR_KEY_BYTES)
    return claimWithEnvelope(relayUrl, agentId, code, offerPublicKeyBase64url, phoneName, groupKey, http)
}

fun buildClaimRequest(
    agentId: String,
    code: String,
    offerPublicKeyBase64url: String,
    phoneName: String,
    groupKey: ByteArray,
): String {
    val envelope = sealKeyEnvelope(groupKey, offerPublicKeyBase64url, agentId)
    val sealedName = ProtocolSealer(groupKey).seal(JsonPrimitive(phoneName), "client")
    return buildJsonObject {
        put("code", code)
        put("sealedName", sealedName)
        put(
            "keyEnvelope",
            buildJsonObject {
                put("epk", envelope.epk)
                put("sealed", envelope.sealed)
            },
        )
    }.toString()
}

fun buildPhoneClaimRequest(code: String, phoneName: String, groupKey: ByteArray): String {
    val sealedName = ProtocolSealer(groupKey).seal(JsonPrimitive(phoneName), "client")
    return buildJsonObject {
        put("code", code)
        put("sealedName", sealedName)
    }.toString()
}

fun parseClaimResponse(
    relayUrl: String,
    status: Int,
    body: String,
    groupKey: ByteArray,
): RelayClaimResult {
    if (status != 201) {
        val error = runCatching {
            Json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content
        }.getOrNull() ?: "claim_failed"
        return RelayClaimResult.Failed(status, error)
    }
    val claimed = runCatching { Json.parseToJsonElement(body).jsonObject }
        .getOrElse { return RelayClaimResult.Failed(status, "claim_response_invalid") }
    val pairId = claimed["pairId"]?.jsonPrimitive?.content
    val clientToken = claimed["clientToken"]?.jsonPrimitive?.content
    if (pairId.isNullOrEmpty() || clientToken.isNullOrEmpty()) {
        return RelayClaimResult.Failed(status, "claim_response_invalid")
    }
    val agentId = (claimed["agents"] as? kotlinx.serialization.json.JsonArray)
        ?.firstOrNull()?.jsonObject?.get("agentId")?.jsonPrimitive?.content.orEmpty()
    return RelayClaimResult.Claimed(
        RelayCredentials(
            relayUrl = relayUrl.trimEnd('/'),
            pairId = pairId,
            clientToken = clientToken,
            groupKey = groupKey,
            agentId = agentId,
        ),
    )
}

internal suspend fun claimWithEnvelope(
    relayUrl: String,
    agentId: String,
    code: String,
    offerPublicKeyBase64url: String,
    phoneName: String,
    groupKey: ByteArray,
    http: RelayHttpClient,
): RelayClaimResult {
    val body = buildClaimRequest(agentId, code, offerPublicKeyBase64url, phoneName, groupKey)
    val response = http.post(
        "${relayUrl.trimEnd('/')}/pair/claim",
        mapOf(
            "x-protocol-version" to "3.1",
            "content-type" to "application/json",
        ),
        body,
    )
    return parseClaimResponse(relayUrl, response.status, response.body, groupKey)
}

/** 已有的组：用手机邀请码加入，不需要信封（组密钥在发起手机上） */
suspend fun claimRelayPhone(
    relayUrl: String,
    code: String,
    phoneName: String,
    groupKey: ByteArray,
    http: RelayHttpClient,
): RelayClaimResult {
    val body = buildPhoneClaimRequest(code, phoneName, groupKey)
    val response = http.post(
        "${relayUrl.trimEnd('/')}/pair/claim",
        mapOf(
            "x-protocol-version" to "3.1",
            "content-type" to "application/json",
        ),
        body,
    )
    return parseClaimResponse(relayUrl, response.status, response.body, groupKey)
}

/** 推送设备登记：token、平台、环境，手机名用组密钥封在 sealedName 里 */
fun buildDeviceRequest(
    phoneName: String,
    groupKey: ByteArray,
    token: String,
    platform: String,
    environment: String,
): String {
    val sealedName = ProtocolSealer(groupKey).seal(JsonPrimitive(phoneName), "client")
    return buildJsonObject {
        put("token", token)
        put("platform", platform)
        put("environment", environment)
        put("sealedName", sealedName)
    }.toString()
}

sealed interface RelayDeviceResult {
    data object Registered : RelayDeviceResult
    data class Failed(val status: Int, val error: String) : RelayDeviceResult
}

suspend fun registerRelayDevice(
    credentials: RelayCredentials,
    pushToken: String,
    platform: String,
    environment: String,
    phoneName: String,
    http: RelayHttpClient,
): RelayDeviceResult {
    val body = buildDeviceRequest(phoneName, credentials.groupKey, pushToken, platform, environment)
    val response = http.post(
        "${credentials.relayUrl.trimEnd('/')}/client/devices",
        mapOf(
            "x-protocol-version" to "3.1",
            "x-pair-id" to credentials.pairId,
            "authorization" to "Bearer ${credentials.clientToken}",
            "content-type" to "application/json",
        ),
        body,
    )
    return parseDeviceResponse(response.status, response.body)
}

fun parseDeviceResponse(status: Int, body: String): RelayDeviceResult {
    if (status == 204) return RelayDeviceResult.Registered
    val error = runCatching {
        Json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content
    }.getOrNull() ?: "device_failed"
    return RelayDeviceResult.Failed(status, error)
}

/** FR-3.6：GET /pair/clients（协议 3.9）里的一条手机记录 */
data class RelayClientEntry(val id: String, val name: String, val current: Boolean)

/**
 * 解开协议版手机列表里的 sealedName：名字用组密钥按 AAD `client` 封，
 * 解不开或没带名字时退回「手机」，不影响整份列表。
 * 非 200 或响应结构不对返回 null，调用方保留原始 JSON 做兜底。
 */
fun decodeProtocolClientList(
    groupKey: ByteArray,
    status: Int,
    body: String,
): List<RelayClientEntry>? {
    if (status != 200) return null
    val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val clients = root["clients"] as? JsonArray ?: return null
    val sealer = ProtocolSealer(groupKey)
    return clients.mapNotNull { item ->
        val client = item as? JsonObject ?: return@mapNotNull null
        val id = client["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val sealed = client["sealedName"]?.jsonPrimitive?.contentOrNull
        val name = sealed
            ?.let { runCatching { sealer.open(it, "client").jsonPrimitive.content }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: "手机"
        RelayClientEntry(id, name, client["current"]?.jsonPrimitive?.booleanOrNull == true)
    }
}
