package com.kuikagentbus.ui.guide.agentbus

import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View

private val AgentBusPagedInk = Color(0xFF1D1B20)
private val AgentBusPagedMuted = Color(0xFF6F687D)
private val AgentBusPagedPurple = Color(0xFF6F5AE8)
private val AgentBusPagedPurpleSoft = Color(0xFFEEEAFE)
private val AgentBusPagedSurface = Color(0xFFFFFFFF)
private val AgentBusPagedBorder = Color(0xFFE7E2F0)

internal fun ViewContainer<*, *>.AgentBusPagedConnectVisual() {
    View {
        attr {
            flexDirectionRow()
            alignItemsCenter()
            justifyContentCenter()
        }
        AgentBusPagedIconCard("computer.svg", tint = AgentBusPagedPurple)
        View {
            attr {
                width(52f)
                height(2f)
                marginLeft(10f)
                marginRight(10f)
                backgroundColor(Color(0xFFD8D1EA))
            }
        }
        AgentBusPagedIconCard("capsule-messages-outline.svg", tint = AgentBusPagedInk)
    }
    Text {
        attr {
            text("手机扫码连接一次，之后打开就能看到状态")
            marginTop(26f)
            fontSize(13f)
            color(AgentBusPagedMuted)
        }
    }
}

private fun ViewContainer<*, *>.AgentBusPagedIconCard(asset: String, tint: Color) {
    View {
        attr {
            width(104f)
            height(104f)
            borderRadius(30f)
            backgroundColor(AgentBusPagedSurface)
            border(Border(1f, BorderStyle.SOLID, AgentBusPagedBorder))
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

internal fun ViewContainer<*, *>.AgentBusPagedAgentVisual() {
    View {
        attr {
            height(104f)
            flexDirectionRow()
            alignItemsCenter()
            justifyContentCenter()
        }
        AgentBusPagedAvatar("agent-deepseek.png", AgentBusPagedSurface, AgentBusPagedPurple, 0f, selected = true)
        AgentBusPagedAvatar("agent-codex.jpg", AgentBusPagedSurface, null, -14f)
        AgentBusPagedAvatar("agent-claude.jpg", AgentBusPagedSurface, null, -14f)
    }
    Text {
        attr {
            text("选一个 Agent，把任务交给它")
            marginTop(26f)
            fontSize(13f)
            color(AgentBusPagedMuted)
        }
    }
}

private fun ViewContainer<*, *>.AgentBusPagedAvatar(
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
                    ring ?: AgentBusPagedSurface,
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

internal fun ViewContainer<*, *>.AgentBusPagedApprovalVisual() {
    View {
        attr {
            width(236f)
            height(142f)
            borderRadius(28f)
            backgroundColor(AgentBusPagedSurface)
            border(Border(1f, BorderStyle.SOLID, AgentBusPagedBorder))
            flexDirectionRow()
            alignItemsCenter()
            paddingLeft(22f)
            paddingRight(22f)
        }
        View {
            attr {
                size(70f, 70f)
                borderRadius(22f)
                backgroundColor(AgentBusPagedPurpleSoft)
                alignItemsCenter()
                justifyContentCenter()
            }
            Image {
                attr {
                    src(ImageUri.commonAssets("shield.svg"))
                    size(36f, 36f)
                    resizeContain()
                    tintColor(AgentBusPagedPurple)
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
                    color(AgentBusPagedInk)
                }
            }
            Text {
                attr {
                    text("高风险操作由你最后确认")
                    marginTop(8f)
                    fontSize(13f)
                    color(AgentBusPagedMuted)
                }
            }
        }
    }
    Text {
        attr {
            text("允许范围由你选择，不会自动执行")
            marginTop(26f)
            fontSize(13f)
            color(AgentBusPagedMuted)
        }
    }
}
