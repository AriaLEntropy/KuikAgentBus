package com.kuikagentbus.ui.guide

internal data class GuideAnalyticsEvent(
    val name: String,
    val sessionId: String,
    val stepId: String = "",
    val stepIndex: Int = -1,
    val mode: GuideMode? = null,
    val reason: String = "",
)

internal fun interface GuideAnalyticsSink {
    fun track(event: GuideAnalyticsEvent)
}

/**
 * 把统一会话的状态变化翻译成埋点事件；只在状态真正变化时上报。
 * 恢复由调用方显式传入 restored，避免把普通进入记成恢复。
 */
internal class GuideAnalyticsRecorder(
    private val sink: GuideAnalyticsSink,
) {
    private var sessionId = ""
    private var stepId = ""
    private var stepIndex = -1
    private var terminal: GuideState? = null

    fun onSession(session: GuideSession, restored: Boolean = false) {
        val id = session.sessionId
        if (id.isBlank()) return
        if (id != sessionId) {
            sessionId = id
            stepId = ""
            stepIndex = -1
            terminal = null
            val active = session.state as? GuideState.Active
            if (active == null) {
                emitTerminal(session)
                return
            }
            if (restored && active.stepIndex > 0) {
                stepId = session.stepId
                stepIndex = active.stepIndex
                emit(session, "guide_restored", active.stepIndex)
                return
            }
            emit(session, "guide_started", -1)
        }
        when (val state = session.state) {
            is GuideState.Active -> {
                if (state.stepIndex != stepIndex || session.stepId != stepId) {
                    emit(session, "guide_step_shown", state.stepIndex)
                }
                stepId = session.stepId
                stepIndex = state.stepIndex
                terminal = null
            }

            GuideState.Completed, GuideState.Skipped, is GuideState.Failed -> emitTerminal(session)
            GuideState.Idle -> Unit
        }
    }

    private fun emitTerminal(session: GuideSession) {
        val name = when (val state = session.state) {
            GuideState.Completed -> "guide_completed"
            GuideState.Skipped -> "guide_skipped"
            is GuideState.Failed -> when (state.reason) {
                GuideFailure.TargetTimeout -> "guide_target_wait_timeout"
                GuideFailure.TargetLost -> "guide_render_fallback"
            }

            else -> return
        }
        if (terminal == session.state) return
        terminal = session.state
        emit(session, name, stepIndex)
    }

    private fun emit(session: GuideSession, name: String, index: Int) {
        sink.track(
            GuideAnalyticsEvent(
                name = name,
                sessionId = session.sessionId,
                stepId = session.stepId,
                stepIndex = index,
                mode = session.currentMode,
                reason = (session.state as? GuideState.Failed)?.reason?.name.orEmpty(),
            ),
        )
    }
}
