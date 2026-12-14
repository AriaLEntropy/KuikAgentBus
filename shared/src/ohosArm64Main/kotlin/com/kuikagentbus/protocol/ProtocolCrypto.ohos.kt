package com.kuikagentbus.protocol

/**
 * 鸿蒙上的协议加密占位。
 *
 * 鸿蒙宿主的 Relay 运行时用 ArkTS 的 CryptoArchitectureKit 实现加密和密封，
 * Shared 里这条 Kotlin 路径暂时用不到；先让 ohosArm64 能编译出 .so。
 * 真要在这里改用 Kotlin 路径时，用 NDK 的 libohcrypto 补 cinterop 再替换。
 */
actual object ProtocolCrypto {
    actual val available: Boolean = false

    actual fun randomBytes(size: Int): ByteArray = throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun aesGcmSeal(
        key: ByteArray,
        nonce: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun aesGcmOpen(
        key: ByteArray,
        nonce: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun x25519Generate(): X25519KeyPairData =
        throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun x25519Shared(privateKey: ByteArray, publicKey: ByteArray): ByteArray =
        throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")

    actual fun sha256(bytes: ByteArray): ByteArray =
        throw UnsupportedOperationException("protocol crypto not wired on HarmonyOS yet")
}
