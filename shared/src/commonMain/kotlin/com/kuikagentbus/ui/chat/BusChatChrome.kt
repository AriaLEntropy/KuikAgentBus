package com.kuikagentbus.ui.chat

import com.tencent.kuikly.core.base.*
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.directives.vbind
import com.tencent.kuikly.core.directives.vif
import com.tencent.kuikly.core.layout.FlexPositionType
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View

/**
 * 对话页顶栏、三点菜单与滚动玻璃
 *
 * 顶栏只放返回、标题、元信息行与菜单；运行状态只由输入条右下角那颗键表达
 */

/** 头部淡紫氛围：只出现在浅色主题，压在内容下面 */
internal fun ViewContainer<*, *>.BusChatHeaderGlow(palette: BusChatPalette) {
    if (palette.isDark) return
    View {
        attr {
            positionType(FlexPositionType.ABSOLUTE)
            top(busChatPx(0f))
            left(busChatPx(0f))
            right(busChatPx(0f))
            height(busChatPx(220f))
            touchEnable(false)
            backgroundLinearGradient(
                Direction.TO_BOTTOM,
                ColorStop(palette.glowTop, 0f),
                ColorStop(palette.glowMid, 0.42f),
                ColorStop(palette.glowClear, 0.85f),
                ColorStop(palette.glowClear, 1f),
            )
        }
    }
}

/**
 * 顶栏一行：返回 · 标题/元信息 · 三点菜单
 *
 * 内容固定 42 高（4 上边距 + 38 钮），顶部再补安全区
 */
internal fun ViewContainer<*, *>.BusChatHeader(
    palette: BusChatPalette,
    topInset: Float,
    title: () -> String,
    hostName: () -> String,
    projectName: () -> String,
    agentName: () -> String,
    avatarAsset: String,
    avatarOnly: Boolean,
    dimmed: () -> Boolean,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onAgentTap: () -> Unit,
) {
    val headerHeight = topInset + BusChatTokens.headerHeight
    // 底部 28dp 渐隐到透明，让顶栏底色和下面的氛围层接上；按钮底边正好压在
    // 顶栏下沿，过渡太短时会在整宽上切出一条硬边
    val fadeStart = ((headerHeight - busChatPx(28f)) / headerHeight).coerceIn(0.5f, 0.95f)
    val headerStops = if (topInset > 0f) {
        arrayOf(
            ColorStop(palette.glassTop, 0f),
            ColorStop(palette.glassTop, topInset / headerHeight),
            ColorStop(palette.glassBase, fadeStart),
            ColorStop(palette.glassBase.opacity(0f), 1f),
        )
    } else {
        arrayOf(
            ColorStop(palette.glassTop, 0f),
            ColorStop(palette.glassBase, fadeStart),
            ColorStop(palette.glassBase.opacity(0f), 1f),
        )
    }
    View {
        attr {
            positionType(FlexPositionType.ABSOLUTE)
            top(busChatPx(0f))
            left(busChatPx(0f))
            right(busChatPx(0f))
            height(headerHeight)
            // 状态栏保留淡紫，顶栏再不透明地化到原玻璃色，正文不能从标题后面透出来
            backgroundLinearGradient(Direction.TO_BOTTOM, *headerStops)
            flexDirectionRow()
            alignItemsFlexStart()
            paddingLeft(BusChatTokens.pageSide)
            paddingRight(BusChatTokens.pageSide)
            paddingTop(topInset + BusChatTokens.navTop)
            opacity(if (dimmed()) 0.4f else 1f)
            touchEnable(!dimmed())
        }
        BusChatIconButton(palette, "chevron-left.svg", busChatPx(17f), onBack)
        View {
            attr {
                flex(1f)
                minWidth(busChatPx(0f))
                flexDirectionColumn()
                paddingTop(busChatPx(2f))
                marginLeft(busChatPx(8f))
                marginRight(busChatPx(8f))
            }
            Text {
                attr {
                    text(title())
                    fontSize(BusChatTokens.bodySize + busChatPx(1f))
                    lineHeight((BusChatTokens.bodySize + busChatPx(1f)) * 1.3f)
                    fontWeightSemiBold()
                    color(palette.ink)
                    letterSpacing(busChatPx(-0.2f))
                    lines(1)
                    textOverFlowTail()
                }
            }
            View {
                attr {
                    flexDirectionRow()
                    alignItemsCenter()
                    marginTop(busChatPx(4f))
                }
                Image {
                    attr {
                        src(ImageUri.commonAssets("computer.svg"))
                        size(BusChatTokens.metaIcon, BusChatTokens.metaIcon)
                        tintColor(palette.mut)
                    }
                }
                Text {
                    attr {
                        text(hostName())
                        fontSize(busChatPx(11f))
                        lineHeight(busChatPx(11f))
                        color(palette.mut)
                        marginLeft(busChatPx(5f))
                        maxWidth(busChatPx(128f))
                        lines(1)
                        textOverFlowTail()
                    }
                }
                Text {
                    attr {
                        text("·")
                        fontSize(busChatPx(11f))
                        lineHeight(busChatPx(11f))
                        color(palette.faint)
                        marginLeft(busChatPx(5f))
                    }
                }
                Image {
                    attr {
                        src(ImageUri.commonAssets("folder.svg"))
                        size(BusChatTokens.metaIcon, BusChatTokens.metaIcon)
                        tintColor(palette.mut)
                        marginLeft(busChatPx(5f))
                    }
                }
                Text {
                    attr {
                        text(projectName())
                        fontSize(busChatPx(11f))
                        lineHeight(busChatPx(11f))
                        color(palette.mut)
                        marginLeft(busChatPx(5f))
                        maxWidth(busChatPx(150f))
                        lines(1)
                        textOverFlowTail()
                    }
                }
                BusChatAgentBadge(
                    palette = palette,
                    name = agentName(),
                    avatarAsset = avatarAsset,
                    avatarOnly = avatarOnly,
                    onClick = onAgentTap,
                )
            }
        }
        BusChatIconButton(palette, "more-horizontal.svg", busChatPx(18f), onMenu)
    }
}

