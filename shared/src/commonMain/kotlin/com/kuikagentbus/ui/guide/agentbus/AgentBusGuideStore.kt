package com.kuikagentbus.ui.guide.agentbus

import io.github.arialentropy.guide.core.GuideEvent
import io.github.arialentropy.guide.core.GuideSessionStore
import io.github.arialentropy.guide.core.GuideStep

internal enum class AgentBusGuideEffect {
    None,
    CloseMockPage,
}

internal object AgentBusGuideStore {
    var session: AgentBusGuideSession = AgentBusGuideSession()
        private set

    private val observers = mutableListOf<(AgentBusGuideSession) -> Unit>()

    private val steps = listOf(
        GuideStep(id = "home.agentAvatar", targetId = "home.agentAvatar", pageScope = "home"),
        GuideStep(id = "chat.approvalCard", targetId = "chat.approvalCard", pageScope = "chat"),
        GuideStep(id = "home.newTask", targetId = "home.newTask", pageScope = "home"),
    )

    fun start(sessionId: String) {
        session = AgentBusGuideSession()
        GuideSessionStore.start(sessionId, steps)
        dispatch(AgentBusGuideEvent.Start(sessionId))
    }

    fun observe(onChanged: (AgentBusGuideSession) -> Unit): () -> Unit {
        observers += onChanged
        onChanged(session)
        return { observers -= onChanged }
    }

    fun dispatch(event: AgentBusGuideEvent): AgentBusGuideEffect {
        val previous = session.state
        when (event) {
            AgentBusGuideEvent.Skip -> GuideSessionStore.dispatch(GuideEvent.Skip)
            AgentBusGuideEvent.Next -> when (previous) {
                is AgentBusGuideState.ShowingHomeAgent,
                is AgentBusGuideState.ShowingHomeNewTask,
                -> GuideSessionStore.dispatch(GuideEvent.Next)
                else -> Unit
            }
            AgentBusGuideEvent.HomeAppeared -> if (previous === AgentBusGuideState.ReturningHome) {
                GuideSessionStore.dispatch(GuideEvent.Next)
            }
            else -> Unit
        }
        session.dispatch(event)
        observers.toList().forEach { it(session) }
        return if (event == AgentBusGuideEvent.Skip && previous.isMockChatPage()) {
            AgentBusGuideEffect.CloseMockPage
        } else {
            AgentBusGuideEffect.None
        }
    }

    private fun AgentBusGuideState.isMockChatPage(): Boolean = when (this) {
        is AgentBusGuideState.MockChatWaiting,
        is AgentBusGuideState.MockChatInteracting,
        is AgentBusGuideState.MockChatRejected,
        is AgentBusGuideState.MockChatApproved,
        -> true
        else -> false
    }
}
