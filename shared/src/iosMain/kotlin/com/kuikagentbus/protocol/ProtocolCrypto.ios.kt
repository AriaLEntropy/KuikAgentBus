package com.kuikagentbus.protocol

actual object ProtocolCrypto {
    actual val available: Boolean = false

    actual fun randomBytes(size: Int): ByteArray = throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun aesGcmSeal(
        key: ByteArray,
        nonce: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun aesGcmOpen(
        key: ByteArray,
        nonce: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray,
    ): ByteArray = throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun x25519Generate(): X25519KeyPairData =
        throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun x25519Shared(privateKey: ByteArray, publicKey: ByteArray): ByteArray =
        throw UnsupportedOperationException("protocol crypto unavailable on iOS")

    actual fun sha256(bytes: ByteArray): ByteArray =
        throw UnsupportedOperationException("protocol crypto unavailable on iOS")
}
