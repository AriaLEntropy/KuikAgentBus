package com.kuikagentbus.ui.guide.agentbus

import com.kuikagentbus.ui.guide.GuideProgress
import com.kuikagentbus.ui.guide.GuideProgressStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentBusGuideProgressCodecTest {

    @Test
    fun progressSurvivesEncodeAndDecode() {
        val progress = GuideProgress(
            sessionId = "agentbus.paged.v1",
            specVersion = 1,
            lastStepIndex = 2,
            status = GuideProgressStatus.COMPLETED,
            updatedAt = 1700000000000L,
        )

        assertEquals(progress, decodeGuideProgress(encodeGuideProgress(progress)))
    }

    @Test
    fun blankOrBrokenValueDecodesToNull() {
        assertNull(decodeGuideProgress(""))
        assertNull(decodeGuideProgress("not-json"))
        assertNull(decodeGuideProgress("""{"sessionId":"x","status":"UNKNOWN"}"""))
    }
}
