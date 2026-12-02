package com.kuikagentbus.ui.guide.agentbus

import io.github.arialentropy.guide.core.GuideEvent
import io.github.arialentropy.guide.core.GuideSessionStore
import io.github.arialentropy.guide.core.GuideState
import kotlin.test.Test
import kotlin.test.assertEquals

class AgentBusGuideStoreTest {

    @Test
    fun businessFlowKeepsGenericStepsInSync() {
        try {
            AgentBusGuideStore.start("guide-session")
            assertEquals(GuideState.Active(0, 1L), GuideSessionStore.session.state)

            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
            assertEquals(AgentBusGuideState.OpeningMockChat, AgentBusGuideStore.session.state)
            assertEquals(GuideState.Active(1, 2L), GuideSessionStore.session.state)

            AgentBusGuideStore.dispatch(AgentBusGuideEvent.MockChatOpened)
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.TryInteractive)
            AgentBusGuideStore.dispatch(
                AgentBusGuideEvent.MockApprovalSucceeded("guide-session", "chat.approvalCard", 1L),
            )
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.ReturnHomeRequested)
            assertEquals(GuideState.Active(1, 2L), GuideSessionStore.session.state)

            AgentBusGuideStore.dispatch(AgentBusGuideEvent.HomeAppeared)
            assertEquals(AgentBusGuideState.ShowingHomeNewTask(2L), AgentBusGuideStore.session.state)
            assertEquals(GuideState.Active(2, 3L), GuideSessionStore.session.state)

            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
            assertEquals(AgentBusGuideState.Completed, AgentBusGuideStore.session.state)
            assertEquals(GuideState.Completed, GuideSessionStore.session.state)
        } finally {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }

    @Test
    fun skipEndsBothBusinessAndGenericSessions() {
        try {
            AgentBusGuideStore.start("guide-session")

            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)

            assertEquals(AgentBusGuideState.Skipped, AgentBusGuideStore.session.state)
            assertEquals(GuideState.Skipped, GuideSessionStore.session.state)
        } finally {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }

    @Test
    fun skipFromHomeDoesNotRequestPageClose() {
        try {
            AgentBusGuideStore.start("guide-session")

            val effect = AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)

            assertEquals(AgentBusGuideEffect.None, effect)
        } finally {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }

    @Test
    fun skipFromMockChatRequestsPageClose() {
        try {
            AgentBusGuideStore.start("guide-session")
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.MockChatOpened)
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.TryInteractive)

            val effect = AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)

            assertEquals(AgentBusGuideEffect.CloseMockPage, effect)
            assertEquals(AgentBusGuideState.Skipped, AgentBusGuideStore.session.state)
        } finally {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }

    @Test
    fun businessObserverReceivesInitialAndUpdatedSession() {
        try {
            val observed = mutableListOf<AgentBusGuideState>()
            val unsubscribe = AgentBusGuideStore.observe { observed += it.state }

            AgentBusGuideStore.start("guide-session")
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
            unsubscribe()

            assertEquals(
                listOf(
                    AgentBusGuideState.Idle,
                    AgentBusGuideState.ShowingHomeAgent(1L),
                    AgentBusGuideState.OpeningMockChat,
                ),
                observed,
            )
        } finally {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
    }
}
