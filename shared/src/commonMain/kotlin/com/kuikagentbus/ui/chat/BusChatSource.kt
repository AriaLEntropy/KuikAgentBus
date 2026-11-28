package com.kuikagentbus.ui.chat

import com.kuikagentbus.protocol.BusCommand
import com.kuikagentbus.protocol.BusCommandAck
import com.kuikagentbus.protocol.BusCommandSender
import com.kuikagentbus.protocol.BusCommandTransport
import com.kuikagentbus.protocol.BusCommands
import com.kuikagentbus.protocol.BusSendResult
import com.kuikagentbus.protocol.BusStore
import com.kuikagentbus.protocol.BusUploadAttachment
import com.kuikagentbus.protocol.BusRetryCommand
import com.kuikagentbus.protocol.BusRetryCommandDecision
import com.kuikagentbus.protocol.busParse
import com.kuikagentbus.protocol.busRetryCommandDecision
import com.kuikagentbus.protocol.busSkillListKey
import com.kuikagentbus.data.connection.DshBusUploadResult
import com.kuikagentbus.data.connection.DshRelayModule
import com.kuikagentbus.data.connection.DshRelayPhase
import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.platform.currentTimeMillis
import com.kuikagentbus.ui.home.BUS_APPROVAL_PAYLOAD_CHANGED
import com.kuikagentbus.ui.home.BusApprovalQuestion
import com.kuikagentbus.ui.home.BusHomeAgent
import com.kuikagentbus.ui.home.BusHomeModelOption
import com.kuikagentbus.ui.home.busAgentAsset
import com.kuikagentbus.ui.home.busApprovalCommandRetryKey
import com.kuikagentbus.ui.home.BusHomeView
import com.kuikagentbus.ui.home.toHomeView
import com.tencent.kuikly.core.timer.setTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

internal data class BusChatHistory(
    val messages: List<DshMessage>,
    val hasMore: Boolean,
    val taskId: String,
    val agentId: String,
    val revision: Long,
)

internal const val BUS_CHAT_HISTORY_LIMIT: Int = 40
internal const val BUS_CHAT_HISTORY_WAIT_MS: Long = 15_000

internal data class BusChatHistoryKey(val agentId: String, val taskId: String)

internal sealed class BusChatHistoryEvent {
    data class Updated(val history: BusChatHistory) : BusChatHistoryEvent()
    data object TimedOut : BusChatHistoryEvent()
}

internal data class BusChatHistoryRead(
    val history: BusChatHistory?,
    val event: BusChatHistoryEvent?,
)

/**
 * 记录拉取的纯状态机：baseline 只随已应用的 revision 前进；
 * 普通读缓存不会改 deadline，只有 begin（首次进入/重试）会新开 generation
 */
internal class BusChatHistoryTracker(private val timeoutMs: Long = BUS_CHAT_HISTORY_WAIT_MS) {
    private var key: BusChatHistoryKey? = null
    private var baselineRevision = 0L
    private var generation = 0L
    private var deadlineAt = 0L
    private var waiting = false
    private var timedOut = false
    private var canAdoptInitialHistory = true

    fun bind(nextKey: BusChatHistoryKey) {
        canAdoptInitialHistory = false
        if (key != nextKey) baselineRevision = 0L
        key = nextKey
        generation++
        deadlineAt = 0L
        waiting = false
        timedOut = false
    }

    fun begin(nextKey: BusChatHistoryKey, nowMs: Long): Long {
        canAdoptInitialHistory = false
        if (key != nextKey) baselineRevision = 0L
        key = nextKey
        generation++
        deadlineAt = nowMs + timeoutMs
        waiting = true
        timedOut = false
        return generation
    }

    fun accept(history: BusChatHistory?, nowMs: Long): BusChatHistoryRead {
        if (history == null) return BusChatHistoryRead(null, null)
        val candidateKey = BusChatHistoryKey(history.agentId, history.taskId)
        if (key == null) {
            if (!canAdoptInitialHistory) return BusChatHistoryRead(null, null)
            canAdoptInitialHistory = false
            key = candidateKey
            baselineRevision = history.revision
            return BusChatHistoryRead(history, null)
        }
        if (key != candidateKey || timedOut || history.revision <= baselineRevision) {
            return BusChatHistoryRead(null, null)
        }
        if (waiting && nowMs >= deadlineAt) {
            waiting = false
            timedOut = true
            return BusChatHistoryRead(null, BusChatHistoryEvent.TimedOut)
        }
        baselineRevision = history.revision
        if (!waiting) return BusChatHistoryRead(history, null)
        waiting = false
        return BusChatHistoryRead(history, BusChatHistoryEvent.Updated(history))
    }

