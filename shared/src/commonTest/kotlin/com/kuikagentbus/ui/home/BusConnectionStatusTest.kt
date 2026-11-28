package com.kuikagentbus.ui.home

import com.kuikagentbus.data.connection.DshRelayPhase
import com.kuikagentbus.data.connection.DshRelayState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BusConnectionStatusTest {

    @Test
    fun syncedSnapshotHidesNotice() {
        assertNull(busConnectionNotice(DshRelayState(phase = DshRelayPhase.READY), now = 1_000L, hasSnapshot = true))
    }

    @Test
    fun connectingAndHandshakingUseRequirementCopy() {
        listOf(DshRelayPhase.CONNECTING, DshRelayPhase.HANDSHAKING).forEach { phase ->
            val notice = busConnectionNotice(DshRelayState(phase = phase), now = 1_000L, hasSnapshot = false)
            assertEquals(BusConnectionNoticeKind.Connecting, notice?.kind)
            assertEquals("正在连接电脑…", notice?.message)
        }
    }

    @Test
    fun reconnectCountdownRoundsUpAndOffersImmediateRetry() {
        val notice = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.RECONNECTING, retryAt = 3_001L),
            now = 1_000L,
            hasSnapshot = true,
        )
        assertEquals(BusConnectionNoticeKind.Reconnecting, notice?.kind)
        assertEquals("连接已断开，3 秒后重试", notice?.message)
        assertEquals("立即重试", notice?.action)
    }

    @Test
    fun elapsedRetryNeverDisplaysZeroSeconds() {
        val notice = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.RECONNECTING, retryAt = 999L),
            now = 1_000L,
            hasSnapshot = false,
        )
        assertEquals("连接已断开，即将重试", notice?.message)
    }

    @Test
    fun countdownDoesNotRestartTransientNotice() {
        val first = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.RECONNECTING, retryAt = 3_001L),
            now = 1_000L,
            hasSnapshot = true,
        )
        val next = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.RECONNECTING, retryAt = 3_001L),
            now = 1_500L,
            hasSnapshot = true,
        )
        assertEquals(busConnectionNoticeKey(first), busConnectionNoticeKey(next))
    }

    @Test
    fun retryCycleDoesNotRestartTransientNotice() {
        val connecting = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.CONNECTING),
            now = 1_000L,
            hasSnapshot = true,
        )
        val reconnecting = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.RECONNECTING, retryAt = 3_000L),
            now = 1_000L,
            hasSnapshot = true,
        )
        assertEquals(busConnectionNoticeKey(connecting), busConnectionNoticeKey(reconnecting))
    }

    @Test
    fun failedAttemptDoesNotStartNewEpisode() {
        val connecting = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.CONNECTING),
            now = 1_000L,
            hasSnapshot = true,
        )
        assertEquals(
            busConnectionNoticeKey(connecting),
            busConnectionNoticeKey(null, DshRelayPhase.ERROR),
        )
    }

    @Test
    fun removedAndUpgradeNoticesOverrideCachedSnapshot() {
        val removed = busConnectionNotice(
            DshRelayState(phase = DshRelayPhase.REMOVED),
            now = 1_000L,
            hasSnapshot = true,
        )
        assertEquals(BusConnectionNoticeKind.Removed, removed?.kind)
        assertEquals("这台电脑已解除配对", removed?.message)
        assertEquals("重新扫码", removed?.action)

        listOf("请升级 App", "请升级电脑端程序").forEach { message ->
            val upgrade = busConnectionNotice(
                DshRelayState(phase = DshRelayPhase.READY, upgrade = message),
                now = 1_000L,
                hasSnapshot = true,
            )
            assertEquals(BusConnectionNoticeKind.Upgrade, upgrade?.kind)
            assertEquals(message, upgrade?.message)
        }
    }
}
