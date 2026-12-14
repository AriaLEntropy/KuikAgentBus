package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessageAttachment
import com.kuikagentbus.data.message.DshMessageFileRef
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.ui.home.BusApprovalItem
import com.kuikagentbus.ui.home.BusApprovalPhase
import com.kuikagentbus.ui.home.BusApprovalQuestion
import com.kuikagentbus.ui.home.busApprovalAnswers
import com.kuikagentbus.ui.home.busApprovalCanAnswer
import com.kuikagentbus.ui.home.busApprovalCommandText
import com.kuikagentbus.ui.home.busApprovalHasSelection
import com.kuikagentbus.ui.home.busApprovalNormalizeLabels
import com.kuikagentbus.ui.home.busApprovalPhaseLabel
import com.kuikagentbus.ui.home.busApprovalQuickSend
import com.kuikagentbus.ui.home.busApprovalRequiresDirectReply
import com.kuikagentbus.ui.home.busApprovalSecondaryLabel
import com.kuikagentbus.ui.home.busApprovalSelectionKey
import com.kuikagentbus.ui.home.busApprovalSummaryText
import com.kuikagentbus.ui.message.DshLoadingSpinner
import com.kuikagentbus.ui.rendering.DshMarkdown
import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.base.BorderRectRadius
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.BoxShadow
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.directives.vif
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.KRNestedScrollMode
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.Span
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.TextArea
import com.tencent.kuikly.core.views.TextAreaView
import com.tencent.kuikly.core.views.View

/**
 * 对话页消息流的构建函数（视觉基线：对话页设计稿 HTML 原型）
 *
 * 页面只管数据、轮询与命令，这里只管画：颜色全部从 [BusChatPalette] 取，
 * 尺寸优先用 [BusChatTokens]，设计稿里没有收进 token 的小值就地写数字
 *
 * 行与行之间的间距（换轮 24 / 同轮 8 / 卡片 12）由页面按角色决定，
 * 这些构建函数不自带上下外边距，避免页面再加一层时叠成双倍
 *
 * 正文内容在构建时读一次：流式文本要靠页面替换 [BusChatRow] 触发重绘，
 * 只有布尔与文案这类高频状态才走 lambda
 */

// ---------- 空状态与提示 ----------

/**
 * 空状态：`Kuik` 彩色字标 + 一行副文案，在消息区内垂直居中
 *
 * 设计稿是 `.empty{padding:0 14px 96px}`，底部 96 的留白把字标往上顶，
 * 视觉中心落在输入条上方的空白里，而不是屏幕正中
 */
internal fun ViewContainer<*, *>.BusChatEmptyState(palette: BusChatPalette) {
    View {
        attr {
            flex(1f)
            flexDirectionColumn()
            justifyContentCenter()
            alignItemsFlexStart()
            paddingLeft(BusChatTokens.pageSide)
            paddingRight(BusChatTokens.pageSide)
            paddingBottom(busChatPx(96f))
        }
        // 字标三段只有颜色与字重不同；用一个横排的三个 Text 保证同字号同基线
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
            }
            Text {
                attr {
                    text("Kuik")
                    fontSize(BusChatTokens.wordmark)
                    lineHeight(BusChatTokens.wordmark * 1.15f)
                    fontWeightSemiBold()
                    color(palette.kuik)
                    letterSpacing(busChatPx(-0.5f))
                }
            }
            Text {
                attr {
                    text("Agent")
                    fontSize(BusChatTokens.wordmark)
                    lineHeight(BusChatTokens.wordmark * 1.15f)
                    fontWeightNormal()
                    color(palette.ink)
                    letterSpacing(busChatPx(-0.5f))
                }
            }
            Text {
                attr {
                    text("Bus")
                    fontSize(BusChatTokens.wordmark)
                    lineHeight(BusChatTokens.wordmark * 1.15f)
                    fontWeightNormal()
                    color(palette.deep)
                    letterSpacing(busChatPx(-0.5f))
                }
            }
        }
        View {
            attr {
                flexDirectionRow()
                marginTop(busChatPx(10f))
                maxWidth(busChatPx(270f))
            }
            Text {
                attr {
                    text("电脑上跑着的 Agent，")
                    fontSize(BusChatTokens.emptyTag)
                    lineHeight(BusChatTokens.emptyTag * 1.6f)
                    color(palette.mut)
                }
            }
            Text {
                attr {
                    text("在手机上接着看")
                    fontSize(BusChatTokens.emptyTag)
                    lineHeight(BusChatTokens.emptyTag * 1.6f)
                    color(palette.deep)
                }
            }
        }
    }
}

/** 消息流里的居中小字（例如「更早的记录在电脑上」），不带底色与分割线 */
internal fun ViewContainer<*, *>.BusChatHint(palette: BusChatPalette, text: String) {
    Text {
        attr {
            this.text(text)
            fontSize(busChatPx(11f))
            color(palette.faint)
            alignSelfCenter()
            marginTop(busChatPx(7f))
            marginBottom(busChatPx(7f))
        }
    }
}

/** 记录提示：离线只说缓存来源，在线超时才给就地重试入口 */
internal fun ViewContainer<*, *>.BusChatHistoryStale(
    palette: BusChatPalette,
    offline: Boolean = false,
    onRetry: () -> Unit,
) {
    View {
        attr {
            alignSelfCenter()
            flexDirectionRow()
            alignItemsCenter()
            backgroundColor(palette.field)
            border(Border(1f, BorderStyle.SOLID, palette.line))
            borderRadius(busChatPx(999f))
            paddingLeft(busChatPx(10f))
            paddingRight(busChatPx(10f))
            paddingTop(busChatPx(5f))
            paddingBottom(busChatPx(5f))
            marginTop(busChatPx(7f))
            marginBottom(busChatPx(7f))
        }
        Text {
            attr {
                text(if (offline) "电脑离线，显示的是上次的记录" else "记录未更新")
                fontSize(busChatPx(11.5f))
                color(palette.mut)
            }
        }
        vif({ !offline }) {
            Text {
                attr {
                    text("重试")
                    fontSize(busChatPx(11.5f))
                    fontWeightSemiBold()
                    color(palette.deep)
                    marginLeft(busChatPx(10f))
                }
                event { click { onRetry() } }
            }
        }
    }
}

// ---------- 消息行 ----------