    fun isWaiting(candidateKey: BusChatHistoryKey, candidateGeneration: Long): Boolean =
        waiting && key == candidateKey && generation == candidateGeneration

    fun acceptsPolling(candidateKey: BusChatHistoryKey): Boolean =
        !timedOut && (key == null || key == candidateKey)

    fun timeout(candidateKey: BusChatHistoryKey, candidateGeneration: Long, nowMs: Long): Boolean {
        if (!isWaiting(candidateKey, candidateGeneration) || nowMs < deadlineAt) return false
        waiting = false
        timedOut = true
        return true
    }

    fun invalidate() {
        canAdoptInitialHistory = false
        generation++
        key = null
        baselineRevision = 0L
        deadlineAt = 0L
        waiting = false
        timedOut = false
    }
}

internal data class BusChatStartRequest(
    val agentId: String,
    val source: String,
    val connectorId: String?,
    val projectPath: String,
    /** FR-8.2：在 projectsRoot 下新建这个文件夹；和 projectPath 二选一 */
    val newProject: String? = null,
    val prompt: String,
    val model: String,
    val effort: String,
    /** 协议 3.3：随首轮 startTask 发出；null = 不动电脑上的项目设置 */
    val autoApprove: Boolean? = null,
    /** FR-9.1：已经上传完的图片，只有 artifactId 在电脑上有效 */
    val attachments: List<BusUploadAttachment> = emptyList(),
)

/** 一条挂起的审批/提问：标题、细节与命令 id 都从任务快照投影 */
internal data class BusChatPendingRequest(
    val requestId: String,
    val kind: String,
    val summary: String,
    val detail: String,
    val questions: List<BusApprovalQuestion> = emptyList(),
)

/** 任务级产物（协议 2.3）；快照没给时为空 */
internal data class BusChatArtifact(
    val id: String,
    val kind: String,
    val title: String,
    val size: Long,
    val contentType: String,
    val url: String,
)

/** 技能列表的一行：id 由电脑生成，name 是插入草稿的斜杠命令 */
internal data class BusChatSkill(
    val id: String,
    val name: String,
    val description: String,
    val hint: String = "",
    val kind: String = "skill",
    val source: String = "",
    val hasBody: Boolean = false,
)

/** readSkill 的正文 */
internal data class BusChatSkillContent(
    val skillId: String,
    val name: String,
    val body: String,
    val truncated: Boolean,
)

/** 草稿态可选的 Agent：名称、来源、头像与模型清单 */
internal data class BusChatAgentOption(
    val key: String,
    val name: String,
    val source: String,
    val connectorId: String?,
    val avatarAsset: String,
    val subtitle: String,
    val models: List<BusHomeModelOption>,
    val canAutoApprove: Boolean,
    val canListSkills: Boolean = false,
)

/** 可切换的工作区（项目） */
internal data class BusChatWorkspace(
    val path: String,
    val name: String,
)

internal data class BusChatTaskInfo(
    val title: String,
    val status: String,
    val statusLabel: String,
    val agentName: String,
    val model: String,
    val effort: String,
    val controllable: Boolean,
    val projectName: String,
    val lastMessage: String,
    /** 协议 3.8：对应连接器声明能永久删除会话记录。 */
    val canDeleteTasks: Boolean = false,
    /** 协议 3.3：项目当前是否开着自动批准 */
    val autoApprove: Boolean = false,
    /** 协议 3.3：连接器声明支持自动批准 */
    val canAutoApprove: Boolean = false,
    /** 挂着的审批/提问；空串表示没有 */
    val request: BusChatPendingRequest? = null,
    /** 当前内容来自实时快照；缓存快照不能推进请求消失状态 */
    val authoritative: Boolean = false,
    /** FR-5.6：本机隐藏时记录的恢复基线 */
    val updatedAt: String = "",
)

/**
 * 对话页依赖的最小接口。页面只认这一层，不认 Bus / DSH / 传输方式；
 * 接旧 DSH 会话时实现同一接口，UI 不用改。
 */
