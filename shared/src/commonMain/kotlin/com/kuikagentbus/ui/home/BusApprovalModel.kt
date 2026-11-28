package com.kuikagentbus.ui.home

/**
 * 统一 Agent 审批中心（审批视图）的纯逻辑
 *
 * 这里只有「输入 -> 输出」的函数，不碰 Kuikly 渲染、也不持有状态：
 * 卡片数据来自 [approvalItems]，筛选段、勾选中的选项、已处理记录都由页面
 * （DshBusHomePage）持有，发命令统一走 `BusCommands.approve`
 *
 * 之所以单独成文件：审批视图的卡片不会因处理完就消失（快照 2 秒轮询会把它
 * 原样投回来），所以「这条算不算已处理」「这一屏该渲染哪几行」必须能在
 * commonTest 里逐条断言，不能只靠肉眼看渲染结果
 */

/** 审批视图顶部筛选段：全部 / 待审批 / 等待输入（对齐 HTML `approve-filters`）。 */
internal const val BUS_APPROVAL_FILTER_ALL = "all"
internal const val BUS_APPROVAL_FILTER_DECISION = "decision"
internal const val BUS_APPROVAL_FILTER_REPLY = "reply"

/** 未确认的审批不能改答案重发；只有明确的 HTTP 4xx 拒绝才允许生成新命令 */
internal const val BUS_APPROVAL_PAYLOAD_CHANGED = "上次审批结果未确认，请等待电脑处理后再试"

internal fun busApprovalCommandRetryKey(agentId: String, taskId: String, requestId: String): String =
    listOf("approve", agentId, taskId, requestId).joinToString("|")

/** 一个筛选段：id、chip 文案、还剩下多少条没处理。 */
internal data class BusApprovalFilterTab(val id: String, val label: String, val count: Int)

/**
 * 已处理记录：`BusApprovalItem.key` -> 当时点的是批准（true）还是拒绝（false）
 *
 * 快照不会立刻把请求撤掉，所以「处理过没有」只能由页面本地记；
 * 值用来决定标题后面追加「已批准」还是「已拒绝」（回复类卡片固定「已回复」）
 */
internal typealias BusApprovalAnswered = Map<String, Boolean>

/** 一条审批/提问在手机上的生命周期；电脑先处理与请求失效是两个不同终态 */
internal enum class BusApprovalPhase { Pending, Submitting, Answered, Failed, DesktopHandled, Invalid }

internal data class BusApprovalRequestState(
    val key: String,
    val phase: BusApprovalPhase = BusApprovalPhase.Pending,
    /** 每次新请求或新提交都递增，迟到的旧回执靠它失效 */
    val attempt: Int = 0,
    /** 权威快照里已没有这个请求，等回执区分电脑已处理与请求失效 */
    val missingFromLiveSnapshot: Boolean = false,
    /** 首次进入终态的时间，用于给本地终态目录设保留上限 */
    val terminalAtMs: Long = 0L,
    /** 请求身份不随 summary/detail/questions 变化，终态不会被缓存内容复活 */
    val requestId: String = key,
)

internal fun busApprovalObserveRequest(
    state: BusApprovalRequestState,
    nextKey: String?,
    authoritative: Boolean,
): BusApprovalRequestState {
    val key = nextKey.orEmpty()
    if (key.isNotBlank()) {
        return when {
            key != state.key -> BusApprovalRequestState(key, attempt = state.attempt + 1)
            state.phase == BusApprovalPhase.DesktopHandled || state.phase == BusApprovalPhase.Invalid -> state
            else -> state.copy(missingFromLiveSnapshot = false)
        }
    }
    if (!authoritative) return state
    return when (state.phase) {
        BusApprovalPhase.Pending -> state.copy(
            phase = BusApprovalPhase.DesktopHandled,
            missingFromLiveSnapshot = true,
        )
        BusApprovalPhase.Failed -> state.copy(phase = BusApprovalPhase.Invalid, missingFromLiveSnapshot = true)
        BusApprovalPhase.Submitting -> state.copy(missingFromLiveSnapshot = true)
        else -> state
    }
}

