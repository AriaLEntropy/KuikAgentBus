package com.kuikagentbus.ui.home

import com.kuikagentbus.ui.dshTopInset
import com.tencent.kuikly.core.base.BorderRectRadius
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 首页渲染层纯函数断言：外层容器卡的切分、状态取色、头像栈格子、审批计数
 *
 * 这些都不碰 Kuikly 渲染，只验算「行数据 -> 该画成什么样」的映射，
 * 因为 设计稿的卡片不是真的父容器，而是由每一行自己长出卡的一段，
 * 位置标记一旦算错就是肉眼可见的圆角 / 间距错位
 */
class BusHomeSectionsTest {

    private fun task(
        id: String,
        status: String,
        pending: Boolean,
        summary: String = "",
        lastMessage: String = "",
        updatedAt: String = "",
    ) = BusHomeTask(
        id = id,
        title = "任务 $id",
        status = status,
        statusLabel = taskStatusLabel(status),
        agent = "Codex",
        agentKey = "codex",
        project = "agentbus",
        time = "10-29 08:30",
        taskType = "code",
        pending = pending,
        summary = summary,
        lastMessage = lastMessage,
        updatedAt = updatedAt,
    )

    private fun agent(key: String, source: String, connectorId: String? = null) = BusHomeAgent(
        key = key,
        name = key,
        available = true,
        enabled = true,
        status = "ok",
        source = source,
        connectorId = connectorId,
    )

    private fun item(key: String, replyOnly: Boolean) = BusApprovalItem(
        key = key,
        taskId = key.substringBefore('|'),
        requestId = key.substringAfter('|'),
        kind = if (replyOnly) "input" else "command",
        title = "卡 $key",
        project = "agentbus",
        agentName = "Codex",
        time = "10-29 08:30",
        summary = "请求执行：ls",
        questions = emptyList(),
        replyOnly = replyOnly,
    )

    // ---------- 任务行左滑 ----------

    @Test
    fun taskSwipeUsesHorizontalIntentAndClampsToActionWidth() {
        assertEquals(BUS_TASK_SWIPE_AXIS_NONE, busTaskSwipeAxis(3f, 2f, 8f))
        assertEquals(BUS_TASK_SWIPE_AXIS_HORIZONTAL, busTaskSwipeAxis(-30f, 10f, 8f))
        assertEquals(BUS_TASK_SWIPE_AXIS_VERTICAL, busTaskSwipeAxis(10f, -30f, 8f))
        assertEquals(-80f, busTaskSwipeOffset(0f, -200f, 80f))
        assertEquals(0f, busTaskSwipeOffset(0f, 50f, 80f))
        assertEquals(-30f, busTaskSwipeOffset(-10f, -20f, 80f))
    }

    @Test
    fun taskSwipeSnapsPastThresholdAndOtherwiseCloses() {
        assertEquals(-80f, busTaskSwipeTarget(-29f, 80f))
        assertEquals(0f, busTaskSwipeTarget(-27f, 80f))
        assertEquals(-80f, busTaskSwipeTarget(-80f, 80f))
    }

    @Test
    fun taskSwipeRemoveTapUsesRightActionArea() {
        assertFalse(busTaskSwipeTapIsRemove(pageX = 339f, cardLeft = 20f, cardWidth = 400f, actionWidth = 80f))
        assertTrue(busTaskSwipeTapIsRemove(pageX = 340f, cardLeft = 20f, cardWidth = 400f, actionWidth = 80f))
        assertTrue(busTaskSwipeTapIsRemove(pageX = 419f, cardLeft = 20f, cardWidth = 400f, actionWidth = 80f))
        assertFalse(busTaskSwipeTapIsRemove(pageX = 419f, cardLeft = 20f, cardWidth = 400f, actionWidth = 0f))
    }

    @Test
    fun taskSwipeSurvivesUnchangedSnapshotRefresh() {
        val rows = busTaskAreaRecentRows(listOf(task("a", "running", false, updatedAt = "2026-11-26T10:00:00Z")))
        val key = busTaskSwipeKey((rows.single() as BusTaskAreaRow.Task).task)
        val state = BusTaskSwipeState()
        state.begin(key, 0f)
        state.move(key, -40f)

        state.prepareForRowRefresh(rows, rows.map { it }, force = false)

        assertTrue(state.isDragging(key))
        assertEquals(-40f, state.offset(key))
    }

