package com.kuikagentbus.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelaySnapshotCodecTest {

    private fun sealedSnapshot(groupKey: ByteArray): String {
        val sealer = ProtocolSealer(groupKey)
        val agentId = "agent_x"
        return buildJsonObject {
            put(
                "agents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("agentId", agentId)
                            put("online", true)
                            put("lastSeenAt", "2026-12-09T00:00:00Z")
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonObject {
                                        put("agentId", agentId)
                                        put("name", "办公室电脑")
                                        put("platform", "windows")
                                    },
                                    "agent:$agentId",
                                ),
                            )
                        },
                    )
                },
            )
            put(
                "tasks",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", "t1")
                            put("agentId", agentId)
                            put("updatedAt", "2026-12-09T01:00:00Z")
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonObject {
                                        put("id", "t1")
                                        put("agentId", agentId)
                                        put("title", "任务一")
                                        put("status", "running")
                                    },
                                    "task:$agentId:t1",
                                ),
                            )
                        },
                    )
                },
            )
            put(
                "projects",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("agentId", agentId)
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonArray {
                                        add(
                                            buildJsonObject {
                                                put("agentId", agentId)
                                                put("path", "/work/demo")
                                                put("name", "demo")
                                            },
                                        )
                                    },
                                    "projects:$agentId",
                                ),
                            )
                        },
                    )
                },
            )
            put(
                "recentResults",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("commandId", "c1")
                            put("finishedAt", "2026-12-09T02:00:00Z")
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonObject {
                                        put("commandId", "c1")
                                        put("ok", true)
                                    },
                                    "result:c1",
                                ),
                            )
                        },
                    )
                },
            )
            put(
                "recentMessages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("taskId", "t1")
                            put("agentId", agentId)
                            put("fetchedAt", "2026-12-09T03:00:00Z")
                            put(
                                "sealed",
                                sealer.seal(
                                    buildJsonObject {
                                        put("taskId", "t1")
                                        put("messages", buildJsonArray {})
                                    },
                                    "messages:$agentId:t1",
                                ),
                            )
                        },
                    )
                },
            )
            put("seq", 7)
            put("generatedAt", "2026-12-09T03:00:00Z")
        }.toString()
    }

    @Test
    fun sealedSnapshotOpensIntoThePlainStoreShape() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val opened = Json.parseToJsonElement(
            RelaySnapshotCodec.openSnapshot(sealedSnapshot(groupKey), groupKey),
        ).jsonObject

        val agent = opened["agents"]!!.jsonArray[0].jsonObject
        assertEquals("办公室电脑", agent["name"]!!.jsonPrimitive.content)
        assertEquals(true, agent["online"]!!.jsonPrimitive.content.toBoolean())

        val task = opened["tasks"]!!.jsonArray[0].jsonObject
        assertEquals("任务一", task["title"]!!.jsonPrimitive.content)

        assertEquals("/work/demo", opened["projects"]!!.jsonArray[0].jsonObject["path"]!!.jsonPrimitive.content)
        assertEquals("c1", opened["recentResults"]!!.jsonArray[0].jsonObject["commandId"]!!.jsonPrimitive.content)
        assertEquals("t1", opened["recentMessages"]!!.jsonArray[0].jsonObject["taskId"]!!.jsonPrimitive.content)
        assertEquals(7, opened["seq"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun wrongKeyLeavesArraysEmptyInsteadOfCrashing() {
        if (!ProtocolCrypto.available) return
        val opened = Json.parseToJsonElement(
            RelaySnapshotCodec.openSnapshot(
                sealedSnapshot(ProtocolCrypto.randomBytes(32)),
                ProtocolCrypto.randomBytes(32),
            ),
        ).jsonObject
        assertTrue(opened["tasks"]!!.jsonArray.isEmpty())
        assertTrue(opened["agents"]!!.jsonArray.isEmpty())
    }

    @Test
    fun commandRoundTripsThroughSealing() {
        if (!ProtocolCrypto.available) return
        val groupKey = ProtocolCrypto.randomBytes(32)
        val plain = buildJsonObject {
            put("id", "c1")
            put("agentId", "agent_x")
            put("createdAt", "2026-12-09T01:00:00Z")
            put("kind", "interrupt")
            put(
                "interrupt",
                buildJsonObject { put("taskId", "t1") },
            )
        }.toString()
        val sealed = RelaySnapshotCodec.sealCommand(plain, groupKey)
        val outer = Json.parseToJsonElement(sealed).jsonObject
        assertEquals("c1", outer["id"]!!.jsonPrimitive.content)
        assertEquals("agent_x", outer["agentId"]!!.jsonPrimitive.content)

        val opened = Json.parseToJsonElement(
            RelaySnapshotCodec.openCommand(sealed, groupKey),
        ).jsonObject
        assertEquals("interrupt", opened["kind"]!!.jsonPrimitive.content)
        assertEquals(
            "t1",
            opened["interrupt"]!!.jsonObject["taskId"]!!.jsonPrimitive.content,
        )
    }
}
