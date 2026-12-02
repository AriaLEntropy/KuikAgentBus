package com.kuikagentbus.ui.guide.agentbus

import io.github.arialentropy.guide.core.GuideMode
import io.github.arialentropy.guide.core.GuideProgress
import io.github.arialentropy.guide.core.GuideProgressStatus
import io.github.arialentropy.guide.core.GuideStep
import io.github.arialentropy.guide.PagedGuidePage

internal object AgentBusPagedGuide {
    const val SESSION_ID = "agentbus.paged.v1"
    const val SPEC_VERSION = 1

    val pages = listOf(
        PagedGuidePage(
            id = "paged.connect",
            kicker = "01 / 03",
            title = "先连接电脑\n再开始派任务",
            body = "在电脑上启动 AgentBus Host，\n手机扫码即可连接。",
            visual = { AgentBusPagedConnectVisual() },
        ),
        PagedGuidePage(
            id = "paged.pickAgent",
            kicker = "02 / 03",
            title = "选一个 Agent\n把任务交给它",
            body = "在首页选择 Agent，\n描述你想完成的事。",
            visual = { AgentBusPagedAgentVisual() },
        ),
        PagedGuidePage(
            id = "paged.approve",
            kicker = "03 / 03",
            title = "重要操作\n由你最后确认",
            body = "Agent 需要执行命令时，\n会在对话里请求批准。",
            visual = { AgentBusPagedApprovalVisual() },
        ),
    )

    val steps: List<GuideStep> = pages.map { page ->
        GuideStep(
            id = page.id,
            targetId = "",
            pageScope = "paged",
            mode = GuideMode.PAGED,
        )
    }
}

/**
 * 自动进入整页引导时从哪一页开始；返回 null 表示不再自动展示。
 * 没记录时从第一页开始，未完成时回到上次页面，完成或跳过后不再打扰。
 * 规格版本变化时旧进度不可信，从头开始。
 */
internal fun pagedGuideAutoStartIndex(
    progress: GuideProgress?,
    specVersion: Int,
    pageCount: Int,
): Int? {
    if (pageCount <= 0) return null
    if (progress == null) return 0
    if (progress.specVersion != specVersion) return 0
    return when (progress.status) {
        GuideProgressStatus.IN_PROGRESS -> progress.lastStepIndex.coerceIn(0, pageCount - 1)
        GuideProgressStatus.COMPLETED, GuideProgressStatus.SKIPPED -> null
    }
}
