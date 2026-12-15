package com.kuikagentbus.protocol

/** 鸿蒙平台桥：协议层只声明需要什么，ArkTS 侧用系统 API 完成 */
interface OhosRelayBridge {
    /** op: random/sha256/hkdf/aesSeal/aesOpen/x25519Keypair/x25519Shared；入参与回包用十六进制字符串 */
    fun crypto(op: String, args: Map<String, String>, size: Int = 0): Map<String, String>

    fun http(method: String, url: String, headers: Map<String, String>, body: String?, onResult: (Int, String) -> Unit)

    fun openSocket(
        url: String,
        headers: Map<String, String>,
        onOpen: () -> Unit,
        onFrame: (String) -> Unit,
        onFailure: (String) -> Unit,
    ): RelayProtocolSocket

    fun secretsLoad(): RelayStoredProtocol?
    fun secretsSave(credentials: RelayStoredProtocol)
    fun secretsClear()
    fun schedule(delayMs: Long, action: () -> Unit)
    fun artifactCached(fileName: String): String?
    fun artifactWrite(fileName: String, bytesHex: String): String?
}

object OhosRelayPlatform {
    var bridge: OhosRelayBridge? = null
}
