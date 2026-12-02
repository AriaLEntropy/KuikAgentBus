package com.kuikagentbus.ui.guide.agentbus

import io.github.arialentropy.guide.core.GuideProgress
import io.github.arialentropy.guide.core.GuideProgressStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentBusPagedGuideAutoEntryTest {

    private fun progress(
        index: Int,
        status: GuideProgressStatus,
        version: Int = AgentBusPagedGuide.SPEC_VERSION,
    ) = GuideProgress(
        sessionId = AgentBusPagedGuide.SESSION_ID,
        specVersion = version,
        lastStepIndex = index,
        status = status,
        updatedAt = 0L,
    )

    @Test
    fun firstLaunchStartsFromFirstPage() {
        assertEquals(0, pagedGuideAutoStartIndex(null, AgentBusPagedGuide.SPEC_VERSION, 3))
    }

    @Test
    fun unfinishedRunResumesAtSavedPage() {
        val saved = progress(1, GuideProgressStatus.IN_PROGRESS)
        assertEquals(1, pagedGuideAutoStartIndex(saved, AgentBusPagedGuide.SPEC_VERSION, 3))
    }

    @Test
    fun unfinishedRunClampsOutOfRangePage() {
        val saved = progress(9, GuideProgressStatus.IN_PROGRESS)
        assertEquals(2, pagedGuideAutoStartIndex(saved, AgentBusPagedGuide.SPEC_VERSION, 3))
    }

    @Test
    fun completedRunDoesNotAutoStart() {
        val saved = progress(2, GuideProgressStatus.COMPLETED)
        assertNull(pagedGuideAutoStartIndex(saved, AgentBusPagedGuide.SPEC_VERSION, 3))
    }

    @Test
    fun skippedRunDoesNotAutoStart() {
        val saved = progress(0, GuideProgressStatus.SKIPPED)
        assertNull(pagedGuideAutoStartIndex(saved, AgentBusPagedGuide.SPEC_VERSION, 3))
    }

    @Test
    fun oldSpecVersionRestartsFromFirstPage() {
        val saved = progress(2, GuideProgressStatus.COMPLETED, version = 0)
        assertEquals(0, pagedGuideAutoStartIndex(saved, AgentBusPagedGuide.SPEC_VERSION, 3))
    }
}
