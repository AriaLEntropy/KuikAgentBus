package com.kuikagentbus.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BusLocalHiddenTasksTest {
    private class MemoryCache : BusSnapshotCache {
        val values = mutableMapOf<String, String>()
        var loadCalls = 0
        var acceptWrites = true

        override fun load(scopeId: String): String? {
            loadCalls++
            return values[scopeId]
        }

        override fun save(scopeId: String, value: String) {
            if (acceptWrites) values[scopeId] = value
        }

        override fun clear(scopeId: String) {
            if (acceptWrites) values.remove(scopeId)
        }
    }

    @Test
    fun hiddenBaselineSurvivesReloadAndIsScopedByComputerAndAgent() {
        val cache = MemoryCache()
        BusLocalHiddenTasks(cache).hide(
            hostId = "host-a",
            agentId = "claude:one",
            taskId = "task-a",
            updatedAt = "2026-11-26T10:00:00Z",
        )

        val reloaded = BusLocalHiddenTasks(cache)
        assertTrue(reloaded.isHidden("host-a", "claude:one", "task-a", "2026-11-26T10:00:00Z"))
        assertFalse(reloaded.isHidden("host-a", "codex:one", "task-a", "2026-11-26T10:00:00Z"))
        assertFalse(reloaded.isHidden("host-b", "claude:one", "task-a", "2026-11-26T10:00:00Z"))
        assertEquals(setOf("bus:hidden:host-a"), cache.values.keys)
    }

    @Test
    fun newerTaskActivityRestoresItAndClearsPersistedBaseline() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)
        hidden.hide("host-a", "claude:one", "task-a", "2026-11-26T10:00:00Z")

        assertFalse(hidden.reconcile("host-a", listOf(BusLocalTaskVersion("claude:one", "task-a", "2026-11-26T10:00:00Z"))))
        assertTrue(hidden.isHidden("host-a", "claude:one", "task-a", "2026-11-26T10:00:00Z"))
        assertFalse(hidden.reconcile("host-a", listOf(BusLocalTaskVersion("claude:one", "task-a", "2026-11-26T09:59:59Z"))))

        assertTrue(hidden.reconcile("host-a", listOf(BusLocalTaskVersion("claude:one", "task-a", "2026-11-26T10:00:01Z"))))
        assertFalse(hidden.isHidden("host-a", "claude:one", "task-a", "2026-11-26T10:00:01Z"))
        assertNull(cache.values["bus:hidden:host-a"])
        assertFalse(BusLocalHiddenTasks(cache).reconcile("host-a", emptyList()))
    }

    @Test
    fun undoRemovesOnlyTheRequestedBaseline() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)
        hidden.hide("host-a", "claude:one", "task-a", "t1")
        hidden.hide("host-a", "claude:one", "task-b", "t2")

        val undone = hidden.undo("host-a", "claude:one", "task-a")

        assertEquals(BusLocalHiddenTask("claude:one", "task-a", "t1"), undone)
        assertFalse(hidden.isHidden("host-a", "claude:one", "task-a", "t1"))
        assertTrue(hidden.isHidden("host-a", "claude:one", "task-b", "t2"))
    }

    @Test
    fun corruptStorageDoesNotHideOrCrash() {
        val cache = MemoryCache()
        cache.values["bus:hidden:host-a"] = "not-json"
        val hidden = BusLocalHiddenTasks(cache)

        assertFalse(hidden.isHidden("host-a", "claude:one", "task-a", "t1"))
        assertFalse(hidden.reconcile("host-a", listOf(BusLocalTaskVersion("claude:one", "task-a", "t2"))))
        assertNotNull(cache.values["bus:hidden:host-a"])
    }

    @Test
    fun missingTaskVersionCannotCreateHiddenBaseline() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)

        assertNull(hidden.hide("host-a", "claude:one", "task-a", ""))
        assertFalse(hidden.isHidden("host-a", "claude:one", "task-a", "t1"))
        assertTrue(cache.values.isEmpty())
    }

    @Test
    fun failedWriteDoesNotReportTaskAsRemoved() {
        val cache = MemoryCache().apply { acceptWrites = false }
        val hidden = BusLocalHiddenTasks(cache)

        assertNull(hidden.hide("host-a", "claude:one", "task-a", "t1"))
        assertTrue(cache.values.isEmpty())
    }

    @Test
    fun failedUndoDoesNotReportTaskAsRestored() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)
        hidden.hide("host-a", "claude:one", "task-a", "t1")
        cache.acceptWrites = false

        assertNull(hidden.undo("host-a", "claude:one", "task-a"))
        assertTrue(hidden.isHidden("host-a", "claude:one", "task-a", "t1"))
    }

    @Test
    fun bulkVisibilityChecksLoadHiddenBaselinesOnce() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)
        hidden.hide("host-a", "claude:one", "task-a", "t1")
        hidden.hide("host-a", "claude:one", "task-b", "t2")
        cache.loadCalls = 0

        val baselines = hidden.snapshot("host-a")

        assertNotNull(baselines)
        repeat(100) {
            assertTrue(hidden.isHidden(baselines, "claude:one", "task-a", "t1"))
            assertFalse(hidden.isHidden(baselines, "codex:one", "task-a", "t1"))
        }
        assertEquals(1, cache.loadCalls)
    }

    @Test
    fun clearingComputerAlsoClearsHiddenBaselines() {
        val cache = MemoryCache()
        val hidden = BusLocalHiddenTasks(cache)
        hidden.hide("host-a", "claude:one", "task-a", "t1")
        hidden.hide("host-b", "claude:one", "task-a", "t1")

        hidden.clear("host-a")

        assertNull(cache.values["bus:hidden:host-a"])
        assertTrue(BusLocalHiddenTasks(cache).isHidden("host-b", "claude:one", "task-a", "t1"))
    }

    @Test
    fun activeRelayHostWinsOverNewerStoredProfileForLocalState() {
        assertEquals(
            "host-b",
            busHomeKnownHostId(
                activeRelayHostId = "host-b",
                profileHostId = "host-a",
                routeHostId = "",
                defaultRemoteProfileId = "default",
            ),
        )
    }

    @Test
    fun relayHiddenStateFailsClosedUntilActiveHostIsKnown() {
        assertEquals(
            "",
            busHomeHiddenHostId(
                connectionMode = "relay",
                activeRelayHostId = "",
                cachedHostId = "host-a",
                knownHostId = "host-a",
                snapshotAgentId = "snapshot-a",
            ),
        )
    }

    @Test
    fun relayAcceptsSnapshotWithIndependentBusAgentId() {
        assertTrue(
            busHomeSnapshotUsable(
                connectionMode = "relay",
                activeRelayHostId = "host-b",
                hasDevice = true,
            ),
        )
        assertFalse(
            busHomeSnapshotUsable(
                connectionMode = "relay",
                activeRelayHostId = "",
                hasDevice = true,
            ),
        )
        assertFalse(
            busHomeSnapshotUsable(
                connectionMode = "relay",
                activeRelayHostId = "host-b",
                hasDevice = false,
            ),
        )
    }
}
