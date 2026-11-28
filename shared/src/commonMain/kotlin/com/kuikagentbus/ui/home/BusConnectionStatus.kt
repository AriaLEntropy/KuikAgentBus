package com.kuikagentbus.ui.home

import com.kuikagentbus.data.connection.DshRelayPhase
import com.kuikagentbus.data.connection.DshRelayState

internal enum class BusConnectionNoticeKind { Connecting, Reconnecting, Upgrade, Removed }

internal data class BusConnectionNotice(
    val kind: BusConnectionNoticeKind,
    val message: String,
    val action: String = "",
)

/** FR-4.6：只把连接状态映射成临时提示；已同步且持有快照时不显示 */
internal fun busConnectionNotice(
    state: DshRelayState,
    now: Long,
    hasSnapshot: Boolean,
): BusConnectionNotice? {
    if (state.phase == DshRelayPhase.REMOVED) {
        return BusConnectionNotice(BusConnectionNoticeKind.Removed, "这台电脑已解除配对", "重新扫码")
    }
    if (state.upgrade.isNotBlank()) {
        return BusConnectionNotice(BusConnectionNoticeKind.Upgrade, state.upgrade)
    }
    if (state.phase == DshRelayPhase.READY && hasSnapshot) return null
    if (state.phase == DshRelayPhase.RECONNECTING) {
        val remaining = state.retryAt - now
        val message = if (remaining <= 0L) "连接已断开，即将重试" else {
            val seconds = (remaining + 999L) / 1_000L
            "连接已断开，$seconds 秒后重试"
        }
        return BusConnectionNotice(BusConnectionNoticeKind.Reconnecting, message, "立即重试")
    }
    return when (state.phase) {
        DshRelayPhase.CONNECTING, DshRelayPhase.HANDSHAKING, DshRelayPhase.PAIRING, DshRelayPhase.READY ->
            BusConnectionNotice(BusConnectionNoticeKind.Connecting, "正在连接电脑…")
        else -> null
    }
}

/** 连接中、失败与重连中属于同一段连接事件；倒计时和自动重试都不重新弹提示 */
internal fun busConnectionNoticeKey(
    notice: BusConnectionNotice?,
    phase: DshRelayPhase? = null,
): String = notice?.let {
    val kind = when (it.kind) {
        BusConnectionNoticeKind.Connecting,
        BusConnectionNoticeKind.Reconnecting -> "connection"
        else -> it.kind.name
    }
    "$kind:${if (it.kind == BusConnectionNoticeKind.Upgrade) it.message else ""}"
} ?: if (phase == DshRelayPhase.ERROR) "connection:" else ""
