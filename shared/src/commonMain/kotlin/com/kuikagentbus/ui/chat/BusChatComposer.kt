package com.kuikagentbus.ui.chat

import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.BoxShadow
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.directives.vbind
import com.tencent.kuikly.core.directives.vif
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.TextArea
import com.tencent.kuikly.core.views.TextAreaView
import com.kuikagentbus.ui.home.busAgentIconIsPhoto
import com.tencent.kuikly.core.views.View

/**
 * 对话页输入条（对照对话页设计稿 HTML 原型的 .comp/.crow/.bar2）
 *
 * 结构从上到下：只读说明行 → 芯片行（工作区 + 自动批准）→ 单行输入胶囊
 * 运行状态只由胶囊右侧那颗键表达（方块=可中断，箭头=可发送，浅灰=禁用），
 * 组件自己不持有状态，所有显隐与开关都由调用方通过 lambda 传入
 */

/** 芯片文字上限：工作区路径可能很长，省略后仍要给模型芯片留位置 */
private val BUS_CHAT_CHIP_LABEL_MAX: Float get() = busChatPx(150f)

/** 模型芯片文字上限，超长省略 */
private val BUS_CHAT_MODEL_LABEL_MAX: Float get() = busChatPx(110f)

/** 透明底：Kuikly 没有 transparent 常量，输入框需要把宿主底色露出来 */
private val busChatComposerTransparent: Color = Color(0x00000000)

/** 发送键的三种形态：上箭头发送、方块中断、浅灰禁用 */
private enum class BusChatSendState { Send, Stop, Disabled }

/** 发送键当前形态；sending 只影响可点性与透明度，不改形态 */
private data class BusChatSendVisual(val state: BusChatSendState, val busy: Boolean)

internal data class BusChatComposerAccess(val blocked: Boolean, val hint: String)

/** 离线与只读都会锁住输入，但必须说明各自的原因 */
internal fun busChatComposerAccess(controllable: Boolean, computerOnline: Boolean): BusChatComposerAccess = when {
    !computerOnline -> BusChatComposerAccess(blocked = true, hint = "电脑离线")
    !controllable -> BusChatComposerAccess(blocked = true, hint = BUS_CHAT_READONLY_HINT)
    else -> BusChatComposerAccess(blocked = false, hint = "")
}

/**
 * 发送键形态推导
 *
 * 不可输入优先于运行中：离线或只读会话连停止都不该点；空闲且草稿为空时降级为禁用，
 * 这样空输入不会亮起一颗假的实心键
 */
private fun busChatSendVisual(
    running: Boolean,
    blocked: Boolean,
    sending: Boolean,
): BusChatSendVisual {
    val state = when {
        blocked -> BusChatSendState.Disabled
        running -> BusChatSendState.Stop
        else -> BusChatSendState.Send
    }
    return BusChatSendVisual(state, sending)
}

/**
 * 输入条主体
 *
 * 键盘高度直接顶起整条输入区（marginBottom 跟 keyboardHeight 同值并加动画），
 * 不再自己叠一层底部安全区，否则键盘收起后会多出一截空白
 */
