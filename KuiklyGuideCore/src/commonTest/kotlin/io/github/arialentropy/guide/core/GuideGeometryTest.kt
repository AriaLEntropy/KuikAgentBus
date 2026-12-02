package io.github.arialentropy.guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GuideGeometryTest {

    @Test
    fun interiorHoleLeavesFourInterceptionRectangles() {
        val page = GuideFrame(0f, 0f, 100f, 200f)
        val hole = GuideHole(GuideFrame(10f, 30f, 20f, 20f), GuideHoleShape.Circle(0f), 0f)

        val result = GuideGeometry.hitRegions(page, hole)

        val valid = assertIs<GuideGeometry.Valid>(result)
        assertEquals(GuideFrame(0f, 0f, 100f, 30f), valid.regions.top)
        assertEquals(GuideFrame(0f, 50f, 100f, 150f), valid.regions.bottom)
        assertEquals(GuideFrame(0f, 30f, 10f, 20f), valid.regions.left)
        assertEquals(GuideFrame(30f, 30f, 70f, 20f), valid.regions.right)
        assertEquals(19_600f, valid.regions.area)
    }

    @Test
    fun cornerHoleOnlyCreatesOppositeStrips() {
        val page = GuideFrame(0f, 0f, 100f, 200f)
        val hole = GuideHole(GuideFrame(0f, 0f, 20f, 20f), GuideHoleShape.Circle(0f), 0f)

        val valid = assertIs<GuideGeometry.Valid>(GuideGeometry.hitRegions(page, hole))

        assertEquals(null, valid.regions.top)
        assertEquals(null, valid.regions.left)
        assertEquals(GuideFrame(0f, 20f, 100f, 180f), valid.regions.bottom)
        assertEquals(GuideFrame(20f, 0f, 80f, 20f), valid.regions.right)
        assertEquals(19_600f, valid.regions.area)
    }

    @Test
    fun targetOutsidePageIsInvalid() {
        val page = GuideFrame(0f, 0f, 100f, 200f)
        val hole = GuideHole(GuideFrame(120f, 30f, 20f, 20f), GuideHoleShape.Circle(0f), 0f)

        assertEquals(GuideGeometry.Invalid, GuideGeometry.hitRegions(page, hole))
    }

    @Test
    fun negativeTargetSizeIsInvalid() {
        val page = GuideFrame(0f, 0f, 100f, 200f)
        val hole = GuideHole(GuideFrame(10f, 30f, -20f, 20f), GuideHoleShape.Circle(0f), 0f)

        assertEquals(GuideGeometry.Invalid, GuideGeometry.hitRegions(page, hole))
    }

    @Test
    fun circleAndRoundedHoleShareInterceptionBounds() {
        val page = GuideFrame(0f, 0f, 100f, 200f)
        val frame = GuideFrame(10f, 30f, 20f, 40f)
        val circle = GuideGeometry.hitRegions(page, GuideHole(frame, GuideHoleShape.Circle(0f), 4f))
        val rounded = GuideGeometry.hitRegions(page, GuideHole(frame, GuideHoleShape.RoundedRect(8f, 0f), 4f))

        assertEquals(circle, rounded)
        val valid = assertIs<GuideGeometry.Valid>(circle)
        assertEquals(GuideFrame(6f, 26f, 28f, 48f), valid.hole)
        assertEquals(18_656f, valid.regions.area)
    }
}
