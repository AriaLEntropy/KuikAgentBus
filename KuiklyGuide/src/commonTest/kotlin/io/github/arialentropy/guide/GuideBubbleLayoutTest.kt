package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideFrame

import kotlin.test.Test
import kotlin.test.assertEquals

class GuideBubbleLayoutTest {

    @Test
    fun landscapeBubbleUsesRightCandidateWhenVerticalSpaceIsInsufficient() {
        val page = GuideFrame(0f, 0f, 844f, 390f)
        val hole = GuideFrame(372f, 145f, 100f, 100f)

        val placement = guideBubblePlacement(page, hole, width = 320f, height = 176f)

        assertEquals(GuideFrame(484f, 107f, 320f, 176f), placement)
    }

    @Test
    fun landscapeBubbleUsesLeftCandidateWhenRightSpaceIsInsufficient() {
        val page = GuideFrame(0f, 0f, 844f, 390f)
        val hole = GuideFrame(472f, 145f, 100f, 100f)

        val placement = guideBubblePlacement(page, hole, width = 320f, height = 176f)

        assertEquals(GuideFrame(140f, 107f, 320f, 176f), placement)
    }

    @Test
    fun bubbleStaysBelowStatusBarWhenNoCandidateFits() {
        val page = GuideFrame(0f, 0f, 390f, 220f)
        val safeArea = GuideFrame(0f, 48f, 390f, 172f)
        val hole = GuideFrame(100f, 20f, 190f, 100f)

        val placement = guideBubblePlacement(
            page,
            hole,
            width = 320f,
            height = 176f,
            safeArea = safeArea,
        )

        assertEquals(35f, placement.x)
        assertEquals(64f, placement.y)
        assertEquals(240f, placement.bottom)
    }

    @Test
    fun portraitBubblePrefersSpaceBelowTarget() {
        val page = GuideFrame(0f, 0f, 390f, 844f)
        val hole = GuideFrame(100f, 200f, 190f, 190f)

        val placement = guideBubblePlacement(page, hole, width = 320f, height = 176f)

        assertEquals(GuideFrame(35f, 402f, 320f, 176f), placement)
    }
}
