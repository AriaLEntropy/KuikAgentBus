package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideFrame
import io.github.arialentropy.guide.core.GuideHoleShape

import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.views.Canvas
import com.tencent.kuikly.core.views.CanvasContext
import kotlin.math.PI

private val GuideScrimColor = Color(0x991D1B20)

/** Canvas 只负责视觉，命中与业务点击全部由覆盖层中的透明 View 处理 */
internal fun ViewContainer<*, *>.GuideCanvas(
    page: GuideFrame,
    hole: GuideFrame?,
    shape: GuideHoleShape?,
) {
    Canvas(
        init = {
            attr {
                positionAbsolute()
                left(page.x)
                top(page.y)
                width(page.width)
                height(page.height)
                touchEnable(false)
            }
        },
    ) { context, width, height ->
        context.save()
        context.beginPath()
        context.moveTo(0f, 0f)
        context.lineTo(width, 0f)
        context.lineTo(width, height)
        context.lineTo(0f, height)
        context.closePath()

        if (hole != null && shape != null) {
            when (shape) {
                is GuideHoleShape.Circle -> context.reverseCirclePath(
                    centerX = hole.x - page.x + hole.width / 2f,
                    centerY = hole.y - page.y + hole.height / 2f,
                    radius = minOf(hole.width, hole.height) / 2f,
                )
                is GuideHoleShape.RoundedRect -> context.reverseRoundedRectPath(
                    frame = hole,
                    offsetX = page.x,
                    offsetY = page.y,
                    radius = shape.radius,
                )
            }
            context.closePath()
        }
        // 外框与反向洞路径共用一次相交裁剪，避开 Web 空实现与 iOS 偶奇填充差异
        context.clipPathIntersect()

        context.beginPath()
        context.moveTo(0f, 0f)
        context.lineTo(width, 0f)
        context.lineTo(width, height)
        context.lineTo(0f, height)
        context.closePath()
        context.fillStyle(GuideScrimColor)
        context.fill()
        context.restore()
    }
}

private fun CanvasContext.reverseCirclePath(
    centerX: Float,
    centerY: Float,
    radius: Float,
) {
    val halfTurn = PI.toFloat()
    val fullTurn = (2f * PI).toFloat()
    // 拆成两个半圆，绕开核心层对整圆 counterclockwise 参数的强制改写
    arc(centerX, centerY, radius, 0f, halfTurn, counterclockwise = true)
    arc(centerX, centerY, radius, halfTurn, fullTurn, counterclockwise = true)
}

private fun CanvasContext.reverseRoundedRectPath(
    frame: GuideFrame,
    offsetX: Float,
    offsetY: Float,
    radius: Float,
) {
    val left = frame.x - offsetX
    val top = frame.y - offsetY
    val right = frame.right - offsetX
    val bottom = frame.bottom - offsetY
    val corner = radius.coerceIn(0f, minOf(frame.width, frame.height) / 2f)

    moveTo(left + corner, top)
    quadraticCurveTo(left, top, left, top + corner)
    lineTo(left, bottom - corner)
    quadraticCurveTo(left, bottom, left + corner, bottom)
    lineTo(right - corner, bottom)
    quadraticCurveTo(right, bottom, right, bottom - corner)
    lineTo(right, top + corner)
    quadraticCurveTo(right, top, right - corner, top)
    lineTo(left + corner, top)
    closePath()
}