internal fun ViewContainer<*, *>.BusChatIconButton(
    palette: BusChatPalette,
    asset: String,
    iconSize: Float,
    onClick: () -> Unit,
) {
    View {
        attr {
            size(BusChatTokens.iconButton, BusChatTokens.iconButton)
            borderRadius(BusChatTokens.iconButtonRadius)
            backgroundColor(palette.surface)
            border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
            boxShadow(
                BoxShadow(0f, 6f, 16f, BusChatTokens.buttonShadow),
            )
            alignItemsCenter()
            justifyContentCenter()
        }
        event { click { onClick() } }
        Image {
            attr {
                src(ImageUri.commonAssets(asset))
                size(iconSize, iconSize)
                tintColor(palette.ink)
            }
        }
    }
}

/**
 * 元信息行末尾的 Agent 标记
 *
 * 有专属连接器只放 20 圆头像；没有专属连接器放默认头像 + 名字；
 * 电脑没上报 Agent 时页面不挂这个组件
 */
internal fun ViewContainer<*, *>.BusChatAgentBadge(
    palette: BusChatPalette,
    name: String,
    avatarAsset: String,
    avatarOnly: Boolean,
    onClick: () -> Unit,
) {
    if (name.isBlank()) return
    val fallback = avatarAsset.isBlank() || avatarAsset == "agent-default.svg"
    val size = if (avatarOnly && !fallback) BusChatTokens.agentAvatar else BusChatTokens.badgeAvatar
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
            borderRadius(busChatPx(999f))
            if (avatarOnly && !fallback) {
                padding(busChatPx(0f))
            } else {
                backgroundColor(palette.surface)
                border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
                // 通用样式：头像 + 名字整体居中，左右留一样的 7
                padding(busChatPx(2f), busChatPx(7f), busChatPx(2f), busChatPx(7f))
            }
            marginLeft(busChatPx(5f))
        }
        event { click { onClick() } }
        View {
            attr {
                size(size, size)
                borderRadius(size / 2f)
                backgroundColor(if (fallback) palette.field else palette.surface)
                border(Border(0.5f, BorderStyle.SOLID, palette.surfaceBorder))
                boxShadow(BoxShadow(0f, 1f, 2f, BusChatTokens.buttonShadow))
                alignItemsCenter()
                justifyContentCenter()
            }
            Image {
                attr {
                    src(ImageUri.commonAssets(if (fallback) "agent-default.svg" else avatarAsset))
                    size(size, size)
                    resizeCover()
                }
            }
        }
        if (!(avatarOnly && !fallback)) {
            Text {
                attr {
                    text(name)
                    fontSize(busChatPx(10.5f))
                    lineHeight(busChatPx(10.5f))
                    fontWeightSemiBold()
                    color(palette.deep)
                    marginLeft(busChatPx(5f))
                    lines(1)
                }
            }
        }
    }
}

