package com.kuikagentbus.protocol

/**
 * 协议 3.x 的加密原语：各平台用系统实现；Android 用 JCA + BouncyCastle 的 X25519
 *
 * JS / iOS 目前只保证编译，调用时抛错；available = false 时上层不要走协议通道
 */
data class X25519KeyPairData(val privateKey: ByteArray, val publicKey: ByteArray)

expect object ProtocolCrypto {
    val available: Boolean

    fun randomBytes(size: Int): ByteArray

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray

    /** AES-256-GCM，返回 密文 ‖ tag */
    fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray

    fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray): ByteArray

    fun x25519Generate(): X25519KeyPairData

    fun x25519Shared(privateKey: ByteArray, publicKey: ByteArray): ByteArray

    fun sha256(bytes: ByteArray): ByteArray
}
