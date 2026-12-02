package com.kuikagentbus.ui.guide.agentbus

internal sealed interface AgentBusGuideState {
    data object Idle : AgentBusGuideState
    data class ShowingHomeAgent(val generation: Long) : AgentBusGuideState
    data object OpeningMockChat : AgentBusGuideState
    data class MockChatWaiting(val generation: Long) : AgentBusGuideState
    data class MockChatInteracting(val generation: Long) : AgentBusGuideState
    data class MockChatRejected(val generation: Long) : AgentBusGuideState
    data class MockChatApproved(val generation: Long) : AgentBusGuideState
    data object ReturningHome : AgentBusGuideState
    data class ShowingHomeNewTask(val generation: Long) : AgentBusGuideState
    data object Completed : AgentBusGuideState
    data object Skipped : AgentBusGuideState
}

internal sealed interface AgentBusGuideEvent {
    data class Start(val sessionId: String) : AgentBusGuideEvent
    data object Next : AgentBusGuideEvent
    data object Skip : AgentBusGuideEvent
    data object MockChatOpened : AgentBusGuideEvent
    data object TryInteractive : AgentBusGuideEvent
    data object ShowApprovalCard : AgentBusGuideEvent
    data class MockApprovalSucceeded(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
    ) : AgentBusGuideEvent
    data class MockApprovalFailed(
        val sessionId: String,
        val stepId: String,
        val generation: Long,
        val reason: String,
    ) : AgentBusGuideEvent
    data object ReturnHomeRequested : AgentBusGuideEvent
    data object HomeAppeared : AgentBusGuideEvent
}

internal class AgentBusGuideSession {
    var state: AgentBusGuideState = AgentBusGuideState.Idle
        private set
    var sessionId: String = ""
        private set
    var approvalError: String? = null
        private set

    val generation: Long
        get() = when (val current = state) {
            is AgentBusGuideState.ShowingHomeAgent -> current.generation
            is AgentBusGuideState.MockChatWaiting -> current.generation
            is AgentBusGuideState.MockChatInteracting -> current.generation
            is AgentBusGuideState.MockChatRejected -> current.generation
            is AgentBusGuideState.MockChatApproved -> current.generation
            is AgentBusGuideState.ShowingHomeNewTask -> current.generation
            else -> 0L
        }

    val stepId: String
        get() = when (state) {
            is AgentBusGuideState.ShowingHomeAgent -> "home.agentAvatar"
            is AgentBusGuideState.MockChatWaiting,
            is AgentBusGuideState.MockChatInteracting,
            is AgentBusGuideState.MockChatRejected,
            is AgentBusGuideState.MockChatApproved,
            -> "chat.approvalCard"
            is AgentBusGuideState.ShowingHomeNewTask -> "home.newTask"
            else -> ""
        }

    fun dispatch(event: AgentBusGuideEvent) {
        if (state is AgentBusGuideState.Completed || state is AgentBusGuideState.Skipped) return
        when (event) {
            is AgentBusGuideEvent.Start -> {
                sessionId = event.sessionId
                approvalError = null
                transition(AgentBusGuideState.ShowingHomeAgent(generation = 1L))
            }

            AgentBusGuideEvent.Skip -> transition(AgentBusGuideState.Skipped)
            AgentBusGuideEvent.Next -> when (state) {
                is AgentBusGuideState.ShowingHomeAgent -> transition(AgentBusGuideState.OpeningMockChat)
                is AgentBusGuideState.ShowingHomeNewTask -> transition(AgentBusGuideState.Completed)
                else -> Unit
            }

            AgentBusGuideEvent.MockChatOpened -> if (state === AgentBusGuideState.OpeningMockChat) {
                transition(AgentBusGuideState.MockChatWaiting(generation = 1L))
            }

            AgentBusGuideEvent.TryInteractive -> {
                val generation = when (val current = state) {
                    is AgentBusGuideState.MockChatWaiting -> current.generation
                    is AgentBusGuideState.MockChatRejected -> current.generation
                    else -> return
                }
                transition(AgentBusGuideState.MockChatInteracting(generation = generation))
            }

            AgentBusGuideEvent.ShowApprovalCard -> {
                val generation = when (val current = state) {
                    is AgentBusGuideState.MockChatInteracting -> current.generation
                    is AgentBusGuideState.MockChatRejected -> current.generation
                    else -> return
                }
                transition(AgentBusGuideState.MockChatWaiting(generation = generation))
            }

            is AgentBusGuideEvent.MockApprovalSucceeded -> {
                val current = state as? AgentBusGuideState.MockChatInteracting ?: return
                if (matchesCurrent(event.sessionId, event.stepId, event.generation)) {
                    approvalError = null
                    transition(AgentBusGuideState.MockChatApproved(generation = current.generation))
                }
            }

            is AgentBusGuideEvent.MockApprovalFailed -> {
                val current = state as? AgentBusGuideState.MockChatInteracting ?: return
                if (matchesCurrent(event.sessionId, event.stepId, event.generation)) {
                    approvalError = event.reason
                    transition(AgentBusGuideState.MockChatRejected(generation = current.generation))
                }
            }

            AgentBusGuideEvent.ReturnHomeRequested -> if (state is AgentBusGuideState.MockChatApproved) {
                transition(AgentBusGuideState.ReturningHome)
            }

            AgentBusGuideEvent.HomeAppeared -> if (state === AgentBusGuideState.ReturningHome) {
                transition(AgentBusGuideState.ShowingHomeNewTask(generation = 2L))
            }
        }
    }

    private fun transition(next: AgentBusGuideState) {
        state = next
    }

    private fun matchesCurrent(eventSessionId: String, eventStepId: String, eventGeneration: Long): Boolean =
        sessionId == eventSessionId && stepId == eventStepId && generation == eventGeneration
}