/**
 * 三点菜单：挂在顶栏下 14，宽度 206
 *
 * [top] 由页面给（已经算上状态栏），不是屏幕固定像素，顶栏高度变了它跟着走
 */
internal fun ViewContainer<*, *>.BusChatMenuLayer(
    palette: BusChatPalette,
    top: Float,
    artifactCount: () -> Int,
    canDelete: () -> Boolean,
    busy: () -> Boolean,
    onArtifacts: () -> Unit,
    onOpenOnComputer: () -> Unit,
    onRemove: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    View {
        attr {
            positionType(FlexPositionType.ABSOLUTE)
            this.top(0f)
            left(busChatPx(0f))
            right(busChatPx(0f))
            bottom(busChatPx(0f))
        }
        // 透明点击层：点菜单外面收起
        View {
            attr {
                positionType(FlexPositionType.ABSOLUTE)
                this.top(0f)
                left(busChatPx(0f))
                right(busChatPx(0f))
                bottom(busChatPx(0f))
            }
            event { click { onDismiss() } }
        }
        View {
            attr {
                positionType(FlexPositionType.ABSOLUTE)
                this.top(top)
                right(BusChatTokens.pageSide)
                width(busChatPx(206f))
                flexDirectionColumn()
                borderRadius(busChatPx(16f))
                padding(busChatPx(5f))
                backgroundColor(palette.surface)
                border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
                boxShadow(BoxShadow(0f, 18f, 44f, BusChatTokens.overlayShadow))
            }
            BusChatMenuItem(palette, "file-line.svg", "产物", count = artifactCount()) {
                onArtifacts()
            }
            BusChatMenuItem(palette, "icon-refresh16.svg", "在电脑上打开") {
                onOpenOnComputer()
            }
            BusChatMenuItem(palette, "archive.svg", "从列表移除") {
                onRemove()
            }
            View {
                attr {
                    height(busChatPx(1f))
                    backgroundColor(palette.line)
                    margin(busChatPx(4f), busChatPx(6f), busChatPx(4f), busChatPx(6f))
                }
            }
            BusChatMenuItem(
                palette = palette,
                asset = "delete.svg",
                label = "永久删除会话",
                danger = true,
                enabled = canDelete() && !busy(),
                onClick = onDelete,
            )
        }
    }
}

private fun ViewContainer<*, *>.BusChatMenuItem(
    palette: BusChatPalette,
    asset: String,
    label: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    count: Int = 0,
    onClick: () -> Unit,
) {
    View {
        attr {
            height(busChatPx(34f))
            flexDirectionRow()
            alignItemsCenter()
            paddingLeft(busChatPx(10f))
            paddingRight(busChatPx(10f))
            borderRadius(busChatPx(11f))
            opacity(if (enabled) 1f else 0.4f)
        }
        event { click { if (enabled) onClick() } }
        Image {
            attr {
                src(ImageUri.commonAssets(asset))
                size(busChatPx(16f), busChatPx(16f))
                tintColor(if (danger) palette.bad else palette.deep)
            }
        }
        Text {
            attr {
                text(label)
                fontSize(busChatPx(13f))
                lineHeight(busChatPx(13f))
                color(if (danger) palette.bad else palette.ink2)
                marginLeft(busChatPx(9f))
                flex(1f)
                lines(1)
            }
        }
        if (count > 0) {
            Text {
                attr {
                    text(count.toString())
                    fontSize(busChatPx(11f))
                    color(palette.mut)
                }
            }
        }
    }
}

/**
 * 顶栏下方渐隐
 *
 * 与主页相同的四档节奏，前 24% 保持实底，46% 处仍保留 94% 不透明度
 * 只有内容滚到顶栏下方时才显示，停顶时首条消息上方不残留渐隐带
 */
