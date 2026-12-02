package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuideSessionStoreTest {

    private val steps = listOf(
        GuideStep(id = "first", targetId = "first.button", pageScope = "home"),
        GuideStep(id = "second", targetId = "second.button", pageScope = "settings"),
    )

    @Test
    fun newStartReplacesFinishedSession() {
        GuideSessionStore.start("first", steps)
        GuideSessionStore.dispatch(GuideEvent.Skip)

        GuideSessionStore.start("second", steps)

        assertEquals("second", GuideSessionStore.session.sessionId)
        assertEquals(GuideState.Active(0, 1L), GuideSessionStore.session.state)
        GuideSessionStore.dispatch(GuideEvent.Skip)
    }

    @Test
    fun dispatchNotifiesSubscribedObserver() {
        GuideSessionStore.start("session", steps)
        val observed = mutableListOf<GuideState>()
        val unsubscribe = GuideSessionStore.observe { observed.add(it.state) }
        observed.clear()

        GuideSessionStore.dispatch(GuideEvent.Next)
        unsubscribe()

        assertEquals(listOf<GuideState>(GuideState.Active(1, 2L)), observed)
        GuideSessionStore.dispatch(GuideEvent.Skip)
        assertTrue(observed.size == 1)
    }

    @Test
    fun emptyStepListCompletesImmediately() {
        GuideSessionStore.start("empty", emptyList())

        assertEquals(GuideState.Completed, GuideSessionStore.session.state)
    }

    @Test
    fun pagedSessionUsesTheSameLifecycleWithoutShowingSpotlight() {
        try {
            GuideSessionStore.start(
                "paged",
                listOf(
                    GuideStep("first", "", "paged", GuideMode.PAGED),
                    GuideStep("second", "", "paged", GuideMode.PAGED),
                ),
            )

            assertFalse(GuideSessionStore.session.showsTarget)

            GuideSessionStore.dispatch(GuideEvent.Next)

            assertEquals(GuideState.Active(1, 2L), GuideSessionStore.session.state)
            assertFalse(GuideSessionStore.session.showsTarget)

            GuideSessionStore.dispatch(GuideEvent.Complete)

            assertEquals(GuideState.Completed, GuideSessionStore.session.state)
        } finally {
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }
}