    @Test
    fun taskSwipeStaysOpenAcrossUnchangedSnapshotRefresh() {
        val rows = busTaskAreaRecentRows(listOf(task("a", "running", false)))
        val key = busTaskSwipeKey((rows.single() as BusTaskAreaRow.Task).task)
        val state = BusTaskSwipeState()
        state.begin(key, 0f)
        state.snap(key, -80f)

        state.prepareForRowRefresh(rows, rows.map { it }, force = false)

        assertTrue(state.hasOpenRow())
        assertEquals(-80f, state.offset(key))
    }

    @Test
    fun taskSwipeClosesWhenItsOwnRowIsReplaced() {
        val rows = busTaskAreaRecentRows(listOf(task("a", "running", false)))
        val key = busTaskSwipeKey((rows.single() as BusTaskAreaRow.Task).task)
        val changed = busTaskAreaRecentRows(listOf(task("a", "completed", false)))
        val state = BusTaskSwipeState()
        state.begin(key, 0f)
        state.move(key, -80f)

        state.prepareForRowRefresh(rows, changed, force = false)

        assertFalse(state.hasOpenRow())
        assertEquals(0f, state.offset(key))
    }

    @Test
    fun taskSwipeSurvivesAnotherRowsContentRefresh() {
        val rows = busTaskAreaRecentRows(
            listOf(task("a", "running", false), task("b", "running", false)),
        )
        val key = busTaskSwipeKey((rows.first() as BusTaskAreaRow.Task).task)
        val changed = rows.mapIndexed { index, row ->
            if (index == 0) row else (row as BusTaskAreaRow.Task).let {
                it.copy(task = it.task.copy(status = "completed"))
            }
        }
        val state = BusTaskSwipeState()
        state.begin(key, 0f)
        state.snap(key, -80f)

        state.prepareForRowRefresh(rows, changed, force = false)

        assertEquals(-80f, state.offset(key))
    }

    @Test
    fun taskSwipeClosesWhenRowStructureChangesOrRebuildIsForced() {
        val rows = busTaskAreaRecentRows(listOf(task("a", "running", false)))
        val key = busTaskSwipeKey((rows.single() as BusTaskAreaRow.Task).task)
        val state = BusTaskSwipeState()
        state.begin(key, 0f)
        state.snap(key, -80f)

        state.prepareForRowRefresh(rows, rows.drop(1), force = false)
        assertFalse(state.hasOpenRow())

        state.begin(key, 0f)
        state.snap(key, -80f)
        state.prepareForRowRefresh(rows, rows, force = true)
        assertFalse(state.hasOpenRow())
    }

    @Test
    fun taskSwipeStateReportsUnsettledDragForRefreshCancellation() {
        val state = BusTaskSwipeState()
        state.begin("codex|a", 0f)
        state.move("codex|a", -40f)

        assertTrue(state.hasOpenRow())
        state.closeAll()

        assertFalse(state.hasOpenRow())
        assertEquals(0f, state.offset("codex|a"))
    }

    @Test
    fun taskSwipeStateKeepsOnlyOneRowOpen() {
        val state = BusTaskSwipeState()
        state.begin("codex|a", 0f)
        state.move("codex|a", -80f)
        state.snap("codex|a", -80f)
        assertEquals(-80f, state.offset("codex|a"))

        state.begin("codex|b", 0f)
        state.move("codex|b", -80f)
        state.snap("codex|b", -80f)
        assertEquals(0f, state.offset("codex|a"))
        assertEquals(-80f, state.offset("codex|b"))

        state.closeAll()
        assertEquals(0f, state.offset("codex|b"))
    }

    // ---------- 最近视图：两张容器卡 ----------

    @Test
    fun recentRowsSplitIntoPendingAndRestCards() {
        val rows = busTaskAreaRecentRows(
            listOf(
                task("p1", "waitingApproval", pending = true),
                task("p2", "waitingInput", pending = true),
                task("r1", "running", pending = false),
                task("c1", "completed", pending = false),
            ),
        )
        // 两张卡各自的首尾才带圆角：p1/r1 圆上角，p2/c1 圆下角
        assertEquals(listOf(true, false, true, false), rows.map { it.cardFirst })
        assertEquals(listOf(false, true, false, true), rows.map { it.cardLast })
        // 列表首尾决定顶部 16 与底部 128 预留
        assertEquals(listOf(true, false, false, false), rows.map { it.listFirst })
        assertEquals(listOf(false, false, false, true), rows.map { it.listLast })
    }

