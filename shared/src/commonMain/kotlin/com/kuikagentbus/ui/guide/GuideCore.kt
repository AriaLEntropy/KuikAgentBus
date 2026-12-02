package com.kuikagentbus.ui.guide

internal enum class GuideFailure { TargetTimeout, TargetLost }

internal enum class GuideMode { SPOTLIGHT, PAGED }

internal data class GuideStep(
    val id: String,
    val targetId: String,
    val pageScope: String,
    val mode: GuideMode = GuideMode.SPOTLIGHT,
)

internal sealed interface GuideState {
    data object Idle : GuideState
    data class Active(val stepIndex: Int, val generation: Long) : GuideState
    data object Completed : GuideState
    data object Skipped : GuideState
    data class Failed(val reason: GuideFailure) : GuideState
}

internal sealed interface GuideEvent {
    data class Start(
        val sessionId: String,
        val steps: List<GuideStep>,
        val initialIndex: Int = 0,
    ) : GuideEvent
    data object Next : GuideEvent
    data object Previous : GuideEvent
    data object Complete : GuideEvent
    data object Skip : GuideEvent
    data class PagedPageChanged(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
        val index: Int,
    ) : GuideEvent
    data class TargetReady(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
        val frame: GuideFrame,
    ) : GuideEvent
    data class TargetLost(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
    ) : GuideEvent
    data class TargetTimeout(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
    ) : GuideEvent
}

internal class GuideSession {
    var state: GuideState = GuideState.Idle
        private set
    var sessionId: String = ""
        private set
    var targetFrame: GuideFrame? = null
        private set

    private var steps: List<GuideStep> = emptyList()

    val currentStep: GuideStep?
        get() = (state as? GuideState.Active)?.let { steps.getOrNull(it.stepIndex) }

    val generation: Long
        get() = (state as? GuideState.Active)?.generation ?: 0L

    val stepId: String
        get() = currentStep?.id.orEmpty()

    val currentMode: GuideMode?
        get() = currentStep?.mode

    val showsTarget: Boolean
        get() = state is GuideState.Active && currentMode == GuideMode.SPOTLIGHT

    fun dispatch(event: GuideEvent) {
        if (state is GuideState.Completed || state is GuideState.Skipped || state is GuideState.Failed) return
        when (event) {
            is GuideEvent.Start -> {
                sessionId = event.sessionId
                steps = event.steps.toList()
                transition(
                    if (steps.isEmpty()) {
                        GuideState.Completed
                    } else {
                        GuideState.Active(
                            stepIndex = event.initialIndex.coerceIn(0, steps.lastIndex),
                            generation = 1L,
                        )
                    },
                )
            }

            GuideEvent.Skip -> transition(GuideState.Skipped)
            GuideEvent.Complete -> transition(GuideState.Completed)
            GuideEvent.Previous -> {
                val current = state as? GuideState.Active ?: return
                if (current.stepIndex > 0) {
                    transition(
                        GuideState.Active(
                            stepIndex = current.stepIndex - 1,
                            generation = current.generation + 1L,
                        ),
                    )
                }
            }

            GuideEvent.Next -> {
                val current = state as? GuideState.Active ?: return
                transition(
                    if (current.stepIndex + 1 >= steps.size) {
                        GuideState.Completed
                    } else {
                        GuideState.Active(
                            stepIndex = current.stepIndex + 1,
                            generation = current.generation + 1L,
                        )
                    },
                )
            }

            is GuideEvent.TargetReady -> if (matchesCurrent(event.sessionId, event.stepId, event.generation)) {
                targetFrame = event.frame
            }

            is GuideEvent.PagedPageChanged -> {
                val current = state as? GuideState.Active ?: return
                if (matchesCurrent(event.sessionId, event.stepId, event.generation) &&
                    currentMode == GuideMode.PAGED &&
                    event.index in steps.indices &&
                    event.index != current.stepIndex
                ) {
                    transition(
                        GuideState.Active(
                            stepIndex = event.index,
                            generation = current.generation + 1L,
                        ),
                    )
                }
            }

            is GuideEvent.TargetLost -> if (matchesCurrent(event.sessionId, event.stepId, event.generation)) {
                transition(GuideState.Failed(GuideFailure.TargetLost))
            }

            is GuideEvent.TargetTimeout -> if (matchesCurrent(event.sessionId, event.stepId, event.generation)) {
                transition(GuideState.Failed(GuideFailure.TargetTimeout))
            }
        }
    }

    private fun transition(next: GuideState) {
        if (next != state) targetFrame = null
        state = next
    }

    private fun matchesCurrent(eventSessionId: String, eventStepId: String, eventGeneration: Long): Boolean =
        sessionId == eventSessionId && stepId == eventStepId && generation == eventGeneration
}