internal interface ConversationSource {
    /** 当前是否真的连着电脑；缓存快照不能作为可发送依据 */
    fun isConnected(): Boolean
    fun taskInfo(taskId: String): BusChatTaskInfo?
    /** 实时快照有效但任务已消失；缓存里有旧任务也不能据此收起审批 */
    fun taskMissingFromLiveSnapshot(taskId: String): Boolean
    /** null = 暂时没有实时模型快照；空列表 = 连接器明确没有上报模型 */
    fun models(agentKey: String): List<BusHomeModelOption>?
    fun agents(): List<BusChatAgentOption>
    /** null = 还没收到这台电脑的 skillList；空列表 = 电脑明确返回没有技能 */
    fun skills(agentKey: String, projectPath: String, taskId: String): List<BusChatSkill>?
    fun refreshSkills(
        agentKey: String,
        projectPath: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    )
    fun readSkill(
        agentKey: String,
        projectPath: String,
        taskId: String,
        skillId: String,
        onDone: (content: BusChatSkillContent?, error: String?) -> Unit,
    )
    fun workspaces(): List<BusChatWorkspace>
    fun artifacts(taskId: String): List<BusChatArtifact>
    fun history(agentId: String, taskId: String): BusChatHistory?
    fun observeHistory(
        agentId: String,
        taskId: String,
        onUpdated: (BusChatHistory) -> Unit,
        onTimeout: () -> Unit,
    )
    /** 页面销毁或任务切换：使旧 generation、timer 与回调全部失效。 */
    fun resetHistory()
    fun fetchMessages(agentId: String, taskId: String, newGeneration: Boolean)
    fun startTask(request: BusChatStartRequest, onDone: (taskId: String?, error: String?) -> Unit)
    fun prepareFollowUp(
        agentId: String,
        taskId: String,
        prompt: String,
        model: String,
        effort: String,
        autoApprove: Boolean?,
        attachments: List<BusUploadAttachment> = emptyList(),
    ): BusCommand

    fun sendFollowUp(command: BusCommand, onDone: (BusChatSendOutcome) -> Unit)

    /** FR-9.1：先把附件字节传到电脑，再拿回来的 artifactId 拼进命令的 attachments */
    fun uploadAttachment(
        dataUrl: String,
        contentType: String,
        name: String,
        onDone: (DshBusUploadResult) -> Unit,
    )
    fun interrupt(agentId: String, taskId: String, runningRound: Long, onDone: (ok: Boolean, error: String) -> Unit)

    /** 协议 2.14：批准或拒绝一条挂起请求，可带选项答案 */
    fun approve(
        agentId: String,
        taskId: String,
        requestId: String,
        allow: Boolean,
        answers: Map<String, List<String>>,
        onDone: (ok: Boolean, error: String) -> Unit,
    )

    /** 协议 3.8：永久删除一条已停止的会话；成功后电脑发 taskRemoved。 */
    fun deleteTask(agentId: String, taskId: String, onDone: (ok: Boolean, error: String) -> Unit)

    /**
     * FR-9.2：按需取一个产物文件的字节，回本机可读路径或失败状态
     *
     * 下载、写缓存、超量淘汰都在原生层；同一个 id 的在途去重归页面管，
     * 这里只把原生回的三个字段翻译成界面状态
     */
    fun fetchArtifact(artifactId: String, contentType: String, onDone: (BusChatArtifactState) -> Unit)

    /**
     * FR-9.4：让电脑把对话里提到的一个本机文件取回成产物
     *
     * 电脑先重发带 artifactId 的 taskMessages、再回 ok，所以收到 ok 之后调用方
     * 还要再看一次记录，才知道 id 到手了
     */
    fun fetchFile(
        agentId: String,
        taskId: String,
        messageId: String,
        path: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    )

    /** 把已经取回本机的文件交给系统应用打开；回原生层给的结果串 */
    fun openFile(path: String, contentType: String, onDone: (String) -> Unit)
}

/**
 * Bus 对话的数据/命令适配层。
 *
 * 页面只依赖这个类暴露的「历史 / 任务 / 命令」能力，不直接碰
 * `/bus/commands`、快照 JSON 或 DshRelayModule；之后接旧 DSH 数据源时
 * 可以再实现一个同形状的 source，而不改对话 UI。
 */
