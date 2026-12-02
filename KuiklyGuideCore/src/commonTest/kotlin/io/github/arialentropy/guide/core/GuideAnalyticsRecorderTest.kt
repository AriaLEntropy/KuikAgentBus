package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals

class GuideAnalyticsRecorderTest {

    private val events = mutableListOf<GuideAnalyticsEvent>()
    private val recorder = GuideAnalyticsRecorder { events += it }

    private fun active(index: Int) = GuideState.Active(
        stepIndex = index,
        generation = 1L,
    )

    private fun session(
        id: String = "paged",
        state: GuideState,
        steps: List<GuideStep> = listOf(
            GuideStep("s0", "", "paged", GuideMode.PAGED),
            GuideStep("s1", "", "paged", GuideMode.PAGED),
        ),
    ): GuideSession = GuideSession().also { s ->
        s.dispatch(GuideEvent.Start(id, steps))
        when (state) {
            is GuideState.Active -> if (state.stepIndex > 0) {
                s.dispatch(
                    GuideEvent.PagedPageChanged(
                        id,
                        s.stepId,
                        s.generation,
                        state.stepIndex,
                    ),
                )
            }

            GuideState.Completed -> s.dispatch(GuideEvent.Complete)
            GuideState.Skipped -> s.dispatch(GuideEvent.Skip)
            is GuideState.Failed -> s.dispatch(
                if (state.reason == GuideFailure.TargetTimeout) {
                    GuideEvent.TargetTimeout(id, s.stepId, s.generation)
                } else {
                    GuideEvent.TargetLost(id, s.stepId, s.generation)
                },
            )

            GuideState.Idle -> Unit
        }
    }

    @Test
    fun startEmitsStartedThenFirstStep() {
        recorder.onSession(session(state = active(0)))

        assertEquals(listOf("guide_started", "guide_step_shown"), events.map { it.name })
        assertEquals(listOf(-1, 0), events.map { it.stepIndex })
    }

    @Test
    fun unchangedSessionEmitsNothing() {
        val s = session(state = active(1))
        recorder.onSession(s)
        events.clear()

        recorder.onSession(s)

        assertEquals(emptyList(), events.map { it.name })
    }

    @Test
    fun completedEmitsOnce() {
        recorder.onSession(session(state = GuideState.Completed))

        assertEquals(listOf("guide_completed"), events.map { it.name })
    }

    @Test
    fun skippedEmitsOnce() {
        recorder.onSession(session(id = "skip", state = GuideState.Skipped))

        assertEquals(listOf("guide_skipped"), events.map { it.name })
    }

    @Test
    fun targetTimeoutEmitsWaitTimeout() {
        recorder.onSession(session(id = "timeout", state = GuideState.Failed(GuideFailure.TargetTimeout)))

        assertEquals(listOf("guide_target_wait_timeout"), events.map { it.name })
    }

    @Test
    fun targetLostEmitsRenderFallback() {
        recorder.onSession(session(id = "lost", state = GuideState.Failed(GuideFailure.TargetLost)))

        assertEquals(listOf("guide_render_fallback"), events.map { it.name })
    }

    @Test
    fun restoredSessionSkipsStartedAndStepShown() {
        recorder.onSession(session(state = active(1)), restored = true)

        assertEquals(listOf("guide_restored"), events.map { it.name })
        assertEquals(1, events.single().stepIndex)
    }

    @Test
    fun stepChangeEmitsStepShown() {
        val s = session(state = active(0))
        recorder.onSession(s)
        events.clear()

        s.dispatch(GuideEvent.PagedPageChanged("paged", s.stepId, s.generation, 1))
        recorder.onSession(s)

        assertEquals(listOf("guide_step_shown"), events.map { it.name })
        assertEquals(1, events.single().stepIndex)
    }
}