    @Test
    fun recentRowsWithoutPendingStayInOneCard() {
        val rows = busTaskAreaRecentRows(
            listOf(task("r1", "running", false), task("c1", "completed", false)),
        )
        assertTrue(rows.first().cardFirst && !rows.first().cardLast)
        assertTrue(rows.last().cardLast && !rows.last().cardFirst)
    }

    @Test
    fun recentRowsWithSingleTaskRoundAllCorners() {
        val rows = busTaskAreaRecentRows(listOf(task("only", "running", false)))
        val row = rows.single()
        assertTrue(row.cardFirst && row.cardLast && row.listFirst && row.listLast)
        assertEquals(
            BusHomeSectionTokens.listBottomInset,
            busTaskAreaCardBottomGap(row),
        )
    }

    @Test
    fun cardEdgesDriveRadiusPaddingAndGap() {
        val middle = BusTaskAreaRow.Task(task("m", "running", false))
        assertEquals(0f, busTaskAreaCardBottomGap(middle))

        val lastOfTopCard = BusTaskAreaRow.Task(
            task("p", "waitingApproval", true),
            cardFirst = false,
            cardLast = true,
        )
        assertEquals(BusHomeTokens.gapControl, busTaskAreaCardBottomGap(lastOfTopCard))
        assertEquals(BusHomeSectionTokens.cardPaddingBottom, busTaskAreaCardPaddingBottom(lastOfTopCard))

        // 分组卡的下内边距是 10，不是时间线卡的 3
        val groupTail = BusTaskAreaRow.GroupHeader(
            group = BusHomeProjectGroup(key = "g", name = "G", tasks = emptyList()),
            expanded = true,
            showMenu = false,
            divider = false,
            cardLast = true,
        )
        assertEquals(BusHomeSectionTokens.groupCardPaddingBottom, busTaskAreaCardPaddingBottom(groupTail))
    }

    // ---------- 按项目视图：一张分组卡 ----------

    @Test
    fun projectRowsShareOneCardAndPutHairlineOnLaterHeaders() {
        val groups = listOf(
            BusHomeProjectGroup("a", "AgentBus", listOf(task("a1", "running", false), task("a2", "completed", false)), "/a"),
            BusHomeProjectGroup("b", "Notes", listOf(task("b1", "completed", false)), "/b"),
        )
        val rows = busTaskAreaProjectRows(groups, collapsed = emptySet())
        assertEquals(
            listOf(
                "project-a-true",
                "task-a1--running-false",
                "task-a2--completed-false",
                "project-b-true",
                "task-b1--completed-false",
            ),
            rows.map { it.key },
        )
        // 一张卡：只有整列首尾带圆角
        assertEquals(listOf(true, false, false, false, false), rows.map { it.cardFirst })
        assertEquals(listOf(false, false, false, false, true), rows.map { it.cardLast })
        val headers = rows.filterIsInstance<BusTaskAreaRow.GroupHeader>()
        assertEquals(listOf(false, true), headers.map { it.divider })
        // 按项目视图的任务行是紧凑排布，且不显示 Agent 名
        assertTrue(rows.filterIsInstance<BusTaskAreaRow.Task>().all { it.dense })
    }

    @Test
    fun collapsedProjectKeepsHeaderOnly() {
        val groups = listOf(
            BusHomeProjectGroup("a", "AgentBus", listOf(task("a1", "running", false)), "/a"),
            BusHomeProjectGroup("b", "Notes", listOf(task("b1", "completed", false)), "/b"),
        )
        val rows = busTaskAreaProjectRows(groups, collapsed = setOf("/b"))
        assertEquals(
            listOf("project-a-true", "task-a1--running-false", "project-b-false"),
            rows.map { it.key },
        )
        val folded = rows.last() as BusTaskAreaRow.GroupHeader
        assertFalse(folded.expanded)
    }

    // ---------- 任务行取色与摘要 ----------