/** 内容变化只重置可编辑状态；同一 requestId 的终态与在途回执必须保留 */
internal fun busApprovalObserveContent(
    state: BusApprovalRequestState,
    requestId: String,
    contentKey: String,
    authoritative: Boolean,
): BusApprovalRequestState {
    if (requestId != state.requestId) {
        return BusApprovalRequestState(contentKey, attempt = state.attempt + 1, requestId = requestId)
    }
    return when {
        contentKey == state.key -> busApprovalObserveRequest(state, contentKey, authoritative)
        state.phase == BusApprovalPhase.Submitting -> state
        state.phase == BusApprovalPhase.Answered ||
            state.phase == BusApprovalPhase.DesktopHandled ||
            state.phase == BusApprovalPhase.Invalid -> state.copy(key = contentKey)
        else -> BusApprovalRequestState(
            contentKey,
            attempt = state.attempt + 1,
            requestId = requestId,
        )
    }
}

/** 一次状态迁移只提示一次，供聊天页与审批中心共用 */
internal fun busApprovalNotice(
    previous: BusApprovalRequestState,
    next: BusApprovalRequestState,
): String? = when {
    previous.key != next.key -> null
    next.phase == BusApprovalPhase.DesktopHandled &&
        previous.phase != BusApprovalPhase.DesktopHandled -> "已在电脑上处理"
    next.phase == BusApprovalPhase.Invalid &&
        previous.phase != BusApprovalPhase.Invalid -> "请求已失效"
    else -> null
}

/** requestId 换了才解除旧请求的在途锁；同 id 的内容变化仍只允许一条 approve */
internal fun busApprovalBusyAfterRequestChange(currentRequestId: String, nextRequestId: String): String =
    if (currentRequestId == nextRequestId) currentRequestId else ""

/** 迟到回执只能释放自己那条请求的在途锁 */
internal fun busApprovalBusyAfterResult(currentRequestId: String, finishedRequestId: String): String =
    if (currentRequestId == finishedRequestId) "" else currentRequestId

internal fun busApprovalBeginAnswer(state: BusApprovalRequestState): BusApprovalRequestState =
    if (state.phase == BusApprovalPhase.Pending || state.phase == BusApprovalPhase.Failed) {
        state.copy(phase = BusApprovalPhase.Submitting, attempt = state.attempt + 1)
    } else {
        state
    }

internal fun busApprovalFinishAnswer(
    state: BusApprovalRequestState,
    requestKey: String,
    attempt: Int,
    ok: Boolean,
): BusApprovalRequestState {
    if (state.key != requestKey || state.attempt != attempt || state.phase != BusApprovalPhase.Submitting) {
        return state
    }
    return state.copy(
        phase = when {
            ok -> BusApprovalPhase.Answered
            state.missingFromLiveSnapshot -> BusApprovalPhase.Invalid
            else -> BusApprovalPhase.Failed
        },
    )
}

internal fun busApprovalSecondaryLabel(replyOnly: Boolean): String = if (replyOnly) "跳过" else "拒绝"

/** 同一 requestId 的内容指纹；问题或选项变化时必须重新播种并递增 attempt */
internal fun busApprovalContentKey(item: BusApprovalItem): String = buildString {
    append(item.kind).append('\u0000')
    append(item.summary).append('\u0000')
    append(item.detail).append('\u0000')
    append(item.replyOnly).append('\u0000')
    item.questions.forEach { question ->
        append(question.id).append('\u0000')
        append(question.header).append('\u0000')
        append(question.question).append('\u0000')
        append(question.multiSelect).append('\u0000')
        question.options.forEach { option ->
            append(option.first).append('\u0000')
            append(option.second).append('\u0000')
        }
        append('\u0001')
    }
}

/** 卡片标题后的终态文案；进行中与失败仍由错误行表达 */
internal fun busApprovalPhaseLabel(
    phase: BusApprovalPhase,
    allow: Boolean?,
    replyOnly: Boolean,
): String = when (phase) {
    BusApprovalPhase.Answered -> allow?.let { busApprovalDecisionText(replyOnly, it) }.orEmpty()
    BusApprovalPhase.DesktopHandled -> "已在电脑上处理"
    BusApprovalPhase.Invalid -> "请求已失效"
    else -> ""
}

