package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuideSessionTest {

    private val steps = listOf(
        GuideStep(id = "home.agentAvatar", targetId = "home.avatar", pageScope = "home"),
        GuideStep(id = "chat.approvalCard", targetId = "chat.card", pageScope = "chat"),
    )

    private fun startedSession(): GuideSession = GuideSession().apply {
        dispatch(GuideEvent.Start("guide-session", steps))
    }

    @Test
    fun missingTargetFailsGuide() {
        val session = startedSession()

        session.dispatch(GuideEvent.TargetTimeout("guide-session", "home.agentAvatar", 1L))

        assertEquals(GuideState.Failed(GuideFailure.TargetTimeout), session.state)
    }

    @Test
    fun skippedGuideIgnoresLaterEvents() {
        val session = startedSession()
        session.dispatch(GuideEvent.Skip)

        session.dispatch(GuideEvent.Start("another-session", steps))
        session.dispatch(GuideEvent.Next)

        assertEquals(GuideState.Skipped, session.state)
    }

    @Test
    fun targetReadyRecordsFrameForCurrentStep() {
        val session = startedSession()
        val frame = GuideFrame(10f, 20f, 30f, 40f)

        session.dispatch(GuideEvent.TargetReady("guide-session", "home.agentAvatar", 1L, frame))

        assertEquals(frame, session.targetFrame)
    }

    @Test
    fun staleTargetReadyCannotReplaceCurrentFrame() {
        val session = startedSession()
        val frame = GuideFrame(10f, 20f, 30f, 40f)
        session.dispatch(GuideEvent.TargetReady("guide-session", "home.agentAvatar", 1L, frame))

        session.dispatch(GuideEvent.TargetReady("guide-session", "home.agentAvatar", 0L, GuideFrame(0f, 0f, 1f, 1f)))

        assertEquals(frame, session.targetFrame)
    }

    @Test
    fun leavingTargetStepClearsRecordedFrame() {
        val session = startedSession()
        session.dispatch(GuideEvent.TargetReady("guide-session", "home.agentAvatar", 1L, GuideFrame(10f, 20f, 30f, 40f)))

        session.dispatch(GuideEvent.Next)

        assertNull(session.targetFrame)
    }

    @Test
    fun losingDisplayedTargetFailsGuide() {
        val session = startedSession()

        session.dispatch(GuideEvent.TargetLost("guide-session", "home.agentAvatar", 1L))

        assertEquals(GuideState.Failed(GuideFailure.TargetLost), session.state)
    }

    @Test
    fun waitingChatAcceptsApprovalCardFrame() {
        val session = startedSession()
        session.dispatch(GuideEvent.Next)
        val frame = GuideFrame(10f, 20f, 30f, 40f)

        session.dispatch(GuideEvent.TargetReady("guide-session", "chat.approvalCard", 2L, frame))

        assertEquals(frame, session.targetFrame)
    }

    @Test
    fun staleTargetFromPreviousStepCannotFailCurrentStep() {
        val session = startedSession()
        session.dispatch(GuideEvent.Next)

        session.dispatch(GuideEvent.TargetLost("guide-session", "home.agentAvatar", 1L))

        assertEquals(GuideState.Active(stepIndex = 1, generation = 2L), session.state)
    }

    @Test
    fun targetFromAnotherSessionCannotFailCurrentStep() {
        val session = startedSession()

        session.dispatch(GuideEvent.TargetTimeout("another-session", "home.agentAvatar", 1L))

        assertEquals(GuideState.Active(stepIndex = 0, generation = 1L), session.state)
    }
}
