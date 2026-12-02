package com.kuikagentbus.ui.guide

internal interface GuideSessionSource {
    val session: GuideSession
    fun dispatch(event: GuideEvent)
    fun observe(onChanged: (GuideSession) -> Unit): () -> Unit
}

internal object GuideSessionStore : GuideSessionSource {
    override var session: GuideSession = GuideSession()
        private set

    private val observers = mutableListOf<(GuideSession) -> Unit>()

    fun start(sessionId: String, steps: List<GuideStep>, initialIndex: Int = 0) {
        session = GuideSession()
        dispatch(GuideEvent.Start(sessionId, steps, initialIndex))
    }

    override fun observe(onChanged: (GuideSession) -> Unit): () -> Unit {
        observers += onChanged
        onChanged(session)
        return { observers -= onChanged }
    }

    override fun dispatch(event: GuideEvent) {
        session.dispatch(event)
        observers.toList().forEach { it(session) }
    }
}
