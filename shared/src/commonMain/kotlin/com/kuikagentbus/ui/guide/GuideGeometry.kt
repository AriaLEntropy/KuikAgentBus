package com.kuikagentbus.ui.guide

internal data class GuideFrame(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val area: Float get() = width * height
}

internal data class GuideHole(
    val frame: GuideFrame,
    val shape: GuideHoleShape,
    val padding: Float,
)

internal sealed interface GuideHoleShape {
    data class Circle(val padding: Float) : GuideHoleShape
    data class RoundedRect(val radius: Float, val padding: Float) : GuideHoleShape
}

internal data class GuideRegions(
    val top: GuideFrame?,
    val bottom: GuideFrame?,
    val left: GuideFrame?,
    val right: GuideFrame?,
) {
    val area: Float
        get() = (top?.area ?: 0f) + (bottom?.area ?: 0f) +
            (left?.area ?: 0f) + (right?.area ?: 0f)
}

internal sealed interface GuideGeometryResult

internal object GuideGeometry {
    data class Valid(val hole: GuideFrame, val regions: GuideRegions) : GuideGeometryResult
    data object Invalid : GuideGeometryResult

    fun hitRegions(page: GuideFrame, hole: GuideHole): GuideGeometryResult {
        val expanded = GuideFrame(
            x = hole.frame.x - hole.padding,
            y = hole.frame.y - hole.padding,
            width = hole.frame.width + hole.padding * 2f,
            height = hole.frame.height + hole.padding * 2f,
        )
        val left = maxOf(page.x, expanded.x)
        val top = maxOf(page.y, expanded.y)
        val right = minOf(page.right, expanded.right)
        val bottom = minOf(page.bottom, expanded.bottom)
        if (page.width <= 0f || page.height <= 0f || expanded.width <= 0f ||
            expanded.height <= 0f || right <= left || bottom <= top
        ) {
            return GuideGeometry.Invalid
        }
        val clipped = GuideFrame(left, top, right - left, bottom - top)
        return GuideGeometry.Valid(
            hole = clipped,
            regions = GuideRegions(
                top = rectangleOrNull(page.x, page.y, page.width, top - page.y),
                bottom = rectangleOrNull(page.x, bottom, page.width, page.bottom - bottom),
                left = rectangleOrNull(page.x, top, left - page.x, clipped.height),
                right = rectangleOrNull(right, top, page.right - right, clipped.height),
            ),
        )
    }
}

private fun rectangleOrNull(x: Float, y: Float, width: Float, height: Float): GuideFrame? =
    if (width > 0f && height > 0f) GuideFrame(x, y, width, height) else null
