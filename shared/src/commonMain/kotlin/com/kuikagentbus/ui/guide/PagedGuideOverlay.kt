package com.kuikagentbus.ui.guide

import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.Animation
import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ColorStop
import com.tencent.kuikly.core.base.Direction
import com.tencent.kuikly.core.base.Translate
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.ViewRef
import com.tencent.kuikly.core.base.attr.AccessibilityRole
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.directives.vbind
import com.tencent.kuikly.core.timer.setTimeout
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View

internal enum class PagedGuideVisual {
    CONNECT,
    AGENT,
    APPROVAL,
}

internal data class PagedGuidePage(
    val id: String,
    val kicker: String,
    val title: String,
    val body: String,
    val visual: PagedGuideVisual,
)

internal class PagedGuideController {
    internal var rowRef: ViewRef<DivView>? = null
    internal var a11yRef: ViewRef<DivView>? = null
    internal var pageCount = 1
    internal var pageWidth = 0f

    fun animateTo(index: Int) {
        val view = rowRef?.view ?: return
        view.animateToAttr(Animation.easeOut(0.22f)) {
            transform(Translate(-index.toFloat() / pageCount.coerceAtLeast(1)))
        }
    }

    fun dragBy(baseIndex: Int, deltaPx: Float) {
        val view = rowRef?.view ?: return
        if (pageWidth <= 0f) return
        val count = pageCount.coerceAtLeast(1)
        val minFraction = -(count - 1).toFloat() / count
        val fraction = -baseIndex.toFloat() / count + deltaPx / (pageWidth * count)
        view.animateToAttr(Animation.linear(0f)) {
            transform(Translate(fraction.coerceIn(minFraction, 0f)))
        }
    }

    fun announce(message: String) {
        if (message.isNotEmpty()) {
            a11yRef?.view?.accessibilityAnnounce(message)
        }
    }
}

internal fun pagedGuideAnnouncement(pages: List<PagedGuidePage>, index: Int): String {
    val page = pages.getOrNull(index) ?: return ""
    val title = page.title.replace("\n", "，")
    val body = page.body.replace("\n", "")
    return "$title。第 ${index + 1} 页，共 ${pages.size} 页。$body"
}

private data class PagedGuideChromeKey(val index: Int, val revision: Int)

private val PagedGuideInk = Color(0xFF1D1B20)
private val PagedGuideMuted = Color(0xFF6F687D)
private val PagedGuidePurple = Color(0xFF6F5AE8)
private val PagedGuidePurpleSoft = Color(0xFFEEEAFE)
private val PagedGuideSurface = Color(0xFFFFFFFF)
private val PagedGuideBorder = Color(0xFFE7E2F0)
private val PagedGuidePrimary = Color(0xFF26222D)
private val PagedGuideIndicator = Color(0xFFC9C2D8)