/** 只有待处理或提交失败后允许再次提交 */
internal fun busApprovalCanAnswer(phase: BusApprovalPhase): Boolean =
    phase == BusApprovalPhase.Pending || phase == BusApprovalPhase.Failed

/** 卡片归属的筛选段：`replyOnly` 走「等待输入」，其余（命令/改动/权限）走「待审批」。 */
internal fun busApprovalFilterId(item: BusApprovalItem): String =
    if (item.replyOnly) BUS_APPROVAL_FILTER_REPLY else BUS_APPROVAL_FILTER_DECISION

/**
 * 三个筛选段及其计数
 *
 * 已处理的卡片留在原位，但不再计数——HTML 里「全部 3」会随每次点批准递减
 */
internal fun busApprovalFilterTabs(
    items: List<BusApprovalItem>,
    answered: BusApprovalAnswered,
    phases: Map<String, BusApprovalRequestState> = emptyMap(),
): List<BusApprovalFilterTab> {
    val open = items.filter { busApprovalIsOpen(it, answered, phases) }
    return listOf(
        BusApprovalFilterTab(BUS_APPROVAL_FILTER_ALL, "全部", open.size),
        BusApprovalFilterTab(
            BUS_APPROVAL_FILTER_DECISION,
            "待审批",
            open.count { !it.replyOnly },
        ),
        BusApprovalFilterTab(
            BUS_APPROVAL_FILTER_REPLY,
            "等待输入",
            open.count { it.replyOnly },
        ),
    )
}

/** 当前筛选段下要渲染的卡片；未知 id（含空串）一律回落「全部」。 */
internal fun busApprovalVisibleItems(
    items: List<BusApprovalItem>,
    filter: String,
): List<BusApprovalItem> = when (filter) {
    BUS_APPROVAL_FILTER_DECISION -> items.filter { !it.replyOnly }
    BUS_APPROVAL_FILTER_REPLY -> items.filter { it.replyOnly }
    else -> items
}

/** 当前筛选段里还有没有没处理的卡片（决定要不要出空态）。 */
internal fun busApprovalHasOpenItems(
    items: List<BusApprovalItem>,
    filter: String,
    answered: BusApprovalAnswered,
    phases: Map<String, BusApprovalRequestState> = emptyMap(),
): Boolean = busApprovalVisibleItems(items, filter).any { busApprovalIsOpen(it, answered, phases) }

/** 本地已答复、电脑先处理、请求失效都不再占用待处理计数 */
internal fun busApprovalIsOpen(
    item: BusApprovalItem,
    answered: BusApprovalAnswered,
    phases: Map<String, BusApprovalRequestState>,
): Boolean {
    if (item.key in answered) return false
    val phase = phases[item.key]?.phase ?: BusApprovalPhase.Pending
    return phase == BusApprovalPhase.Pending ||
        phase == BusApprovalPhase.Submitting ||
        phase == BusApprovalPhase.Failed
}

/** 首页只渲染仍开放的请求；终态卡收起，提示由状态迁移负责 */
internal fun busApprovalOpenItems(
    items: List<BusApprovalItem>,
    answered: BusApprovalAnswered,
    phases: Map<String, BusApprovalRequestState>,
): List<BusApprovalItem> = items.filter { busApprovalIsOpen(it, answered, phases) }

/** 实时请求全部保留，消失的终态只保留最近一批，避免本地目录长期无界增长 */
internal fun busApprovalRetainedKeys(
    liveKeys: Set<String>,
    states: Map<String, BusApprovalRequestState>,
    terminalLimit: Int = 64,
): Set<String> {
    val terminal = states.keys.filter { key ->
        key !in liveKeys && states.getValue(key).phase in setOf(
            BusApprovalPhase.Submitting,
            BusApprovalPhase.Failed,
            BusApprovalPhase.DesktopHandled,
            BusApprovalPhase.Invalid,
        )
    }
    return liveKeys + terminal
        .sortedWith(compareByDescending<String> { states.getValue(it).terminalAtMs }
            .thenByDescending { states.getValue(it).attempt })
        .take(terminalLimit)
}