/**
 * 一行消息：用户气泡、助手正文、单条工具行、工具组折叠行
 *
 * [contentWidth] 是消息区可用宽度（已扣掉左右 14），由页面算好传进来；
 * 用户气泡的上限是它的 82%，助手正文直接铺满
 */
internal fun ViewContainer<*, *>.BusChatMessageRow(
    row: BusChatRow,
    palette: BusChatPalette,
    contentWidth: Float,
    streaming: () -> Boolean,
    expanded: () -> Boolean,
    onToggleTools: () -> Unit,
    onSelectStep: (Int) -> Unit,
    artifactState: (DshMessageAttachment) -> BusChatArtifactState,
    fileState: (DshMessageFileRef) -> BusChatFileState,
    onOpenFile: (DshMessageFileRef) -> Unit,
    delivery: BusChatDeliveryMessage? = null,
    onRetryDelivery: (String) -> Unit = {},
    onDeleteDelivery: (String) -> Unit = {},
) {
    val width = contentWidth.coerceAtLeast(0f)
    when (row) {
        is BusChatRow.ToolGroup -> BusChatToolGroupRow(row, palette, width, expanded, onToggleTools, onSelectStep)
        is BusChatRow.Message -> when (row.message.role) {
            DshMessageRole.USER -> BusChatUserBubble(
                row.message.content,
                busChatImageAttachments(row.message),
                palette,
                width,
                row.message.fileRefs,
                fileState,
                onOpenFile,
                artifactState,
                delivery,
                onRetryDelivery,
                onDeleteDelivery,
            )
            DshMessageRole.TOOL -> BusChatToolRow(row, palette, width, expanded, onToggleTools, onSelectStep)
            else -> BusChatAssistantBody(
                row.message.content,
                palette,
                width,
                streaming,
                row.message.fileRefs,
                fileState,
                onOpenFile,
            )
        }
    }
}

/**
 * 用户气泡：右对齐白玻璃，右下角收成 6
 *
 * 圆角顺序按 Kuikly 的 BorderRectRadius(左上, 右上, 左下, 右下)，
 * 对应设计稿的 `border-radius:18px 18px 18px 6px`
 */
private fun ViewContainer<*, *>.BusChatUserBubble(
    content: String,
    images: List<DshMessageAttachment>,
    palette: BusChatPalette,
    contentWidth: Float,
    files: List<DshMessageFileRef>,
    fileState: (DshMessageFileRef) -> BusChatFileState,
    onOpenFile: (DshMessageFileRef) -> Unit,
    artifactState: (DshMessageAttachment) -> BusChatArtifactState,
    delivery: BusChatDeliveryMessage?,
    onRetryDelivery: (String) -> Unit,
    onDeleteDelivery: (String) -> Unit,
) {
    val body = content.trim()
    val shown = images.take(BUS_CHAT_MAX_IMAGES)
    val textMaxWidth = contentWidth * BusChatTokens.bubbleMaxRatio - BusChatTokens.bubblePaddingH * 2f
    val failed = delivery?.status == BusChatDeliveryStatus.Failed
    View {
        attr {
            alignSelfFlexEnd()
            maxWidth(contentWidth * BusChatTokens.bubbleMaxRatio)
            flexDirectionColumn()
        }
        View {
            attr {
                alignSelfFlexEnd()
                flexDirectionColumn()
                borderRadius(
                    BorderRectRadius(
                        BusChatTokens.bubbleRadius,
                        BusChatTokens.bubbleRadius,
                        BusChatTokens.bubbleRadius,
                        BusChatTokens.bubbleTail,
                    ),
                )
                backgroundColor(palette.surface)
                border(Border(1f, BorderStyle.SOLID, if (failed) palette.bad else palette.surfaceBorder))
                boxShadow(BoxShadow(0f, 8f, 22f, BusChatTokens.cardShadow))
                paddingTop(BusChatTokens.bubblePaddingV)
                paddingBottom(BusChatTokens.bubblePaddingV)
                paddingLeft(BusChatTokens.bubblePaddingH)
                paddingRight(BusChatTokens.bubblePaddingH)
            }
            if (shown.isNotEmpty()) {
                // 缩略图排在正文上方，一行排不下就换行；协议 FR-9.1 一条消息最多 4 张
                View {
                    attr {
                        flexDirectionRow()
                        flexWrap(FlexWrap.WRAP)
                        marginBottom(if (body.isEmpty()) 0f else busChatPx(6f))
                    }
                    shown.forEach { attachment ->
                        BusChatImageTile(attachment, palette, artifactState(attachment))
                    }
                }
                // 取回失败/离线时整条气泡挂一句提示：96 宽的块放不下「电脑离线，暂时无法加载」
                val notice = busChatArtifactNotice(shown.map(artifactState))
                if (notice.isNotBlank()) {
                    Text {
                        attr {
                            text(notice)
                            fontSize(busChatPx(12f))
                            lineHeight(busChatPx(16f))
                            color(palette.faint)
                            maxWidth(textMaxWidth)
                            lines(2)
                        }
                    }
                }
            }
            if (body.isNotEmpty()) {
                // FR-6.2：用户正文与助手共用 DshMarkdown，代码块也走同一套滚动与复制
                DshMarkdown {
                    attr {
                        // 正文按内容收缩，只有代码围栏需要最大视口，避免整棵 Markdown 撑满气泡
                        this.contentWidth = 0f
                        this.codeBlockMaxWidth = textMaxWidth
                        typography = BusChatTokens.typography
                        this.content = body
                        this.streaming = false
                        this.darkMode = palette.isDark
                    }
                }
            } else if (images.isEmpty() && files.isEmpty()) {
                // 空正文且附件还没解析出来：FR-6.3 的「图片」占位
                // 同一条消息后来带上 attachments 时整条被新的 taskMessages 覆盖，
                // 这里走上面那条分支，原位换成缩略图，不新增一行
                Text {
                    attr {
                        text(BUS_CHAT_IMAGE_PLACEHOLDER)
                        fontSize(busChatPx(14f))
                        color(palette.faint)
                    }
                }
            }
            if (files.isNotEmpty()) {
                BusChatFileCards(files, palette, fileState, onOpenFile, textMaxWidth)
            }
        }
        vif({ delivery?.status != null && delivery.status != BusChatDeliveryStatus.Sent }) {
            View {
                attr {
                    alignSelfFlexEnd()
                    flexDirectionRow()
                    alignItemsCenter()
                    marginTop(busChatPx(4f))
                }
                Text {
                    attr {
                        text(if (failed) "发送失败" else "发送中…")
                        fontSize(busChatPx(11f))
                        color(if (failed) palette.bad else palette.mut)
                    }
                }
                vif({ failed }) {
                    Text {
                        attr {
                            text("重发")
                            fontSize(busChatPx(11.5f))
                            fontWeightSemiBold()
                            color(palette.deep)
                            marginLeft(busChatPx(10f))
                        }
                        event { click { delivery?.message?.id?.let(onRetryDelivery) } }
                    }
                    Text {
                        attr {
                            text("删除")
                            fontSize(busChatPx(11.5f))
                            color(palette.mut)
                            marginLeft(busChatPx(10f))
                        }
                        event { click { delivery?.message?.id?.let(onDeleteDelivery) } }
                    }
                }
            }
        }
    }
}

