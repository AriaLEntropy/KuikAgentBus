package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideFrame

import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderRectRadius
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.BoxShadow
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View

private val GuideBubbleSurface = Color(0xFFFFFFFF)
private val GuideBubbleBorder = Color(0x14110D1B)
private val GuideBubbleInk = Color(0xFF211E28)
private val GuideBubbleBodyInk = Color(0xFF6C6875)
private val GuideBubbleStepInk = Color(0xFF97929F)
private val GuideBubblePrimary = Color(0xFF26222D)
private val GuideBubbleSecondary = Color(0xFFF2F0F5)

private const val GuideBubbleHeight = 176f
private const val GuideBubbleGap = 12f
private const val GuidePageMargin = 16f
private const val GuideBubbleMaxWidth = 320f

internal fun ViewContainer<*, *>.GuideBubble(
    content: GuideContent,
    page: GuideFrame,
    hole: GuideFrame?,
    safeArea: GuideFrame? = null,
    onPrimary: () -> Unit,
    onSkip: () -> Unit,
) {
    val width = minOf(GuideBubbleMaxWidth, page.width - GuidePageMargin * 2f).coerceAtLeast(0f)
    val height = minOf(GuideBubbleHeight, (page.height - GuidePageMargin * 2f).coerceAtLeast(0f))
    val placement = guideBubblePlacement(page, hole, width, height, safeArea)

    View {
        attr {
            positionAbsolute()
            left(placement.x)
            top(placement.y)
            width(placement.width)
            height(placement.height)
            flexDirectionColumn()
            padding(16f)
            borderRadius(BorderRectRadius(16f, 16f, 16f, 16f))
            backgroundColor(GuideBubbleSurface)
            border(Border(1f, BorderStyle.SOLID, GuideBubbleBorder))
            boxShadow(BoxShadow(0f, 8f, 24f, Color(0x29110D1B)))
        }

        View {
            attr {
                width(width - 32f)
                height(24f)
                flexDirectionRow()
                alignItemsCenter()
            }
            Text {
                attr {
                    text(content.title)
                    width(width - 72f)
                    lines(1)
                    fontSize(16f)
                    lineHeight(22f)
                    fontWeightSemiBold()
                    color(GuideBubbleInk)
                }
            }
            View { attr { flex(1f) } }
            if (content.step > 0) {
                Text {
                    attr {
                        text("${content.step}/${content.stepCount}")
                        fontSize(12f)
                        fontWeightMedium()
                        color(GuideBubbleStepInk)
                    }
                }
            }
        }
        View {
            attr { width(width - 32f); height(60f); marginTop(6f) }
            Text {
                attr {
                    text(content.body)
                    width(width - 32f)
                    lines(3)
                    fontSize(14f)
                    lineHeight(20f)
                    color(GuideBubbleBodyInk)
                }
            }
        }
        View {
            attr {
                width(width - 32f)
                height(40f)
                marginTop(14f)
                flexDirectionRow()
                justifyContentFlexEnd()
                alignItemsCenter()
            }
            View {
                attr {
                    height(40f)
                    paddingLeft(16f)
                    paddingRight(16f)
                    allCenter()
                    marginRight(8f)
                    borderRadius(BorderRectRadius(10f, 10f, 10f, 10f))
                    backgroundColor(GuideBubbleSecondary)
                }
                Text {
                    attr {
                        text(content.secondaryLabel)
                        lines(1)
                        fontSize(14f)
                        fontWeightMedium()
                        color(GuideBubbleBodyInk)
                    }
                }
                event { click { onSkip() } }
            }
            View {
                attr {
                    height(40f)
                    paddingLeft(20f)
                    paddingRight(20f)
                    allCenter()
                    borderRadius(BorderRectRadius(10f, 10f, 10f, 10f))
                    backgroundColor(GuideBubblePrimary)
                }
                Text {
                    attr {
                        text(content.primaryLabel)
                        lines(1)
                        fontSize(14f)
                        fontWeightMedium()
                        color(Color.WHITE)
                    }
                }
                event { click { onPrimary() } }
            }
        }
    }
}

internal fun guideBubblePlacement(
    page: GuideFrame,
    hole: GuideFrame?,
    width: Float,
    height: Float,
    safeArea: GuideFrame? = null,
): GuideFrame {
    val safeLeft = maxOf(page.x, safeArea?.x ?: page.x) + GuidePageMargin
    val safeTop = maxOf(page.y, safeArea?.y ?: page.y) + GuidePageMargin
    val safeRight = minOf(page.right, safeArea?.right ?: page.right) - GuidePageMargin
    val safeBottom = minOf(page.bottom, safeArea?.bottom ?: page.bottom) - GuidePageMargin
    val maxLeft = (safeRight - width).coerceAtLeast(safeLeft)
    val maxTop = (safeBottom - height).coerceAtLeast(safeTop)
    val centeredLeft = if (hole == null) {
        page.x + (page.width - width) / 2f
    } else {
        hole.x + (hole.width - width) / 2f
    }.coerceIn(safeLeft, maxLeft)
    val bottomSafeTop = if (hole == null) safeTop else maxTop
    if (hole == null) {
        return GuideFrame(centeredLeft, bottomSafeTop, width, height)
    }

    val centeredTop = (hole.y + (hole.height - height) / 2f).coerceIn(safeTop, maxTop)
    val candidates = listOf(
        GuideFrame(centeredLeft, hole.bottom + GuideBubbleGap, width, height),
        GuideFrame(centeredLeft, hole.y - GuideBubbleGap - height, width, height),
        GuideFrame(hole.right + GuideBubbleGap, centeredTop, width, height),
        GuideFrame(hole.x - GuideBubbleGap - width, centeredTop, width, height),
        GuideFrame(centeredLeft, maxTop, width, height),
    )
    return candidates.firstOrNull { candidate ->
        candidate.x >= safeLeft && candidate.right <= safeRight &&
            candidate.y >= safeTop && candidate.bottom <= safeBottom &&
            (candidate.right <= hole.x - GuideBubbleGap ||
                candidate.x >= hole.right + GuideBubbleGap ||
                candidate.bottom <= hole.y - GuideBubbleGap ||
                candidate.y >= hole.bottom + GuideBubbleGap)
    } ?: GuideFrame(centeredLeft, maxTop, width, height)
}

internal fun ViewContainer<*, *>.GuideHitRegion(frame: GuideFrame?) {
    if (frame == null) return
    View {
        attr {
            positionAbsolute()
            left(frame.x)
            top(frame.y)
            width(frame.width)
            height(frame.height)
            backgroundColor(Color(0x00000000))
        }
        event { click { } }
    }
}
