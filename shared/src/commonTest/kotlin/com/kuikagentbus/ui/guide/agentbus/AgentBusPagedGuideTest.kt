package com.kuikagentbus.ui.guide.agentbus

import io.github.arialentropy.guide.core.GuideMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgentBusPagedGuideTest {

    @Test
    fun pagedGuideHasThreeOrderedPages() {
        assertEquals(3, AgentBusPagedGuide.pages.size)
        assertEquals(
            listOf("paged.connect", "paged.pickAgent", "paged.approve"),
            AgentBusPagedGuide.pages.map { it.id },
        )
    }

    @Test
    fun everyPagedPageIsAPagedGuideStep() {
        assertEquals(AgentBusPagedGuide.pages.size, AgentBusPagedGuide.steps.size)

        assertTrue(
            AgentBusPagedGuide.steps.all { step ->
                step.mode == GuideMode.PAGED &&
                    step.pageScope == "paged" &&
                    step.targetId.isEmpty()
            },
        )
    }
}