internal fun ViewContainer<*, *>.BusChatComposer(
    palette: BusChatPalette,
    draft: () -> String,
    placeholder: () -> String,
    running: () -> Boolean,
    access: () -> BusChatComposerAccess,
    sending: () -> Boolean,
    modelLabel: () -> String,
    showModel: () -> Boolean,
    workspaceLabel: () -> String,
    agentName: () -> String,
    agentAvatar: String,
    draftMode: () -> Boolean,
    keyboardUp: () -> Boolean,
    showAutoApprove: () -> Boolean,
    autoApprove: () -> Boolean,
    onDraftChange: (String) -> Unit,
    onPlus: () -> Unit,
    onModel: () -> Unit,
    onAutoApprove: () -> Unit,
    onWorkspace: () -> Unit,
    onAgentPick: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    keyboardHeight: () -> Float,
    onKeyboardHeightChange: (Float) -> Unit,
    onInputFocusChange: (Boolean) -> Unit,
    onBackgroundTap: () -> Unit,
    pendingImages: () -> List<BusChatPendingImage>,
    onRemovePendingImage: (String) -> Unit,
    onRetryPendingImage: (String) -> Unit,
    inputRef: (TextAreaView) -> Unit,
) {
    View {
        attr {
            flexDirectionColumn()
            backgroundColor(palette.bgBase)
            paddingLeft(BusChatTokens.composerSide)
            paddingRight(BusChatTokens.composerSide)
            paddingTop(busChatPx(10f))
            // 整屏沉浸之后内容画到物理底边：没有虚拟导航栏时就是设计稿的 26，
            // 有三键/手势条时取两者较大值，让输入条自己挤到栏上方，而不是永远空一格
            paddingBottom(
                if (keyboardUp()) {
                    busChatPx(8f)
                } else {
                    maxOf(BusChatTokens.composerBottom, pagerData.safeAreaInsets.bottom)
                },
            )
            marginBottom(keyboardHeight())
            // 这里不能对 marginBottom 做动画：Kuikly 的布局动画会让画面先动、
            // 原生输入框后动（甚至停在旧位置），输入框的 canvas 与原生 hit target 会错位
            // 键盘自己已经有上浮动画，输入条直接跳到最终位置，正确性优先
        }
        // FR-9.1 待发送图片：输入框上方的缩略图条；上传/失败状态由列表本身带
        // 键只拼 id/状态/错误，不拿整段 base64 做相等比较
        vbind({
            pendingImages().joinToString("|") { "${it.localId}:${it.status}:${it.error}" }
        }) {
            BusChatImageTray(
                palette = palette,
                images = pendingImages(),
                onRemove = onRemovePendingImage,
                onRetry = onRetryPendingImage,
            )
        }
        // 离线或只读说明：贴在芯片行上方，一行灰字，不带图标底盘
        vif({ access().blocked }) {
            View {
                attr {
                    flexDirectionRow()
                    alignItemsCenter()
                    marginBottom(busChatPx(7f))
                }
                Image {
                    attr {
                        src(ImageUri.commonAssets("warning-outline.svg"))
                        size(busChatPx(13f), busChatPx(13f))
                        tintColor(palette.mut)
                    }
                }
                Text {
                    attr {
                        text(access().hint)
                        fontSize(busChatPx(11.5f))
                        lineHeight(busChatPx(11.5f))
                        color(palette.mut)
                        marginLeft(busChatPx(5f))
                        flex(1f)
                        lines(1)
                        textOverFlowTail()
                    }
                }
            }
        }
        // 草稿态：输入条上方固定显示「选择工作区 / 选择 Agent」两行
        // 第一条消息发出前随时可以回来改；已创建会话后整行不占位
        View {
            attr {
                val show = draftMode() && !access().blocked
                val h = if (show) busChatPx(62f) else 0f
                height(h)
                overflow(true)
                opacity(if (show) 1f else 0f)
                // 高度不能再做动画：高度是布局属性，动画中间帧会把下面的输入胶囊
                // 挤出输入条根节点，胶囊跟着滑到键盘底下，只剩两枚草稿芯片露出来
                flexDirectionColumn()
                marginBottom(if (show) busChatPx(6f) else 0f)
            }
            // 点芯片行空白处也收起键盘；芯片本身的 click 会吃掉事件
            event { click { onBackgroundTap() } }
            // 标签本身也是可观察值：换工作区/Agent 后要重建这两枚芯片
            vbind({ workspaceLabel() }) {
                BusChatDraftChoice(
                    palette = palette,
                    asset = "folder.svg",
                    label = workspaceLabel().ifBlank { "选择工作区" },
                    avatar = "",
                    picked = workspaceLabel().isNotBlank(),
                    onClick = onWorkspace,
                )
            }
            vbind({ agentName() }) {
                BusChatDraftChoice(
                    palette = palette,
                    asset = if (agentName().isBlank()) "agent-default.svg" else "",
                    label = agentName().ifBlank { "选择 Agent" },
                    avatar = if (agentName().isBlank()) "" else agentAvatar,
                    picked = agentName().isNotBlank(),
                    onClick = onAgentPick,
                )
            }
        }
        // 自动批准仍在胶囊上方单独一行；没有时整行不占位
        vif({ showAutoApprove() }) {
            View {
                attr {
                    height(BusChatTokens.chipHeight)
                    flexDirectionRow()
                    alignItemsCenter()
                    // .crow 与 .bar2 之间的 6
                    marginBottom(busChatPx(6f))
                }
                vbind({ autoApprove() }) {
                    BusChatComposerChip(
                        palette = palette,
                        asset = if (autoApprove()) "check.svg" else "",
                        label = "自动批准",
                        active = autoApprove(),
                        maxLabelWidth = BUS_CHAT_CHIP_LABEL_MAX,
                    ) { onAutoApprove() }
                }
            }
        }
        // 离线或只读时整条胶囊压到 .55 并锁住加号与发送键，所以按访问态重建这一层
        vbind({ access() }) {
            val dimmed = access().blocked
            View {
                attr {
                    minHeight(BusChatTokens.capsuleHeight)
                    opacity(if (dimmed) 0.55f else 1f)
                }
                // Kuikly 一个节点只支持一层 boxShadow。设计稿的 0 1 2 接触影
                // 在真机上会变成一条硬边，这里只保留 0 12 30 的软影
                View {
                    attr {
                        // 单行时仍是 44 的胶囊；多行时跟着输入框长高
                        // 圆键、模型芯片贴底：换行时输入区向上长，操作键不要跟着漂到中间
                        minHeight(BusChatTokens.capsuleHeight)
                        flexDirectionRow()
                        alignItemsFlexEnd()
                        // 44 定高里上下各让 7；28 的圆键贴底后离下沿 7，横向同样 7
                        paddingLeft(BusChatTokens.capsuleInset)
                        paddingRight(BusChatTokens.capsuleInset)
                        paddingTop(BusChatTokens.capsuleInset)
                        paddingBottom(BusChatTokens.capsuleInset)
                        borderRadius(BusChatTokens.capsuleRadius)
                        backgroundColor(palette.surface)
                        border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
                        // 设计稿是 0 1 2 + 0 12 30 两层影，Kuikly 只留一层软影；
                        // 页面下沿只留 26 设计 px，向下投影会被裁成硬边；用 0 0 10 的均匀柔光，靠范围出体积感
                        // 没有 backdrop blur：Kuikly 不支持实时背景模糊，用 94% 的白压一层代替
                        boxShadow(BoxShadow(0f, 0f, 10f, BusChatTokens.composerShadow))
                    }
                // 加号：只读时变浅灰且不响应
                View {
                    attr {
                        size(BusChatTokens.roundKey, BusChatTokens.roundKey)
                        borderRadius(BusChatTokens.roundKey / 2f)
                        backgroundColor(palette.field)
                        border(Border(1f, BorderStyle.SOLID, palette.line))
                        alignItemsCenter()
                        justifyContentCenter()
                    }
                    event { click { if (!dimmed) onPlus() } }
                    Image {
                        attr {
                            src(ImageUri.commonAssets("plus.svg"))
                            size(BusChatTokens.glyph, BusChatTokens.glyph)
                            tintColor(if (dimmed) palette.faint else palette.deep)
                        }
                    }
                }
                // 输入：占位文案在 attr 里读，运行态切换只更新属性，不重建输入框
                // 用 TextArea 而不是单行 Input：回车插入换行；1~4 行内自动长高，
                // 超过上限后输入框内部滚动。maxHeight 取行高的整数倍，
                // 否则原生输入框会停在半行上，圆角上沿会切出一条半截字
                View {
                    attr {
                        flex(1f)
                        // 原生 TextArea 固定 top gravity，靠外层留出单行文字的居中量
                        // 四行高度仍留给输入框本身，不把最后一行裁掉
                        paddingTop(busChatPx(4f))
                        marginLeft(busChatPx(7f))
                        marginRight(busChatPx(7f))
                    }
                    TextArea {
                        ref { viewRef -> viewRef.view?.let(inputRef) }
                        attr {
                            editable(!dimmed)
                            minHeight(busChatPx(24f))
                            maxHeight(busChatPx(80f))
                            lineHeight(busChatPx(20f))
                            fontSize(busChatPx(14.5f))
                            color(palette.ink)
                            placeholder(placeholder())
                            placeholderColor(palette.faint)
                            backgroundColor(busChatComposerTransparent)
                        }
                        event {
                            textDidChange { onDraftChange(it.text) }
                            keyboardHeightChange { onKeyboardHeightChange(it.height) }
                            inputFocus { onInputFocusChange(true) }
                            inputBlur {
                                onInputFocusChange(false)
                                onKeyboardHeightChange(0f)
                            }
                        }
                    }
                }
                // 模型芯片：只有连接器确实上报 models 时才出现
                vif({ showModel() }) {
                    vbind({ modelLabel() }) {
                        View {
                            attr {
                                flexDirectionRow()
                                alignItemsCenter()
                                // 跟圆键同高再贴底：单行时看起来仍和旧版一样垂直居中，
                                // 多行时整组跟着圆键沉到底部，文字不会被单独压到最下面
                                height(BusChatTokens.roundKey)
                                marginRight(busChatPx(7f))
                            }
                            event { click { if (!dimmed) onModel() } }
                            Text {
                                attr {
                                    text(modelLabel())
                                    fontSize(BusChatTokens.modelChip)
                                    lineHeight(BusChatTokens.modelChip)
                                    fontWeightSemiBold()
                                    color(palette.ink2)
                                    letterSpacing(busChatPx(-0.1f))
                                    maxWidth(BUS_CHAT_MODEL_LABEL_MAX)
                                    lines(1)
                                    textOverFlowTail()
                                }
                            }
                            Image {
                                attr {
                                    src(ImageUri.commonAssets("chevron-down.svg"))
                                    size(BusChatTokens.modelChevron, BusChatTokens.modelChevron)
                                    tintColor(palette.mut)
                                    marginLeft(busChatPx(2f))
                                }
                            }
                        }
                    }
                }
                // 发送键：形态由运行中/只读/空草稿三件事决定
                vbind({ busChatSendVisual(running(), access().blocked, sending()) }) {
                    val visual = busChatSendVisual(running(), access().blocked, sending())
                    val stop = visual.state == BusChatSendState.Stop
                    val disabled = visual.state == BusChatSendState.Disabled
                    View {
                        attr {
                            size(BusChatTokens.roundKey, BusChatTokens.roundKey)
                            borderRadius(BusChatTokens.roundKey / 2f)
                            alignItemsCenter()
                            justifyContentCenter()
                            backgroundColor(if (disabled) palette.chip else palette.solid)
                            opacity(if (visual.busy) 0.6f else 1f)
                        }
                        event {
                            click {
                                when (visual.state) {
                                    BusChatSendState.Stop -> if (!visual.busy) onStop()
                                    BusChatSendState.Send -> if (!visual.busy) onSend()
                                    BusChatSendState.Disabled -> Unit
                                }
                            }
                        }
                        if (stop) {
                            // 停止是实心方块：官方 square.svg 是描边矩形，缩到 12 会变成空心线框
                            View {
                                attr {
                                    size(BusChatTokens.stopSquare, BusChatTokens.stopSquare)
                                    borderRadius(busChatPx(2f))
                                    backgroundColor(palette.onSolid)
                                }
                            }
                        } else {
                            Image {
                                attr {
                                    src(ImageUri.commonAssets("arrow-up.svg"))
                                    size(BusChatTokens.glyph, BusChatTokens.glyph)
                                    tintColor(if (disabled) palette.faint else palette.onSolid)
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * 草稿态的一枚选择芯片：26 高、r999，未选时灰字，选完回到主文字色
 *
 * 工作区用 folder 图标；Agent 未选时用中性头像，选完换成真实头像
 */
private fun ViewContainer<*, *>.BusChatDraftChoice(
    palette: BusChatPalette,
    asset: String,
    label: String,
    avatar: String,
    picked: Boolean,
    onClick: () -> Unit,
) {
    View {
        attr {
            height(busChatPx(26f))
            flexDirectionRow()
            alignItemsCenter()
            alignSelfFlexStart()
            paddingLeft(busChatPx(9f))
            paddingRight(busChatPx(9f))
            marginBottom(busChatPx(6f))
            borderRadius(busChatPx(999f))
            backgroundColor(palette.surface)
            border(Border(1f, BorderStyle.SOLID, palette.line))
        }
        event { click { onClick() } }
        if (avatar.isNotBlank()) {
            View {
                attr {
                    size(busChatPx(14f), busChatPx(14f))
                    borderRadius(busChatPx(7f))
                    backgroundColor(palette.field)
                    alignItemsCenter()
                    justifyContentCenter()
                }
                Image {
                    attr {
                        src(ImageUri.commonAssets(avatar))
                        size(busChatPx(14f), busChatPx(14f))
                        if (busAgentIconIsPhoto(avatar)) resizeCover() else resizeContain()
                    }
                }
            }
        } else if (asset.isNotBlank()) {
            val defaultAvatar = asset == "agent-default.svg"
            Image {
                attr {
                    src(ImageUri.commonAssets(asset))
                    size(
                        busChatPx(if (defaultAvatar) 14f else 12f),
                        busChatPx(if (defaultAvatar) 14f else 12f),
                    )
                    if (defaultAvatar) {
                        resizeCover()
                    } else {
                        tintColor(if (picked) palette.ink else palette.deep)
                    }
                }
            }
        }
        Text {
            attr {
                text(label)
                fontSize(busChatPx(11f))
                lineHeight(busChatPx(11f))
                fontWeightSemiBold()
                color(if (picked) palette.ink else palette.deep)
                marginLeft(busChatPx(5f))
                maxWidth(BUS_CHAT_CHIP_LABEL_MAX)
                lines(1)
                textOverFlowTail()
            }
        }
        Image {
            attr {
                src(ImageUri.commonAssets("chevron-down.svg"))
                size(busChatPx(8f), busChatPx(8f))
                tintColor(palette.mut)
                marginLeft(busChatPx(4f))
            }
        }
    }
}

/**
 * 芯片行的单颗胶囊：白底 + 发丝描边，选中态翻成墨底
 *
 * 尺寸固定 20 高、字 10.5/600，文字超长省略而不是撑开行
 */
private fun ViewContainer<*, *>.BusChatComposerChip(
    palette: BusChatPalette,
    asset: String,
    label: String,
    active: Boolean,
    maxLabelWidth: Float,
    onClick: () -> Unit,
) {
    View {
        attr {
            height(BusChatTokens.chipHeight)
            flexDirectionRow()
            alignItemsCenter()
            paddingLeft(busChatPx(7f))
            paddingRight(busChatPx(7f))
            // 两个芯片之间 6，行尾那点留白自然被裁掉
            marginRight(busChatPx(6f))
            borderRadius(busChatPx(999f))
            backgroundColor(if (active) palette.solid else palette.surface)
            border(Border(1f, BorderStyle.SOLID, if (active) palette.solid else palette.line))
        }
        event { click { onClick() } }
        if (asset.isNotBlank()) {
            Image {
                attr {
                    src(ImageUri.commonAssets(asset))
                    size(busChatPx(11f), busChatPx(11f))
                    tintColor(if (active) palette.onSolid else palette.deep)
                }
            }
        }
        Text {
            attr {
                text(label)
                fontSize(BusChatTokens.chipFont)
                lineHeight(BusChatTokens.chipFont)
                fontWeightSemiBold()
                color(if (active) palette.onSolid else palette.deep)
                marginLeft(busChatPx(3f))
                maxWidth(maxLabelWidth)
                lines(1)
                textOverFlowTail()
            }
        }
    }
}