/** 页面只在新进入终态时盖时间戳，普通快照轮询不能改变淘汰顺序 */
internal fun busApprovalWithTerminalTime(
    state: BusApprovalRequestState,
    previous: BusApprovalRequestState,
    nowMs: Long,
): BusApprovalRequestState {
    val terminal = state.phase in setOf(
        BusApprovalPhase.DesktopHandled,
        BusApprovalPhase.Invalid,
        BusApprovalPhase.Answered,
    )
    return if (terminal && previous.phase != state.phase) state.copy(terminalAtMs = nowMs) else state
}

/**
 * `vforLazy` 只能吃一维列表：当前段的卡片，末尾固定挂一个空态行
 *
 * 空态行本身是否显示由渲染层用 `vif` 决定（它读页面的 answered 状态），
 * 这样处理完最后一张卡时只换掉这一块，不会把整列重建、丢滚动位置
 */
internal fun busApprovalRows(
    items: List<BusApprovalItem>,
    filter: String,
): List<BusApprovalRow> =
    busApprovalVisibleItems(items, filter).map { BusApprovalRow.Card(it) } + BusApprovalRow.Empty

/** 审批列表的行：一张卡，或者末尾那条空态。 */
internal sealed class BusApprovalRow {
    data class Card(val item: BusApprovalItem) : BusApprovalRow()
    object Empty : BusApprovalRow()
}

/** `pendingRequest.kind` -> 卡片上的请求说明（HTML：`Claude Code · 请求执行命令`）。 */
internal fun busApprovalKindLabel(kind: String): String = when (kind) {
    "command" -> "请求执行命令"
    "fileChange" -> "请求修改文件"
    "permission" -> "请求权限"
    "input" -> "等待你的回复"
    else -> "等待处理"
}

/** 处理完追加到标题后的状态字样。 */
internal fun busApprovalDecisionLabel(item: BusApprovalItem, allow: Boolean): String =
    busApprovalDecisionText(item.replyOnly, allow)

internal fun busApprovalDecisionText(replyOnly: Boolean, allow: Boolean): String = when {
    replyOnly -> "已回复"
    allow -> "已批准"
    else -> "已拒绝"
}

/** 标题 + 已处理字样；没处理过就只给原标题。 */
internal fun busApprovalTitle(
    item: BusApprovalItem,
    answered: BusApprovalAnswered,
): String {
    val allow = answered[item.key] ?: return item.title
    return "${item.title}（${busApprovalDecisionLabel(item, allow)}）"
}

/**
 * 等宽命令块要显示的内容；只有走「批准 / 拒绝」的卡片才有，回复类卡片为空串
 *
 * 协议里的 `detail` 放命令原文或 diff 摘要，摘要 `summary` 始终单独显示，
 * 电脑端没给 `detail` 时不再把摘要重复塞进命令块
 */
internal fun busApprovalCommandText(item: BusApprovalItem): String =
    if (item.replyOnly) "" else item.detail

/** 命令、改动和权限卡的摘要；回复类卡片由问题正文承担说明 */
internal fun busApprovalSummaryText(item: BusApprovalItem): String =
    if (item.replyOnly) "" else item.summary

/**
 * 14/20 的问题正文行
 *
 * 回复类卡片优先逐条列出 `questions[].question`（HTML 的「先看哪份日志？」）；
 * 没有问题时按命令块同一口径取文本（先 `detail`，退回 `summary`）；
 * 命令/权限类卡片走命令块，不再重复一遍正文
 */
internal fun busApprovalProseLines(item: BusApprovalItem): List<String> {
    if (!item.replyOnly) return emptyList()
    val questions = item.questions.map { it.question }.filter { it.isNotBlank() }
    val fallback = item.detail.ifBlank { item.summary }
    return questions.ifEmpty { listOf(fallback).filter { it.isNotBlank() } }
}

/** 勾选状态的存储 key：一张卡可能带多个问题，必须按「卡片|问题」分格存。 */
internal fun busApprovalSelectionKey(itemKey: String, questionId: String): String =
    "$itemKey|$questionId"

/**
 * 把任意来源的勾选清洗成该问题合法的 label 列表：
 * 丢掉不在选项里的、丢掉空串、按选项原序去重；单选最多留一个
 */
