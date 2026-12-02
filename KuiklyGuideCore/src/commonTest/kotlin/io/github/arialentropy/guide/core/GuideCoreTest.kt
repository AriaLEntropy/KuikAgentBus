package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals

class GuideCoreTest {

    @Test
    fun callerSuppliedStepsAdvanceWithoutBusinessStates() {
        val session = GuideSession()

        session.dispatch(
            GuideEvent.Start(
                sessionId = "library-tour",
                steps = listOf(
                    GuideStep(id = "first", targetId = "first.button", pageScope = "home"),
                    GuideStep(id = "second", targetId = "second.button", pageScope = "settings"),
                ),
            ),
        )

        assertEquals(GuideState.Active(stepIndex = 0, generation = 1L), session.state)
        assertEquals("first", session.stepId)
        assertEquals("first.button", session.currentStep?.targetId)

        session.dispatch(GuideEvent.Next)

        assertEquals(GuideState.Active(stepIndex = 1, generation = 2L), session.state)
        assertEquals("second", session.stepId)
        assertEquals("second.button", session.currentStep?.targetId)

        session.dispatch(GuideEvent.Next)

        assertEquals(GuideState.Completed, session.state)
    }
}
