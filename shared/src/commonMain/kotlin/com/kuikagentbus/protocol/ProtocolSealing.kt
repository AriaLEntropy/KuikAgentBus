package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 协议 3.x 的信封与组密钥派生；Relay 不解密，手机与电脑各实现一份 */
object ProtocolSealing {
    const val CONTENT_INFO = "botbus/v1/content"
    const val NOTIFY_INFO = "botbus/v1/notify"
    const val KEY_ENVELOPE_INFO = "botbus/v1/key-envelope"
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    const val ENVELOPE_VERSION: Byte = 1
    const val PAIR_KEY_BYTES = 32

    /** 键按字典序递归排序、无多余空白；与 Swift ProtocolJSON 对齐 */
    fun canonicalJson(element: JsonElement): String = when (element) {
        is JsonObject -> element.entries
            .sortedBy { it.key }
            .joinToString(",", "{", "}") { (key, value) ->
                "${JsonPrimitive(key)}:${canonicalJson(value)}"
            }

        is JsonArray -> element.joinToString(",", "[", "]") { canonicalJson(it) }
        else -> element.toString()
    }

    fun sealRaw(key: ByteArray, plaintext: ByteArray, aad: String): ByteArray {
        val nonce = ProtocolCrypto.randomBytes(NONCE_BYTES)
        val body = ProtocolCrypto.aesGcmSeal(key, nonce, plaintext, aad.encodeToByteArray())
        return ByteArray(1 + NONCE_BYTES + body.size).also { out ->
            out[0] = ENVELOPE_VERSION
            nonce.copyInto(out, 1)
            body.copyInto(out, 1 + NONCE_BYTES)
        }
    }

    fun openRaw(key: ByteArray, envelope: ByteArray, aad: String): ByteArray {
        require(envelope.size >= 1 + NONCE_BYTES + TAG_BYTES) { "信封长度不足" }
        require(envelope[0] == ENVELOPE_VERSION) { "不支持的信封版本" }
        val nonce = envelope.copyOfRange(1, 1 + NONCE_BYTES)
        val body = envelope.copyOfRange(1 + NONCE_BYTES, envelope.size)
        return ProtocolCrypto.aesGcmOpen(key, nonce, body, aad.encodeToByteArray())
    }

    fun encode(envelope: ByteArray): String = busBase64Url(envelope)

    fun decode(text: String): ByteArray {
        require(text.isNotEmpty() && text.all { it in BASE64URL_CHARS }) { "非规范 base64url" }
        val builder = StringBuilder(text)
        while (builder.length % 4 != 0) builder.append('=')
        val table = BASE64URL_ALPHABET
        val out = ByteArray(builder.length / 4 * 3)
        var written = 0
        var index = 0
        while (index < builder.length) {
            var chunk = 0
            for (position in 0 until 4) {
                val char = builder[index + position]
                chunk = (chunk shl 6) or if (char == '=') 0 else table.indexOf(char)
            }
            out[written++] = ((chunk shr 16) and 0xff).toByte()
            if (builder[index + 2] != '=') out[written++] = ((chunk shr 8) and 0xff).toByte()
            if (builder[index + 3] != '=') out[written++] = (chunk and 0xff).toByte()
            index += 4
        }
        return out.copyOf(written)
    }

    fun fingerprint(masterKey: ByteArray): String =
        ProtocolCrypto.sha256(masterKey).take(4).joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }

    private val BASE64URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val BASE64URL_CHARS = BASE64URL_ALPHABET.toSet() + '='
}

class ProtocolSealer(
    masterKey: ByteArray,
    purpose: String = ProtocolSealing.CONTENT_INFO,
) {
    private val key = ProtocolCrypto.hkdfSha256(
        masterKey,
        ByteArray(0),
        purpose.encodeToByteArray(),
        ProtocolSealing.PAIR_KEY_BYTES,
    )

    fun sealRaw(plaintext: ByteArray, aad: String): String =
        ProtocolSealing.encode(ProtocolSealing.sealRaw(key, plaintext, aad))

    fun openRaw(sealed: String, aad: String): ByteArray =
        ProtocolSealing.openRaw(key, ProtocolSealing.decode(sealed), aad)

    fun seal(element: JsonElement, aad: String): String =
        sealRaw(ProtocolSealing.canonicalJson(element).encodeToByteArray(), aad)

    fun open(sealed: String, aad: String): JsonElement =
        Json.parseToJsonElement(openRaw(sealed, aad).decodeToString())
}

data class KeyEnvelopeData(val epk: String, val sealed: String)

/** 手机侧：把组密钥封给电脑 offer 里的临时公钥 */
fun sealKeyEnvelope(
    masterKey: ByteArray,
    macPublicKeyBase64url: String,
    agentId: String,
): KeyEnvelopeData {
    val phone = ProtocolCrypto.x25519Generate()
    val macPublic = ProtocolSealing.decode(macPublicKeyBase64url)
    val shared = ProtocolCrypto.x25519Shared(phone.privateKey, macPublic)
    val wrapping = ProtocolCrypto.hkdfSha256(
        shared,
        macPublic,
        ProtocolSealing.KEY_ENVELOPE_INFO.encodeToByteArray(),
        ProtocolSealing.PAIR_KEY_BYTES,
    )
    val sealed = ProtocolSealing.sealRaw(wrapping, masterKey, "key-envelope:$agentId")
    return KeyEnvelopeData(epk = busBase64Url(phone.publicKey), sealed = ProtocolSealing.encode(sealed))
}

/** 电脑侧测试/兼容用：用 offer 的临时私钥解开信封 */
fun openKeyEnvelope(
    envelope: KeyEnvelopeData,
    macPrivateKey: ByteArray,
    macPublicKey: ByteArray,
    agentId: String,
): ByteArray {
    val phonePublic = ProtocolSealing.decode(envelope.epk)
    val shared = ProtocolCrypto.x25519Shared(macPrivateKey, phonePublic)
    val wrapping = ProtocolCrypto.hkdfSha256(
        shared,
        macPublicKey,
        ProtocolSealing.KEY_ENVELOPE_INFO.encodeToByteArray(),
        ProtocolSealing.PAIR_KEY_BYTES,
    )
    return ProtocolSealing.openRaw(
        wrapping,
        ProtocolSealing.decode(envelope.sealed),
        "key-envelope:$agentId",
    )
}
