package com.kuikagentbus.protocol

/** 鸿蒙上的协议加密：全部经 ArkTS 同步模块调 cryptoFramework 的同步 API */
actual object ProtocolCrypto {
    actual val available: Boolean get() = OhosRelayPlatform.bridge != null

    private fun call(op: String, args: Map<String, String> = emptyMap(), size: Int = 0): Map<String, String> {
        val bridge = OhosRelayPlatform.bridge ?: throw UnsupportedOperationException("protocol bridge not installed")
        return bridge.crypto(op, args, size)
    }

    actual fun randomBytes(size: Int): ByteArray = hexToBytes(call("random", size = size)["value"] ?: "")
    actual fun sha256(bytes: ByteArray): ByteArray = hexToBytes(call("sha256", mapOf("data" to bytesToHex(bytes)))["value"] ?: "")
    actual fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray =
        hexToBytes(call("hkdf", mapOf("ikm" to bytesToHex(ikm), "salt" to bytesToHex(salt), "info" to bytesToHex(info)), length)["value"] ?: "")

    actual fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray =
        hexToBytes(call("aesSeal", mapOf("key" to bytesToHex(key), "nonce" to bytesToHex(nonce), "plain" to bytesToHex(plaintext), "aad" to bytesToHex(aad)))["value"] ?: "")

    actual fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray): ByteArray =
        hexToBytes(call("aesOpen", mapOf("key" to bytesToHex(key), "nonce" to bytesToHex(nonce), "body" to bytesToHex(ciphertextAndTag), "aad" to bytesToHex(aad)))["value"] ?: "")

    actual fun x25519Generate(): X25519KeyPairData {
        val result = call("x25519Keypair")
        return X25519KeyPairData(hexToBytes(result["private"] ?: ""), hexToBytes(result["public"] ?: ""))
    }

    actual fun x25519Shared(privateKey: ByteArray, publicKey: ByteArray): ByteArray =
        hexToBytes(call("x25519Shared", mapOf("private" to bytesToHex(privateKey), "public" to bytesToHex(publicKey)))["value"] ?: "")
}

private const val HEX = "0123456789abcdef"

internal fun bytesToHex(bytes: ByteArray): String {
    val out = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        val v = b.toInt() and 0xff
        out.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
    }
    return out.toString()
}

internal fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "bad hex" }
    val out = ByteArray(hex.length / 2)
    for (i in out.indices) {
        out[i] = ((HEX.indexOf(hex[i * 2]) shl 4) or HEX.indexOf(hex[i * 2 + 1])).toByte()
    }
    return out
}