/**
 * 一条随文图片的缩略图
 *
 * 字节到手（FR-9.2 的缓存命中或下载完成）就直接画本机文件；
 * 还在路上或取不到时留一块按附件宽高比撑开的灰块，说明句由气泡统一挂在下面。
 * 附件没给宽高就按 1:1，比例限制在 0.55~1.8 之间，避免长截图把气泡撑成一列
 */
private fun ViewContainer<*, *>.BusChatImageTile(
    attachment: DshMessageAttachment,
    palette: BusChatPalette,
    state: BusChatArtifactState,
) {
    val ratio = if (attachment.width > 0 && attachment.height > 0) {
        attachment.height.toFloat() / attachment.width.toFloat()
    } else {
        1f
    }
    val tileWidth = busChatPx(BUS_CHAT_IMAGE_SIDE)
    val tileHeight = busChatPx((BUS_CHAT_IMAGE_SIDE * ratio).coerceIn(52f, 172f))
    View {
        attr {
            width(tileWidth)
            height(tileHeight)
            marginRight(busChatPx(6f))
            marginBottom(busChatPx(6f))
            borderRadius(busChatPx(10f))
            backgroundColor(palette.chip)
            border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
            justifyContentCenter()
            alignItemsCenter()
        }
        if (state.status == BusChatArtifactStatus.Ready) {
            Image {
                attr {
                    size(tileWidth, tileHeight)
                    src(ImageUri.file(state.path))
                    resizeCover()
                }
            }
        } else {
            Text {
                attr {
                    text(BUS_CHAT_IMAGE_PLACEHOLDER)
                    fontSize(busChatPx(12f))
                    color(palette.mut)
                }
            }
        }
    }
}

/** 助手正文：按 [busChatBlocks] 的分块渲染，最后一块之后挂流式光标，正文后跟文件卡片 */
private fun ViewContainer<*, *>.BusChatAssistantBody(
    content: String,
    palette: BusChatPalette,
    contentWidth: Float,
    streaming: () -> Boolean,
    files: List<DshMessageFileRef>,
    fileState: (DshMessageFileRef) -> BusChatFileState,
    onOpenFile: (DshMessageFileRef) -> Unit,
) {
    val width = contentWidth.coerceAtLeast(0f)
    View {
        attr {
            width(width)
            flexDirectionColumn()
        }
        DshMarkdown {
            attr {
                this.contentWidth = width
                typography = BusChatTokens.typography
                this.content = content
                // 快照是全量文本，不是增量流；走流式增量渲染会在重挂载时叠出重复段落
                this.streaming = false
                this.darkMode = palette.isDark
            }
        }
        // 光标是 2×16 的实心竖条，只能挂在最后一块之后；行内跟字太靠近会压住标点，
        // 所以留 2 的间距，看起来仍然贴着正文
        vif({ streaming() }) {
            View {
                attr {
                    width(busChatPx(2f))
                    height(busChatPx(16f))
                    backgroundColor(palette.deep)
                    opacity(0.7f)
                    marginTop(busChatPx(2f))
                }
            }
        }
        if (files.isNotEmpty()) {
            BusChatFileCards(files, palette, fileState, onOpenFile, contentWidth)
        }
    }
}

/** FR-6.2：消息里的文件统一显示为名字、大小卡片，点击行为交给 FR-9.4 回调 */
private fun ViewContainer<*, *>.BusChatFileCards(
    files: List<DshMessageFileRef>,
    palette: BusChatPalette,
    fileState: (DshMessageFileRef) -> BusChatFileState,
    onOpenFile: (DshMessageFileRef) -> Unit,
    cardWidth: Float,
) {
    View {
        attr {
            flexDirectionColumn()
            marginTop(busChatPx(8f))
        }
        files.forEach { file ->
            BusChatFileCard(file, palette, fileState(file), cardWidth) { onOpenFile(file) }
        }
    }
}

/**
 * 对话里的文件卡片
 *
 * 形状跟产物卡一致（r12、1px 发丝线），区别在第二行：没有进行中状态时显示大小，
 * 正在取回/下载时换成那句状态话，失败时换成原因（FR-9.4 要求失败必须给出原因，
 * 而且不能卡在加载中）
 */
private fun ViewContainer<*, *>.BusChatFileCard(
    file: DshMessageFileRef,
    palette: BusChatPalette,
    state: BusChatFileState,
    cardWidth: Float,
    onClick: () -> Unit,
) {
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
            width(cardWidth)
            marginTop(busChatPx(6f))
            backgroundColor(palette.surface)
            border(Border(1f, BorderStyle.SOLID, palette.line))
            borderRadius(busChatPx(12f))
            paddingTop(busChatPx(8f))
            paddingBottom(busChatPx(8f))
            paddingLeft(busChatPx(10f))
            paddingRight(busChatPx(10f))
        }
        event { click { onClick() } }
        Image {
            attr {
                src(ImageUri.commonAssets("file-line.svg"))
                size(busChatPx(18f), busChatPx(18f))
                tintColor(palette.deep)
            }
        }
        View {
            attr {
                flex(1f)
                flexDirectionColumn()
                marginLeft(busChatPx(9f))
            }
            Text {
                attr {
                    text(file.name.ifBlank { "文件" })
                    fontSize(BusChatTokens.toolTitle)
                    fontWeightSemiBold()
                    color(palette.ink)
                    lines(1)
                    textOverFlowTail()
                }
            }
            Text {
                attr {
                    text(
                        if (state.label.isBlank()) busChatArtifactMeta(file.size)
                        else state.label,
                    )
                    fontSize(busChatPx(11f))
                    color(palette.mut)
                    lines(1)
                    textOverFlowTail()
                    marginTop(busChatPx(1f))
                }
            }
        }
        Image {
            attr {
                src(ImageUri.commonAssets("chevron-right.svg"))
                size(busChatPx(14f), busChatPx(14f))
                tintColor(palette.faint)
                marginLeft(busChatPx(8f))
            }
        }
    }
}