internal fun busApprovalNormalizeLabels(
    question: BusApprovalQuestion,
    labels: List<String>,
): List<String> {
    val chosen = labels.toSet()
    val kept = question.options.map { it.first }.filter { it.isNotBlank() && it in chosen }
    return if (question.multiSelect) kept else kept.take(1)
}

/**
 * 点一下选项：已选中就取消（多选可以清空到空），未选中则加入；
 * 单选直接互斥换成它
 */
internal fun busApprovalToggleOption(
    question: BusApprovalQuestion,
    selected: List<String>,
    label: String,
): List<String> {
    if (label.isBlank() || question.options.none { it.first == label }) return selected
    val current = busApprovalNormalizeLabels(question, selected)
    return if (label in current) {
        current - label
    } else if (question.multiSelect) {
        busApprovalNormalizeLabels(question, current + label)
    } else {
        listOf(label)
    }
}

/**
 * 第一次见到请求时给单选问题播种第一项
 *
 * 已经存在 key 就原样保留，包括用户主动清空的空列表；普通快照轮询不能替用户改答案
 */
internal fun busApprovalSeedSelection(
    itemKey: String,
    questions: List<BusApprovalQuestion>,
    selection: Map<String, List<String>>,
): Map<String, List<String>> {
    if (questions.isEmpty()) return selection
    val next = selection.toMutableMap()
    questions.forEach { question ->
        val key = busApprovalSelectionKey(itemKey, question.id)
        if (key !in next && !question.multiSelect) {
            next[key] = question.options.firstOrNull()?.first?.let { listOf(it) }.orEmpty()
        }
    }
    return next
}

/** 只要有一道题没有选项，整张提问卡就走会话输入框直接回复 */
internal fun busApprovalRequiresDirectReply(item: BusApprovalItem): Boolean =
    item.replyOnly && (item.questions.isEmpty() || item.questions.any { it.options.isEmpty() })

/**
 * 所有可选题都完成后才允许提交
 *
 * 无选项题走直接回复，不参与勾选门槛；完全没有问题的旧请求仍走会话输入框
 */
internal fun busApprovalHasSelection(
    item: BusApprovalItem,
    selection: Map<String, List<String>>,
): Boolean {
    if (busApprovalRequiresDirectReply(item)) return true
    val selectable = item.questions.filter { it.options.isNotEmpty() }
    return selectable.isNotEmpty() && selectable.all { question ->
        busApprovalNormalizeLabels(
            question,
            selection[busApprovalSelectionKey(item.key, question.id)].orEmpty(),
        ).isNotEmpty()
    }
}

/**
 * 组装 `approve.answers`：`questionId` -> 选中的 label 列表
 *
 * 一个都没选的问题整个省略（协议规定空答案要和旧客户端一致，不带 `answers` 键）；
 * 勾选里混进的脏 label / 别的问题的 label 也在这里被过滤掉
 */
internal fun busApprovalAnswers(
    item: BusApprovalItem,
    selection: Map<String, List<String>>,
): Map<String, List<String>> {
    val answers = LinkedHashMap<String, List<String>>()
    item.questions.forEach { question ->
        val selected = selection[busApprovalSelectionKey(item.key, question.id)].orEmpty()
        val labels = busApprovalNormalizeLabels(question, selected)
        if (labels.isNotEmpty()) {
            answers[question.id] = labels
        }
    }
    return answers
}

/**
 * 能不能点一下选项就直接发送
 *
 * 只带一个单选问题的回复类卡片才是（HTML 的 `relay.log` / `tunnel.log` 两个按钮）；
 * 多选、带多个问题、或者需要表态的命令/权限卡都要先勾再点主操作
 */
internal fun busApprovalQuickSend(item: BusApprovalItem): Boolean {
    val question = item.questions.singleOrNull() ?: return false
    return item.replyOnly && !question.multiSelect && question.options.isNotEmpty()
}

/** 主操作按钮文案：回复类是「发送回复」，其余是「批准」。 */
internal fun busApprovalPrimaryLabel(item: BusApprovalItem): String =
    if (item.replyOnly) "发送回复" else "批准"
