package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideEvent
import io.github.arialentropy.guide.core.GuideFailure
import io.github.arialentropy.guide.core.GuideFrame
import io.github.arialentropy.guide.core.GuideMode
import io.github.arialentropy.guide.core.GuideSessionStore
import io.github.arialentropy.guide.core.GuideState
import io.github.arialentropy.guide.core.GuideStep

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuideHostTest {

    private val steps = listOf(
        GuideStep(id = "first", targetId = "first.button", pageScope = "home"),
        GuideStep(id = "second", targetId = "second.button", pageScope = "chat"),
    )

    @Test
    fun hostBoundToAnotherSessionDoesNotAdvanceOrShowOverlay() {
        GuideSessionStore.start("current-session", steps)
        GuideSessionStore.dispatch(GuideEvent.Next)
        val host = GuideHost(
            pagerId = "guide-page",
            pageScope = "chat",
            page = { GuideFrame(0f, 0f, 375f, 812f) },
            sessionId = "old-session",
        )

        host.onPageAppeared()

        assertEquals(GuideState.Active(1, 2L), GuideSessionStore.session.state)
        assertFalse(host.showsOverlay)
        host.onPageWillDestroy()
        GuideSessionStore.dispatch(GuideEvent.Skip)
    }

    @Test
    fun missingAnchorTimesOutCurrentGuideStep() {
        GuideSessionStore.start("guide-session", steps)
        val scheduled = mutableListOf<() -> Unit>()
        val host = GuideHost(
            pagerId = "guide-page",
            pageScope = "home",
            page = { GuideFrame(0f, 0f, 375f, 812f) },
            scheduler = { _, _, block -> scheduled += block },
        )

        host.onPageAppeared()
        scheduled.single().invoke()

        assertEquals(GuideState.Failed(GuideFailure.TargetTimeout), GuideSessionStore.session.state)
        host.onPageWillDestroy()
    }

    @Test
    fun hiddenBusinessStateDoesNotArmTargetTimeout() {
        GuideSessionStore.start("guide-session", steps)
        val scheduled = mutableListOf<() -> Unit>()
        val host = GuideHost(
            pagerId = "guide-page",
            pageScope = "home",
            page = { GuideFrame(0f, 0f, 375f, 812f) },
            isOverlayVisible = { false },
            isTargetVisible = { false },
            scheduler = { _, _, block -> scheduled += block },
        )

        host.onPageAppeared()

        assertFalse(host.showsOverlay)
        assertTrue(scheduled.isEmpty())
        host.onPageWillDestroy()
        GuideSessionStore.dispatch(GuideEvent.Skip)
    }

    @Test
    fun backPressUsesCallerSkipHandler() {
        GuideSessionStore.start("guide-session", steps)
        var skipped = false
        val host = GuideHost(
            pagerId = "guide-page",
            pageScope = "home",
            page = { GuideFrame(0f, 0f, 375f, 812f) },
            handleBack = {
                skipped = true
                true
            },
        )

        assertTrue(host.onBackPressed())
        assertTrue(skipped)
        host.onPageWillDestroy()
        GuideSessionStore.dispatch(GuideEvent.Skip)
    }

    @Test
    fun pagedStepDoesNotShowSpotlightOverlay() {
        GuideSessionStore.start(
            "paged-session",
            listOf(GuideStep("connect", "", "home", GuideMode.PAGED)),
        )
        val scheduled = mutableListOf<() -> Unit>()
        val host = GuideHost(
            pagerId = "guide-page",
            pageScope = "home",
            page = { GuideFrame(0f, 0f, 375f, 812f) },
            scheduler = { _, _, block -> scheduled += block },
        )

        host.onPageAppeared()

        assertFalse(host.showsOverlay)
        assertTrue(scheduled.isEmpty())
        host.onPageWillDestroy()
        GuideSessionStore.dispatch(GuideEvent.Skip)
    }
}