internal class BusChatSource(
    private val relay: DshRelayModule,
    private val pagerId: String,
    /**
     * 断网时的兜底：首页把最后一次快照存在本机，草稿页仍要能列出 Agent / 项目
     * 有实时快照时不读它，避免把旧状态盖到新状态上
     */
    private val cachedHomeJson: () -> String? = { null },
) : ConversationSource {
    private val commandSender = BusCommandSender(RelayCommandTransport(relay, pagerId))

    /**
     * 上一次发送没有拿到电脑确认（网络失败 / 60 秒未确认）的命令。
     * 同一操作再次点击时原样复用，保证 id 与 createdAt 不变、电脑按 id 去重。
     */
    private val retryCommands = mutableMapOf<String, BusRetryCommand>()
    private val historyTracker = BusChatHistoryTracker()
    private var historyListener: BusChatHistoryListener? = null

    private data class BusChatHistoryListener(
        val key: BusChatHistoryKey,
        val onUpdated: (BusChatHistory) -> Unit,
        val onTimeout: () -> Unit,
    )

    fun homeView(): BusHomeView? = busChatResolveHomeView(
        live = runCatching { relay.busHomeJson() }.getOrNull(),
        cached = { runCatching { cachedHomeJson() }.getOrNull() },
    )

    override fun isConnected(): Boolean =
        runCatching { relay.status().phase == DshRelayPhase.READY }.getOrDefault(false)

    override fun taskInfo(taskId: String): BusChatTaskInfo? {
        val connected = isConnected()
        val live = if (connected) busChatHomeView(runCatching { relay.busHomeJson() }.getOrNull()) else null
        val view = live ?: busChatHomeView(runCatching { cachedHomeJson() }.getOrNull()) ?: return null
        val task = view.tasks.firstOrNull { it.id == taskId } ?: return null
        val connector = view.agents.firstOrNull { it.key == task.agentKey }
        return BusChatTaskInfo(
            title = task.title,
            status = task.status,
            statusLabel = task.statusLabel,
            agentName = task.agent,
            model = task.model,
            effort = task.effort,
            controllable = task.controllable,
            projectName = task.project,
            lastMessage = task.lastMessage,
            canDeleteTasks = connector?.canDeleteTasks == true,
            autoApprove = task.autoApprove,
            canAutoApprove = connector?.canAutoApprove == true,
            request = task.requestId.takeIf { it.isNotBlank() }?.let {
                BusChatPendingRequest(
                    requestId = task.requestId,
                    kind = task.kind,
                    summary = task.summary,
                    detail = task.detail,
                    questions = task.questions,
                )
            },
            authoritative = live != null,
            updatedAt = task.updatedAt,
        )
    }

    override fun taskMissingFromLiveSnapshot(taskId: String): Boolean {
        if (!isConnected()) return false
        val live = busChatHomeView(runCatching { relay.busHomeJson() }.getOrNull()) ?: return false
        return live.tasks.none { it.id == taskId }
    }

    override fun models(agentKey: String): List<BusHomeModelOption>? {
        if (!isConnected()) return null
        val live = busChatHomeView(runCatching { relay.busHomeJson() }.getOrNull()) ?: return null
        return live.agents.firstOrNull { it.key == agentKey }?.models ?: emptyList()
    }

    override fun agents(): List<BusChatAgentOption> =
        homeView()?.agents.orEmpty()
            .filter { it.canStartTask }
            .map { agent ->
                BusChatAgentOption(
                    key = agent.key,
                    name = agent.name,
                    source = agent.source,
                    connectorId = agent.connectorId,
                    avatarAsset = busAgentAsset(
                        source = agent.source,
                        connectorId = agent.connectorId,
                        agentKey = agent.key,
                        agentName = agent.name,
                    ),
                    subtitle = busChatAgentSubtitle(agent.source),
                    models = agent.models,
                    canAutoApprove = agent.canAutoApprove,
                    canListSkills = agent.canListSkills,
                )
            }

    private fun agentFor(agentKey: String): BusHomeAgent? =
        homeView()?.agents?.firstOrNull { it.key == agentKey }

    override fun skills(
        agentKey: String,
        projectPath: String,
        taskId: String,
    ): List<BusChatSkill>? {
        val agent = agentFor(agentKey) ?: return emptyList()
        if (!agent.canListSkills) return emptyList()
        val key = busSkillListKey(agent.source, agent.connectorId, projectPath, taskId)
        val raw = runCatching { relay.busSkillList(key) }.getOrNull() ?: return null
        val root = runCatching { busParse(raw).jsonObject }.getOrNull() ?: return null
        val items = root["skills"] as? JsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id")
            val name = obj.string("name")
            if (id.isBlank() || name.isBlank()) {
                null
            } else {
                BusChatSkill(
                    id = id,
                    name = name,
                    description = obj.string("description"),
                    hint = obj.string("hint"),
                    kind = obj.string("kind").ifBlank { "skill" },
                    source = obj.string("source"),
                    hasBody = obj.string("hasBody").toBooleanStrictOrNull() == true,
                )
            }
        }
    }

    override fun refreshSkills(
        agentKey: String,
        projectPath: String,
        taskId: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        val agent = agentFor(agentKey)
        if (agent == null) {
            onDone(false, "这个 Agent 不可用")
            return
        }
        if (!agent.canListSkills) {
            onDone(false, "这个 Agent 不支持技能")
            return
        }
        val hostAgentId = homeView()?.device?.agentId.orEmpty()
        if (hostAgentId.isBlank()) {
            onDone(false, "电脑未连接")
            return
        }
        sendCommand(
            retryKey = listOf("fetchSkills", agent.key, projectPath, taskId).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.fetchSkills(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = hostAgentId,
                    connector = agent.source,
                    connectorId = agent.connectorId,
                    projectPath = projectPath,
                    taskId = taskId,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> onDone(result.ok, result.error)
                is BusSendResult.Failed -> onDone(false, operationFailure(result, "技能读取失败"))
                else -> onDone(false, result.message)
            }
        }
    }

    override fun readSkill(
        agentKey: String,
        projectPath: String,
        taskId: String,
        skillId: String,
        onDone: (content: BusChatSkillContent?, error: String?) -> Unit,
    ) {
        val agent = agentFor(agentKey)
        if (agent == null) {
            onDone(null, "这个 Agent 不可用")
            return
        }
        if (!agent.canListSkills) {
            onDone(null, "这个 Agent 不支持技能")
            return
        }
        val hostAgentId = homeView()?.device?.agentId.orEmpty()
        if (hostAgentId.isBlank()) {
            onDone(null, "电脑未连接")
            return
        }
        sendCommand(
            retryKey = listOf("readSkill", agent.key, projectPath, taskId, skillId).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.readSkill(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = hostAgentId,
                    connector = agent.source,
                    connectorId = agent.connectorId,
                    projectPath = projectPath,
                    taskId = taskId,
                    skillId = skillId,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> {
                    if (result.ok) {
                        pollSkillContent(skillId, 0, onDone)
                    } else {
                        onDone(null, result.error.ifBlank { "读取失败" })
                    }
                }
                is BusSendResult.Failed -> onDone(null, operationFailure(result, "读取失败"))
                else -> onDone(null, result.message)
            }
        }
    }

    private fun pollSkillContent(
        skillId: String,
        attempt: Int,
        onDone: (content: BusChatSkillContent?, error: String?) -> Unit,
    ) {
        val raw = runCatching { relay.busSkillContent(skillId) }.getOrNull()
        val root = raw?.let { runCatching { busParse(it).jsonObject }.getOrNull() }
        if (root != null) {
            onDone(
                BusChatSkillContent(
                    skillId = root.string("skillId"),
                    name = root.string("name"),
                    body = root.string("body"),
                    truncated = root.string("truncated").toBooleanStrictOrNull() == true,
                ),
                null,
            )
            return
        }
        if (attempt >= 20) {
            onDone(null, "电脑没有返回技能正文")
            return
        }
        setTimeout(pagerId, 250) { pollSkillContent(skillId, attempt + 1, onDone) }
    }

    override fun workspaces(): List<BusChatWorkspace> =
        homeView()?.projects.orEmpty().map { BusChatWorkspace(path = it.path, name = it.name) } +
            BusChatWorkspace(path = "", name = "不在项目中")

    override fun artifacts(taskId: String): List<BusChatArtifact> {
        val raw = runCatching { relay.busHomeJson() }.getOrNull() ?: return emptyList()
        val root = runCatching { busParse(raw).jsonObject }.getOrNull() ?: return emptyList()
        val task = (root["tasks"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.string("id") == taskId }
            ?: return emptyList()
        val artifacts = task["artifacts"] as? JsonArray ?: return emptyList()
        return artifacts.mapNotNull { item ->
            val objectItem = item as? JsonObject ?: return@mapNotNull null
            val id = objectItem.string("id")
            if (id.isEmpty()) return@mapNotNull null
            BusChatArtifact(
                id = id,
                kind = objectItem.string("kind"),
                title = objectItem.string("title"),
                size = objectItem.string("size").toLongOrNull() ?: 0L,
                contentType = objectItem.string("contentType"),
                url = objectItem.string("url"),
            )
        }
    }

    override fun history(agentId: String, taskId: String): BusChatHistory? {
        val candidate = busChatHistoryPayload(
            json = relay.busTaskMessages(agentId, taskId),
            agentId = agentId,
            taskId = taskId,
        ) ?: return null
        val read = historyTracker.accept(candidate, currentTimeMillis())
        when (val event = read.event) {
            is BusChatHistoryEvent.Updated -> {
                historyListener
                    ?.takeIf { it.key == BusChatHistoryKey(agentId, taskId) }
                    ?.onUpdated(event.history)
            }
            BusChatHistoryEvent.TimedOut -> {
                historyListener
                    ?.takeIf { it.key == BusChatHistoryKey(agentId, taskId) }
                    ?.onTimeout()
            }
            null -> Unit
        }
        return read.history
    }

    override fun observeHistory(
        agentId: String,
        taskId: String,
        onUpdated: (BusChatHistory) -> Unit,
        onTimeout: () -> Unit,
    ) {
        if (agentId.isBlank() || taskId.isBlank()) return
        val key = BusChatHistoryKey(agentId, taskId)
        historyTracker.bind(key)
        historyListener = BusChatHistoryListener(key, onUpdated, onTimeout)
    }

    override fun resetHistory() {
        historyListener = null
        historyTracker.invalidate()
    }

    override fun fetchMessages(agentId: String, taskId: String, newGeneration: Boolean) {
        if (agentId.isBlank() || taskId.isBlank()) return
        val key = BusChatHistoryKey(agentId, taskId)
        if (newGeneration) {
            val generation = historyTracker.begin(key, currentTimeMillis())
            // setTimeout 没有取消句柄；旧 timer 触发时由 taskId + generation 双重失效
            setTimeout(pagerId, BUS_CHAT_HISTORY_WAIT_MS.toInt()) {
                if (historyTracker.timeout(key, generation, currentTimeMillis())) {
                    historyListener?.takeIf { it.key == key }?.onTimeout()
                }
            }
        } else if (!historyTracker.acceptsPolling(key)) {
            // 超时后保持缓存，普通轮询不能偷偷新开 waiting；用户点“重试”才 begin
            return
        }
        val commandId = BusCommands.newCommandId()
        val json = BusCommands.fetchMessages(
            commandId = commandId,
            createdAt = BusCommands.createdAt(),
            agentId = agentId,
            taskId = taskId,
            limit = BUS_CHAT_HISTORY_LIMIT,
        )
        relay.busCommand(json) { }
    }

    override fun startTask(request: BusChatStartRequest, onDone: (taskId: String?, error: String?) -> Unit) {
        sendCommand(
            retryKey = listOf(
                "startTask",
                request.agentId,
                request.source,
                request.connectorId.orEmpty(),
                request.projectPath,
                request.newProject.orEmpty(),
                request.prompt,
                request.model,
                request.effort,
                request.autoApprove?.toString().orEmpty(),
                request.attachments.joinToString(",") { it.artifactId },
            ).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.startTask(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = request.agentId,
                    source = request.source,
                    connectorId = request.connectorId,
                    projectPath = request.projectPath,
                    prompt = request.prompt,
                    model = request.model,
                    effort = request.effort,
                    autoApprove = request.autoApprove,
                    attachments = request.attachments,
                    newProject = request.newProject,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> when {
                    !result.ok -> onDone(null, result.error.ifBlank { "创建失败" })
                    result.taskId.isBlank() -> onDone(null, "电脑没有返回任务 id")
                    else -> onDone(result.taskId, null)
                }
                is BusSendResult.Unconfirmed -> onDone(null, "电脑没有确认，请回首页查看任务")
                else -> onDone(null, result.message)
            }
        }
    }

    override fun prepareFollowUp(
        agentId: String,
        taskId: String,
        prompt: String,
        model: String,
        effort: String,
        autoApprove: Boolean?,
        attachments: List<BusUploadAttachment>,
    ): BusCommand = commandSender.prepare { id, createdAt ->
        BusCommands.followUp(
            commandId = id,
            createdAt = createdAt,
            agentId = agentId,
            taskId = taskId,
            prompt = prompt,
            model = model,
            effort = effort,
            autoApprove = autoApprove,
            attachments = attachments,
        )
    }

    override fun sendFollowUp(command: BusCommand, onDone: (BusChatSendOutcome) -> Unit) {
        commandSender.send(command) { result ->
            onDone(busChatSendOutcome(result))
        }
    }

    override fun approve(
        agentId: String,
        taskId: String,
        requestId: String,
        allow: Boolean,
        answers: Map<String, List<String>>,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        sendCommand(
            retryKey = busApprovalCommandRetryKey(agentId, taskId, requestId),
            requireSamePayload = true,
            build = { id, createdAt ->
                BusCommands.approve(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = agentId,
                    taskId = taskId,
                    requestId = requestId,
                    allow = allow,
                    answers = answers,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> onDone(result.ok, result.error)
                is BusSendResult.Failed -> onDone(false, operationFailure(result, "发送失败"))
                else -> onDone(false, result.message)
            }
        }
    }

    override fun uploadAttachment(
        dataUrl: String,
        contentType: String,
        name: String,
        onDone: (DshBusUploadResult) -> Unit,
    ) {
        relay.busUploadArtifact(dataUrl, contentType, name, onDone)
    }

    override fun interrupt(
        agentId: String,
        taskId: String,
        runningRound: Long,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        sendCommand(
            retryKey = busChatInterruptRetryKey(agentId, taskId, runningRound),
            build = { id, createdAt ->
                BusCommands.interrupt(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = agentId,
                    taskId = taskId,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> onDone(result.ok, result.error)
                is BusSendResult.Failed -> onDone(false, operationFailure(result, "停止失败"))
                else -> onDone(false, result.message)
            }
        }
    }

    override fun deleteTask(agentId: String, taskId: String, onDone: (ok: Boolean, error: String) -> Unit) {
        if (taskId.isBlank()) {
            onDone(false, "缺少任务 id")
            return
        }
        sendCommand(
            retryKey = listOf("deleteTask", agentId, taskId).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.deleteTask(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = agentId,
                    taskId = taskId,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> {
                    if (result.ok) onDone(true, "") else onDone(false, result.error.ifBlank { "删除失败" })
                }
                is BusSendResult.Failed -> onDone(false, operationFailure(result, "删除失败"))
                else -> onDone(false, result.message)
            }
        }
    }

    override fun fetchArtifact(
        artifactId: String,
        contentType: String,
        onDone: (BusChatArtifactState) -> Unit,
    ) {
        if (artifactId.isBlank()) {
            onDone(busChatArtifactState("failed", "", "empty_artifact_id"))
            return
        }
        relay.busFetchArtifact(artifactId, contentType) { result ->
            onDone(busChatArtifactState(result.state, result.path, result.reason))
        }
    }

    override fun fetchFile(
        agentId: String,
        taskId: String,
        messageId: String,
        path: String,
        onDone: (ok: Boolean, error: String) -> Unit,
    ) {
        if (taskId.isBlank() || messageId.isBlank() || path.isBlank()) {
            onDone(false, "缺少文件或消息 id")
            return
        }
        sendCommand(
            retryKey = listOf("fetchFile", taskId, messageId, path).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.fetchFile(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = agentId,
                    taskId = taskId,
                    messageId = messageId,
                    path = path,
                )
            },
        ) { result ->
            when (result) {
                is BusSendResult.Confirmed -> {
                    if (result.ok) onDone(true, "") else onDone(false, result.error.ifBlank { "获取失败" })
                }
                is BusSendResult.Failed -> onDone(false, operationFailure(result, "获取失败"))
                else -> onDone(false, result.message)
            }
        }
    }

    override fun openFile(path: String, contentType: String, onDone: (String) -> Unit) {
        if (path.isBlank()) {
            onDone("missing")
            return
        }
        relay.busOpenFile(path, contentType, onDone)
    }

    /**
     * 统一发送入口：先取该操作上一次可重试的命令（复用 id + createdAt），
     * 否则生成一次；结果可重试时留到下一次点击继续复用。
     */
    private fun sendCommand(
        retryKey: String,
        build: (id: String, createdAt: String) -> String,
        requireSamePayload: Boolean = false,
        onDone: (BusSendResult) -> Unit,
    ) {
        val previous = retryCommands[retryKey]
        val decision = busRetryCommandDecision(previous, requireSamePayload, build)
        if (decision == BusRetryCommandDecision.Reject) {
            onDone(
                BusSendResult.Failed(
                    status = 0,
                    body = BUS_APPROVAL_PAYLOAD_CHANGED,
                    message = BUS_APPROVAL_PAYLOAD_CHANGED,
                ),
            )
            return
        }
        val command = if (decision == BusRetryCommandDecision.Reuse) {
            requireNotNull(previous).command
        } else {
            commandSender.prepare(build)
        }
        commandSender.send(command) { result ->
            if (result.retryable) {
                retryCommands[retryKey] = BusRetryCommand(command, result)
            } else {
                retryCommands.remove(retryKey)
            }
            onDone(result)
        }
    }

    private fun operationFailure(result: BusSendResult.Failed, fallback: String): String = when {
        result.body.isNotBlank() -> result.body
        result.status == 0 -> result.message
        else -> "$fallback（${result.status}）"
    }
}

/** taskMessages 的身份与 revision 闸门； fetchedAt 不参与新鲜度判断。 */
internal fun busChatHistoryPayload(json: String?, agentId: String, taskId: String): BusChatHistory? {
    if (json.isNullOrBlank() || agentId.isBlank() || taskId.isBlank()) return null
    val root = runCatching { busParse(json).jsonObject }.getOrNull() ?: return null
    if (root.string("taskId") != taskId || root.string("agentId") != agentId) return null
    val revision = (root["revision"] as? JsonPrimitive)
        ?.takeIf { !it.isString }
        ?.longOrNull
        ?: return null
    if (revision <= 0L) return null
    val messages = (root["messages"] as? JsonArray)?.mapNotNull { item ->
        val objectItem = item as? JsonObject ?: return@mapNotNull null
        val id = objectItem.string("id")
        if (id.isBlank()) return@mapNotNull null
        val role = objectItem.string("role")
        DshMessage(
            id = id,
            role = when (role) {
                "user" -> DshMessageRole.USER
                "tool" -> DshMessageRole.TOOL
                else -> DshMessageRole.ASSISTANT
            },
            content = objectItem.string("text"),
            toolName = if (role == "tool") "tool" else null,
            attachments = busChatAttachments(objectItem["attachments"]),
            fileRefs = busChatFileRefs(objectItem["files"]),
        )
    } ?: return null
    return BusChatHistory(
        messages = messages,
        hasMore = (root["hasMore"] as? JsonPrimitive)?.booleanOrNull == true,
        taskId = taskId,
        agentId = agentId,
        revision = revision,
    )
}

/** 快照 → 对话页用的首页数据；坏 JSON 返回 null，由调用方决定是否退回缓存 */
internal fun busChatHomeView(json: String?): BusHomeView? = runCatching {
    if (json.isNullOrBlank()) return null
    val store = BusStore()
    if (store.applySnapshot(busParse(json)) == null) return null
    store.toHomeView()
}.getOrNull()

/** 实时快照优先，拿不到或解析不了才用首页缓存 */
internal fun busChatResolveHomeView(live: String?, cached: () -> String?): BusHomeView? =
    busChatHomeView(live) ?: busChatHomeView(cached())

/** 把 Kuikly relay 适配成与 UI/平台无关的发送边界，便于 commonTest 用假 transport 覆盖。 */
private class RelayCommandTransport(
    private val relay: DshRelayModule,
    private val pagerId: String,
) : BusCommandTransport {
    override fun send(json: String, onAck: (BusCommandAck) -> Unit) {
        relay.busCommand(json) { ack -> onAck(BusCommandAck(ack.status, ack.body)) }
    }

    override fun snapshotJson(): String? = runCatching { relay.busHomeJson() }.getOrNull()

    override fun schedule(delayMs: Long, action: () -> Unit) {
        setTimeout(pagerId, delayMs.toInt()) { action() }
    }
}

private fun JsonObject.string(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