/** 单个正文块：小标题、段落、方点列表、有序步骤、代码井 */
private fun ViewContainer<*, *>.BusChatBlockView(
    block: BusChatBlock,
    first: Boolean,
    last: Boolean,
    palette: BusChatPalette,
) {
    when (block) {
        is BusChatBlock.Heading -> Text {
            attr {
                text(block.text)
                fontSize(BusChatTokens.bodySize)
                fontWeightSemiBold()
                lineHeight(BusChatTokens.bodyLine)
                color(palette.ink)
                lines(Int.MAX_VALUE)
                // 小标题只靠字重与灰度区分，不放大字号
                marginTop(if (first) 0f else busChatPx(14f))
                marginBottom(if (last) 0f else busChatPx(6f))
            }
        }

        is BusChatBlock.Paragraph -> Text {
            attr {
                text(block.text)
                fontSize(BusChatTokens.bodySize)
                lineHeight(BusChatTokens.bodyLine)
                color(palette.ink)
                lines(Int.MAX_VALUE)
                marginBottom(if (last) 0f else BusChatTokens.paragraphGap)
            }
        }

        is BusChatBlock.Bullets -> View {
            attr {
                flexDirectionColumn()
                marginBottom(if (last) 0f else busChatPx(10f))
            }
            block.items.forEachIndexed { index, item ->
                View {
                    attr {
                        flexDirectionRow()
                        alignItemsFlexStart()
                        if (index > 0) marginTop(busChatPx(5f))
                    }
                    View {
                        attr {
                            size(BusChatTokens.bulletDot, BusChatTokens.bulletDot)
                            borderRadius(busChatPx(1f))
                            backgroundColor(palette.faint)
                            // 方点落在首行 x 高度上，而不是贴着行框顶部
                            marginTop(busChatPx(10f))
                        }
                    }
                    Text {
                        attr {
                            text(item)
                            fontSize(BusChatTokens.bodySize)
                            lineHeight(BusChatTokens.bodySize * 1.6f)
                            color(palette.ink)
                            lines(Int.MAX_VALUE)
                            marginLeft(busChatPx(8f))
                            flex(1f)
                        }
                    }
                }
            }
        }

        is BusChatBlock.Numbered -> View {
            attr {
                flexDirectionColumn()
                marginBottom(if (last) 0f else BusChatTokens.paragraphGap)
            }
            block.items.forEachIndexed { index, item ->
                View {
                    attr {
                        flexDirectionRow()
                        alignItemsFlexStart()
                        if (index > 0) marginTop(busChatPx(5f))
                    }
                    Text {
                        attr {
                            text("${index + 1}.")
                            fontSize(BusChatTokens.toolTitle)
                            fontWeightSemiBold()
                            lineHeight(BusChatTokens.bodySize * 1.6f)
                            color(palette.mut)
                        }
                    }
                    Text {
                        attr {
                            text(item)
                            fontSize(BusChatTokens.bodySize)
                            lineHeight(BusChatTokens.bodySize * 1.6f)
                            color(palette.ink)
                            lines(Int.MAX_VALUE)
                            marginLeft(busChatPx(8f))
                            flex(1f)
                        }
                    }
                }
            }
        }

        is BusChatBlock.Code -> View {
            attr {
                backgroundColor(palette.field)
                borderRadius(BusChatTokens.codeRadius)
                paddingTop(busChatPx(8f))
                paddingBottom(busChatPx(8f))
                paddingLeft(busChatPx(10f))
                paddingRight(busChatPx(10f))
                marginBottom(if (last) 0f else BusChatTokens.paragraphGap)
            }
            Text {
                attr {
                    text(block.text)
                    fontSize(BusChatTokens.codeSize)
                    lineHeight(BusChatTokens.codeSize * 1.6f)
                    color(palette.deep)
                    // 超过 8 行截断，剩下的交给电脑上的完整记录
                    lines(8)
                    textOverFlowTail()
                }
            }
        }
    }
}

/**
 * 单条工具消息：一行灰字，没有卡片底也没有分割线
 *
 * 左边 13/600 的标签，中间 12.5/400 的单行摘要，右边 14 的下箭头；
 * 与工具组同一套三层结构：点这一行就地展开出那一条步骤，再点进步详情浮层
 */
private fun ViewContainer<*, *>.BusChatToolRow(
    row: BusChatRow.Message,
    palette: BusChatPalette,
    width: Float,
    expanded: () -> Boolean,
    onToggleTools: () -> Unit,
    onSelectStep: (Int) -> Unit,
) {
    val message = row.message
    View {
        attr { flexDirectionColumn(); alignSelfStretch() }
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
                width(width)
            }
            event { click { onToggleTools() } }
            Text {
                attr {
                    text(busChatToolLabel(message))
                    fontSize(BusChatTokens.toolTitle)
                    fontWeightSemiBold()
                    color(palette.ink2)
                }
            }
            Text {
                attr {
                    text(busChatToolLine(message))
                    fontSize(BusChatTokens.toolSummary)
                    fontWeightNormal()
                    color(palette.mut)
                    // 摘要吃掉剩余宽度，箭头才被顶到最右
                    flex(1f)
                    lines(1)
                    textOverFlowTail()
                    marginLeft(busChatPx(8f))
                }
            }
            Image {
                attr {
                    // 与工具组同一套：收起指右、展开指下
                    src(ImageUri.commonAssets(if (expanded()) "chevron-down.svg" else "chevron-right.svg"))
                    size(busChatPx(14f), busChatPx(14f))
                    tintColor(palette.faint)
                    marginLeft(busChatPx(8f))
                }
            }
        }
        vif({ expanded() }) {
            BusChatInlineSteps(busChatSteps(listOf(message)), palette, onSelectStep)
        }
    }
}

