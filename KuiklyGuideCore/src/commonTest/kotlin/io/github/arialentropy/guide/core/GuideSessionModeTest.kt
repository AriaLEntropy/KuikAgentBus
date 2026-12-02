package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuideSessionModeTest {

    @Test
    fun pagedStepKeepsSpotlightTargetHidden() {
        val session = GuideSession()

        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(
                    GuideStep(
                        id = "connect",
                        targetId = "",
                        pageScope = "paged",
                        mode = GuideMode.PAGED,
                    ),
                ),
            ),
        )

        assertEquals(GuideState.Active(stepIndex = 0, generation = 1L), session.state)
        assertEquals(GuideMode.PAGED, session.currentStep?.mode)
        assertFalse(session.showsTarget)
    }

    @Test
    fun oneSessionMovesBetweenPagedAndSpotlightSteps() {
        val session = GuideSession()

        session.dispatch(
            GuideEvent.Start(
                sessionId = "mixed-tour",
                steps = listOf(
                    GuideStep("connect", "", "paged", GuideMode.PAGED),
                    GuideStep("select-agent", "home.agentAvatar", "home"),
                    GuideStep("approve", "", "paged", GuideMode.PAGED),
                ),
            ),
        )

        assertFalse(session.showsTarget)

        session.dispatch(GuideEvent.Next)

        assertEquals(GuideMode.SPOTLIGHT, session.currentStep?.mode)
        assertTrue(session.showsTarget)

        session.dispatch(GuideEvent.Next)

        assertEquals(GuideMode.PAGED, session.currentStep?.mode)
        assertFalse(session.showsTarget)
        assertEquals(null, session.targetFrame)
    }

    @Test
    fun previousReturnsToTheEarlierStepWithoutEndingTheSession() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "mixed-tour",
                steps = listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                ),
            ),
        )
        session.dispatch(GuideEvent.Next)

        session.dispatch(GuideEvent.Previous)

        assertEquals(GuideState.Active(stepIndex = 0, generation = 3L), session.state)
    }

    @Test
    fun previousOnFirstStepKeepsTheSessionOnFirstStep() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                ),
            ),
        )

        session.dispatch(GuideEvent.Previous)

        assertEquals(GuideState.Active(stepIndex = 0, generation = 1L), session.state)
    }

    @Test
    fun completeEndsAnActiveSession() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(GuideStep("first", "", "paged", GuideMode.PAGED)),
            ),
        )

        session.dispatch(GuideEvent.Complete)

        assertEquals(GuideState.Completed, session.state)
    }

    @Test
    fun startCanResumeAtGivenPage() {
        val session = GuideSession()

        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                    GuideStep("third", "", "paged", GuideMode.PAGED),
                ),
                initialIndex = 2,
            ),
        )

        assertEquals(GuideState.Active(2, 1L), session.state)
        assertEquals("third", session.stepId)
    }

    @Test
    fun pagedPageChangedMovesTheSharedStepIndex() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                    GuideStep("third", "", "paged", GuideMode.PAGED),
                ),
            ),
        )

        session.dispatch(GuideEvent.PagedPageChanged("paged-tour", "first", 1L, 2))

        assertEquals(GuideState.Active(stepIndex = 2, generation = 2L), session.state)
        assertEquals("third", session.stepId)
    }

    @Test
    fun stalePagedPageChangedIsIgnored() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                ),
            ),
        )

        session.dispatch(GuideEvent.PagedPageChanged("paged-tour", "first", 0L, 1))
        session.dispatch(GuideEvent.PagedPageChanged("paged-tour", "first", 1L, 3))

        assertEquals(GuideState.Active(stepIndex = 0, generation = 1L), session.state)
    }

    @Test
    fun terminalSessionIgnoresPreviousAndComplete() {
        val session = GuideSession()
        session.dispatch(
            GuideEvent.Start(
                sessionId = "paged-tour",
                steps = listOf(GuideStep("first", "", "paged", GuideMode.PAGED)),
            ),
        )
        session.dispatch(GuideEvent.Skip)

        session.dispatch(GuideEvent.Previous)
        session.dispatch(GuideEvent.Complete)

        assertEquals(GuideState.Skipped, session.state)
    }
}