internal fun ViewContainer<*, *>.PagedGuideOverlay(
    pages: List<PagedGuidePage>,
    currentIndex: () -> Int,
    revision: () -> Int,
    page: GuideFrame,
    topInset: Float,
    bottomInset: Float,
    controller: PagedGuideController,
    onPageChanged: (Int) -> Unit,
    onComplete: () -> Unit,
    onSkip: () -> Unit,
) {
    if (pages.isEmpty()) return
    val startIndex = currentIndex().coerceIn(0, pages.lastIndex)
    controller.pageCount = pages.size
    controller.pageWidth = page.width
    var panStartX = 0f
    var pageChangeLocked = false

    fun requestPage(target: Int) {
        if (pageChangeLocked) return
        pageChangeLocked = true
        onPageChanged(target)
        setTimeout(pagerId, 260) {
            pageChangeLocked = false
        }
    }

    fun requestComplete() {
        if (pageChangeLocked) return
        pageChangeLocked = true
        onComplete()
        setTimeout(pagerId, 260) {
            pageChangeLocked = false
        }
    }

    View {
        attr {
            positionAbsolute()
            left(0f)
            top(0f)
            width(page.width)
            height(page.height)
            zIndex(120)
            backgroundLinearGradient(
                Direction.TO_BOTTOM,
                ColorStop(Color(0xFFFAF8FF), 0f),
                ColorStop(Color(0xFFF1EDF9), 1f),
            )
        }

        View {
            attr {
                width(page.width)
                height(page.height)
                overflow(true)
            }
            event {
                pan { params ->
                    val index = currentIndex().coerceIn(0, pages.lastIndex)
                    when {
                        params.isStart -> panStartX = params.x
                        params.isMove -> {
                            val delta = (params.x - panStartX)
                                .coerceIn(-page.width, page.width)
                            controller.dragBy(index, delta)
                        }

                        params.isEnd -> {
                            val delta = params.x - panStartX
                            when {
                                delta < -page.width * 0.18f && index < pages.lastIndex ->
                                    requestPage(index + 1)

                                delta > page.width * 0.18f && index > 0 ->
                                    requestPage(index - 1)

                                else -> controller.animateTo(index)
                            }
                        }
                    }
                }
            }
            View {
                ref { controller.rowRef = it }
                attr {
                    width(page.width * pages.size)
                    height(page.height)
                    flexDirectionRow()
                    transform(Translate(-startIndex.toFloat() / pages.size))
                }
                pages.forEach { content ->
                    View {
                        attr {
                            width(page.width)
                            height(page.height)
                            flexDirectionColumn()
                            justifyContentCenter()
                            paddingLeft(28f)
                            paddingRight(28f)
                            paddingTop(topInset + 70f)
                            paddingBottom(bottomInset + 140f)
                        }
                        PagedGuideVisualBlock(content.visual)
                        View { attr { height(26f) } }
                        Text {
                            attr {
                                text(content.title)
                                fontSize(30f)
                                lineHeight(40f)
                                fontWeightBold()
                                color(PagedGuideInk)
                            }
                        }
                        View { attr { height(12f) } }
                        Text {
                            attr {
                                text(content.body)
                                fontSize(15f)
                                lineHeight(24f)
                                color(PagedGuideMuted)
                            }
                        }
                    }
                }
            }
        }

        View {
            attr {
                positionAbsolute()
                left(28f)
                right(28f)
                top(topInset + 18f)
                height(40f)
                zIndex(2)
                flexDirectionRow()
                alignItemsCenter()
            }
            vbind({ PagedGuideChromeKey(currentIndex(), revision()) }) {
                val index = currentIndex().coerceIn(0, pages.lastIndex)
                Text {
                    attr {
                        text(pages[index].kicker)
                        fontSize(13f)
                        fontWeightMedium()
                        color(PagedGuidePurple)
                        flex(1f)
                    }
                }
            }
            View {
                ref { controller.a11yRef = it }
                attr {
                    height(36f)
                    paddingLeft(14f)
                    paddingRight(14f)
                    allCenter()
                    borderRadius(18f)
                    backgroundColor(Color(0x66FFFFFF))
                    accessibility("跳过引导")
                    accessibilityRole(AccessibilityRole.BUTTON)
                }
                Text {
                    attr {
                        text("跳过")
                        fontSize(13f)
                        fontWeightMedium()
                        color(PagedGuideMuted)
                    }
                }
                event { click { onSkip() } }
            }
        }

        View {
            attr {
                positionAbsolute()
                left(28f)
                right(28f)
                bottom(bottomInset + 24f)
                zIndex(2)
                flexDirectionColumn()
            }
            vbind({ PagedGuideChromeKey(currentIndex(), revision()) }) {
                val index = currentIndex().coerceIn(0, pages.lastIndex)
                View {
                    attr {
                        height(24f)
                        flexDirectionRow()
                        alignItemsCenter()
                        justifyContentCenter()
                    }
                    for (dot in pages.indices) {
                        View {
                            attr {
                                width(if (dot == index) 18f else 6f)
                                height(6f)
                                marginLeft(3f)
                                marginRight(3f)
                                borderRadius(3f)
                                backgroundColor(if (dot == index) PagedGuidePurple else PagedGuideIndicator)
                            }
                        }
                    }
                }
                View {
                    attr {
                        height(52f)
                        marginTop(18f)
                        flexDirectionRow()
                        alignItemsCenter()
                    }
                    if (index > 0) {
                        View {
                            attr {
                                height(52f)
                                paddingLeft(20f)
                                paddingRight(20f)
                                allCenter()
                                marginRight(10f)
                                borderRadius(14f)
                                backgroundColor(Color(0x99FFFFFF))
                                border(Border(1f, BorderStyle.SOLID, PagedGuideBorder))
                                accessibility("上一步，第 ${index} 页")
                                accessibilityRole(AccessibilityRole.BUTTON)
                            }
                            Text {
                                attr {
                                    text("上一步")
                                    fontSize(15f)
                                    fontWeightMedium()
                                    color(PagedGuideInk)
                                }
                            }
                            event {
                                click { requestPage(index - 1) }
                            }
                        }
                    }
                    View {
                        attr {
                            flex(1f)
                            height(52f)
                            allCenter()
                            borderRadius(14f)
                            backgroundColor(PagedGuidePrimary)
                            accessibility(
                                if (index == pages.lastIndex) "开始使用，完成引导" else "下一步",
                            )
                            accessibilityRole(AccessibilityRole.BUTTON)
                        }
                        Text {
                            attr {
                                text(if (index == pages.lastIndex) "开始使用" else "下一步")
                                fontSize(15f)
                                fontWeightMedium()
                                color(Color.WHITE)
                            }
                        }
                        event {
                            click {
                                if (index == pages.lastIndex) {
                                    requestComplete()
                                } else {
                                    requestPage(index + 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    getPager().addNextTickTask {
        controller.announce(pagedGuideAnnouncement(pages, startIndex))
    }
}

private fun ViewContainer<*, *>.PagedGuideVisualBlock(visual: PagedGuideVisual) {
    View {
        attr {
            height(250f)
            flexDirectionColumn()
            alignItemsCenter()
            justifyContentCenter()
        }
        when (visual) {
            PagedGuideVisual.CONNECT -> PagedGuideConnectVisual()
            PagedGuideVisual.AGENT -> PagedGuideAgentVisual()
            PagedGuideVisual.APPROVAL -> PagedGuideApprovalVisual()
        }
    }
}

private fun ViewContainer<*, *>.PagedGuideConnectVisual() {
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
            justifyContentCenter()
        }
        PagedGuideIconCard("computer.svg", tint = PagedGuidePurple)
        View {
            attr {
                width(52f)
                height(2f)
                marginLeft(10f)
                marginRight(10f)
                backgroundColor(Color(0xFFD8D1EA))
            }
        }
        PagedGuideIconCard("capsule-messages-outline.svg", tint = PagedGuideInk)
    }
    Text {
        attr {
            text("手机扫码连接一次，之后打开就能看到状态")
            marginTop(26f)
            fontSize(13f)
            color(PagedGuideMuted)
        }
    }
}

private fun ViewContainer<*, *>.PagedGuideIconCard(asset: String, tint: Color) {
    View {
        attr {
            width(104f)
            height(104f)
            borderRadius(30f)
            backgroundColor(PagedGuideSurface)
            border(Border(1f, BorderStyle.SOLID, PagedGuideBorder))
            alignItemsCenter()
            justifyContentCenter()
        }
        Image {
            attr {
                src(ImageUri.commonAssets(asset))
                size(42f, 42f)
                resizeContain()
                tintColor(tint)
            }
        }
    }
}

private fun ViewContainer<*, *>.PagedGuideAgentVisual() {
    View {
        attr {
            height(104f)
            flexDirectionRow()
            alignItemsCenter()
            justifyContentCenter()
        }
        PagedGuideAvatar("agent-deepseek.png", PagedGuideSurface, PagedGuidePurple, 0f, selected = true)
        PagedGuideAvatar("agent-codex.jpg", PagedGuideSurface, null, -14f)
        PagedGuideAvatar("agent-claude.jpg", PagedGuideSurface, null, -14f)
    }
    Text {
        attr {
            text("选一个 Agent，把任务交给它")
            marginTop(26f)
            fontSize(13f)
            color(PagedGuideMuted)
        }
    }
}

private fun ViewContainer<*, *>.PagedGuideAvatar(
    asset: String,
    background: Color,
    ring: Color?,
    offset: Float,
    selected: Boolean = false,
) {
    View {
        attr {
            size(84f, 84f)
            marginLeft(offset)
            borderRadius(42f)
            backgroundColor(background)
            border(
                Border(
                    if (selected) 2f else 3f,
                    BorderStyle.SOLID,
                    ring ?: PagedGuideSurface,
                ),
            )
            overflow(true)
            alignItemsCenter()
            justifyContentCenter()
            if (selected) zIndex(2)
        }
        Image {
            attr {
                src(ImageUri.commonAssets(asset))
                size(if (selected) 64f else 84f, if (selected) 64f else 84f)
                resizeContain()
            }
        }
    }
}

private fun ViewContainer<*, *>.PagedGuideApprovalVisual() {
    View {
        attr {
            width(236f)
            height(142f)
            borderRadius(28f)
            backgroundColor(PagedGuideSurface)
            border(Border(1f, BorderStyle.SOLID, PagedGuideBorder))
            flexDirectionRow()
            alignItemsCenter()
            paddingLeft(22f)
            paddingRight(22f)
        }
        View {
            attr {
                size(70f, 70f)
                borderRadius(22f)
                backgroundColor(PagedGuidePurpleSoft)
                alignItemsCenter()
                justifyContentCenter()
            }
            Image {
                attr {
                    src(ImageUri.commonAssets("shield.svg"))
                    size(36f, 36f)
                    resizeContain()
                    tintColor(PagedGuidePurple)
                }
            }
        }
        View {
            attr {
                flex(1f)
                marginLeft(16f)
                flexDirectionColumn()
            }
            Text {
                attr {
                    text("需要批准")
                    fontSize(16f)
                    fontWeightBold()
                    color(PagedGuideInk)
                }
            }
            Text {
                attr {
                    text("高风险操作由你最后确认")
                    marginTop(8f)
                    fontSize(13f)
                    color(PagedGuideMuted)
                }
            }
        }
    }
    Text {
        attr {
            text("允许范围由你选择，不会自动执行")
            marginTop(26f)
            fontSize(13f)
            color(PagedGuideMuted)
        }
    }
}