/**
 * 工具组折叠行：文案来自 [busChatToolSummary]，同样一行灰字
 *
 * 点这一行在对话流里就地展开步骤列表（稿子③），再点其中某一行才进单步详情浮层；
 * [expanded] 读在 attr 与 vif 里，页面换展开 key 时箭头方向与列表一起跟上。
 * 箭头按通用约定：收起指右、展开指下（稿子③注的「翻上去」与此冲突，以本实现为准）
 */
private fun ViewContainer<*, *>.BusChatToolGroupRow(
    row: BusChatRow.ToolGroup,
    palette: BusChatPalette,
    width: Float,
    expanded: () -> Boolean,
    onToggleTools: () -> Unit,
    onSelectStep: (Int) -> Unit,
) {
    View {
        attr { flexDirectionColumn(); alignSelfStretch() }
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
                width(width)
            }
            event { click { onToggleTools() } }
            val parts = busChatToolSummaryParts(row.tools)
            Text {
                attr {
                    text(busChatToolSummaryHead(parts.head, expanded()))
                    fontSize(BusChatTokens.toolTitle)
                    fontWeightSemiBold()
                    color(palette.ink2)
                    lines(1)
                }
            }
            if (parts.tail.isNotBlank()) {
                Text {
                    attr {
                        text(parts.tail)
                        fontSize(BusChatTokens.toolSummary)
                        fontWeightNormal()
                        color(palette.mut)
                        lines(1)
                        textOverFlowTail()
                    }
                }
            }
            View { attr { flex(1f) } }
            Image {
                attr {
                    // 收起态指右、展开态指下；不再靠 down 翻 180 变成朝上
                    src(ImageUri.commonAssets(if (expanded()) "chevron-down.svg" else "chevron-right.svg"))
                    size(busChatPx(14f), busChatPx(14f))
                    tintColor(palette.faint)
                    marginLeft(busChatPx(8f))
                }
            }
        }
        vif({ expanded() }) {
            BusChatInlineSteps(busChatSteps(row.tools), palette, onSelectStep)
        }
    }
}

/**
 * 内联步骤列表：稿子③「折叠一行与单步浮层之间的中间层」
 *
 * 不弹层、不遮内容，就是把折叠那一行就地撑开，正文继续排在下面、滚动位置不动；
 * 行样式与底部浮层里那套 .step 同源（标签 13/600 + 摘要 12.5），失败行只在右侧挂一枚红叹号
 * 不写「失败」二字，行尾右箭头表示还能点进单步详情
 */
private fun ViewContainer<*, *>.BusChatInlineSteps(
    steps: List<BusChatStep>,
    palette: BusChatPalette,
    onSelectStep: (Int) -> Unit,
) {
    steps.forEachIndexed { index, step ->
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
                alignSelfStretch()
                paddingTop(busChatPx(7f))
                paddingBottom(busChatPx(7f))
            }
            event { click { onSelectStep(index) } }
            Text {
                attr {
                    text(step.label)
                    fontSize(busChatPx(13f))
                    fontWeightSemiBold()
                    color(palette.ink2)
                }
            }
            Text {
                attr {
                    text(step.summary)
                    fontSize(BusChatTokens.toolSummary)
                    color(palette.deep)
                    marginLeft(busChatPx(8f))
                    flex(1f)
                    lines(1)
                    textOverFlowTail()
                }
            }
            if (step.failed) {
                Image {
                    attr {
                        src(ImageUri.commonAssets("warning-outline.svg"))
                        size(busChatPx(16f), busChatPx(16f))
                        tintColor(palette.bad)
                        marginLeft(busChatPx(6f))
                    }
                }
            }
            Image {
                attr {
                    src(ImageUri.commonAssets("chevron-right.svg"))
                    size(busChatPx(16f), busChatPx(16f))
                    tintColor(palette.mut)
                    marginLeft(busChatPx(6f))
                }
            }
        }
    }
}

// ---------- 流式行 ----------

/**
 * 运行中的一行：7 圆点 + 13 灰字
 *
 * 设计稿的圆点是呼吸动画，Kuikly 这边先用固定 .7 透明度，
 * 右侧的「15/18」计数协议里没有，不编一个数字出来
 */
internal fun ViewContainer<*, *>.BusChatStreamingLine(palette: BusChatPalette, label: String) {
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
        }
        View {
            attr {
                size(busChatPx(7f), busChatPx(7f))
                borderRadius(busChatPx(3.5f))
                backgroundColor(palette.deep)
                opacity(0.7f)
            }
        }
        Text {
            attr {
                text(label)
                fontSize(BusChatTokens.streamLabel)
                color(palette.mut)
                marginLeft(busChatPx(8f))
                lines(1)
                textOverFlowTail()
            }
        }
    }
}

// ---------- 审批卡 ----------

/**
 * 审批卡与首页共用选项、提交门槛和终态状态机
 *
 * [busy] 为真时整卡压暗并停止响应点击；失败信息放在卡片最下方
 */
