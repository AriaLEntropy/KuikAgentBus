package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideFrame
import io.github.arialentropy.guide.core.GuideGeometry
import io.github.arialentropy.guide.core.GuideHole

import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.directives.vbind
import com.tencent.kuikly.core.views.View

data class GuideContent(
    val title: String,
    val body: String,
    val primaryLabel: String,
    val secondaryLabel: String,
    val step: Int = 0,
    val stepCount: Int = 3,
)

/**
 * 引导覆盖层只重建自己的子树，洞动态变化时同时刷新命中区域与 Canvas
 */
fun ViewContainer<*, *>.GuideOverlay(
    content: GuideContent,
    page: GuideFrame,
    hole: GuideHole?,
    safeArea: GuideFrame? = null,
    onPrimary: () -> Unit,
    onSkip: () -> Unit,
) {
    View {
        attr {
            absolutePositionAllZero()
            zIndex(100)
        }
        View {
            attr { absolutePositionAllZero() }
            vbind({ GuideOverlaySnapshot(content, page, hole, safeArea) }) {
                val snapshot = GuideOverlaySnapshot(content, page, hole, safeArea)
                val geometry = snapshot.hole?.let {
                    GuideGeometry.hitRegions(snapshot.page, it)
                } ?: GuideGeometry.Invalid
                val validHole = (geometry as? GuideGeometry.Valid)?.hole
                val shape = if (validHole != null) snapshot.hole?.shape else null

                View {
                    attr { absolutePositionAllZero() }

                    GuideCanvas(snapshot.page, validHole, shape)

                    if (geometry is GuideGeometry.Valid) {
                        GuideHitRegion(geometry.regions.top)
                        GuideHitRegion(geometry.regions.bottom)
                        GuideHitRegion(geometry.regions.left)
                        GuideHitRegion(geometry.regions.right)
                    } else {
                        // 无有效洞时四层都铺满页面，避免任何空白处穿透到业务
                        GuideHitRegion(snapshot.page)
                        GuideHitRegion(snapshot.page)
                        GuideHitRegion(snapshot.page)
                        GuideHitRegion(snapshot.page)
                    }

                    GuideBubble(
                        content = snapshot.content,
                        page = snapshot.page,
                        hole = validHole,
                        safeArea = snapshot.safeArea,
                        onPrimary = onPrimary,
                        onSkip = onSkip,
                    )
                }
            }
        }
    }
}

private data class GuideOverlaySnapshot(
    val content: GuideContent,
    val page: GuideFrame,
    val hole: GuideHole?,
    val safeArea: GuideFrame?,
)