internal fun ViewContainer<*, *>.BusChatGlassBackdrop(
    palette: BusChatPalette,
    top: Float,
    visible: () -> Boolean,
) {
    val glass = palette.glassBase
    View {
        attr {
            positionType(FlexPositionType.ABSOLUTE)
            this.top(top)
            left(busChatPx(0f))
            right(busChatPx(0f))
            height(BusChatTokens.glassHeight)
            touchEnable(false)
            opacity(if (visible()) 1f else 0f)
            animation(Animation.easeInOut(0.18f), if (visible()) 1f else 0f)
            backgroundLinearGradient(
                Direction.TO_BOTTOM,
                ColorStop(glass.opacity(1f), 0f),
                ColorStop(glass.opacity(1f), 0.24f),
                ColorStop(glass.opacity(0.94f), 0.46f),
                ColorStop(glass.opacity(0f), 1f),
            )
        }
    }
}

/** 消息区底部反向渐隐，三段色标与主页一致，避免末尾突然糊死 */
internal fun ViewContainer<*, *>.BusChatBottomFade(palette: BusChatPalette) {
    View {
        attr {
            positionType(FlexPositionType.ABSOLUTE)
            left(busChatPx(0f))
            right(busChatPx(0f))
            bottom(busChatPx(0f))
            height(BusChatTokens.bottomFade)
            touchEnable(false)
            backgroundLinearGradient(
                Direction.TO_TOP,
                ColorStop(palette.fade100, 0f),
                ColorStop(palette.fade100.opacity(0.55f), 0.45f),
                ColorStop(palette.fade0, 1f),
            )
        }
    }
}

/** 离开贴底后才挂的「回到底部」 */
internal fun ViewContainer<*, *>.BusChatBackToBottom(
    palette: BusChatPalette,
    bottom: Float,
    visible: () -> Boolean,
    onClick: () -> Unit,
) {
    vif({ visible() }) {
        View {
            attr {
                positionType(FlexPositionType.ABSOLUTE)
                this.bottom(bottom)
                left(busChatPx(0f))
                right(busChatPx(0f))
                alignItemsCenter()
            }
            View {
                attr {
                    flexDirectionRow()
                    alignItemsCenter()
                    borderRadius(busChatPx(999f))
                    padding(busChatPx(5f), busChatPx(11f), busChatPx(5f), busChatPx(11f))
                    backgroundColor(palette.surface)
                    border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
                    boxShadow(BoxShadow(0f, 8f, 20f, BusChatTokens.overlayShadow))
                }
                event { click { onClick() } }
                Image {
                    attr {
                        src(ImageUri.commonAssets("chevron-down.svg"))
                        size(busChatPx(11f), busChatPx(11f))
                        tintColor(palette.ink2)
                    }
                }
                Text {
                    attr {
                        text("回到底部")
                        fontSize(busChatPx(11.5f))
                        lineHeight(busChatPx(11.5f))
                        fontWeightSemiBold()
                        color(palette.ink2)
                        marginLeft(busChatPx(4f))
                    }
                }
            }
        }
    }
}

/** 轻提示：贴在输入条上方，两秒后由页面清空 */
internal fun ViewContainer<*, *>.BusChatToast(
    palette: BusChatPalette,
    text: () -> String,
    bottom: () -> Float,
) {
    vif({ text().isNotBlank() }) {
        View {
            attr {
                positionType(FlexPositionType.ABSOLUTE)
                this.bottom(bottom())
                left(busChatPx(0f))
                right(busChatPx(0f))
                alignItemsCenter()
                touchEnable(false)
            }
            View {
                attr {
                    padding(busChatPx(8f), busChatPx(13f), busChatPx(8f), busChatPx(13f))
                    borderRadius(busChatPx(999f))
                    backgroundColor(palette.surface)
                    border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
                    boxShadow(BoxShadow(0f, 8f, 20f, BusChatTokens.overlayShadow))
                }
                Text {
                    attr {
                        text(text())
                        fontSize(busChatPx(12f))
                        lineHeight(busChatPx(12f))
                        fontWeightSemiBold()
                        color(palette.ink2)
                    }
                }
            }
        }
    }
}
