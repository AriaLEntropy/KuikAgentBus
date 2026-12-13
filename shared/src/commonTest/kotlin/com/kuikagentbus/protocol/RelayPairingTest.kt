package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelayPairingTest {

    @Test
    fun claimRequestSealsTheGroupKeyToTheOffer() {
        if (!ProtocolCrypto.available) return
        val mac = ProtocolCrypto.x25519Generate()
        val groupKey = ProtocolCrypto.randomBytes(ProtocolSealing.PAIR_KEY_BYTES)
        val body = buildClaimRequest(
            agentId = "agent_mac",
            code = "123456",
            offerPublicKeyBase64url = busBase64Url(mac.publicKey),
            phoneName = "我的手机",
            groupKey = groupKey,
        )
        val sent = Json.parseToJsonElement(body).jsonObject
        assertEquals("123456", sent["code"]!!.jsonPrimitive.content)
        val envelope = KeyEnvelopeData(
            epk = sent["keyEnvelope"]!!.jsonObject["epk"]!!.jsonPrimitive.content,
            sealed = sent["keyEnvelope"]!!.jsonObject["sealed"]!!.jsonPrimitive.content,
        )
        val openedKey = openKeyEnvelope(envelope, mac.privateKey, mac.publicKey, "agent_mac")
        assertTrue(openedKey.contentEquals(groupKey))

        val sealedName = sent["sealedName"]!!.jsonPrimitive.content
        val name = ProtocolSealer(groupKey).open(sealedName, "client")
        assertEquals("\"我的手机\"", name.toString())
    }

    @Test
    fun claimResponseParsesCredentialsOrRelayErrors() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val claimed = parseClaimResponse(
            relayUrl = "http://192.168.1.10:8787/",
            status = 201,
            body = """{"pairId":"pair_1","clientToken":"token_1","agents":[]}""",
            groupKey = groupKey,
        )
        assertTrue(claimed is RelayClaimResult.Claimed)
        val credentials = (claimed as RelayClaimResult.Claimed).credentials
        assertEquals("pair_1", credentials.pairId)
        assertEquals("token_1", credentials.clientToken)
        assertEquals("http://192.168.1.10:8787", credentials.relayUrl)

        val failed = parseClaimResponse(
            relayUrl = "http://relay.test",
            status = 404,
            body = """{"error":"not_found"}""",
            groupKey = groupKey,
        )
        assertTrue(failed is RelayClaimResult.Failed)
        assertEquals(404, (failed as RelayClaimResult.Failed).status)
        assertEquals("not_found", failed.error)
    }

    @Test
    fun protocolClientListDecodesSealedNamesAndMarksTheCurrentPhone() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(ProtocolSealing.PAIR_KEY_BYTES)
        val sealedName = ProtocolSealer(groupKey).seal(JsonPrimitive("小红的手机"), "client")
        val body = """
            {"clients":[
              {"id":"client_1","current":true,"addedAt":"2026-12-13T00:00:00.000Z"},
              {"id":"client_2","sealedName":"$sealedName","current":false,"addedAt":"2026-12-13T00:00:00.000Z"}
            ]}
        """.trimIndent()
        val clients = decodeProtocolClientList(groupKey, 200, body)
        assertEquals(2, clients?.size)
        assertEquals("client_1", clients!![0].id)
        assertEquals("手机", clients[0].name)
        assertTrue(clients[0].current)
        assertEquals("client_2", clients[1].id)
        assertEquals("小红的手机", clients[1].name)
        assertFalse(clients[1].current)
    }

    @Test
    fun protocolClientListKeepsUnknownNamesAndRejectsErrorResponses() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(ProtocolSealing.PAIR_KEY_BYTES)
        val clients = decodeProtocolClientList(
            groupKey,
            200,
            """{"clients":[{"id":"client_1","sealedName":"not-an-envelope"}]}""",
        )
        assertEquals("手机", clients?.first()?.name)

        assertEquals(null, decodeProtocolClientList(groupKey, 401, """{"error":"unauthorized"}"""))
        assertEquals(null, decodeProtocolClientList(groupKey, 200, "not json"))
    }
}
