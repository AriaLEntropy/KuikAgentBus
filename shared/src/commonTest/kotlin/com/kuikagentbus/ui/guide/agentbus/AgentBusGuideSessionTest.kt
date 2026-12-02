package com.kuikagentbus.ui.guide.agentbus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentBusGuideSessionTest {

    private fun startedSession(): AgentBusGuideSession = AgentBusGuideSession().apply {
        dispatch(AgentBusGuideEvent.Start("guide-session"))
    }

    private fun interactiveSession(): AgentBusGuideSession = startedSession().apply {
        dispatch(AgentBusGuideEvent.Next)
        dispatch(AgentBusGuideEvent.MockChatOpened)
        dispatch(AgentBusGuideEvent.TryInteractive)
    }

    @Test
    fun startShowsHomeAgentStep() {
        assertEquals(AgentBusGuideState.ShowingHomeAgent(1L), startedSession().state)
    }

    @Test
    fun nextRequestsMockConversation() {
        val session = startedSession()

        session.dispatch(AgentBusGuideEvent.Next)

        assertEquals(AgentBusGuideState.OpeningMockChat, session.state)
    }

    @Test
    fun openedMockConversationWaitsForTarget() {
        val session = startedSession()
        session.dispatch(AgentBusGuideEvent.Next)

        session.dispatch(AgentBusGuideEvent.MockChatOpened)

        assertEquals(AgentBusGuideState.MockChatWaiting(1L), session.state)
    }

    @Test
    fun tryInteractiveRemovesChatOverlay() {
        val session = startedSession()
        session.dispatch(AgentBusGuideEvent.Next)
        session.dispatch(AgentBusGuideEvent.MockChatOpened)

        session.dispatch(AgentBusGuideEvent.TryInteractive)

        assertEquals(AgentBusGuideState.MockChatInteracting(1L), session.state)
    }

    @Test
    fun mockApprovalShowsCompletionBubble() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 1L))

        assertEquals(AgentBusGuideState.MockChatApproved(1L), session.state)
    }

    @Test
    fun returningHomeShowsNewTaskStepWithNewGeneration() {
        val session = interactiveSession()
        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 1L))

        session.dispatch(AgentBusGuideEvent.ReturnHomeRequested)
        session.dispatch(AgentBusGuideEvent.HomeAppeared)

        assertEquals(AgentBusGuideState.ShowingHomeNewTask(2L), session.state)
    }

    @Test
    fun finishingNewTaskStepCompletesGuide() {
        val session = interactiveSession()
        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 1L))
        session.dispatch(AgentBusGuideEvent.ReturnHomeRequested)
        session.dispatch(AgentBusGuideEvent.HomeAppeared)

        session.dispatch(AgentBusGuideEvent.Next)

        assertEquals(AgentBusGuideState.Completed, session.state)
    }

    @Test
    fun skipEndsActiveGuide() {
        val session = startedSession()

        session.dispatch(AgentBusGuideEvent.Skip)

        assertEquals(AgentBusGuideState.Skipped, session.state)
    }

    @Test
    fun staleApprovalCallbackCannotAdvanceGuide() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 0L))

        assertEquals(AgentBusGuideState.MockChatInteracting(1L), session.state)
    }

    @Test
    fun failedMockApprovalShowsRejectionCard() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.MockApprovalFailed("guide-session", "chat.approvalCard", 1L, "declined"))

        assertEquals(AgentBusGuideState.MockChatRejected(1L), session.state)
        assertEquals("declined", session.approvalError)
    }

    @Test
    fun retryFromRejectedRestoresApprovalOverlay() {
        val session = interactiveSession()
        session.dispatch(AgentBusGuideEvent.MockApprovalFailed("guide-session", "chat.approvalCard", 1L, "declined"))

        session.dispatch(AgentBusGuideEvent.ShowApprovalCard)

        assertEquals(AgentBusGuideState.MockChatWaiting(1L), session.state)
    }

    @Test
    fun directRetryFromRejectedEntersInteractiveState() {
        val session = interactiveSession()
        session.dispatch(AgentBusGuideEvent.MockApprovalFailed("guide-session", "chat.approvalCard", 1L, "declined"))

        session.dispatch(AgentBusGuideEvent.TryInteractive)

        assertEquals(AgentBusGuideState.MockChatInteracting(1L), session.state)
        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 1L))
        assertEquals(AgentBusGuideState.MockChatApproved(1L), session.state)
    }

    @Test
    fun staleRejectionCallbackCannotReplaceCurrentStep() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.MockApprovalFailed("guide-session", "chat.approvalCard", 0L, "declined"))

        assertEquals(AgentBusGuideState.MockChatInteracting(1L), session.state)
        assertNull(session.approvalError)
    }

    @Test
    fun backFromInteractiveRestoresApprovalOverlay() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.ShowApprovalCard)

        assertEquals(AgentBusGuideState.MockChatWaiting(1L), session.state)
    }

    @Test
    fun approvalFromAnotherSessionCannotAdvanceGuide() {
        val session = interactiveSession()

        session.dispatch(AgentBusGuideEvent.MockApprovalSucceeded("another-session", "chat.approvalCard", 1L))

        assertEquals(AgentBusGuideState.MockChatInteracting(1L), session.state)
    }

    @Test
    fun completedGuideIgnoresLaterBusinessEvents() {
        val session = startedSession()
        session.dispatch(AgentBusGuideEvent.Skip)

        session.dispatch(AgentBusGuideEvent.Next)
        session.dispatch(AgentBusGuideEvent.MockChatOpened)

        assertEquals(AgentBusGuideState.Skipped, session.state)
    }
}
