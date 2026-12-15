package com.kuikagentbus.protocol

/** 鸿蒙平台桥：协议层只声明需要什么，ArkTS 侧用系统 API 完成 */
interface OhosRelayBridge {
    /** op: random/sha256/hkdf/aesSeal/aesOpen/x25519Keypair/x25519Shared；入参与回包用十六进制字符串 */
    fun crypto(op: String, args: Map<String, String>, size: Int = 0): Map<String, String>
}

object OhosRelayPlatform {
    var bridge: OhosRelayBridge? = null
}