internal fun ViewContainer<*, *>.BusChatApprovalCard(
    palette: BusChatPalette,
    taskId: String,
    request: BusChatPendingRequest,
    phase: () -> BusApprovalPhase,
    decision: () -> Boolean?,
    selection: () -> Map<String, List<String>>,
    expanded: () -> Boolean,
    replying: () -> Boolean,
    busy: () -> Boolean,
    error: () -> String,
    draft: () -> String,
    onToggleOption: (String, String) -> Unit,
    onAnswer: (Boolean, Map<String, List<String>>) -> Unit,
    onCustomReply: () -> Unit,
    onToggleDetail: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onKeyboardHeightChange: (Float) -> Unit,
    onInputFocusChange: (Boolean) -> Unit,
    inputRef: (TextAreaView) -> Unit,
) {
    val item = busChatApprovalItem(taskId, request)
    val quickSend = busApprovalQuickSend(item)
    val directReply = busApprovalRequiresDirectReply(item)
    val commandText = busApprovalCommandText(item)
    val summaryText = busApprovalSummaryText(item)
    val detailText = if (item.replyOnly) request.detail else commandText
    val canAnswer = { busApprovalCanAnswer(phase()) && decision() == null }
    val terminal = {
        decision() != null || phase() in listOf(
            BusApprovalPhase.Answered,
            BusApprovalPhase.DesktopHandled,
            BusApprovalPhase.Invalid,
        )
    }
    val titleSuffix = { busApprovalPhaseLabel(phase(), decision(), item.replyOnly) }
    View {
        attr {
            alignSelfStretch()
            flexDirectionColumn()
            backgroundColor(palette.surface)
            border(Border(1f, BorderStyle.SOLID, palette.surfaceBorder))
            borderRadius(BusChatTokens.approvalRadius)
            paddingTop(BusChatTokens.approvalPadding)
            paddingLeft(BusChatTokens.approvalPadding)
            paddingRight(BusChatTokens.approvalPadding)
            paddingBottom(busChatPx(10f))
            boxShadow(BoxShadow(0f, 14f, 34f, BusChatTokens.cardShadow))
            opacity(if (busy()) 0.6f else if (terminal()) 0.78f else 1f)
        }
        View {
            attr {
                flexDirectionRow()
                alignItemsCenter()
            }
            View {
                attr {
                    size(BusChatTokens.well, BusChatTokens.well)
                    borderRadius(BusChatTokens.well / 2f)
                    backgroundColor(palette.field)
                    alignItemsCenter()
                    justifyContentCenter()
                }
                Image {
                    attr {
                        src(ImageUri.commonAssets(busChatApprovalAsset(request.kind)))
                        size(busChatPx(18f), busChatPx(18f))
                        tintColor(palette.deep)
                    }
                }
            }
            View {
                attr {
                    flex(1f)
                    flexDirectionRow()
                    alignItemsCenter()
                    marginLeft(busChatPx(9f))
                }
                View {
                    attr {
                        size(busChatPx(6f), busChatPx(6f))
                        borderRadius(busChatPx(3f))
                        backgroundColor(palette.warn)
                        marginRight(busChatPx(6f))
                    }
                }
                Text {
                    attr {
                        val suffix = titleSuffix()
                        text(if (suffix.isBlank()) item.title else "${item.title}（$suffix）")
                        fontSize(busChatPx(13.5f))
                        fontWeightSemiBold()
                        lineHeight(busChatPx(18f))
                        color(palette.ink)
                        flex(1f)
                        lines(1)
                        textOverFlowTail()
                    }
                }
            }
        }
        if (summaryText.isNotBlank()) {
            Text {
                attr {
                    text(summaryText)
                    fontSize(busChatPx(12.5f))
                    lineHeight(busChatPx(20f))
                    color(palette.ink)
                    marginTop(busChatPx(10f))
                    lines(Int.MAX_VALUE)
                }
            }
        }
        if (detailText.isNotBlank()) {
            BusChatApprovalDetail(
                detailText = detailText,
                monospace = !item.replyOnly,
                expanded = expanded,
                palette = palette,
                onToggle = onToggleDetail,
            )
        }
        vif({ canAnswer() }) {
            if (directReply) {
                Text {
                    attr {
                        text("请直接回复")
                        fontSize(busChatPx(11.5f))
                        color(palette.mut)
                        marginTop(busChatPx(5f))
                    }
                }
            }
            item.questions.forEach { question ->
                if (question.header.isNotBlank()) {
                    Text {
                        attr {
                            text(question.header)
                            fontSize(busChatPx(11.5f))
                            fontWeightSemiBold()
                            color(palette.mut)
                            marginTop(busChatPx(10f))
                            lines(Int.MAX_VALUE)
                        }
                    }
                }
                Text {
                    attr {
                        text(question.question)
                        fontSize(busChatPx(12.5f))
                        fontWeightSemiBold()
                        color(palette.ink)
                        marginTop(busChatPx(if (question.header.isBlank()) 10f else 4f))
                        lines(Int.MAX_VALUE)
                    }
                }
                if (!directReply && question.options.isNotEmpty() && !quickSend) {
                    View {
                        attr {
                            flexDirectionRow()
                            flexWrap(FlexWrap.WRAP)
                            marginTop(busChatPx(6f))
                        }
                        question.options.forEach { (label, _) ->
                            val selected = {
                                label in busApprovalNormalizeLabels(
                                    question,
                                    selection()[busApprovalSelectionKey(item.key, question.id)].orEmpty(),
                                )
                            }
                            View {
                                attr {
                                    padding(busChatPx(5f), busChatPx(10f), busChatPx(5f), busChatPx(10f))
                                    marginRight(busChatPx(6f))
                                    marginBottom(busChatPx(6f))
                                    borderRadius(busChatPx(999f))
                                    backgroundColor(if (selected()) palette.solid else palette.surface)
                                    border(
                                        Border(
                                            1f,
                                            BorderStyle.SOLID,
                                            if (selected()) palette.solid else palette.line,
                                        ),
                                    )
                                }
                                event { click { if (!busy()) onToggleOption(question.id, label) } }
                                Text {
                                    attr {
                                        text(label)
                                        fontSize(busChatPx(12f))
                                        fontWeightSemiBold()
                                        color(if (selected()) palette.onSolid else palette.ink2)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            vif({ directReply || replying() }) {
                View {
                    attr {
                        minHeight(busChatPx(44f))
                        marginTop(busChatPx(10f))
                        paddingLeft(busChatPx(10f))
                        paddingRight(busChatPx(10f))
                        paddingTop(busChatPx(6f))
                        paddingBottom(busChatPx(6f))
                        borderRadius(busChatPx(12f))
                        backgroundColor(palette.field)
                        border(Border(1f, BorderStyle.SOLID, palette.line))
                        flexDirectionRow()
                        alignItemsFlexEnd()
                    }
                    TextArea {
                        ref { viewRef -> viewRef.view?.let(inputRef) }
                        attr {
                            flex(1f)
                            text(draft())
                            minHeight(busChatPx(24f))
                            maxHeight(busChatPx(80f))
                            lineHeight(busChatPx(20f))
                            fontSize(busChatPx(14f))
                            color(palette.ink)
                            placeholder("输入你的回复")
                            placeholderColor(palette.faint)
                            backgroundColor(Color(0x00000000))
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
            }
        }
        vif({ !terminal() }) {
            Text {
                attr {
                    text("这一轮会停在这里，直到你在手机上或电脑上处理")
                    fontSize(busChatPx(12f))
                    lineHeight(busChatPx(12f) * 1.55f)
                    color(palette.mut)
                    marginTop(busChatPx(7f))
                    lines(Int.MAX_VALUE)
                }
            }
            when {
                !item.replyOnly -> View {
                    attr {
                        flexDirectionRow()
                        alignItemsCenter()
                        justifyContentFlexEnd()
                        marginTop(busChatPx(11f))
                    }
                    BusChatApprovalButton(
                        label = busApprovalSecondaryLabel(false),
                        variant = BusChatApprovalButtonVariant.SECONDARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                    ) {
                        onAnswer(false, emptyMap())
                    }
                    BusChatApprovalButton(
                        label = "批准",
                        variant = BusChatApprovalButtonVariant.PRIMARY,
                        palette = palette,
                        enabled = {
                            canAnswer() && (
                                item.questions.all { it.options.isEmpty() } ||
                                    busApprovalHasSelection(item, selection())
                                )
                        },
                        busy = busy,
                    ) {
                        onAnswer(true, busApprovalAnswers(item, selection()))
                    }
                }

                directReply -> View {
                    attr {
                        flexDirectionRow()
                        alignItemsCenter()
                        justifyContentFlexEnd()
                        marginTop(busChatPx(11f))
                    }
                    BusChatApprovalButton(
                        label = busApprovalSecondaryLabel(true),
                        variant = BusChatApprovalButtonVariant.SECONDARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                    ) {
                        onAnswer(false, emptyMap())
                    }
                    BusChatApprovalButton(
                        label = "发送回复",
                        variant = BusChatApprovalButtonVariant.PRIMARY,
                        palette = palette,
                        enabled = { canAnswer() && draft().isNotBlank() },
                        busy = busy,
                        onClick = onSend,
                    )
                }

                quickSend -> View {
                    attr {
                        flexDirectionRow()
                        flexWrap(FlexWrap.WRAP)
                        justifyContentFlexEnd()
                        marginTop(busChatPx(11f))
                    }
                    item.questions.single().options.forEach { option ->
                        BusChatApprovalButton(
                            label = option.first,
                            variant = BusChatApprovalButtonVariant.SECONDARY,
                            palette = palette,
                            enabled = { canAnswer() },
                            busy = busy,
                            horizontalPadding = 10f,
                        ) {
                            onAnswer(true, mapOf(item.questions.single().id to listOf(option.first)))
                        }
                    }
                    BusChatApprovalButton(
                        label = busApprovalSecondaryLabel(true),
                        variant = BusChatApprovalButtonVariant.SECONDARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                        horizontalPadding = 10f,
                    ) {
                        onAnswer(false, emptyMap())
                    }
                    BusChatApprovalButton(
                        label = "自定义回复…",
                        variant = BusChatApprovalButtonVariant.DASHED,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                        horizontalPadding = 10f,
                        onClick = onCustomReply,
                    )
                    vif({ replying() }) {
                        BusChatApprovalButton(
                            label = "发送",
                            variant = BusChatApprovalButtonVariant.PRIMARY,
                            palette = palette,
                            enabled = { canAnswer() && draft().isNotBlank() },
                            busy = busy,
                            horizontalPadding = 10f,
                            onClick = onSend,
                        )
                    }
                }

                item.questions.isNotEmpty() -> View {
                    attr {
                        flexDirectionRow()
                        flexWrap(FlexWrap.WRAP)
                        justifyContentFlexEnd()
                        marginTop(busChatPx(11f))
                    }
                    BusChatApprovalButton(
                        label = busApprovalSecondaryLabel(true),
                        variant = BusChatApprovalButtonVariant.SECONDARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                    ) {
                        onAnswer(false, emptyMap())
                    }
                    BusChatApprovalButton(
                        label = "发送回复",
                        variant = BusChatApprovalButtonVariant.PRIMARY,
                        palette = palette,
                        enabled = {
                            canAnswer() && if (replying()) draft().isNotBlank()
                            else busApprovalHasSelection(item, selection())
                        },
                        busy = busy,
                    ) {
                        if (replying()) onSend()
                        else onAnswer(true, busApprovalAnswers(item, selection()))
                    }
                    BusChatApprovalButton(
                        label = "自定义回复…",
                        variant = BusChatApprovalButtonVariant.DASHED,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                        horizontalPadding = 10f,
                        onClick = onCustomReply,
                    )
                }

                else -> View {
                    attr {
                        flexDirectionRow()
                        alignItemsCenter()
                        justifyContentFlexEnd()
                        marginTop(busChatPx(11f))
                    }
                    BusChatApprovalButton(
                        label = "回复…",
                        variant = BusChatApprovalButtonVariant.PRIMARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                        onClick = onCustomReply,
                    )
                    BusChatApprovalButton(
                        label = busApprovalSecondaryLabel(true),
                        variant = BusChatApprovalButtonVariant.SECONDARY,
                        palette = palette,
                        enabled = { canAnswer() },
                        busy = busy,
                    ) {
                        onAnswer(false, emptyMap())
                    }
                }
            }
        }
        vif({ error().isNotBlank() }) {
            Text {
                attr {
                    text(error())
                    fontSize(busChatPx(11f))
                    color(palette.bad)
                    marginTop(busChatPx(6f))
                    lines(Int.MAX_VALUE)
                }
            }
        }
    }
}

/** 详情默认三行预览；展开后固定高度滚动，避免长 diff 撑爆消息流 */
private fun ViewContainer<*, *>.BusChatApprovalDetail(
    detailText: String,
    monospace: Boolean,
    expanded: () -> Boolean,
    palette: BusChatPalette,
    onToggle: () -> Unit,
) {
    View {
        attr {
            backgroundColor(palette.field)
            borderRadius(BusChatTokens.codeRadius)
            paddingTop(busChatPx(8f))
            paddingBottom(busChatPx(8f))
            paddingLeft(busChatPx(10f))
            paddingRight(busChatPx(10f))
            marginTop(busChatPx(9f))
        }
        vif({ !expanded() }) {
            Text {
                attr {
                    text(detailText)
                    fontSize(BusChatTokens.codeSize)
                    lineHeight(BusChatTokens.codeSize * 1.6f)
                    if (monospace) fontFamily("monospace")
                    color(palette.deep)
                    lines(3)
                    textOverFlowTail()
                }
            }
        }
        vif({ expanded() }) {
            Scroller {
                attr {
                    height(busChatPx(144f))
                    showScrollerIndicator(false)
                    nestedScroll(KRNestedScrollMode.SELF_FIRST, KRNestedScrollMode.SELF_FIRST)
                }
                Text {
                    attr {
                        text(detailText)
                        fontSize(BusChatTokens.codeSize)
                        lineHeight(BusChatTokens.codeSize * 1.6f)
                        if (monospace) fontFamily("monospace")
                        color(palette.deep)
                    }
                }
            }
        }
        Text {
            attr {
                text(if (expanded()) "收起详情" else "展开详情")
                fontSize(busChatPx(11f))
                fontWeightMedium()
                color(palette.mut)
                marginTop(busChatPx(5f))
            }
            event { click { onToggle() } }
        }
    }
}

private enum class BusChatApprovalButtonVariant { PRIMARY, SECONDARY, DASHED }

private fun ViewContainer<*, *>.BusChatApprovalButton(
    label: String,
    variant: BusChatApprovalButtonVariant,
    palette: BusChatPalette,
    enabled: () -> Boolean,
    busy: () -> Boolean,
    horizontalPadding: Float = 14f,
    onClick: () -> Unit,
) {
    View {
        attr {
            minHeight(busChatPx(30f))
            borderRadius(busChatPx(999f))
            flexDirectionRow()
            alignItemsCenter()
            justifyContentCenter()
            when (variant) {
                BusChatApprovalButtonVariant.PRIMARY -> {
                    backgroundColor(palette.solid)
                    border(Border(1f, BorderStyle.SOLID, palette.solid))
                }

                BusChatApprovalButtonVariant.SECONDARY -> {
                    backgroundColor(palette.surface)
                    border(Border(1f, BorderStyle.SOLID, palette.line))
                }

                BusChatApprovalButtonVariant.DASHED -> {
                    backgroundColor(palette.surface)
                    border(Border(1f, BorderStyle.DASHED, palette.line))
                }
            }
            paddingLeft(busChatPx(horizontalPadding))
            paddingRight(busChatPx(horizontalPadding))
            marginLeft(busChatPx(8f))
            marginTop(busChatPx(6f))
            opacity(if (enabled()) 1f else 0.45f)
        }
        event { click { if (enabled() && !busy()) onClick() } }
        vif({ busy() }) {
            DshLoadingSpinner(
                diameter = busChatPx(13f),
                tint = if (variant == BusChatApprovalButtonVariant.PRIMARY) palette.onSolid else palette.ink2,
            )
        }
        vif({ !busy() }) {
            Text {
                attr {
                    text(label)
                    fontSize(busChatPx(12.5f))
                    fontWeightSemiBold()
                    color(
                        if (variant == BusChatApprovalButtonVariant.PRIMARY) palette.onSolid else palette.ink2,
                    )
                }
            }
        }
    }
}

// ---------- 产物卡 ----------

/**
 * 产物卡：一行文件条，r12、1px 发丝线
 *
 * 中间两行是标题与「大小 · 产物」，右侧 chevron-right 只做可点暗示
 */
internal fun ViewContainer<*, *>.BusChatArtifactCard(
    palette: BusChatPalette,
    artifact: BusChatArtifact,
    onClick: () -> Unit,
) {
    val usable = busChatArtifactUsable(artifact)
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
            backgroundColor(palette.surface)
            border(Border(1f, BorderStyle.SOLID, palette.line))
            borderRadius(busChatPx(12f))
            paddingTop(busChatPx(8f))
            paddingBottom(busChatPx(8f))
            paddingLeft(busChatPx(10f))
            paddingRight(busChatPx(10f))
        }
        event { click { onClick() } }
        Image {
            attr {
                src(ImageUri.commonAssets("file-line.svg"))
                size(busChatPx(18f), busChatPx(18f))
                tintColor(palette.deep)
            }
        }
        View {
            attr {
                flex(1f)
                flexDirectionColumn()
                marginLeft(busChatPx(9f))
            }
            Text {
                attr {
                    // 字段坏掉的那件不猜它是什么，只报不可用，别的产物照常显示
                    text(if (usable) artifact.title.ifBlank { "产物" } else BUS_CHAT_ARTIFACT_UNAVAILABLE)
                    fontSize(BusChatTokens.toolTitle)
                    fontWeightSemiBold()
                    color(palette.ink)
                    lines(1)
                    textOverFlowTail()
                }
            }
            Text {
                attr {
                    text(busChatArtifactMeta(artifact.size))
                    fontSize(busChatPx(11f))
                    color(palette.mut)
                    lines(1)
                    textOverFlowTail()
                    marginTop(busChatPx(1f))
                }
            }
        }
        Image {
            attr {
                src(ImageUri.commonAssets("chevron-right.svg"))
                size(busChatPx(14f), busChatPx(14f))
                tintColor(palette.faint)
                marginLeft(busChatPx(8f))
            }
        }
    }
}

/** 审批卡左侧图标：命令、改动、权限、提问各用一枚线性图标 */
private fun busChatApprovalAsset(kind: String): String = when (kind) {
    "command" -> "tool-terminal.svg"
    "permission" -> "shield.svg"
    "input" -> "tool-ask.svg"
    "fileChange" -> "file-code.svg"
    else -> "file-generic.svg"
}

/** 产物副行：有体积时「102 KB · 产物」，没有体积只留「产物」 */
private fun busChatArtifactMeta(size: Long): String {
    val label = busChatFileSize(size)
    return if (label.isEmpty()) "产物" else "$label · 产物"
}

/** 字节 → 人类可读：B 取整，KB/MB 保留一位小数并去掉多余的 `.0` */
internal fun busChatFileSize(size: Long): String {
    if (size <= 0L) return ""
    if (size < 1024L) return "$size B"
    val kb = size.toDouble() / 1024.0
    if (kb < 1024.0) return "${busChatSizeNumber(kb)} KB"
    return "${busChatSizeNumber(kb / 1024.0)} MB"
}

/** 一位小数，整数时不带小数点；common 里没有 String.format，只能自己拼 */
private fun busChatSizeNumber(value: Double): String {
    val scaled = (value * 10.0).toLong()
    return if (scaled % 10L == 0L) "${scaled / 10L}" else "${scaled / 10L}.${scaled % 10L}"
}
