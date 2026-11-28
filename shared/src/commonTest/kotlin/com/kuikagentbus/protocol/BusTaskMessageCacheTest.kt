package com.kuikagentbus.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusTaskMessageCacheTest {
    private fun payload(
        taskId: String = "task-1",
        agentId: String = "agent-1",
        revision: String? = null,
        fetchedAt: String = "2026-11-01T00:00:00Z",
        text: String = "hello",
    ): String {
        val revisionField = revision?.let { "\"revision\":$it," }.orEmpty()
        return """{"taskId":"$taskId","agentId":"$agentId",$revisionField"messages":[{"id":"m1","role":"user","text":"$text"}],"hasMore":false,"fetchedAt":"$fetchedAt"}"""
    }

    private fun revision(entry: BusTaskMessageCacheEntry): Long? {
        val value = busParse(entry.json).jsonObject["revision"]
        return (value as? JsonPrimitive)?.longOrNull
    }

    @Test
    fun missingRevisionGetsAMonotonicTaskLocalRevision() {
        val first = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(fetchedAt = "2020-01-01T00:00:00Z"),
        )
        assertEquals(1L, first?.let(::revision))
        val second = busTaskMessageCacheEntry(
            current = first,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(fetchedAt = "2010-01-01T00:00:00Z", text = "new"),
        )
        assertEquals(2L, second?.let(::revision))
        assertTrue(second?.json?.contains("\"text\":\"new\"") == true)
    }

    @Test
    fun suppliedRevisionMustBeNewerAndIsPreserved() {
        val first = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(revision = "10"),
        )
        assertEquals(10L, first?.let(::revision))
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-1",
                expectedAgentId = "agent-1",
                payloadJson = payload(revision = "10", text = "duplicate"),
            ),
        )
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-1",
                expectedAgentId = "agent-1",
                payloadJson = payload(revision = "9", text = "old"),
            ),
        )
        val next = busTaskMessageCacheEntry(
            current = first,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(revision = "11"),
        )
        assertEquals(11L, next?.let(::revision))
    }

    @Test
    fun taskAndAgentMismatchesAreRejectedBeforeCacheReplacement() {
        val first = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(revision = "1"),
        )
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-2",
                expectedAgentId = "agent-1",
                payloadJson = payload(taskId = "task-2", revision = "2"),
            ),
        )
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-1",
                expectedAgentId = "agent-2",
                payloadJson = payload(agentId = "agent-2", revision = "2"),
            ),
        )
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-1",
                expectedAgentId = "agent-1",
                payloadJson = payload(agentId = "", revision = "2"),
            ),
        )
        assertEquals(1L, first?.let(::revision))
    }

    @Test
    fun revisionsAreIndependentPerTask() {
        val first = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(),
        )
        val otherTask = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-2",
            expectedAgentId = "agent-1",
            payloadJson = payload(taskId = "task-2"),
        )
        assertEquals(1L, first?.let(::revision))
        assertEquals(1L, otherTask?.let(::revision))
    }

    @Test
    fun malformedSuppliedRevisionIsNotSilentlyTreatedAsMissing() {
        for (revision in listOf("0", "-1", "\"7\"", "null", "true")) {
            assertNull(
                busTaskMessageCacheEntry(
                    current = null,
                    taskId = "task-1",
                    expectedAgentId = "agent-1",
                    payloadJson = payload(revision = revision),
                ),
            )
        }
    }

    @Test
    fun persistedEntriesRoundTripForOneHost() {
        val first = requireNotNull(busTaskMessageCacheEntry(null, "task-1", "agent-1", payload(revision = "4")))
        val second = requireNotNull(busTaskMessageCacheEntry(null, "task-2", "agent-1", payload(taskId = "task-2", revision = "9")))
        val encoded = busTaskMessageCacheJson("host-1", listOf(first, second))

        val decoded = busTaskMessageCacheEntries("host-1", encoded)
        assertEquals(listOf(first, second), decoded)
        assertTrue(busTaskMessageCacheEntries("host-2", encoded).isEmpty())
    }

    @Test
    fun persistedEntriesRejectMalformedPayloadAndKeepNewestRevision() {
        val encoded = """{"hostId":"host-1","entries":[{"taskId":"task-1","agentId":"agent-1","json":"{\"taskId\":\"task-1\",\"agentId\":\"agent-1\",\"revision\":3,\"messages\":[]}"},{"taskId":"task-1","agentId":"agent-1","json":"{\"taskId\":\"task-1\",\"agentId\":\"agent-1\",\"revision\":7,\"messages\":[]}"},{"taskId":"task-1","agentId":"agent-1","json":"{\"taskId\":\"task-1\",\"agentId\":\"other\",\"revision\":8,\"messages\":[]}"}]}"""

        val decoded = busTaskMessageCacheEntries("host-1", encoded)
        assertEquals(1, decoded.size)
        assertEquals(7L, decoded.single().revision)
        assertTrue(busTaskMessageCacheEntries("host-1", "{").isEmpty())
    }

    @Test
    fun persistedCacheKeepsNewestEntriesThatFitTheLoadLimit() {
        fun entry(taskId: String, revision: Int, text: String): BusTaskMessageCacheEntry = requireNotNull(
            busTaskMessageCacheEntry(
                current = null,
                taskId = taskId,
                expectedAgentId = "agent-1",
                payloadJson = buildJsonObject {
                    put("taskId", taskId)
                    put("agentId", "agent-1")
                    put("revision", revision)
                    put("messages", JsonArray(listOf(
                        buildJsonObject {
                            put("id", "m1")
                            put("role", "user")
                            put("text", text)
                        },
                    )))
                }.toString(),
            ),
        )
        val oldEntries = (1..100).map { entry("task-old-$it", it, "old-$it") }
        val large = entry("task-large", 200, "x".repeat(8 * 1024 * 1024 - 4096))
        val oversized = entry("task-oversized", 201, "y".repeat(9 * 1024 * 1024))

        val encoded = busTaskMessageCacheJson("host-1", oldEntries + listOf(large, oversized))

        assertTrue(encoded.encodeToByteArray().size <= 8 * 1024 * 1024)
        val decoded = busTaskMessageCacheEntries("host-1", encoded)
        assertTrue(decoded.size < oldEntries.size + 1)
        assertEquals("task-large", decoded.last().taskId)
        assertEquals(200L, decoded.last().revision)
        assertTrue(decoded.none { it.taskId == "task-oversized" })
    }

    @Test
    fun localRevisionCannotOverflow() {
        val first = busTaskMessageCacheEntry(
            current = null,
            taskId = "task-1",
            expectedAgentId = "agent-1",
            payloadJson = payload(revision = Long.MAX_VALUE.toString()),
        )
        assertEquals(Long.MAX_VALUE, first?.let(::revision))
        assertNull(
            busTaskMessageCacheEntry(
                current = first,
                taskId = "task-1",
                expectedAgentId = "agent-1",
                payloadJson = payload(),
            ),
        )
    }
}