    @Test
    fun rowStatusFollowsDesignTokenTable() {
        // §16.1：待审批点与文字同色 #9A6A1F；等待输入点 #B89A52、文字 #B54708
        assertEquals(BusHomeTokens.pendingText, busTaskRowStatus("waitingApproval", "待审批").dot)
        assertEquals(BusHomeTokens.pendingText, busTaskRowStatus("waitingApproval", "待审批").text)
        val waiting = busTaskRowStatus("waitingInput", "等待输入")
        assertEquals(BusHomeSectionColors.waitingDot, waiting.dot)
        assertEquals(BusHomeSectionColors.waitingText, waiting.text)
        // 运行中是黑点黑字 600，已完成是灰点灰字 500
        assertEquals(BusHomeTokens.textPrimary, busTaskRowStatus("running", "运行中").dot)
        assertTrue(busTaskRowStatus("running", "运行中").emphasized)
        val done = busTaskRowStatus("completed", "已完成")
        assertEquals(BusHomeSectionColors.doneDot, done.dot)
        assertFalse(done.emphasized)
        assertEquals(BusHomeTokens.textTertiary, busTaskRowStatus("idle", "空闲").text)
    }

    @Test
    fun defaultStatesHideStatusButActiveOnesKeepIt() {
        assertFalse(busTaskShowsStatus("completed"))
        assertFalse(busTaskShowsStatus("idle"))
        assertTrue(busTaskShowsStatus("running"))
        assertTrue(busTaskShowsStatus("waitingApproval"))
        assertTrue(busTaskShowsStatus("waitingInput"))
        assertTrue(busTaskShowsStatus("failed"))
        assertTrue(busTaskShowsStatus("interrupted"))
    }

    @Test
    fun unreadComparesSeenUpdatedAt() {
        val completed = task("t1", "completed", false, updatedAt = "2026-11-20T10:00:00")
        // 基线之后新出现的任务没有记录：未读
        assertTrue(busTaskIsUnread(completed, null))
        // 打开过且 updatedAt 没变：已读
        assertFalse(busTaskIsUnread(completed, "2026-11-20T10:00:00"))
        // 打开后又有新活动：重新未读
        assertTrue(busTaskIsUnread(completed, "2026-11-20T09:00:00"))
        // updatedAt 为空不标未读
        assertFalse(busTaskIsUnread(completed.copy(updatedAt = ""), null))
    }

    @Test
    fun rowSummaryFallsBackToLastMessage() {
        assertEquals("请求执行：ls", busTaskRowSummaryText(task("x", "waitingApproval", true, summary = "请求执行：ls", lastMessage = "旧消息")))
        assertEquals("旧消息", busTaskRowSummaryText(task("x", "completed", false, summary = "", lastMessage = "旧消息")))
        assertEquals("", busTaskRowSummaryText(task("x", "completed", false)))
    }

    @Test
    fun rowSummaryFlattensMarkdown() {
        assertEquals(
            "标题 正文",
            busTaskRowSummaryText(task("x", "completed", false, summary = "", lastMessage = "## 标题\n\n**正文**")),
        )
        assertEquals(
            "[代码]",
            busTaskRowSummaryText(task("x", "completed", false, summary = "", lastMessage = "```js\nconsole.log(1)\n```")),
        )
    }

    @Test
    fun agentIconsStayOnAgentSurfaces() {
        assertEquals(BusAgentVisuals.CLAUDE, busAgentAsset("acp", "claude-code"))
    }

    @Test
    fun agentAlertOnlyCoversEnabledAvailableFailures() {
        val error = listOf(agent("codex", "codex").copy(status = "error"))
        assertEquals(BusAgentAlert.ERROR, busHomeAgentAlert(error))
        val degraded = listOf(agent("codex", "codex").copy(status = "degraded"))
        assertEquals(BusAgentAlert.DEGRADED, busHomeAgentAlert(degraded))
        assertEquals(null, busHomeAgentAlert(listOf(agent("codex", "codex"))))
        // 停用 / 未安装不算故障
        assertEquals(
            null,
            busHomeAgentAlert(listOf(agent("codex", "codex").copy(status = "error", enabled = false))),
        )
        assertEquals(
            null,
            busHomeAgentAlert(listOf(agent("codex", "codex").copy(status = "error", available = false))),
        )
    }

    @Test
    fun taskRowWarnsOnlyWhenItsAgentHasError() {
        val task = task("x", "completed", false)
        assertEquals(true, busTaskAgentHasError(task, listOf(agent("codex", "codex").copy(status = "error"))))
        assertEquals(false, busTaskAgentHasError(task, listOf(agent("codex", "codex").copy(status = "degraded"))))
        assertEquals(
            false,
            busTaskAgentHasError(
                task,
                listOf(agent("codex", "codex").copy(status = "error", enabled = false)),
            ),
        )
    }

    // ---------- 头像栈 ----------

