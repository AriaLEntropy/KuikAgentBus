package com.kuikagentbus.ui.guide

internal enum class GuideProgressStatus {
    IN_PROGRESS,
    COMPLETED,
    SKIPPED,
}

internal data class GuideProgress(
    val sessionId: String,
    val specVersion: Int,
    val lastStepIndex: Int,
    val status: GuideProgressStatus,
    val updatedAt: Long,
)

internal interface GuideProgressStorage {
    fun load(sessionId: String): GuideProgress?
    fun save(progress: GuideProgress)
    fun clear(sessionId: String)
}

internal class GuideProgressRecorder(
    private val storage: GuideProgressStorage,
    private val specVersion: Int,
    private val now: () -> Long,
) {
    private var sessionId = ""
    private var lastActiveIndex = 0
    private var lastSavedStatus: GuideProgressStatus? = null
    private var lastSavedIndex = -1

    fun onSession(session: GuideSession) {
        val id = session.sessionId
        if (id.isBlank()) return
        if (id != sessionId) {
            sessionId = id
            lastActiveIndex = 0
            lastSavedStatus = null
            lastSavedIndex = -1
        }

        val status = when (val state = session.state) {
            is GuideState.Active -> {
                lastActiveIndex = state.stepIndex
                GuideProgressStatus.IN_PROGRESS
            }

            GuideState.Completed -> GuideProgressStatus.COMPLETED
            GuideState.Skipped -> GuideProgressStatus.SKIPPED
            else -> return
        }
        if (status == lastSavedStatus && lastActiveIndex == lastSavedIndex) return

        storage.save(
            GuideProgress(
                sessionId = id,
                specVersion = specVersion,
                lastStepIndex = lastActiveIndex,
                status = status,
                updatedAt = now(),
            ),
        )
        lastSavedStatus = status
        lastSavedIndex = lastActiveIndex
    }
}