    @Test
    fun avatarStackAlwaysEndsWithEllipsisSlot() {
        val agents = listOf(agent("codex", "codex"), agent("acp:claude-code", "acp", "claude-code"))
        val slots = busHomeAvatarSlots(agents, selectedKeys = emptySet())
        // 只有真实存在的 Agent + 省略号，不足 3 个不补空位
        assertEquals(3, slots.size)
        assertTrue(slots.last().ellipsis)
        assertEquals(BusAgentVisuals.CODEX, slots[0].asset)
        assertTrue(slots[0].isPhoto)
        assertTrue(slots.dropLast(1).all { it.asset.isNotEmpty() })
    }

    @Test
    fun avatarStackShowsSelectedAgentsFirst() {
        val agents = listOf(agent("codex", "codex"), agent("dsh", "dsh"), agent("pi", "pi"))
        val slots = busHomeAvatarSlots(agents, selectedKeys = setOf("pi"))
        assertEquals(2, slots.size)
        assertEquals(BusAgentVisuals.PI, slots[0].asset)
        assertTrue(slots[1].ellipsis)
    }

    @Test
    fun avatarStackCapsAtThreeAgents() {
        val agents = listOf(agent("a", "codex"), agent("b", "dsh"), agent("c", "pi"), agent("d", "codex"))
        val slots = busHomeAvatarSlots(agents, selectedKeys = emptySet())
        assertEquals(BUS_AVATAR_AGENT_SLOTS + 1, slots.size)
        assertTrue(slots.last().ellipsis)
    }

    // ---------- 审批计数 ----------

    @Test
    fun openApprovalCountIgnoresAnsweredCards() {
        val items = listOf(item("t1|r1", replyOnly = false), item("t2|r2", replyOnly = true))
        assertEquals(2, busHomeOpenApprovalCount(items, emptyMap()))
        assertEquals(1, busHomeOpenApprovalCount(items, mapOf("t1|r1" to true)))
    }

    @Test
    fun badgeLabelCapsAtNinetyNine() {
        assertEquals("3", busHomeBadgeLabel(3))
        assertEquals("99+", busHomeBadgeLabel(100))
    }

    @Test
    fun approvalFilterOnlyHidesListControlsInApprovalView() {
        assertTrue(busIsListViewMode(BUS_VIEW_RECENT))
        assertTrue(busIsListViewMode(BUS_VIEW_PROJECTS))
        assertFalse(busIsListViewMode(BUS_VIEW_APPROVAL))
    }

    // ---------- 尺寸换算 ----------

    @Test
    fun cardAndRowWidthsFollowDesignCanvas() {
        assertEquals(335f, busHomeCardWidth(BusHomeTokens.designPageWidth))
        assertEquals(303f, busHomeRowWidth(BusHomeTokens.designPageWidth))
        // 窄屏也不会算出负数
        assertEquals(0f, busHomeCardWidth(20f))
    }

    @Test
    fun cardRadiusCoversFourCases() {
        val radius = BusHomeTokens.radiusCard
        // BorderRectRadius 只暴露 toString，用它比对四角
        fun expect(topLeft: Float, topRight: Float, bottomLeft: Float, bottomRight: Float) =
            BorderRectRadius(topLeft, topRight, bottomLeft, bottomRight).toString()
        val single = BusTaskAreaRow.Task(task("s", "running", false), cardFirst = true, cardLast = true)
        assertEquals(expect(radius, radius, radius, radius), busTaskAreaCardRadius(single).toString())
        val head = BusTaskAreaRow.Task(task("h", "running", false), cardFirst = true)
        assertEquals(expect(radius, radius, 0f, 0f), busTaskAreaCardRadius(head).toString())
        val tail = BusTaskAreaRow.Task(task("t", "running", false), cardLast = true)
        assertEquals(expect(0f, 0f, radius, radius), busTaskAreaCardRadius(tail).toString())
        val middle = BusTaskAreaRow.Task(task("m", "running", false))
        assertEquals(expect(0f, 0f, 0f, 0f), busTaskAreaCardRadius(middle).toString())
    }

    // ---------- 安全区 ----------

    @Test
    fun topInsetTakesLargerOfStatusBarAndCutout() {
        // 普通机：statusBar = safeTop
        assertEquals(24f, dshTopInset(24f, 24f))
        // 挖孔机：safeAreaInsets.top 比 statusBarHeight 大，取大的
        assertEquals(48f, dshTopInset(24f, 48f))
        // 极端情况也不小于 statusBarHeight
        assertEquals(24f, dshTopInset(24f, 0f))
    }
}
