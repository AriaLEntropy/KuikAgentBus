package com.kuikagentbus.ui.home

import com.kuikagentbus.base.BasePager
import com.kuikagentbus.base.BridgeModule
import com.kuikagentbus.demo.BusDemoController
import com.kuikagentbus.demo.DemoBusData
import com.kuikagentbus.protocol.BUS_REMOVE_PROJECT_CONFIRM_MESSAGE
import com.kuikagentbus.protocol.BUS_REMOVE_PROJECT_CONFIRM_TITLE
import com.kuikagentbus.protocol.BUS_RESTART_CONNECTOR_CONFIRM_MESSAGE
import com.kuikagentbus.protocol.BUS_RESTART_CONNECTOR_CONFIRM_TITLE
import com.kuikagentbus.protocol.BusCache
import com.kuikagentbus.protocol.BusCacheScope
import com.kuikagentbus.protocol.BusCommandAck
import com.kuikagentbus.protocol.BusCommandSender
import com.kuikagentbus.protocol.BusCommandTransport
import com.kuikagentbus.protocol.BusCommands
import com.kuikagentbus.protocol.BusLocalHiddenTasks
import com.kuikagentbus.protocol.BusLocalTaskVersion
import com.kuikagentbus.protocol.BusSendResult
import com.kuikagentbus.protocol.BusStore
import com.kuikagentbus.protocol.DshLocalBusSnapshotCache
import com.kuikagentbus.protocol.BusRetryCommand
import com.kuikagentbus.protocol.BusRetryCommandDecision
import com.kuikagentbus.protocol.busConnectorTarget
import com.kuikagentbus.protocol.busCanRestartConnector
import com.kuikagentbus.protocol.busHomeHiddenHostId
import com.kuikagentbus.protocol.busHomeKnownHostId
import com.kuikagentbus.protocol.busHomeSnapshotUsable
import com.kuikagentbus.protocol.busParse
import com.kuikagentbus.protocol.busRetryCommandDecision
import com.kuikagentbus.text.BusPlainText
import com.kuikagentbus.data.connection.DshRelayModule
import com.kuikagentbus.data.connection.DshRelayPhase
import com.kuikagentbus.data.connection.DshRelayState
import com.kuikagentbus.data.connection.supportsRelayBridge
import com.kuikagentbus.data.host.DshConnectionMode
import com.kuikagentbus.data.models.DshSettingsChoice
import com.kuikagentbus.data.session.DshRelayProfile
import com.kuikagentbus.data.session.DshSessionScope
import com.kuikagentbus.data.storage.DshLocalStore
import com.kuikagentbus.data.storage.createDshLocalStore
import com.kuikagentbus.platform.currentTimeMillis
import com.kuikagentbus.theme.DshColorTokens
import com.kuikagentbus.theme.DshThemeManager
import com.kuikagentbus.theme.DshThemeMode
import com.kuikagentbus.ui.chat.BusChatRemoveUndo
import com.kuikagentbus.ui.chat.BusChatRemoveUndoAction
import com.kuikagentbus.ui.chat.busChatModelEffortSelection
import com.kuikagentbus.ui.chat.busChatModelSelectionAvailable
import com.kuikagentbus.ui.dshTopInset
import io.github.arialentropy.guide.core.GuideAnalyticsRecorder
import io.github.arialentropy.guide.core.GuideAnalyticsSink
import io.github.arialentropy.guide.GuideContent
import io.github.arialentropy.guide.core.GuideEvent
import io.github.arialentropy.guide.core.GuideFailure
import io.github.arialentropy.guide.core.GuideFrame
import io.github.arialentropy.guide.GuideHost
import io.github.arialentropy.guide.core.GuideHoleShape
import io.github.arialentropy.guide.core.GuideMode
import io.github.arialentropy.guide.GuideOverlay
import io.github.arialentropy.guide.core.GuideProgressRecorder
import io.github.arialentropy.guide.core.GuideProgressStatus
import io.github.arialentropy.guide.core.GuideProgressStorage
import io.github.arialentropy.guide.core.GuideSessionStore
import io.github.arialentropy.guide.core.GuideState
import io.github.arialentropy.guide.PagedGuideController
import io.github.arialentropy.guide.PagedGuideOverlay
import io.github.arialentropy.guide.pagedGuideAnnouncement
import com.kuikagentbus.ui.guide.agentbus.AgentBusGuideEvent
import io.github.arialentropy.guide.GuidePreferencesStorage
import com.kuikagentbus.ui.guide.agentbus.AgentBusGuideState
import com.kuikagentbus.ui.guide.agentbus.AgentBusGuideStore
import com.kuikagentbus.ui.guide.agentbus.AgentBusPagedGuide
import com.kuikagentbus.ui.guide.agentbus.pagedGuideAutoStartIndex
import com.kuikagentbus.ui.rendering.DshBottomSheet
import com.kuikagentbus.ui.rendering.DshSheetDetent
import com.kuikagentbus.ui.session.DshSessionConfirmDialog
import com.kuikagentbus.ui.session.DshSessionRenameDialog
import com.kuikagentbus.ui.settings.DshSettingsChoicePicker
import com.kuikagentbus.ui.settings.dshThemeModeLabel
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.*
import com.tencent.kuikly.core.base.attr.ImageUri
import com.tencent.kuikly.core.directives.vbind
import com.tencent.kuikly.core.directives.vif
import com.tencent.kuikly.core.module.RouterModule
import com.tencent.kuikly.core.module.SharedPreferencesModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.layout.FlexPositionType
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.reactive.handler.observableList
import com.tencent.kuikly.core.timer.setTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import com.tencent.kuikly.core.views.Image
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.View
import kotlinx.serialization.json.JsonElement

/**
 * 统一首页（定稿形态）
 *
 * 渲染层拆到 BusHomeSections / BusAgentSheet / BusDeviceSheet / BusApprovalBoard，
 * 这里只留状态、轮询与命令：顶部设备入口与分段、Agent 头像栈、任务卡片列表、
 * 底部胶囊（列表 / 待审批互斥切换）+ 新建 FAB，审批视图直接复用同一套顶部与底部栏
 * 快照仍然 2 秒全量轮询，所以列表走 observableList + diffUpdate 增量更新，
 * 高频状态一律用 lambda 绑到 attr 上，避免整页重建丢掉滚动位置
 */
@Page("bus_home")
internal class DshBusHomePage : BasePager() {
    private var homeView by observable(BusHomeView(device = null, agents = emptyList(), tasks = emptyList()))

    /** 主区形态：没有电脑 / 没有可见任务 / 有内容 */
    private var bodyState by observable(BusHomeBodyState.DisabledComputer)

    /** 列表视图（最近 / 按项目）；[BUS_VIEW_APPROVAL] 是临时态，不写回偏好 */
    private var viewMode by observable(BUS_VIEW_RECENT)
    private var listViewMode by observable(BUS_VIEW_RECENT)

    /** Agent 多选筛选：空集合 = 不过滤（等价「全部 Agent」，也是面板首次打开的全选态） */
    private var selectedAgentKeys by observable(emptySet<String>())
    /** Agent 故障角标/任务行警告的响应式版本；agents 本身不是 observable */
    private var agentStatusKey = ""
    private var agentStatusRevision by observable(0)
    private var showAgentSheet by observable(false)
    private var agentExpandedKey by observable("")
    private var agentBusyKey by observable("")
    private var agentErrorKey by observable("")
    private var restartConfirmAgentKey by observable("")
    private var restartBusy by observable(false)
    private var restartError by observable("")

    private var showDeviceSheet by observable(false)
    private var showSettings by observable(false)
    private var showLicenses by observable(false)
    private var showThemePicker by observable(false)
    private var showRenameComputer by observable(false)
    private var showRemoveComputer by observable(false)
    private var showAddComputer by observable(false)
    private var addComputerBusy by observable(false)
    private var addComputerError by observable("")
    private var showNewTaskSheet by observable(false)
    private var newTaskAgentKey by observable("")
    private var newTaskModelId by observable("")
    private var newTaskEffort by observable("")
    private var newTaskProjectPath by observable("")
    private var newTaskPrompt by observable("")
    private var newTaskBusy by observable(false)
    private var newTaskError by observable("")
    private var newTaskKeyboardHeight by observable(0f)
    private var showNewTaskModels by observable(false)
    private var renameDraft by observable("")
    private var renameBusy by observable(false)
    private var renameError by observable("")
    private var removeBusy by observable(false)
    private var removeError by observable("")
    private val settingsPhones by observableList<BusSettingsPhone>()
    private var settingsPhonesError by observable("")
    private var settingsPhonesLoading by observable(false)
    private var settingsPhonesRevision by observable(0)
    private var showRemovePhone by observable(false)
    private var removePhoneBusy by observable(false)
    private var removePhoneError by observable("")
    private var showRevokeGroup by observable(false)
    private var revokeGroupBusy by observable(false)
    private var revokeGroupError by observable("")
    private var removePhoneId = ""
    private var projectMenuPath by observable("")
    private var projectMenuName by observable("")
    private var showRemoveProject by observable(false)
    private var removeProjectBusy by observable(false)
    private var removeProjectError by observable("")
    private var removeProjectPath by observable("")
    private var localHostName by observable("")
    private var busBannerVisible by observable(false)
    private var busBannerAgent by observable("")
    private var busBannerTitle by observable("")
    private var busBannerBody by observable("")

    // ---------- 审批视图状态（渲染层只读，改由这里负责） ----------
    private var approvalFilter by observable(BUS_APPROVAL_FILTER_ALL)
    private var approvalAnswered by observable(emptyMap<String, Boolean>())
    private var approvalStates by observable(emptyMap<String, BusApprovalRequestState>())
    private var approvalCatalog by observable(emptyMap<String, BusApprovalItem>())
    private var approvalExpandedDetails by observable(emptySet<String>())
    private var approvalSelection by observable(emptyMap<String, List<String>>())
    private var approvalBusyKey by observable("")
    private var approvalError by observable("")
    private var approvalLoading by observable(true)
    private var approvalScrolled by observable(false)
    private var approvalHostId = ""

    /** 任务列表滚出顶部后才亮起的 56 渐隐条 */
    private var listScrolled by observable(false)
    /** 列表结构重建时保留当前偏移，避免本机移除把用户从列表中段弹回顶部 */
    private var taskListScrollY = 0f
    private var taskListRestoreOffset = 0f

    private val collapsedProjects = mutableSetOf<String>()
    private val themeOptions by observableList<DshSettingsChoice>()

    /** 任务区当前这一屏的行；快照变化用 diffUpdate 增量替换 */
    private val taskRows by observableList<BusTaskAreaRow>()
    /** 展开/收起会改变行结构；Kuikly List 不跟随行集合重建，需要显式换一版。 */
    private var listRevision by observable(0)
    /** 左滑只更新行内 transform；整页 vbind 不参与，避免拖动时丢滚动位置 */
    private var taskSwipeRevision by observable(0)
    private val taskSwipeState = BusTaskSwipeState { taskSwipeRevision++ }

    private var everLoaded by observable(false)
    private var syncedThisConnection = false
    private var waitingTooLong by observable(false)
    private var relayState by observable(DshRelayState())
    private var connectionNoticeRevision by observable(0)
    private var connectionToast by observable<BusConnectionNotice?>(null)
    private var connectionToastDismissing by observable(false)
    private var connectionToastKey = ""
    private var connectionToastToken = 0L
    private var removedHandledGeneration = -1L
    private var hasConnection = false
    private var connectionMode = ""
    private var databaseDir = ""
    private var store: DshLocalStore? = null
    /** 未读点：本机记住每台电脑下每个任务上次打开时的 updatedAt。 */
    private val unreadSeen = mutableMapOf<String, String>()
    private var unreadHostId = ""
    private var unreadRevision by observable(0)
    /** 通知点击带进来的 taskId：等快照到了再打开，避免首页还没数据就跳空。 */
    private var pendingOpenTaskId = ""
    /** Bus 快照缓存：冷启动先读，收到网络快照后再覆盖。 */
    private var busCache: BusCache? = null
    private var localBusCache: DshLocalBusSnapshotCache? = null
    private var localHidden: BusLocalHiddenTasks? = null
    private var removeUndo by observable<BusChatRemoveUndoAction?>(null)
    private var removeUndoToken = 0L
    private var hostId = ""
    private var lastCachedSnapshot = ""
    private var projectsInitialized = false
    private var alive = true
    private var guideHost: GuideHost? = null
    private var unsubscribeGuide: (() -> Unit)? = null
    private var unsubscribePagedGuide: (() -> Unit)? = null
    private val pagedGuideController = PagedGuideController()
    private var pagedGuideLastAnimatedIndex: Int? = null
    private var pagedGuideProgressStorage: GuideProgressStorage? = null
    private var pagedGuideProgressRecorder: GuideProgressRecorder? = null
    private var pagedGuideAutoChecked = false
    private var pagedGuideResumePending = false
    private var pagedGuideAnalytics: GuideAnalyticsRecorder? = null
    private var guideRevision by observable(0)
    private var pagedGuideRevision by observable(0)
    private var pagedGuideActive by observable(false)
    private var guideAvatarRef: ViewRef<DivView>? = null
    private var guideFabRef: ViewRef<DivView>? = null
    private var guideDebugAvailable = false
    private var guideToast by observable("")
    private var demoActive by observable(false)
    private var demoSnapshotUnsubscribe: (() -> Unit)? = null

    /** 首页的 startTask / removeProject 也走统一发送入口（16 KiB、同 id 重试、60 秒未确认）。 */
    private val commandSender: BusCommandSender by lazy {
        BusCommandSender(
            transport = HomeBusCommandTransport(
                relay = acquireModule(DshRelayModule.MODULE_NAME),
                pagerId = pagerId,
            ),
        )
    }
    private val retryCommands = mutableMapOf<String, BusRetryCommand>()

    // ---------- 派生数据 ----------

    /** 设计稿基线只有浅色；深色按面板配色桥接，保证不花掉 */
    private fun palette(): BusHomePalette = busSheetPalette(themeColors)

    /** Relay 本机状态只认原生当前宿主，状态未就绪时禁止回退到最近配对档案 */
    private fun hiddenHostId(): String {
        val relayHostId = currentRelayHostId()
        return busHomeHiddenHostId(
            connectionMode = connectionMode,
            activeRelayHostId = relayHostId,
            cachedHostId = hostId,
            knownHostId = knownHostId(relayHostId),
            snapshotAgentId = homeView.device?.agentId.orEmpty(),
        )
    }

    private fun locallyVisibleTasks(): List<BusHomeTask> {
        val host = hiddenHostId()
        if (host.isBlank()) return homeView.tasks
        val baselines = runCatching { localHidden?.snapshot(host) }.getOrNull() ?: return homeView.tasks
        return homeView.tasks.filterNot { task ->
            localHidden?.isHidden(baselines, task.agentKey, task.id, task.updatedAt) == true
        }
    }

    private fun visibleTasks(): List<BusHomeTask> =
        locallyVisibleTasks().forAgents(selectedAgentKeys)

    private fun visiblePendingCount(): Int = visibleTasks().count { it.pending }

    private fun visibleRunningCount(): Int = visibleTasks().count { it.status == "running" }

    private fun approvalItemsNow(): List<BusApprovalItem> =
        busApprovalOpenItems(homeView.approvalItems(selectedAgentKeys), approvalAnswered, approvalStates)

    private fun openApprovalCount(): Int =
        busHomeOpenApprovalCount(approvalItemsNow(), approvalAnswered, approvalStates)

    private fun devicePlatformAsset(): String = homeView.device?.platformAsset ?: "computer.svg"

    private fun deviceEntryDisabled(): Boolean = homeView.device == null && !hasConnection

    private fun deviceTitleText(): String = when {
        homeView.device != null -> localHostName.ifBlank { homeView.device?.name.orEmpty() }
        deviceEntryDisabled() -> "没有电脑"
        waitingTooLong -> "电脑未响应"
        everLoaded -> "电脑已离线"
        else -> "正在连接电脑…"
    }

    /**
     * 头像栈空掉时右上角那句灰态文案
     *
     * 拿不到 Agent 列表有两种来路：还没配对 / 电脑端还没回快照，以及电脑端确实一个
     * 连接器都没有。后者才说「没有可用 Agent」，前者直接复用顶部胶囊的状态词，
     * 免得同一个屏幕对同一种连接状态给出两种说法
     */
    private fun agentEntryLabel(): String =
        if (homeView.device != null) "没有可用 Agent" else deviceTitleText()

    /**
     * 审批区缺省页的两行文案
     *
     * 「暂无待处理的内容」只在电脑真的回了快照时才成立；电脑没配对或没响应时，
     * 待处理数量是「不知道」而不是「零」，这里直接把顶部胶囊的状态词搬下来，
     * 免得同一块屏幕对同一种连接状态给出两种说法
     */
    private fun approvalEmptyTitle(): String =
        if (homeView.device != null) "暂无待处理的内容" else deviceTitleText()

    private fun approvalEmptySub(): String =
        if (homeView.device != null) "Agent 需要你时，会出现在这里" else "电脑连上后，待处理请求会出现在这里"

    /** 审批卡片的结构指纹：卡片序列 + 当前筛选段；answered / selection 等不进这里，否则每点一次整列重建 */
    private fun approvalBindKey(): String =
        approvalItemsNow().joinToString("|") { "${it.key}:${busApprovalContentKey(it)}" } + "#" + approvalFilter

    private fun agentAlertNow(): BusAgentAlert? {
        agentStatusRevision
        return busHomeAgentAlert(homeView.agents)
    }

    private fun taskAgentError(task: BusHomeTask): Boolean {
        agentStatusRevision
        return busTaskAgentHasError(task, homeView.agents)
    }

    private fun syncAgentStatusRevision(agents: List<BusHomeAgent>) {
        val key = agents.joinToString("|") {
            "${it.key}:${it.available}:${it.enabled}:${it.status}"
        }
        if (key == agentStatusKey) return
        agentStatusKey = key
        agentStatusRevision++
    }

    private fun agentSheetBindKey(): String =
        homeView.agents.joinToString("|") { "${it.key}:${it.status}:${it.taskCount}:${it.lastError}:${it.available}:${it.enabled}" } +
            "#" + (homeView.device?.canRestartConnectors == true)

    // ---------- 首页状态 ----------

    private fun openAgentSheet() {
        agentErrorKey = ""
        showAgentSheet = true
        probeAgents()
    }

    /** 打开 Agent 选择/管理面板时让 host 做一次只读探测；不启动新进程。 */
    private fun probeAgents() {
        val device = homeView.device ?: return
        val json = BusCommands.probeAgents(
            BusCommands.newCommandId(),
            BusCommands.createdAt(),
            device.agentId,
        )
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).busCommand(json) { }
        }
    }

    private fun closeAgentSheet() {
        showAgentSheet = false
        agentErrorKey = ""
    }

    private fun toggleAgentSelection(key: String) {
        // 至少保留一个可勾选的 Agent；取消最后一个时 busToggleAgentFilter 会原样返回
        selectedAgentKeys = busToggleAgentFilter(selectedAgentKeys, key, busAgentSelectableKeys(homeView.agents))
        persistAgentFilter()
        // 勾选变了，可见任务与分组都得重算一遍
        syncTaskRows()
    }

    /** 标题行快捷全选：回到「空集合 = 全部 Agent」的归一态 */
    private fun selectAllAgents() {
        if (selectedAgentKeys.isEmpty()) return
        selectedAgentKeys = emptySet()
        persistAgentFilter()
        syncTaskRows()
    }

    private fun loadAgentFilter() {
        val local = store ?: return
        selectedAgentKeys = runCatching {
            busLoadAgentFilter(hostId, local::loadSetting)
        }.getOrDefault(emptySet())
    }

    private fun persistAgentFilter() {
        val local = store ?: return
        runCatching { busSaveAgentFilter(hostId, selectedAgentKeys, local::saveSetting) }
    }

    private fun toggleAgentExpanded(key: String) {
        agentExpandedKey = busToggleAgentExpanded(agentExpandedKey, key)
    }

    private fun openDeviceSheet() {
        showDeviceSheet = true
    }

    private fun openSettings() {
        showSettings = true
        // 预热过一次就直接用；没预热到（或上次失败）才现拉。
        if (settingsPhones.isEmpty() && !settingsPhonesLoading) loadSettingsPhones()
    }

    /** FR-3.6：设置里的“手机”列表；数据从 Host 经隧道取 Relay 的设备列表。 */
    private fun loadSettingsPhones() {
        settingsPhonesLoading = true
        settingsPhonesError = ""
        settingsPhonesRevision++
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).pairClients { status, json ->
                setTimeout(pagerId, 0) {
                    settingsPhonesLoading = false
                    settingsPhonesRevision++
                    if (!alive) return@setTimeout
                    if (status != 200 || json.isBlank()) {
                        settingsPhonesError = "电脑未连接或未配对"
                        return@setTimeout
                    }
                    val parsed = runCatching { parseSettingsPhones(json) }.getOrNull()
                    if (parsed == null) {
                        settingsPhonesError = "手机列表读取失败"
                        return@setTimeout
                    }
                    settingsPhones.clear()
                    settingsPhones.addAll(parsed)
                    // 设置页是按快照构建的；列表加载完后重开一次，保证手机卡片拿到新数据。
                    if (showSettings) {
                        showSettings = false
                        setTimeout(pagerId, 32) { if (alive) showSettings = true }
                    }
                }
            }
        }.onFailure {
            settingsPhonesLoading = false
            settingsPhonesError = it.message ?: "手机列表读取失败"
            settingsPhonesRevision++
        }
    }

    private fun askRevokeGroup() {
        revokeGroupError = ""
        showRevokeGroup = true
    }

    private fun revokeGroup() {
        if (revokeGroupBusy) return
        revokeGroupBusy = true
        revokeGroupError = ""
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).pairRevokeGroup { status ->
                setTimeout(pagerId, 0) {
                    revokeGroupBusy = false
                    when (status) {
                        200, 204 -> showRevokeGroup = false
                        409 -> revokeGroupError = "这台电脑还没有配对"
                        0 -> revokeGroupError = "电脑已断开，正在回到扫码页"
                        else -> revokeGroupError = "解散失败（$status）"
                    }
                }
            }
        }.onFailure {
            revokeGroupBusy = false
            revokeGroupError = it.message ?: "解散失败"
        }
    }

    private fun parseSettingsPhones(json: String): List<BusSettingsPhone> {
        val root = busParse(json).jsonObject
        val list = root["clients"] as? JsonArray ?: return emptyList()
        val mine = runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).status().clientId
        }.getOrDefault("")
        return list.mapNotNull { item ->
            val phone = item as? JsonObject ?: return@mapNotNull null
            val id = (phone["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            BusSettingsPhone(
                id = id,
                name = (phone["name"] as? JsonPrimitive)?.contentOrNull
                    .orEmpty()
                    .ifBlank { "手机" },
                platform = (phone["platform"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                online = (phone["online"] as? JsonPrimitive)?.booleanOrNull == true,
                // 协议版列表不带在线态；只有旧隧道版会带这个字段
                onlineKnown = phone.containsKey("online"),
                mine = (phone["current"] as? JsonPrimitive)?.booleanOrNull == true ||
                    (mine.isNotBlank() && id == mine),
            )
        }
    }

    private fun askRemovePhone(phone: BusSettingsPhone) {
        if (phone.mine || settingsPhones.size <= 1) return
        removePhoneId = phone.id
        removePhoneError = ""
        showRemovePhone = true
    }

    private fun removePhone() {
        if (removePhoneBusy) return
        val id = removePhoneId
        if (id.isBlank()) return
        removePhoneBusy = true
        removePhoneError = ""
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).pairRemoveClient(id) { status ->
                setTimeout(pagerId, 0) {
                    removePhoneBusy = false
                    when (status) {
                        200, 204 -> {
                            showRemovePhone = false
                            loadSettingsPhones()
                        }
                        409 -> removePhoneError = "至少保留一台手机；要全部断开请用“解除全部配对”"
                        0 -> removePhoneError = "电脑未连接，暂时不能移除"
                        else -> removePhoneError = "移除失败（$status）"
                    }
                }
            }
        }.onFailure {
            removePhoneBusy = false
            removePhoneError = it.message ?: "移除失败"
        }
    }

    /** 切列表视图（最近 / 按项目）；同时记住它是「下一次点列表分段要回到的那个视图」 */
    private fun selectListViewMode(mode: String) {
        if (viewMode == mode && listViewMode == mode) return
        taskSwipeState.closeAll()
        taskListScrollY = 0f
        taskListRestoreOffset = 0f
        // 先换数据、后换结构：
        // viewMode 在 vbind 绑定值里，赋值会同步重建列表子树；
        // 若等重建完再 diffUpdate，新的 List 会先按旧行渲染一帧（表现为慢一拍）
        listViewMode = mode
        initProjectCollapseIfNeeded()
        syncTaskRows()
        viewMode = mode
        runCatching {
            acquireModule<SharedPreferencesModule>(SharedPreferencesModule.MODULE_NAME)
                .setString(BUS_VIEW_MODE_KEY, mode)
        }
        listScrolled = false
    }

    /** 底部胶囊的终端分段：切进审批视图，列表区换成 BusApprovalBoard */
    private fun selectApprovalView() {
        if (viewMode == BUS_VIEW_APPROVAL) return
        taskSwipeState.closeAll()
        viewMode = BUS_VIEW_APPROVAL
        approvalScrolled = false
    }

    /** 底部胶囊的列表分段：回到上一次用的列表视图 */
    private fun selectListView() {
        selectListViewMode(listViewMode)
    }

    /** 对齐原型：首次进入按项目时只展开第一组，其余折叠；用户手动操作后不再重置。 */
    private fun initProjectCollapseIfNeeded() {
        if (projectsInitialized || listViewMode != BUS_VIEW_PROJECTS) return
        val groups = homeView.copy(tasks = locallyVisibleTasks()).projectGroups(selectedAgentKeys)
        if (groups.isEmpty()) return
        groups.drop(1).forEach { group ->
            if (!collapsedProjects.contains(group.collapseKey())) collapsedProjects.add(group.collapseKey())
        }
        projectsInitialized = true
    }

    private fun setProjectExpanded(key: String, expanded: Boolean) {
        // 用户已经手动动过分组，后续刷新不能再按“首次进入”的默认折叠规则补回去。
        projectsInitialized = true
        if (expanded) {
            if (collapsedProjects.contains(key)) collapsedProjects.remove(key)
        } else {
            if (!collapsedProjects.contains(key)) collapsedProjects.add(key)
        }
        syncTaskRows(force = true)
    }

    /**
     * 把当前视图的行算出来交给 diffUpdate
     *
     * 默认用 data class 的 `==` 比较：内容没变的行保持原节点，
     * 标题 / 时间 / 摘要变了的行才重建，滚动位置不动
     */
    private fun syncTaskRows(force: Boolean = false) {
        val visible = visibleTasks()
        val nextRows = if (listViewMode == BUS_VIEW_PROJECTS) {
            val visibleView = homeView.copy(tasks = visible)
            busTaskAreaProjectRows(visibleView.projectGroups(selectedAgentKeys), collapsedProjects.toSet())
        } else {
            busTaskAreaRecentRows(visible)
        }
        // 无变化轮询直接返回，不能把用户正在展开或拖动的操作区收掉
        if (!force && taskRows == nextRows) {
            applyBodyState(visible.size)
            return
        }
        // diffUpdate 只重建内容变化的行；当前滑动行被替换时才结束未落定的拖动
        taskSwipeState.prepareForRowRefresh(taskRows, nextRows, force)
        // 行身份只认任务 id / 分组 key；新增、移除、排序变化必须重建列表。
        // vforLazy 不会因为同一位置的 key 变化而重建节点：状态或 pending 变了
        // 也要整体重建，否则行上还显示旧状态。时间和摘要交给 diffUpdate。
        val statusChanged = taskRows.size != nextRows.size || taskRows.indices.any { index ->
            val old = taskRows[index]
            val new = nextRows[index]
            if (old is BusTaskAreaRow.Task && new is BusTaskAreaRow.Task) {
                old.task.id != new.task.id ||
                    old.task.status != new.task.status ||
                    old.task.pending != new.task.pending
            } else {
                old.key != new.key
            }
        }
        val structural = force || statusChanged || !sameTaskAreaRowOrder(taskRows, nextRows)
        if (structural) {
            taskListRestoreOffset = taskListScrollY
            taskRows.clear()
            taskRows.addAll(nextRows)
            listRevision++
        } else {
            taskRows.diffUpdate(nextRows)
        }
        applyBodyState(visible.size)
    }

    private fun applyBodyState(visibleTaskCount: Int) {
        val next = busHomeBodyState(
            hasDevice = homeView.device != null,
            visibleTaskCount = visibleTaskCount,
        )
        if (next != bodyState) bodyState = next
    }

    private fun currentComputerName(): String =
        localHostName.ifBlank { homeView.device?.name.orEmpty() }

    private fun settingsComputers(): List<BusSettingsComputer> {
        val profiles = runCatching { store?.loadRelayProfiles() }.getOrNull().orEmpty()
        val activeHostId = runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).status().hostId
        }.getOrNull().orEmpty()
        if (profiles.isEmpty()) {
            val device = homeView.device ?: return emptyList()
            return listOf(
                BusSettingsComputer(
                    id = activeHostId.ifBlank { device.agentId },
                    name = currentComputerName(),
                    platform = device.platform,
                    online = device.online,
                    lastSeenAt = device.lastSeenAt,
                    appVersion = device.appVersion,
                    platformAsset = device.platformAsset,
                    active = true,
                ),
            )
        }
        return profiles.map { profile ->
            val active = profile.hostId == activeHostId
            val device = if (active) homeView.device else null
            BusSettingsComputer(
                id = profile.hostId,
                name = if (active) currentComputerName() else profile.hostName,
                platform = device?.platform.orEmpty(),
                online = active && device?.online == true,
                lastSeenAt = device?.lastSeenAt.orEmpty(),
                appVersion = device?.appVersion.orEmpty(),
                platformAsset = device?.platformAsset ?: "computer.svg",
                active = active,
            )
        }
    }

    private fun switchComputer(targetHostId: String) {
        val relay = acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME)
        val ok = runCatching { relay.switchToHost(targetHostId) }.getOrDefault(false)
        if (!ok) {
            busBannerAgent = ""
            busBannerTitle = "切换电脑失败"
            busBannerBody = "找不到这台电脑的配对密钥"
            busBannerVisible = true
            setTimeout(pagerId, 3_000) { if (alive) busBannerVisible = false }
            return
        }
        showSettings = false
        val state = runCatching { relay.status() }.getOrNull()
        localHostName = state?.hostName.orEmpty()
        pendingOpenTaskId = ""
        setActiveHost(state?.hostId.orEmpty().ifBlank { targetHostId })
        restoreCachedHome()
        refreshBusHome()
        setTimeout(pagerId, 800) { if (alive) refreshBusHome() }
        setTimeout(pagerId, 2_500) { if (alive) refreshBusHome() }
    }

    private fun openRenameComputer() {
        renameDraft = currentComputerName()
        renameError = ""
        showRenameComputer = true
    }

    private fun saveComputerName() {
        val name = renameDraft.trim()
        if (renameBusy) return
        if (name.isEmpty()) {
            renameError = "电脑名称不能为空"
            return
        }
        renameBusy = true
        renameError = ""
        val profile = runCatching { store?.loadRelayProfile() }.getOrNull()
        if (profile != null) {
            runCatching { store?.saveRelayProfile(profile.copy(hostName = name)) }
        }
        showRenameComputer = false
        localHostName = name
        renameBusy = false
    }

    private fun themePreferenceValue(): String = when (themeMode) {
        DshThemeMode.LIGHT -> "light"
        DshThemeMode.DARK -> "dark"
        DshThemeMode.SUNRISE_SUNSET -> "sunrise-sunset"
        else -> "system"
    }

    private fun applyTheme(value: String) {
        runCatching {
            acquireModule<SharedPreferencesModule>(SharedPreferencesModule.MODULE_NAME)
                .setString(DshThemeManager.PREF_KEY_THEME_MODE, value)
            DshThemeManager.applyPreference(value)
        }
        showThemePicker = false
        setTimeout(pagerId, 0) { syncNavigationBarColor() }
    }

    private fun openAddComputer() {
        addComputerError = ""
        showDeviceSheet = false
        showAddComputer = true
    }

    private fun openSshSetup() {
        showAddComputer = false
        showSettings = false
        acquireModule<RouterModule>(RouterModule.MODULE_NAME).openPage(
            "ssh_setup",
            JSONObject().apply {
                put("pageName", "ssh_setup")
                put("databaseDir", databaseDir)
            },
        )
    }

    private fun scanAddComputer() {
        if (addComputerBusy) return
        if (!pageData.supportsRelayBridge) {
            addComputerError = "扫码连接目前仅支持 Android、iOS 和 HarmonyOS"
            return
        }
        addComputerBusy = true
        addComputerError = ""
        acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).scanAndPair { result ->
            setTimeout(pagerId, 0) {
                addComputerBusy = false
                if (!result.ok) {
                    addComputerError = result.message.ifEmpty { "扫码配对失败" }
                    return@setTimeout
                }
                val name = result.hostName.ifEmpty { "电脑" }
                val profile = DshRelayProfile(
                    result.hostId,
                    name,
                    result.relayOrigin,
                    result.pairedAt,
                )
                runCatching {
                    store?.saveRelayProfile(profile)
                    store?.saveLastConnectionMode(DshConnectionMode.RELAY)
                }
                localHostName = name
                showAddComputer = false
                showSettings = false
                val module = acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME)
                pendingOpenTaskId = ""
                setActiveHost(runCatching { module.status().hostId }.getOrNull().orEmpty().ifBlank { result.hostId })
                restoreCachedHome()
                module.disconnect()
                module.connect { refreshBusHome() }
                setTimeout(pagerId, 1_200) { refreshBusHome() }
                setTimeout(pagerId, 4_000) { refreshBusHome() }
            }
        }
    }

    private fun startableAgents(): List<BusHomeAgent> = homeView.agents.filter { it.canStartTask }

    private fun selectedNewTaskAgent(): BusHomeAgent? =
        startableAgents().firstOrNull { it.key == newTaskAgentKey }

    /**
     * 新建任务默认模型：优先取该 Agent 最近一次任务结尾的 model/effort；
     * 没有历史任务再退回 ConnectorInfo.models 的第一个
     */
    private fun defaultModelForAgent(agent: BusHomeAgent): Pair<String, String> {
        val last = homeView.tasks
            .filter { it.agentKey == agent.key && it.model.isNotBlank() }
            .maxByOrNull { it.updatedAt }
        if (last == null) {
            val first = agent.models.firstOrNull()
            return first?.id.orEmpty() to first?.defaultEffort.orEmpty()
        }
        // 电脑还可能保留着已经下线的模型；列表里没有就退回电脑当前默认
        if (agent.models.isEmpty() || agent.models.any { it.id == last.model }) {
            return last.model to last.effort
        }
        val first = agent.models.firstOrNull()
        return first?.id.orEmpty() to first?.defaultEffort.orEmpty()
    }

    private fun selectNewTaskAgent(key: String) {
        newTaskAgentKey = key
        val agent = startableAgents().firstOrNull { it.key == key }
        val (model, effort) = agent?.let { defaultModelForAgent(it) } ?: ("" to "")
        newTaskModelId = model
        newTaskEffort = effort
        showNewTaskModels = false
    }

    private fun newTaskModels(): List<BusHomeModelOption> =
        selectedNewTaskAgent()?.models.orEmpty()

    private fun newTaskAgentName(): String =
        selectedNewTaskAgent()?.name.orEmpty().ifBlank { selectedNewTaskAgent()?.key.orEmpty() }

    private fun newTaskModelLabel(): String {
        val models = newTaskModels()
        val model = models.firstOrNull { it.id == newTaskModelId } ?: models.firstOrNull()
        if (model == null) return "默认模型"
        val name = model.displayName.ifBlank { model.id }
        return if (model.efforts.isNotEmpty() && newTaskEffort.isNotBlank()) {
            "$name · ${effortLabel(newTaskEffort)}"
        } else {
            name
        }
    }

    private fun newTaskHasModels(): Boolean = busChatModelSelectionAvailable(newTaskModels())

    private fun toggleNewTaskModels() {
        if (!newTaskHasModels()) return
        showNewTaskModels = !showNewTaskModels
    }

    private fun selectNewTaskModel(modelId: String) {
        val model = newTaskModels().firstOrNull { it.id == modelId } ?: return
        newTaskModelId = model.id
        newTaskEffort = busChatModelEffortSelection(model, newTaskEffort)
        // 有强度可选时先让用户把强度定下来；没有就选完即收起
        showNewTaskModels = model.efforts.size > 1
    }

    private fun selectNewTaskEffort(effort: String) {
        newTaskEffort = effort
        showNewTaskModels = false
    }

    /** FR-5.6：只写本机基线，不发送任何 Bus 命令 */
    private fun removeTask(task: BusHomeTask) {
        taskSwipeState.closeAll()
        val host = hiddenHostId()
        if (host.isBlank() || task.agentKey.isBlank() || task.id.isBlank() || task.updatedAt.isBlank()) {
            showRemoveFailure("暂时无法移除", "任务版本信息暂不可用")
            return
        }
        val hidden = runCatching {
            localHidden?.hide(host, task.agentKey, task.id, task.updatedAt)
        }.getOrNull()
        if (hidden == null) {
            showRemoveFailure("无法移除", "本机存储暂不可用")
            return
        }
        syncTaskRows()
        showRemoveUndo(
            BusChatRemoveUndoAction(
                hostId = host,
                agentId = task.agentKey,
                taskId = task.id,
                updatedAt = task.updatedAt,
            ),
        )
    }

    private fun showRemoveFailure(title: String, body: String) {
        busBannerAgent = ""
        busBannerTitle = title
        busBannerBody = body
        busBannerVisible = true
        setTimeout(pagerId, 3_000) { if (alive) busBannerVisible = false }
    }

    private fun showRemoveUndo(action: BusChatRemoveUndoAction) {
        removeUndo = action
        val token = ++removeUndoToken
        setTimeout(pagerId, 3_000) {
            if (alive && token == removeUndoToken) removeUndo = null
        }
    }

    private fun clearRemoveUndo() {
        removeUndoToken++
        removeUndo = null
    }

    private fun undoRemove() {
        val action = removeUndo ?: return
        val restored = runCatching {
            localHidden?.undo(action.hostId, action.agentId, action.taskId)
        }.getOrNull()
        if (restored == null) {
            showRemoveFailure("撤销失败", "本机存储暂不可用")
            return
        }
        clearRemoveUndo()
        syncTaskRows()
    }

    private fun clearRemoveUndoIfRestored() {
        val action = removeUndo ?: return
        val stillHidden = runCatching {
            localHidden?.isHidden(action.hostId, action.agentId, action.taskId, action.updatedAt)
        }.getOrNull()
        if (stillHidden == false) clearRemoveUndo()
    }

    /** 任务行 / 新任务共用的对话页；草稿态 taskId 为空。 */
    private fun openBusChat(task: BusHomeTask) {
        markTaskRead(task)
        val device = homeView.device ?: return
        val agent = homeView.agents.firstOrNull { it.key == task.agentKey }
        acquireModule<RouterModule>(RouterModule.MODULE_NAME).openPage(
            "bus_chat",
            JSONObject().apply {
                put("pageName", "bus_chat")
                put("taskId", task.id)
                put("agentId", device.agentId)
                put("hostId", hiddenHostId())
                put("hostName", device.name)
                put("databaseDir", databaseDir)
                put("source", task.source)
                put("updatedAt", task.updatedAt)
                put("connectorId", task.connectorId.orEmpty())
                put("agentKey", task.agentKey)
                put("agentName", task.agent)
                put("projectPath", task.projectPath)
                put("projectName", task.project)
                put("title", task.title)
                put("model", task.model)
                put("effort", task.effort)
                put("controllable", task.controllable)
                put("autoApprove", task.autoApprove)
                put("canAutoApprove", agent?.canAutoApprove == true)
                if (demoActive) put("demoMode", "1")
            },
        )
    }

    private fun unreadSeenKey(host: String): String = "bus_unread_seen:$host"

    private fun unreadBaselineKey(host: String): String = "bus_unread_baselined:$host"

    private fun prefs(): SharedPreferencesModule? =
        runCatching { acquireModule<SharedPreferencesModule>(SharedPreferencesModule.MODULE_NAME) }.getOrNull()

    private fun loadUnreadSeen(host: String): MutableMap<String, String> {
        val raw = runCatching { prefs()?.getItem(unreadSeenKey(host)) }.getOrNull().orEmpty()
        if (raw.isBlank()) return mutableMapOf()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return mutableMapOf()
        val result = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = obj.optString(key)
        }
        return result
    }

    private fun saveUnreadSeen() {
        val host = unreadHostId
        if (host.isBlank()) return
        val obj = JSONObject()
        unreadSeen.forEach { (key, value) -> obj.put(key, value) }
        runCatching { prefs()?.setItem(unreadSeenKey(host), obj.toString()) }
    }

    /**
     * 首次同步的存量任务视为已读；此后没有记录的任务按新任务处理。
     * 每台电脑单独一份，切换电脑不会串。
     */
    private fun ensureUnreadBaseline(view: BusHomeView) {
        val host = hiddenHostId()
        if (host.isBlank()) return
        var changed = false
        if (unreadHostId != host) {
            unreadHostId = host
            unreadSeen.clear()
            unreadSeen.putAll(loadUnreadSeen(host))
            changed = true
        }
        val baselined = runCatching { prefs()?.getItem(unreadBaselineKey(host)) }.getOrNull() == "1"
        // 空列表先不写基线：冷启动的空缓存不能把随后到达的真实任务全标成“已读”
        if (!baselined && view.tasks.isNotEmpty()) {
            view.tasks.forEach { task ->
                if (task.updatedAt.isNotBlank()) unreadSeen[task.id] = task.updatedAt
            }
            saveUnreadSeen()
            runCatching { prefs()?.setItem(unreadBaselineKey(host), "1") }
            changed = true
        }
        if (changed) unreadRevision++
    }

    private fun refreshUnreadMarkers() {
        val host = hiddenHostId()
        if (host.isBlank()) return
        unreadHostId = host
        unreadSeen.clear()
        unreadSeen.putAll(loadUnreadSeen(host))
        unreadRevision++
    }

    private fun isTaskUnread(task: BusHomeTask): Boolean {
        // 读一次 revision，让打开任务后行尾点能即时消失
        unreadRevision
        return busTaskIsUnread(task, unreadSeen[task.id])
    }

    private fun markTaskRead(task: BusHomeTask) {
        val host = hiddenHostId()
        if (host.isBlank()) return
        if (unreadHostId != host) {
            unreadHostId = host
            unreadSeen.clear()
            unreadSeen.putAll(loadUnreadSeen(host))
        }
        unreadSeen[task.id] = task.updatedAt
        saveUnreadSeen()
        unreadRevision++
    }

    /** 审批卡点整卡 / 「自定义回复…」都进会话页，输入框在那里 */
    private fun openApprovalTask(item: BusApprovalItem) {
        val task = homeView.tasks.firstOrNull { it.id == item.taskId } ?: return
        openBusChat(task)
    }

    /**
     * 外面筛选 Agent，进去直接聊：不再经过“新建任务”表单
     * 勾了唯一一个 Agent 就用它，否则用第一个可启动的；默认偏好后续再补
     */
    private fun openDraftChat() {
        val device = homeView.device ?: return
        val agents = startableAgents()
        val lastAgentKey = homeView.tasks.maxByOrNull { it.updatedAt }?.agentKey
        val agent = selectedAgentKeys.singleOrNull()
            ?.let { key -> agents.firstOrNull { it.key == key } }
            ?: agents.firstOrNull { it.key == lastAgentKey }
            ?: agents.firstOrNull()
            ?: return
        val project = homeView.defaultProject()
        val (model, effort) = defaultModelForAgent(agent)
        acquireModule<RouterModule>(RouterModule.MODULE_NAME).openPage(
            "bus_chat",
            JSONObject().apply {
                put("pageName", "bus_chat")
                put("taskId", "")
                put("agentId", device.agentId)
                put("hostId", hiddenHostId())
                put("hostName", device.name)
                put("databaseDir", databaseDir)
                put("source", agent.source)
                put("connectorId", agent.connectorId.orEmpty())
                put("agentKey", agent.key)
                put("agentName", agent.name)
                put("projectPath", project?.path.orEmpty())
                put("projectName", project?.name.orEmpty())
                put("projectsRoot", homeView.device?.projectsRoot.orEmpty())
                put("title", "新建任务")
                put("model", model)
                put("effort", effort)
                put("controllable", true)
                put("autoApprove", false)
                put("canAutoApprove", agent.canAutoApprove)
                if (demoActive) put("demoMode", "1")
            },
        )
    }

    private fun openNewTask() {
        val agents = startableAgents()
        val first = agents.firstOrNull()
        newTaskAgentKey = first?.key.orEmpty()
        val (model, effort) = first?.let { defaultModelForAgent(it) } ?: ("" to "")
        newTaskModelId = model
        newTaskEffort = effort
        newTaskProjectPath = homeView.defaultProject()?.path.orEmpty()
        newTaskPrompt = ""
        newTaskError = ""
        newTaskBusy = false
        newTaskKeyboardHeight = 0f
        showNewTaskModels = false
        showNewTaskSheet = true
        probeAgents()
    }

    private fun submitNewTask() {
        if (newTaskBusy) return
        val agent = startableAgents().firstOrNull { it.key == newTaskAgentKey }
        if (agent == null) {
            newTaskError = "请选择 Agent"
            return
        }
        val prompt = newTaskPrompt.trim()
        if (prompt.isEmpty()) {
            newTaskError = "请描述要做什么"
            return
        }
        val device = homeView.device
        if (device == null) {
            newTaskError = "电脑未连接"
            return
        }
        newTaskBusy = true
        newTaskError = ""
        sendCommand(
            retryKey = listOf(
                "startTask",
                device.agentId,
                agent.source,
                agent.connectorId.orEmpty(),
                newTaskProjectPath,
                prompt,
                newTaskModelId,
                newTaskEffort,
            ).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.startTask(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = device.agentId,
                    source = agent.source,
                    connectorId = agent.connectorId,
                    projectPath = newTaskProjectPath,
                    prompt = prompt,
                    model = newTaskModelId,
                    effort = newTaskEffort,
                )
            },
        ) { result ->
            setTimeout(pagerId, 0) {
                newTaskBusy = false
                when (result) {
                    is BusSendResult.Confirmed -> if (result.ok) {
                        showNewTaskSheet = false
                        showNewTaskModels = false
                        newTaskPrompt = ""
                        newTaskKeyboardHeight = 0f
                        setTimeout(pagerId, 800) { refreshBusHome() }
                        setTimeout(pagerId, 2_500) { refreshBusHome() }
                    } else {
                        newTaskError = result.error.ifBlank { "创建失败" }
                    }
                    is BusSendResult.Failed -> newTaskError = failedCommandMessage(result, "创建失败")
                    else -> newTaskError = result.message
                }
            }
        }
    }

    // ---------- 审批 ----------

    private fun toggleApprovalOption(item: BusApprovalItem, question: BusApprovalQuestion, label: String) {
        val key = busApprovalSelectionKey(item.key, question.id)
        val labels = busApprovalToggleOption(question, approvalSelection[key].orEmpty(), label)
        approvalSelection = approvalSelection + (key to labels)
    }

    private fun toggleApprovalDetail(key: String) {
        approvalExpandedDetails = if (key in approvalExpandedDetails) {
            approvalExpandedDetails - key
        } else {
            approvalExpandedDetails + key
        }
    }

    /**
     * 发送 approve
     *
     * 快照不会把已经处理过的请求撤掉，所以「处理过没有」由这里本地记；
     * 拒绝按协议不带 answers，批准把当前勾选项原样回给电脑
     */
    private fun answerApproval(item: BusApprovalItem, allow: Boolean, answers: Map<String, List<String>>) {
        val device = homeView.device ?: run {
            approvalError = "电脑未连接"
            return
        }
        if (approvalBusyKey.isNotEmpty()) return
        val requestKey = busApprovalContentKey(item)
        val current = approvalStates[item.key] ?: BusApprovalRequestState(requestKey, requestId = item.requestId)
        if (current.key != requestKey || !busApprovalCanAnswer(current.phase)) return
        val quickQuestion = item.questions.singleOrNull().takeIf { busApprovalQuickSend(item) }
        val canSend = when {
            !allow -> true
            busApprovalRequiresDirectReply(item) -> false
            quickQuestion != null -> {
                val selected = answers[quickQuestion.id]?.singleOrNull()
                selected != null && selected in quickQuestion.options.map { it.first }
            }
            item.questions.all { it.options.isEmpty() } -> true
            else -> busApprovalHasSelection(item, approvalSelection)
        }
        if (!canSend) return
        val submitting = busApprovalBeginAnswer(current)
        if (submitting == current) return
        approvalStates = approvalStates + (item.key to submitting)
        approvalBusyKey = item.key
        approvalError = ""
        val attempt = submitting.attempt
        val requestHost = device.agentId
        val sentAnswers = when {
            !allow -> emptyMap()
            quickQuestion != null -> answers
            else -> busApprovalAnswers(item, approvalSelection)
        }
        sendCommand(
            retryKey = busApprovalCommandRetryKey(requestHost, item.taskId, item.requestId),
            requireSamePayload = true,
            build = { id, createdAt ->
                BusCommands.approve(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = device.agentId,
                    taskId = item.taskId,
                    requestId = item.requestId,
                    allow = allow,
                    answers = sentAnswers,
                )
            },
        ) { result ->
            setTimeout(pagerId, 0) {
                if (!alive || approvalHostId != requestHost) return@setTimeout
                val ok = result is BusSendResult.Confirmed && result.ok
                // 发送器与首页读同一份原生快照；失败回执先对齐缺失事实，避免先闪错误再变失效
                if (!ok) refreshBusHome()
                val latest = approvalStates[item.key] ?: return@setTimeout
                if (latest.key != requestKey || latest.attempt != attempt) return@setTimeout
                if (approvalBusyKey == item.key) approvalBusyKey = ""
                val finished = busApprovalWithTerminalTime(
                    busApprovalFinishAnswer(latest, requestKey, attempt, ok),
                    latest,
                    currentTimeMillis(),
                )
                approvalStates = approvalStates + (item.key to finished)
                busApprovalNotice(latest, finished)?.let(::showApprovalNotice)
                if (ok) {
                    approvalAnswered = approvalAnswered + (item.key to allow)
                    clearApprovalSelection(item.key)
                    refreshBusHome()
                    setTimeout(pagerId, 800) { refreshBusHome() }
                } else {
                    approvalError = if (finished.phase == BusApprovalPhase.Invalid) {
                        ""
                    } else {
                        when (result) {
                            is BusSendResult.Confirmed -> result.error.ifBlank { "发送失败" }
                            is BusSendResult.Failed -> failedCommandMessage(result, "发送失败")
                            else -> result.message
                        }
                    }
                }
            }
        }
    }

    /**
     * 实时快照推进请求生命周期；缓存快照只还原内容，不能据缺失判定电脑先处理
     *
     * 同 requestId 的内容变化只重置可编辑状态；终态与在途回执不随内容复活
     */
    private fun reconcileApprovalState(next: BusHomeView, authoritative: Boolean) {
        val host = hiddenHostId()
        if (approvalHostId != host) {
            approvalHostId = host
            approvalAnswered = emptyMap()
            approvalStates = emptyMap()
            approvalCatalog = emptyMap()
            approvalSelection = emptyMap()
            approvalExpandedDetails = emptySet()
            approvalBusyKey = ""
            approvalError = ""
        }
        val live = next.approvalItems(emptySet()).associateBy { it.key }
        val catalog = approvalCatalog + live
        var states = approvalStates
        var selection = approvalSelection
        var answered = approvalAnswered
        var expanded = approvalExpandedDetails

        live.forEach { (key, item) ->
            val contentKey = busApprovalContentKey(item)
            val current = states[key]
            val observed = if (current == null) {
                BusApprovalRequestState(contentKey, attempt = 1, requestId = item.requestId)
            } else {
                busApprovalObserveContent(current, item.requestId, contentKey, authoritative)
            }
            val resetEditable = current == null ||
                current.requestId != item.requestId ||
                (current.key != contentKey && observed.phase == BusApprovalPhase.Pending)
            if (resetEditable) {
                selection = withoutApprovalSelection(item.key, selection)
                answered = answered - key
                expanded = expanded - key
            }
            states = states + (key to observed)
            selection = busApprovalSeedSelection(item.key, item.questions, selection)
        }

        catalog.forEach { (key, item) ->
            if (key in live) return@forEach
            val current = states[key] ?: return@forEach
            val observed = busApprovalWithTerminalTime(
                busApprovalObserveRequest(current, null, authoritative),
                current,
                currentTimeMillis(),
            )
            states = states + (key to observed)
            busApprovalNotice(current, observed)?.let(::showApprovalNotice)
            if (observed.phase != BusApprovalPhase.Pending &&
                observed.phase != BusApprovalPhase.Failed &&
                observed.phase != BusApprovalPhase.Submitting
            ) {
                selection = withoutApprovalSelection(item.key, selection)
                expanded = expanded - key
            }
        }

        val kept = busApprovalRetainedKeys(live.keys, states)
        val removed = (catalog.keys + states.keys).filter { it !in kept }
        removed.forEach { key ->
            answered = answered - key
            selection = selection.filterKeys { !it.startsWith("$key|") }
            expanded = expanded - key
            if (approvalBusyKey == key) approvalBusyKey = ""
        }
        approvalCatalog = catalog.filterKeys { it in kept }
        approvalStates = states.filterKeys { it in kept }
        approvalSelection = selection
        approvalAnswered = answered
        approvalExpandedDetails = expanded
    }

    private fun showApprovalNotice(message: String) {
        busBannerTitle = "审批更新"
        busBannerBody = message
        busBannerVisible = true
        setTimeout(pagerId, 2_500) { if (alive) busBannerVisible = false }
    }

    private fun clearApprovalSelection(itemKey: String) {
        approvalSelection = withoutApprovalSelection(itemKey, approvalSelection)
    }

    private fun withoutApprovalSelection(
        itemKey: String,
        selection: Map<String, List<String>>,
    ): Map<String, List<String>> {
        val prefix = busApprovalSelectionKey(itemKey, "")
        return selection.filterKeys { !it.startsWith(prefix) }
    }

    // ---------- Agent 重启（协议 3.9） ----------

    /** 「重试启动」先确认：重启会中断在跑、等审批、等回答的会话 */
    private fun requestRestartConnector(agentKey: String) {
        if (agentKey.isBlank() || restartBusy) return
        restartError = ""
        restartConfirmAgentKey = agentKey
    }

    private fun confirmRestartConnector() {
        val agentKey = restartConfirmAgentKey
        val device = homeView.device
        if (agentKey.isBlank()) return
        if (device == null) {
            restartError = "电脑未连接"
            return
        }
        if (!busCanRestartConnector(device.canRestartConnectors)) {
            restartError = "这台电脑的 Agent Host 还不支持重启"
            return
        }
        val (connector, connectorId) = busConnectorTarget(agentKey)
        restartBusy = true
        restartError = ""
        agentBusyKey = agentKey
        sendCommand(
            retryKey = listOf("restartConnector", device.agentId, connector, connectorId.orEmpty()).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.restartConnector(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = device.agentId,
                    connector = connector,
                    connectorId = connectorId,
                )
            },
        ) { result ->
            setTimeout(pagerId, 0) {
                restartBusy = false
                agentBusyKey = ""
                when (result) {
                    is BusSendResult.Confirmed -> if (result.ok) {
                        restartConfirmAgentKey = ""
                        refreshBusHome()
                        setTimeout(pagerId, 1_500) { refreshBusHome() }
                        setTimeout(pagerId, 5_000) { refreshBusHome() }
                    } else {
                        restartError = result.error.ifBlank { "重启失败" }
                    }
                    is BusSendResult.Failed -> restartError = failedCommandMessage(result, "重启失败")
                    else -> restartError = result.message
                }
            }
        }
    }

    private fun removeCurrentComputer() {
        if (removeBusy) return
        // 先记下 hostId：配对档案清掉之后就查不到它了
        val removedHostId = knownHostId()
        removeBusy = true
        removeError = ""
        val finish = {
            runCatching {
                acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).forget { ok ->
                    setTimeout(pagerId, 0) {
                        removeBusy = false
                        if (!ok) {
                            removeError = "移除失败，请重试"
                            return@setTimeout
                        }
                        runCatching { store?.clearRelayProfile() }
                        clearHostCache(removedHostId)
                        localHostName = ""
                        showRemoveComputer = false
                        showSettings = false
                        homeView = BusHomeView(device = null, agents = emptyList(), tasks = emptyList())
                        everLoaded = false
                        waitingTooLong = false
                        acquireModule<RouterModule>(RouterModule.MODULE_NAME).closePage()
                    }
                }
            }.onFailure {
                removeBusy = false
                removeError = it.message ?: "移除失败"
            }
        }
        if (removedHostId.isBlank()) {
            finish()
            return
        }
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).pairRemoveAgent(removedHostId) { status ->
                setTimeout(pagerId, 0) {
                    if (status != 204 && status != 404) {
                        removeBusy = false
                        removeError = if (status == 0) "电脑已断开，暂时无法移除" else "移除失败（$status）"
                        return@setTimeout
                    }
                    finish()
                }
            }
        }.onFailure {
            removeBusy = false
            removeError = it.message ?: "移除失败"
        }
    }

    /** bus:<hostId> 与 DSH 原生 relay:<hostId> 一起清；其他电脑/SSH 配置不动。 */
    private fun clearHostCache(hostId: String) {
        if (hostId.isBlank()) return
        val cleared = localBusCache?.let { runCatching { it.clearHost(hostId) }.isSuccess } == true
        if (!cleared) {
            runCatching { store?.clearBusCache(BusCacheScope.bus(hostId)) }
            runCatching { store?.clearBusCache(BusCacheScope.hiddenTasks(hostId)) }
            runCatching { store?.clearScope(BusCacheScope.relay(hostId)) }
        }
        runCatching { prefs()?.setItem(unreadSeenKey(hostId), "") }
        runCatching { prefs()?.setItem(unreadBaselineKey(hostId), "") }
        if (unreadHostId == hostId) {
            unreadHostId = ""
            unreadSeen.clear()
            unreadRevision++
        }
        if (this.hostId == hostId) {
            this.hostId = ""
            lastCachedSnapshot = ""
        }
    }

    private fun openProjectMenu(name: String, path: String) {
        if (path.isBlank() || homeView.device?.canRemoveProjects != true) return
        projectMenuName = name
        projectMenuPath = path
    }

    private fun closeProjectMenu() {
        projectMenuPath = ""
        projectMenuName = ""
    }

    private fun requestRemoveProject() {
        if (projectMenuPath.isBlank()) return
        removeProjectPath = projectMenuPath
        removeProjectError = ""
        closeProjectMenu()
        showRemoveProject = true
    }

    /** 协议 3.8：把项目从电脑端列表移出，成功后电脑发全量快照。 */
    private fun removeProject() {
        if (removeProjectBusy) return
        val path = removeProjectPath
        if (path.isBlank()) return
        val device = homeView.device ?: run {
            removeProjectError = "电脑未连接"
            return
        }
        removeProjectBusy = true
        removeProjectError = ""
        sendCommand(
            retryKey = listOf("removeProject", device.agentId, path).joinToString("|"),
            build = { id, createdAt ->
                BusCommands.removeProject(
                    commandId = id,
                    createdAt = createdAt,
                    agentId = device.agentId,
                    projectPath = path,
                )
            },
        ) { result ->
            setTimeout(pagerId, 0) {
                removeProjectBusy = false
                when (result) {
                    is BusSendResult.Confirmed -> if (result.ok) {
                        showRemoveProject = false
                        removeProjectPath = ""
                        // 先刷新一次，再等下一轮轮询收尾；重复移除已隐藏项目电脑回成功
                        refreshBusHome()
                        setTimeout(pagerId, 800) { refreshBusHome() }
                    } else {
                        removeProjectError = result.error.ifBlank { "移除失败" }
                    }
                    is BusSendResult.Failed -> removeProjectError = failedCommandMessage(result, "移除失败")
                    else -> removeProjectError = result.message
                }
            }
        }
    }

    /**
     * 统一发送入口：可重试的结果保留命令对象，下一次点击复用同一 id + createdAt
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

    private fun failedCommandMessage(result: BusSendResult.Failed, fallback: String): String = when {
        result.body.isNotBlank() -> "$fallback：${result.body}"
        result.status == 0 -> result.message
        else -> "$fallback（${result.status}）"
    }

    private fun setupGuideHost() {
        val spotlightHome = {
            val state = AgentBusGuideStore.session.state
            state is AgentBusGuideState.ShowingHomeAgent ||
                state is AgentBusGuideState.ShowingHomeNewTask
        }
        guideHost = GuideHost(
            pagerId = pagerId,
            pageScope = "home",
            page = { guidePageFrame() },
            isOverlayVisible = spotlightHome,
            isTargetVisible = spotlightHome,
            onSkip = { AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip) },
        ).apply {
            onChanged = {
                guideRevision++
                val state = GuideSessionStore.session.state
                if (state is GuideState.Failed) {
                    guideToast = when (state.reason) {
                        GuideFailure.TargetTimeout -> "引导目标没有出现，请重试"
                        GuideFailure.TargetLost -> "引导目标已变化，请重试"
                    }
                    setTimeout(pagerId, 4_000) {
                        if (alive) guideToast = ""
                    }
                }
            }
        }
        unsubscribeGuide = AgentBusGuideStore.observe {
            guideRevision++
            guideHost?.refresh()
        }
    }

    private fun startGuideDebug() {
        if (!guideDebugAvailable) return
        showSettings = false
        AgentBusGuideStore.start("agentbus-guide-${currentTimeMillis()}")
        guideRevision++
    }

    private fun setupPagedGuideProgress() {
        val preferences = prefs() ?: return
        val storage = GuidePreferencesStorage(preferences, keyPrefix = "bus_guide_progress_")
        pagedGuideProgressStorage = storage
        pagedGuideProgressRecorder = GuideProgressRecorder(
            storage = storage,
            specVersion = AgentBusPagedGuide.SPEC_VERSION,
            now = { currentTimeMillis() },
        )
    }

    // 引导埋点还没有接入真实上报，调试构建先打到控制台，便于手动核对事件顺序
    private fun setupGuideAnalytics() {
        pagedGuideAnalytics = GuideAnalyticsRecorder(
            GuideAnalyticsSink { event ->
                if (guideDebugAvailable) {
                    println(
                        "[guide] ${event.name} session=${event.sessionId} " +
                            "step=${event.stepId} index=${event.stepIndex} reason=${event.reason}",
                    )
                }
            },
        )
    }

    private fun setupPagedGuideObserver() {
        unsubscribePagedGuide?.invoke()
        unsubscribePagedGuide = GuideSessionStore.observe {
            val session = GuideSessionStore.session
            val index = pagedGuideIndex()
            if (session.sessionId == AgentBusPagedGuide.SESSION_ID) {
                pagedGuideProgressRecorder?.onSession(session)
                val restored = pagedGuideResumePending
                pagedGuideResumePending = false
                pagedGuideAnalytics?.onSession(session, restored = restored)
            }
            if (index == null) {
                if (pagedGuideLastAnimatedIndex != null) {
                    when (session.state) {
                        GuideState.Completed -> pagedGuideController.announce("引导已完成")
                        GuideState.Skipped -> pagedGuideController.announce("已退出引导")
                        else -> Unit
                    }
                }
                pagedGuideController.rowRef = null
                pagedGuideLastAnimatedIndex = null
            } else {
                val previous = pagedGuideLastAnimatedIndex
                if (previous != null && previous != index && pagedGuideController.rowRef != null) {
                    pagedGuideController.animateTo(index)
                    pagedGuideController.announce(
                        pagedGuideAnnouncement(AgentBusPagedGuide.pages, index),
                    )
                }
                pagedGuideLastAnimatedIndex = index
            }
            // 整页引导打开时把底层首页从无障碍树里拿掉，避免 TalkBack 读到
            // 列表/底栏这些被盖住的节点；用 visibility 而不是移除，保留布局与滚动
            pagedGuideActive = index != null
            pagedGuideRevision++
        }
    }

    private fun startPagedGuideDebug() {
        if (!guideDebugAvailable) return
        showSettings = false
        AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
        val saved = pagedGuideProgressStorage?.load(AgentBusPagedGuide.SESSION_ID)
        val resumeIndex = saved
            ?.takeIf {
                it.specVersion == AgentBusPagedGuide.SPEC_VERSION &&
                    it.status == GuideProgressStatus.IN_PROGRESS
            }
            ?.lastStepIndex
            ?.coerceIn(0, AgentBusPagedGuide.pages.lastIndex)
            ?: 0
        pagedGuideResumePending = resumeIndex > 0
        GuideSessionStore.start(
            AgentBusPagedGuide.SESSION_ID,
            AgentBusPagedGuide.steps,
            initialIndex = resumeIndex,
        )
        pagedGuideRevision++
    }

    // 首次进入首页自动展示整页引导；完成或跳过后不再打扰，未完成则回到上次页面
    private fun maybeAutoShowPagedGuide() {
        if (pagedGuideAutoChecked || !alive) return
        val storage = pagedGuideProgressStorage ?: return
        if (GuideSessionStore.session.currentMode != null) return
        // 跨页 Spotlight 引导进行中时不要抢当前画面
        when (AgentBusGuideStore.session.state) {
            AgentBusGuideState.Idle,
            AgentBusGuideState.Completed,
            AgentBusGuideState.Skipped -> Unit

            else -> return
        }
        if (showSettings || showAgentSheet || showNewTaskSheet) return
        pagedGuideAutoChecked = true
        val initialIndex = pagedGuideAutoStartIndex(
            progress = storage.load(AgentBusPagedGuide.SESSION_ID),
            specVersion = AgentBusPagedGuide.SPEC_VERSION,
            pageCount = AgentBusPagedGuide.pages.size,
        ) ?: return
        pagedGuideResumePending = initialIndex > 0
        GuideSessionStore.start(
            AgentBusPagedGuide.SESSION_ID,
            AgentBusPagedGuide.steps,
            initialIndex = initialIndex,
        )
        pagedGuideRevision++
    }

    private fun pagedGuideProgressLabel(): String {
        val progress = pagedGuideProgressStorage?.load(AgentBusPagedGuide.SESSION_ID)
            ?: return "未开始"
        if (progress.specVersion != AgentBusPagedGuide.SPEC_VERSION) return "版本已变化"
        return when (progress.status) {
            GuideProgressStatus.IN_PROGRESS -> "进行到第 ${progress.lastStepIndex + 1} 页"
            GuideProgressStatus.COMPLETED -> "已完成"
            GuideProgressStatus.SKIPPED -> "已跳过"
        }
    }

    private fun resetPagedGuideProgress() {
        pagedGuideProgressStorage?.clear(AgentBusPagedGuide.SESSION_ID)
        pagedGuideController.rowRef = null
        pagedGuideLastAnimatedIndex = null
        settingsPhonesRevision++
    }

    private fun pagedGuideIndex(): Int? {
        if (GuideSessionStore.session.currentMode != GuideMode.PAGED) return null
        return (GuideSessionStore.session.state as? GuideState.Active)?.stepIndex
    }

    private fun handlePagedGuideBack(): Boolean {
        val index = pagedGuideIndex() ?: return false
        if (index > 0) {
            GuideSessionStore.dispatch(GuideEvent.Previous)
        } else {
            GuideSessionStore.dispatch(GuideEvent.Skip)
        }
        return true
    }

    private fun guidePageFrame(): GuideFrame = GuideFrame(
        x = 0f,
        y = 0f,
        width = pagerData.pageViewWidth,
        height = pagerData.pageViewHeight,
    )

    private fun guideContent(): GuideContent = when (AgentBusGuideStore.session.state) {
        is AgentBusGuideState.ShowingHomeAgent -> GuideContent(
            title = "电脑与 Agent 状态",
            body = "这里查看电脑和 Agent 的在线状态，点头像可以管理 Agent。",
            primaryLabel = "下一步",
            secondaryLabel = "跳过",
            step = 1,
        )
        is AgentBusGuideState.ShowingHomeNewTask -> GuideContent(
            title = "从这里创建新任务",
            body = "需要电脑做事时，从这里选择 Agent 并创建新任务。",
            primaryLabel = "完成",
            secondaryLabel = "跳过",
            step = 3,
        )
        else -> GuideContent("", "", "", "")
    }

    private fun advanceGuide() {
        when (AgentBusGuideStore.session.state) {
            is AgentBusGuideState.ShowingHomeAgent -> {
                AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
                acquireModule<RouterModule>(RouterModule.MODULE_NAME).openPage(
                    "bus_chat",
                    JSONObject().apply {
                        put("pageName", "bus_chat")
                        put("guideMock", "1")
                        put("guideSessionId", AgentBusGuideStore.session.sessionId)
                    },
                )
            }
            is AgentBusGuideState.ShowingHomeNewTask -> AgentBusGuideStore.dispatch(AgentBusGuideEvent.Next)
            else -> Unit
        }
    }

    override fun pageDidAppear() {
        super.pageDidAppear()
        if (AgentBusGuideStore.session.state === AgentBusGuideState.ReturningHome) {
            AgentBusGuideStore.dispatch(AgentBusGuideEvent.HomeAppeared)
        }
        guideHost?.onPageAppeared()
        maybeAutoShowPagedGuide()
        // 从会话页返回时重新读一次标记，保证行尾点和服务端最新的 updatedAt 对齐
        refreshUnreadMarkers()
        syncTaskRows()
        BusChatRemoveUndo.consume()?.let(::showRemoveUndo)
        if (showAgentSheet || showNewTaskSheet) probeAgents()
    }

    override fun created() {
        super.created()
        // 首页所有尺寸都按画布 375 等比换算；created 先设一次，避免首屏用到默认值 1
        BusHomeTokens.updateHomeDesignScale(pagerData.pageViewWidth)
        guideDebugAvailable = runCatching {
            acquireModule<BridgeModule>(BridgeModule.MODULE_NAME).isDebugBuild()
        }.getOrDefault(false)
        setupGuideHost()
        setupPagedGuideProgress()
        setupGuideAnalytics()
        setupPagedGuideObserver()
        setupDemoMode()
        getBackPressHandler().addCallback(object : BackPressCallback() {
            override fun handleOnBackPressed() {
                if (guideHost?.onBackPressed() == true) return
                if (handlePagedGuideBack()) return
                when {
                    taskSwipeState.hasOpenRow() -> taskSwipeState.closeAll()
                    showThemePicker -> showThemePicker = false
                    showRemoveProject -> showRemoveProject = false
                    projectMenuPath.isNotEmpty() -> closeProjectMenu()
                    restartConfirmAgentKey.isNotEmpty() -> restartConfirmAgentKey = ""
                    showRenameComputer -> showRenameComputer = false
                    showRemoveComputer -> showRemoveComputer = false
                    showNewTaskModels -> showNewTaskModels = false
                    showNewTaskSheet -> showNewTaskSheet = false
                    showAddComputer -> showAddComputer = false
                    showLicenses -> showLicenses = false
                    showSettings -> showSettings = false
                    showDeviceSheet -> showDeviceSheet = false
                    showAgentSheet -> closeAgentSheet()
                    else -> acquireModule<RouterModule>(RouterModule.MODULE_NAME).closePage()
                }
            }
        })
        connectionMode = pageData.params.optString("connectionMode")
        databaseDir = pageData.params.optString("databaseDir")
        pendingOpenTaskId = pageData.params.optString("openTaskId")
        store = if (databaseDir.isEmpty()) {
            null
        } else {
            runCatching { createDshLocalStore("$databaseDir/dsh.db", null) }.getOrNull()
        }
        localBusCache = store?.let { runCatching { DshLocalBusSnapshotCache(it) }.getOrNull() }
        localHidden = localBusCache?.let { BusLocalHiddenTasks(it) }
        busCache = localBusCache?.let {
            runCatching { BusCache(it, nowIso = { BusCommands.createdAt() }) }.getOrNull()
        }
        // 冷启动（桌面图标进入）没有 connectionMode 参数；只要本机还存着配对档案，
        // 就按 relay 恢复连接，不能停在“没有电脑”让用户重新扫码。
        if (connectionMode.isEmpty()) {
            val profile = runCatching { store?.loadRelayProfile() }.getOrNull()
            if (profile != null) connectionMode = "relay"
        }
        val relayState = if (connectionMode == "relay") {
            runCatching { acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).status() }.getOrNull()
        } else {
            null
        }
        val initialHostId = if (connectionMode == "relay") relayState?.hostId.orEmpty() else knownHostId()
        // 走统一入口，冷启动预置 hostId 时也会恢复该电脑已保存的 Agent 筛选
        setActiveHost(initialHostId)
        localHostName = if (connectionMode == "relay") {
            relayState?.hostName.orEmpty()
        } else {
            runCatching { store?.loadRelayProfile()?.hostName }.getOrNull().orEmpty()
        }
        hasConnection = connectionMode.isNotEmpty()
        val savedView = runCatching {
            acquireModule<SharedPreferencesModule>(SharedPreferencesModule.MODULE_NAME)
                .getItem(BUS_VIEW_MODE_KEY)
        }.getOrNull()
        listViewMode = if (savedView == BUS_VIEW_PROJECTS) BUS_VIEW_PROJECTS else BUS_VIEW_RECENT
        viewMode = listViewMode
        themeOptions.clear()
        themeOptions.addAll(
            listOf(
                DshSettingsChoice("system", "跟随系统"),
                DshSettingsChoice("light", "浅色"),
                DshSettingsChoice("dark", "深色"),
                DshSettingsChoice("sunrise-sunset", "日出日落"),
            ),
        )
        setTimeout(pagerId, 50) { syncNavigationBarColor() }
        applyBodyState(homeView.tasks.size)
        // 冷启动：先用本地缓存渲染，再等网络快照覆盖
        restoreCachedHome()
        refreshBusHome()
        pollBusHome()
        pollBusNotify()
        connectIfNeeded()
        watchRelayState()
        setTimeout(pagerId, 2_000) {
            if (alive && settingsPhones.isEmpty()) loadSettingsPhones()
        }
        if (hasConnection) {
            setTimeout(pagerId, 8_000) {
                if (alive && homeView.device == null) {
                    waitingTooLong = true
                    // 到点还是没拿到快照，审批区不能再挂在「正在同步」上转圈：
                    // 这里放行，让它落到缺省页并说清是电脑没响应；
                    // 之后电脑真回快照了，applyHomeView 会把内容填回来
                    approvalLoading = false
                }
            }
        } else {
            // 压根没有连接（没配对、也没本地宿主）：没有任何一轮同步会成功，直接结束等待
            approvalLoading = false
        }
    }

    /** 从连接页进来时，探测连接已被拆掉，统一首页自己重新连上 Relay。 */
    private fun connectIfNeeded() {
        if (connectionMode != "relay") return
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).connect { refreshBusHome() }
        }
    }

    /** FR-4.6：监听连接阶段；被移除时清旧快照，由内联状态栏提供重新扫码入口 */
    private fun watchRelayState() {
        runCatching {
            acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).subscribe { state ->
                if (!alive) return@subscribe
                setTimeout(pagerId, 0) {
                    if (!alive) return@setTimeout
                    relayState = state
                    if (state.phase != DshRelayPhase.READY) syncedThisConnection = false
                    connectionNoticeRevision++
                    updateConnectionToast()
                    if (state.phase != DshRelayPhase.REMOVED || state.generation == removedHandledGeneration) {
                        return@setTimeout
                    }
                    removedHandledGeneration = state.generation
                    val removedHost = state.hostId
                    connectionMode = ""
                    hasConnection = false
                    homeView = BusHomeView(device = null, agents = emptyList(), tasks = emptyList())
                    approvalAnswered = emptyMap()
                    approvalStates = emptyMap()
                    approvalCatalog = emptyMap()
                    approvalSelection = emptyMap()
                    approvalExpandedDetails = emptySet()
                    approvalBusyKey = ""
                    approvalError = ""
                    approvalHostId = ""
                    syncTaskRows(force = true)
                    everLoaded = false
                    waitingTooLong = false
                    approvalLoading = false
                    showSettings = false
                    showDeviceSheet = false
                    showRemovePhone = false
                    showRevokeGroup = false
                    localHostName = ""
                    if (removedHost.isNotBlank()) {
                        runCatching { store?.clearRelayProfile(removedHost) }
                    }
                }
            }
        }
    }

    private fun connectionNotice(): BusConnectionNotice? {
        connectionNoticeRevision
        return busConnectionNotice(relayState, currentTimeMillis(), hasSnapshot = syncedThisConnection)
    }

    private fun updateConnectionToast() {
        val next = connectionNotice()
        val key = busConnectionNoticeKey(next, relayState.phase)
        if (key != connectionToastKey) {
            connectionToastKey = key
            connectionToastToken++
            val token = connectionToastToken
            connectionToast = next
            connectionToastDismissing = false
            if (next != null) {
                setTimeout(pagerId, 4_000) {
                    if (alive && token == connectionToastToken) connectionToastDismissing = true
                }
                setTimeout(pagerId, 4_250) {
                    if (alive && token == connectionToastToken) connectionToast = null
                }
            }
        } else if (next != null && !connectionToastDismissing) {
            connectionToast = next
        }
    }

    private fun retryConnectionNow() {
        runCatching { acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).retryNow() }
    }

    private fun refreshBusHome() {
        val demoJson = BusDemoController.snapshotJson()
        if (demoJson != null) {
            applyDemoHome(demoJson)
            return
        }
        val relay = acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME)
        val relayState = runCatching { relay.status() }.getOrNull()
        if (relayState != null) {
            this.relayState = relayState
            connectionNoticeRevision++
            updateConnectionToast()
        }
        val activeRelayHostId = relayState?.hostId.orEmpty()
        if (connectionMode == "relay") {
            if (activeRelayHostId.isBlank()) return
            // 原生 attach 可能晚于首页 created；等当前宿主确认后再恢复对应缓存
            if (hostId != activeRelayHostId) {
                setActiveHost(activeRelayHostId)
                restoreCachedHome()
            }
        }
        val json = runCatching { relay.busHomeJson() }.getOrNull() ?: return
        val element = runCatching { busParse(json) }.getOrNull() ?: return
        val next = buildHomeView(element) ?: return
        if (!busHomeSnapshotUsable(connectionMode, activeRelayHostId, next.device != null)) return
        if (connectionMode == "relay") {
            setActiveHost(activeRelayHostId)
        } else {
            resolveHostId(next)
        }
        val authoritative = connectionMode != "relay" || relayState?.phase == DshRelayPhase.READY
        applyHomeView(next, authoritative)
        updateConnectionToast()
        cacheSnapshot(json)
    }

    /** 演示快照同样走 BusStore 解析；不写真实缓存，也不动 Relay 状态。 */
    private fun applyDemoHome(json: String) {
        val element = runCatching { busParse(json) }.getOrNull() ?: return
        val next = buildHomeView(element) ?: return
                if (hostId != DemoBusData.HOST_ID) setActiveHost(DemoBusData.HOST_ID)
        applyHomeView(next, authoritative = true)
    }

    private fun setupDemoMode() {
        demoActive = BusDemoController.active
        if (!demoActive) return
        // Activity 重建后会话还在：重新挂订阅并立即应用当前快照
        attachDemoSnapshots()
        refreshBusHome()
    }

    private fun attachDemoSnapshots() {
        demoSnapshotUnsubscribe?.invoke()
        demoSnapshotUnsubscribe = BusDemoController.subscribeSnapshots {
            if (alive) refreshBusHome()
        }
    }

    private fun startDemoMode() {
        if (!guideDebugAvailable || BusDemoController.active) return
        showSettings = false
        AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
        connectionToast = null
        connectionToastDismissing = false
        BusDemoController.start { delayMs, action ->
            setTimeout(pagerId, delayMs.toInt()) { if (alive) action() }
        }
        demoActive = true
        attachDemoSnapshots()
        refreshBusHome()
    }

    private fun stopDemoMode() {
        if (!BusDemoController.active) return
        demoSnapshotUnsubscribe?.invoke()
        demoSnapshotUnsubscribe = null
        BusDemoController.stop()
        demoActive = false
        setActiveHost("")
        refreshBusHome()
    }

    /** 协议校验和映射都走 BusStore；坏快照返回 null，页面保持原状态。 */
    private fun buildHomeView(element: JsonElement): BusHomeView? = runCatching {
        val busStore = BusStore()
        if (busStore.applySnapshot(element) == null) return@runCatching null
        busStore.toHomeView().takeIf { it.device != null }
    }.getOrNull()

    private fun applyHomeView(next: BusHomeView, authoritative: Boolean) {
        syncedThisConnection = authoritative
        everLoaded = true
        waitingTooLong = false
        approvalLoading = false
        if (next != homeView) homeView = next
        runCatching {
            localHidden?.reconcile(
                hiddenHostId(),
                next.tasks.map { BusLocalTaskVersion(it.agentKey, it.id, it.updatedAt) },
            )
        }
        clearRemoveUndoIfRestored()
        // 已保存的 Agent 选择按电脑保留；Agent 暂时不可用时，下次可用仍恢复原选择
        if (selectedAgentKeys.isNotEmpty()) {
            val normalized = busReconcileSavedAgentFilter(
                selectedAgentKeys,
                busAgentSelectableKeys(next.agents),
            )
            if (normalized != selectedAgentKeys) {
                selectedAgentKeys = normalized
                persistAgentFilter()
            }
        }
        reconcileApprovalState(next, authoritative)
        initProjectCollapseIfNeeded()
        ensureUnreadBaseline(next)
        syncAgentStatusRevision(next.agents)
        syncTaskRows()
        openPendingTaskIfNeeded()
    }

    /** 通知点击落到首页后，用快照里的任务打开会话；openBusChat 会写已读标记。 */
    private fun openPendingTaskIfNeeded() {
        val taskId = pendingOpenTaskId
        if (taskId.isBlank()) return
        val task = homeView.tasks.firstOrNull { it.id == taskId } ?: return
        pendingOpenTaskId = ""
        openBusChat(task)
    }

    /** 当前 Relay 宿主由原生活动连接决定，不能由最近配对时间推断 */
    private fun currentRelayHostId(): String = runCatching {
        acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).status().hostId
    }.getOrDefault("")

    /** 当前电脑的稳定 id：Relay 当前连接优先，其次配对档案和路由参数 */
    private fun knownHostId(relayHostId: String = currentRelayHostId()): String {
        val profileHostId = runCatching { store?.loadRelayProfile()?.hostId }
            .getOrNull()
            .orEmpty()
        return busHomeKnownHostId(
            activeRelayHostId = relayHostId,
            profileHostId = profileHostId,
            routeHostId = pageData.params.optString("profileId"),
            defaultRemoteProfileId = DshSessionScope.DEFAULT_REMOTE_PROFILE_ID,
        )
    }

    private fun resolveHostId(view: BusHomeView) {
        val next = if (connectionMode == "relay") {
            currentRelayHostId()
        } else {
            knownHostId().ifEmpty { view.device?.agentId.orEmpty() }
        }
        if (next.isNotEmpty()) setActiveHost(next)
    }

    /** 切宿主时清掉旧电脑的页面上下文，撤销和滑动都不能跨电脑复用 */
    private fun setActiveHost(nextHostId: String) {
        if (nextHostId == hostId) return
        hostId = nextHostId
        lastCachedSnapshot = ""
        clearRemoveUndo()
        taskSwipeState.closeAll()
        homeView = BusHomeView(device = null, agents = emptyList(), tasks = emptyList())
        loadAgentFilter()
        collapsedProjects.clear()
        projectsInitialized = false
        everLoaded = false
        syncedThisConnection = false
        waitingTooLong = false
        taskListScrollY = 0f
        taskListRestoreOffset = 0f
        approvalLoading = true
        approvalScrolled = false
        approvalHostId = ""
        approvalAnswered = emptyMap()
        approvalStates = emptyMap()
        approvalCatalog = emptyMap()
        approvalSelection = emptyMap()
        approvalExpandedDetails = emptySet()
        approvalBusyKey = ""
        approvalError = ""
        retryCommands.clear()
        unreadHostId = ""
        unreadSeen.clear()
        unreadRevision++
        syncTaskRows(force = true)
    }

    private fun restoreCachedHome() {
        val cache = busCache ?: return
        val ids = linkedSetOf<String>()
        if (connectionMode == "relay") {
            // 原生当前宿主未知时不能拿“最近配对”的缓存冒充当前电脑
            currentRelayHostId().takeIf { it.isNotEmpty() }?.let { ids += it }
        } else {
            knownHostId().takeIf { it.isNotEmpty() }?.let { ids += it }
            hostId.takeIf { it.isNotEmpty() }?.let { ids += it }
        }
        for (id in ids) {
            setActiveHost(id)
            val entry = runCatching { cache.load(id) }.getOrNull() ?: continue
            val restored = buildHomeView(entry.snapshot) ?: continue
            if (!busHomeSnapshotUsable(connectionMode, id, restored.device != null)) continue
            applyHomeView(restored, authoritative = false)
            return
        }
    }

    private fun cacheSnapshot(json: String) {
        val cache = busCache ?: return
        if (connectionMode == "relay" && hostId != currentRelayHostId()) return
        val id = hostId
        if (id.isEmpty() || json == lastCachedSnapshot) return
        if (runCatching { cache.save(id, json) }.isSuccess) lastCachedSnapshot = json
    }

    private fun pollBusHome() {
        setTimeout(pagerId, 500) {
            if (!alive) return@setTimeout
            refreshBusHome()
            pollBusHome()
        }
    }

    /** FR-10.1：前台横幅。原生收到 notify 后留一份，这里取走并显示 3 秒。 */
    private fun pollBusNotify() {
        setTimeout(pagerId, 700) {
            if (!alive) return@setTimeout
            val raw = runCatching {
                acquireModule<DshRelayModule>(DshRelayModule.MODULE_NAME).busTakeNotify()
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val notify = runCatching { JSONObject(raw) }.getOrNull()
                if (notify != null) {
                    busBannerAgent = notify.optString("agentName")
                    busBannerTitle = BusPlainText.preview(notify.optString("title"), 80)
                    busBannerBody = BusPlainText.preview(notify.optString("body"), 60)
                    busBannerVisible = true
                    setTimeout(pagerId, 3_000) {
                        if (alive) busBannerVisible = false
                    }
                }
            }
            pollBusNotify()
        }
    }

    private fun syncNavigationBarColor() {
        // 导航栏本身保持透明（宿主已整屏沉浸），这里只按主题翻系统图标的明暗：
        // 浅色底用深色图标，深色底用浅色图标
        val argb = if (themeColors.isDark) 0xFF151517 else 0xFFF4F4F6
        runCatching {
            acquireModule<BridgeModule>(BridgeModule.MODULE_NAME)
                .setNavigationBarColor(argb, themeColors.isDark)
        }
    }

    override fun onThemeSynced() {
        syncNavigationBarColor()
    }

    override fun pageWillDestroy() {
        alive = false
        when (AgentBusGuideStore.session.state) {
            is AgentBusGuideState.ShowingHomeAgent,
            AgentBusGuideState.OpeningMockChat,
            AgentBusGuideState.ReturningHome,
            is AgentBusGuideState.ShowingHomeNewTask,
            -> AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip)
            else -> Unit
        }
        unsubscribeGuide?.invoke()
        unsubscribeGuide = null
        unsubscribePagedGuide?.invoke()
        unsubscribePagedGuide = null
        pagedGuideController.rowRef = null
        // 演示会话是进程级对象，页面重建后重新挂订阅；这里只退订当前页面
        demoSnapshotUnsubscribe?.invoke()
        demoSnapshotUnsubscribe = null
        // 整页引导不在这里写 skipped：页面销毁可能只是 Activity 重建，
        // 保留 in_progress 才能按持久化规则恢复；用户主动退出走跳过/完成
        guideHost?.onPageWillDestroy()
        guideHost = null
        guideAvatarRef = null
        guideFabRef = null
        runCatching {
            acquireModule<BridgeModule>(BridgeModule.MODULE_NAME)
                .setNavigationBarColor(0x00000000L, themeColors.isDark)
        }
        super.pageWillDestroy()
    }

    override fun body(): ViewBuilder {
        return {
            // 绑定值必须是单个可比较对象：这里只放「会改变结构」的东西
            // （Agent 多选、配色、有没有电脑）。视图模式只换列表区和左侧分段，
            // 放进 key 会把头像栈这类静态资源一起重建，切 tab 时会闪
            // 快照内容改的是 taskRows / 文案 lambda，不参与重建
            vbind({
                BusHomeBindKey(
                    pageWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                    selectedAgentKeys = this@DshBusHomePage.selectedAgentKeys,
                    palette = this@DshBusHomePage.palette(),
                    hasDevice = this@DshBusHomePage.homeView.device != null,
                    hasConnection = this@DshBusHomePage.hasConnection,
                )
            }) {
                // 旋转/分屏改了页宽时重算系数，key 变了整棵子树才会按新系数重建
                BusHomeTokens.updateHomeDesignScale(this@DshBusHomePage.pagerData.pageViewWidth)
                val p = this@DshBusHomePage.palette()
                val pageWidth = this@DshBusHomePage.pagerData.pageViewWidth
                val pageHeight = this@DshBusHomePage.pagerData.pageViewHeight
                View {
                    attr {
                        flex(1f)
                        flexDirectionColumn()
                        backgroundColor(p.bgBase)
                        paddingTop(
                            dshTopInset(
                                this@DshBusHomePage.pagerData.statusBarHeight,
                                this@DshBusHomePage.pagerData.safeAreaInsets.top,
                            ),
                        )
                    }

                    // 演示模式常驻标记：不覆盖内容，作为顶部第一行占位
                    vif({ this@DshBusHomePage.demoActive }) {
                        View {
                            attr {
                                width(pageWidth)
                                height(busHomePx(34f))
                                paddingLeft(busHomePx(20f))
                                paddingRight(busHomePx(20f))
                                flexDirectionRow()
                                alignItemsCenter()
                                backgroundColor(
                                    if (p.isDark) Color(0xFF352C52) else Color(0xFFEDE7FC),
                                )
                            }
                            Text {
                                attr {
                                    text("演示模式 · 本机示例数据")
                                    fontSize(busHomePx(12f))
                                    fontWeightMedium()
                                    color(Color(0xFF6F5AE8))
                                    flex(1f)
                                }
                            }
                            Text {
                                attr {
                                    text("退出")
                                    fontSize(busHomePx(12f))
                                    fontWeightMedium()
                                    color(Color(0xFF6F5AE8))
                                }
                                event { click { this@DshBusHomePage.stopDemoMode() } }
                            }
                        }
                    }

                    // ① 头部淡紫层（绝对定位、不吃触摸，压在其它内容下面）
                    BusHomeHeaderGlow(pageWidth = pageWidth, isDark = p.isDark)

                    // ② 顶部区：top-panel padding 6 20 12
                    View {
                        attr {
                            flexDirectionColumn()
                            // 整页引导打开时整块隐藏（保留布局），不让 TalkBack 读到里面的节点
                            visibility(!this@DshBusHomePage.pagedGuideActive)
                            paddingLeft(BusHomeTokens.spacePage)
                            paddingRight(BusHomeTokens.spacePage)
                            paddingTop(BusHomeSectionTokens.topPanelPaddingTop)
                            paddingBottom(BusHomeSectionTokens.topPanelPaddingBottom)
                        }
                        View {
                            attr {
                                width(busHomeCardWidth(pageWidth))
                                flexDirectionRow()
                                alignItemsCenter()
                                justifyContentSpaceBetween()
                            }
                            BusHomeDeviceEntry(
                                palette = p,
                                platformAsset = this@DshBusHomePage.devicePlatformAsset(),
                                online = this@DshBusHomePage.homeView.device?.online == true,
                                disabled = this@DshBusHomePage.deviceEntryDisabled(),
                                // 胶囊最多长到设置按钮左边为止（335 - 40 - 10）
                                maxWidth = busHomeCardWidth(pageWidth) -
                                    BusHomeSectionTokens.settingsSize - BusHomeTokens.gapControl,
                                title = { this@DshBusHomePage.deviceTitleText() },
                                pendingCount = { this@DshBusHomePage.visiblePendingCount() },
                                runningCount = { this@DshBusHomePage.visibleRunningCount() },
                                onClick = { this@DshBusHomePage.openDeviceSheet() },
                            )
                            BusHomeSettingsEntry(
                                palette = p,
                                onClick = { this@DshBusHomePage.openSettings() },
                            )
                        }
                        BusHomeListControls(
                            controlsWidth = busHomeCardWidth(pageWidth),
                            viewMode = { this@DshBusHomePage.viewMode },
                            palette = p,
                            agents = this@DshBusHomePage.homeView.agents,
                            selectedKeys = this@DshBusHomePage.selectedAgentKeys,
                            approveCount = { this@DshBusHomePage.openApprovalCount() },
                            agentsEmptyLabel = { this@DshBusHomePage.agentEntryLabel() },
                            agentAlert = { this@DshBusHomePage.agentAlertNow() },
                            onSelectView = { this@DshBusHomePage.selectListViewMode(it) },
                            onOpenAgentSheet = { this@DshBusHomePage.openAgentSheet() },
                            onAvatarRef = { ref ->
                                this@DshBusHomePage.guideAvatarRef = ref
                                this@DshBusHomePage.guideHost?.registerAnchor(
                                    id = "home.agentAvatar",
                                    ref = ref,
                                    shape = GuideHoleShape.RoundedRect(radius = busHomePx(22f), padding = 0f),
                                    padding = busHomePx(6f),
                                )
                            },
                            onAvatarLayoutChanged = { frame ->
                                this@DshBusHomePage.guideHost?.onAnchorLayoutChanged(
                                    id = "home.agentAvatar",
                                    frame = frame,
                                )
                            },
                            onAvatarDisappeared = {
                                this@DshBusHomePage.guideHost?.onAnchorDisappeared("home.agentAvatar")
                            },
                        )
                    }

                    View {
                        attr {
                            flex(1f)
                            flexDirectionColumn()
                            visibility(!this@DshBusHomePage.pagedGuideActive)
                        }
                        // ③ 列表区 / 审批区（共用顶部导航与底部栏，不新开页面）
                        vif({
                            this@DshBusHomePage.viewMode != BUS_VIEW_APPROVAL &&
                                this@DshBusHomePage.bodyState == BusHomeBodyState.Content
                        }) {
                            vbind({ this@DshBusHomePage.listRevision }) {
                                BusHomeTaskList(
                                    rows = this@DshBusHomePage.taskRows,
                                    cardWidth = busHomeCardWidth(pageWidth),
                                    rowWidth = busHomeRowWidth(pageWidth),
                                    palette = p,
                                    topFadeVisible = { this@DshBusHomePage.listScrolled },
                                    initialRenderRows = BUS_HOME_INITIAL_RENDER_ROWS,
                                    maxRenderedRows = BUS_HOME_MAX_RENDERED_ROWS,
                                    preloadHeight = pageHeight,
                                    initialContentOffset = this@DshBusHomePage.taskListRestoreOffset,
                                    onScrollY = {
                                        this@DshBusHomePage.taskListScrollY = it
                                        this@DshBusHomePage.listScrolled = it > 1f
                                    },
                                    swipeState = this@DshBusHomePage.taskSwipeState,
                                    swipeRevision = { this@DshBusHomePage.taskSwipeRevision },
                                    onOpenTask = { this@DshBusHomePage.openBusChat(it) },
                                    onRemoveTask = { this@DshBusHomePage.removeTask(it) },
                                    unread = { this@DshBusHomePage.isTaskUnread(it) },
                                    agentError = { this@DshBusHomePage.taskAgentError(it) },
                                    onToggleGroup = { key, expanded ->
                                        this@DshBusHomePage.setProjectExpanded(key, expanded)
                                    },
                                    onGroupMenu = { this@DshBusHomePage.openProjectMenu(it.name, it.path) },
                                )
                            }
                        }
                        vif({
                            this@DshBusHomePage.viewMode != BUS_VIEW_APPROVAL &&
                                this@DshBusHomePage.bodyState == BusHomeBodyState.DisabledComputer
                        }) {
                            // 没有电脑：保留改版前的「还没有连接电脑」空态与连接入口
                            BusHomeNoComputer(
                                palette = p,
                                onGuide = { this@DshBusHomePage.openDeviceSheet() },
                                onScan = { this@DshBusHomePage.openAddComputer() },
                                onSsh = { this@DshBusHomePage.openSshSetup() },
                            )
                        }
                        vif({
                            this@DshBusHomePage.viewMode != BUS_VIEW_APPROVAL &&
                                this@DshBusHomePage.bodyState == BusHomeBodyState.NoTasks
                        }) {
                            BusHomeEmptyTasks(palette = p, isDark = p.isDark)
                        }
                        vif({ this@DshBusHomePage.viewMode == BUS_VIEW_APPROVAL }) {
                            // 卡片序列 + 筛选段变化才重建整块；作答状态一律走 lambda，
                            // 否则每处理一张卡就整列重建、滚动位置丢失
                            vbind({ this@DshBusHomePage.approvalBindKey() }) {
                                BusApprovalBoard(
                                    items = this@DshBusHomePage.approvalItemsNow(),
                                    filter = this@DshBusHomePage.approvalFilter,
                                    answered = { this@DshBusHomePage.approvalAnswered },
                                    phases = { this@DshBusHomePage.approvalStates },
                                    expandedDetails = { this@DshBusHomePage.approvalExpandedDetails },
                                    selection = { this@DshBusHomePage.approvalSelection },
                                    busyKey = { this@DshBusHomePage.approvalBusyKey },
                                    error = { this@DshBusHomePage.approvalError },
                                    loading = { this@DshBusHomePage.approvalLoading },
                                    emptyTitle = { this@DshBusHomePage.approvalEmptyTitle() },
                                    emptySub = { this@DshBusHomePage.approvalEmptySub() },
                                    topFadeVisible = { this@DshBusHomePage.approvalScrolled },
                                    palette = p,
                                    onFilter = { this@DshBusHomePage.approvalFilter = it },
                                    onToggleOption = { item, question, label ->
                                        this@DshBusHomePage.toggleApprovalOption(item, question, label)
                                    },
                                    onAnswer = { item, allow, answers ->
                                        this@DshBusHomePage.answerApproval(item, allow, answers)
                                    },
                                    onOpenTask = { this@DshBusHomePage.openApprovalTask(it) },
                                    onToggleDetail = { this@DshBusHomePage.toggleApprovalDetail(it) },
                                    onScrollY = { this@DshBusHomePage.approvalScrolled = it > 1f },
                                )
                            }
                        }
                    }

                    // ④ 底部 160 渐隐 + ⑤ 悬浮栏（胶囊 + FAB），都是绝对定位
                    BusHomeBottomFade(isDark = p.isDark)
                    // hidden() 读的是普通函数，引导态或设置开合时靠 vbind 重建底栏
                    vbind({
                        this@DshBusHomePage.pagedGuideRevision
                        this@DshBusHomePage.pagedGuideIndex() != null
                    }) {
                        BusHomeBottomBar(
                            barWidth = busHomeCardWidth(pageWidth),
                            palette = p,
                            viewMode = { this@DshBusHomePage.viewMode },
                            badgeCount = { this@DshBusHomePage.openApprovalCount() },
                            hidden = {
                                this@DshBusHomePage.showSettings ||
                                    this@DshBusHomePage.pagedGuideIndex() != null
                            },
                            fabEnabled = this@DshBusHomePage.homeView.device != null,
                            onSelectListView = { this@DshBusHomePage.selectListView() },
                            onSelectApprovalView = { this@DshBusHomePage.selectApprovalView() },
                            onNewTask = { this@DshBusHomePage.openDraftChat() },
                            onFabRef = { ref ->
                                this@DshBusHomePage.guideFabRef = ref
                                this@DshBusHomePage.guideHost?.registerAnchor(
                                    id = "home.newTask",
                                    ref = ref,
                                    shape = GuideHoleShape.Circle(padding = 0f),
                                    padding = busHomePx(6f),
                                )
                            },
                            onFabLayoutChanged = { frame ->
                                this@DshBusHomePage.guideHost?.onAnchorLayoutChanged(
                                    id = "home.newTask",
                                    frame = frame,
                                )
                            },
                            onFabDisappeared = {
                                this@DshBusHomePage.guideHost?.onAnchorDisappeared("home.newTask")
                            },
                        )
                    }
                    vif({ this@DshBusHomePage.guideToast.isNotEmpty() }) {
                        View {
                            attr {
                                absolutePositionAllZero()
                                zIndex(80)
                                alignItemsCenter()
                                justifyContentFlexEnd()
                                paddingBottom(busHomePx(118f))
                                touchEnable(false)
                            }
                            View {
                                attr {
                                    backgroundColor(Color(0xCC24222A))
                                    borderRadius(busHomePx(12f))
                                    paddingLeft(busHomePx(14f))
                                    paddingRight(busHomePx(14f))
                                    paddingTop(busHomePx(10f))
                                    paddingBottom(busHomePx(10f))
                                    alignItemsCenter()
                                }
                                Text {
                                    attr {
                                        text(this@DshBusHomePage.guideToast)
                                        fontSize(busHomePx(14f))
                                        color(Color(0xFFFFFFFF))
                                    }
                                }
                            }
                        }
                    }
                    BusHomeRemoveUndoBar(
                        pageWidth = pageWidth,
                        palette = p,
                        visible = { this@DshBusHomePage.removeUndo != null },
                        onUndo = { this@DshBusHomePage.undoRemove() },
                    )
                    BusHomeConnectionNotice(
                        pageWidth = pageWidth,
                        palette = p,
                        notice = { this@DshBusHomePage.connectionToast },
                        dismissing = { this@DshBusHomePage.connectionToastDismissing },
                        undoVisible = { this@DshBusHomePage.removeUndo != null },
                        onAction = {
                            when (this@DshBusHomePage.connectionToast?.kind) {
                                BusConnectionNoticeKind.Reconnecting -> this@DshBusHomePage.retryConnectionNow()
                                BusConnectionNoticeKind.Removed -> this@DshBusHomePage.openAddComputer()
                                else -> Unit
                            }
                        },
                    )
                    // 条件里带上 revision：pagedGuideIndex 本身不可观察，
                    // 翻页/结束要靠 revision 触发重新求值
                    vif({
                        this@DshBusHomePage.pagedGuideRevision >= 0 &&
                            this@DshBusHomePage.pagedGuideIndex() != null
                    }) {
                        vbind({ GuideSessionStore.session.sessionId }) {
                            PagedGuideOverlay(
                                pages = AgentBusPagedGuide.pages,
                                currentIndex = { this@DshBusHomePage.pagedGuideIndex() ?: 0 },
                                revision = { this@DshBusHomePage.pagedGuideRevision },
                                page = this@DshBusHomePage.guidePageFrame(),
                                topInset = dshTopInset(
                                    this@DshBusHomePage.pagerData.statusBarHeight,
                                    this@DshBusHomePage.pagerData.safeAreaInsets.top,
                                ),
                                bottomInset = this@DshBusHomePage.pagerData.safeAreaInsets.bottom,
                                controller = this@DshBusHomePage.pagedGuideController,
                                onPageChanged = { index ->
                                    val session = GuideSessionStore.session
                                    GuideSessionStore.dispatch(
                                        GuideEvent.PagedPageChanged(
                                            sessionId = session.sessionId,
                                            stepId = session.stepId,
                                            generation = session.generation,
                                            index = index,
                                        ),
                                    )
                                },
                                onComplete = { GuideSessionStore.dispatch(GuideEvent.Complete) },
                                onSkip = { GuideSessionStore.dispatch(GuideEvent.Skip) },
                            )
                        }
                    }
                    vif({
                        this@DshBusHomePage.guideRevision >= 0 &&
                            this@DshBusHomePage.guideHost?.showsOverlay == true
                    }) {
                        vbind({
                            GuideHomeOverlayBinding(
                                revision = this@DshBusHomePage.guideRevision,
                                width = this@DshBusHomePage.pagerData.pageViewWidth,
                                height = this@DshBusHomePage.pagerData.pageViewHeight,
                            )
                        }) {
                            val host = this@DshBusHomePage.guideHost ?: return@vbind
                            GuideOverlay(
                                content = this@DshBusHomePage.guideContent(),
                                page = this@DshBusHomePage.guidePageFrame(),
                                hole = host.hole,
                                safeArea = this@DshBusHomePage.guidePageFrame().let { page ->
                                    val top = dshTopInset(
                                        this@DshBusHomePage.pagerData.statusBarHeight,
                                        this@DshBusHomePage.pagerData.safeAreaInsets.top,
                                    )
                                    GuideFrame(
                                        page.x,
                                        top,
                                        page.width,
                                        (page.bottom - top - this@DshBusHomePage.pagerData.safeAreaInsets.bottom)
                                            .coerceAtLeast(0f),
                                    )
                                },
                                onPrimary = { this@DshBusHomePage.advanceGuide() },
                                onSkip = { AgentBusGuideStore.dispatch(AgentBusGuideEvent.Skip) },
                            )
                        }
                    }
                }
            }

            // Agent 面板（多选 + 展开能力矩阵 + 报错行重试）
            vif({ this@DshBusHomePage.showAgentSheet }) {
                vbind({ this@DshBusHomePage.agentSheetBindKey() }) {
                    BusAgentSheet(
                        agents = this@DshBusHomePage.homeView.agents,
                        palette = this@DshBusHomePage.palette(),
                        pageWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                        pageHeight = this@DshBusHomePage.pagerData.pageViewHeight,
                        canRestartConnectors = busCanRestartConnector(
                            this@DshBusHomePage.homeView.device?.canRestartConnectors == true,
                        ),
                        selectedKeys = { this@DshBusHomePage.selectedAgentKeys },
                        expandedKey = { this@DshBusHomePage.agentExpandedKey },
                        busyKey = { this@DshBusHomePage.agentBusyKey },
                        errorKey = { this@DshBusHomePage.agentErrorKey },
                        onClose = { this@DshBusHomePage.closeAgentSheet() },
                        onToggle = { this@DshBusHomePage.toggleAgentSelection(it) },
                        onSelectAll = { this@DshBusHomePage.selectAllAgents() },
                        onExpand = { this@DshBusHomePage.toggleAgentExpanded(it) },
                        onRestart = { this@DshBusHomePage.requestRestartConnector(it) },
                        // 「查看详情」就是长按浮层那一块：没有单独的 Agent 详情页
                        onOpenDetail = { this@DshBusHomePage.agentErrorKey = it },
                        onShowError = { this@DshBusHomePage.agentErrorKey = it },
                        onHideError = { this@DshBusHomePage.agentErrorKey = "" },
                    )
                }
            }

            // 电脑面板（当前设备行 + 添加电脑入口）
            vif({ this@DshBusHomePage.showDeviceSheet }) {
                vbind({ this@DshBusHomePage.homeView.device to this@DshBusHomePage.localHostName }) {
                    BusDeviceSheet(
                        device = this@DshBusHomePage.homeView.device?.let { device ->
                            device.copy(name = this@DshBusHomePage.currentComputerName())
                        },
                        pendingCount = this@DshBusHomePage.visiblePendingCount(),
                        runningCount = this@DshBusHomePage.visibleRunningCount(),
                        palette = this@DshBusHomePage.palette(),
                        pageWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                        pageHeight = this@DshBusHomePage.pagerData.pageViewHeight,
                        onClose = { this@DshBusHomePage.showDeviceSheet = false },
                        onAddComputer = { this@DshBusHomePage.openAddComputer() },
                    )
                }
            }

            vif({ this@DshBusHomePage.busBannerVisible }) {
                View {
                    attr {
                        positionType(FlexPositionType.ABSOLUTE)
                        top(
                            dshTopInset(
                                this@DshBusHomePage.pagerData.statusBarHeight,
                                this@DshBusHomePage.pagerData.safeAreaInsets.top,
                            ) + busHomePx(8f),
                        )
                        left(busHomePx(12f))
                        right(busHomePx(12f))
                        borderRadius(busHomePx(14f))
                        backgroundColor(this@DshBusHomePage.palette().surface)
                        paddingLeft(busHomePx(14f))
                        paddingRight(busHomePx(14f))
                        paddingTop(busHomePx(11f))
                        paddingBottom(busHomePx(11f))
                    }
                    Text {
                        attr {
                            text(this@DshBusHomePage.busBannerAgent)
                            fontSize(busHomePx(11f))
                            color(this@DshBusHomePage.palette().textTertiary)
                            lines(1)
                            textOverFlowTail()
                        }
                    }
                    Text {
                        attr {
                            text(this@DshBusHomePage.busBannerTitle)
                            fontSize(busHomePx(13.5f))
                            fontWeightSemiBold()
                            color(this@DshBusHomePage.palette().textPrimary)
                            marginTop(busHomePx(2f))
                            lines(1)
                            textOverFlowTail()
                        }
                    }
                    Text {
                        attr {
                            text(this@DshBusHomePage.busBannerBody)
                            fontSize(busHomePx(12f))
                            lineHeight(busHomePx(17f))
                            color(this@DshBusHomePage.palette().textSecondary)
                            marginTop(busHomePx(2f))
                            lines(2)
                            textOverFlowTail()
                        }
                    }
                }
            }

            vif({ this@DshBusHomePage.showSettings }) {
                vbind({ this@DshBusHomePage.settingsPhonesRevision }) {
                this.BusSettingsOverlay(
                    computers = this@DshBusHomePage.settingsComputers(),
                    phones = this@DshBusHomePage.settingsPhones,
                    phonesError = this@DshBusHomePage.settingsPhonesError,
                    phonesLoading = this@DshBusHomePage.settingsPhonesLoading,
                    agents = this@DshBusHomePage.homeView.agents,
                    themeModeLabel = { dshThemeModeLabel(this@DshBusHomePage.themeMode) },
                    statusBarHeight = dshTopInset(
                        this@DshBusHomePage.pagerData.statusBarHeight,
                        this@DshBusHomePage.pagerData.safeAreaInsets.top,
                    ),
                    pageWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                    colors = { this@DshBusHomePage.themeColors },
                    onClose = { this@DshBusHomePage.showSettings = false },
                    onAddComputer = { this@DshBusHomePage.openAddComputer() },
                    onSwitchComputer = { this@DshBusHomePage.switchComputer(it.id) },
                    onRenameComputer = { this@DshBusHomePage.openRenameComputer() },
                    onRemoveComputer = {
                        this@DshBusHomePage.removeError = ""
                        this@DshBusHomePage.showRemoveComputer = true
                    },
                    onRemovePhone = { this@DshBusHomePage.askRemovePhone(it) },
                    onRevokeGroup = { this@DshBusHomePage.askRevokeGroup() },
                    onPickTheme = { this@DshBusHomePage.showThemePicker = true },
                    showGuideDebug = this@DshBusHomePage.guideDebugAvailable,
                    onStartGuide = { this@DshBusHomePage.startGuideDebug() },
                    pagedGuideProgressLabel = this@DshBusHomePage.pagedGuideProgressLabel(),
                    onStartPagedGuide = { this@DshBusHomePage.startPagedGuideDebug() },
                    onResetPagedGuide = { this@DshBusHomePage.resetPagedGuideProgress() },
                    demoActive = this@DshBusHomePage.demoActive,
                    onToggleDemo = {
                        if (this@DshBusHomePage.demoActive) {
                            this@DshBusHomePage.stopDemoMode()
                        } else {
                            this@DshBusHomePage.startDemoMode()
                        }
                    },
                    onOpenLicenses = { this@DshBusHomePage.showLicenses = true },
                    showLicenses = { this@DshBusHomePage.showLicenses },
                    onCloseLicenses = { this@DshBusHomePage.showLicenses = false },
                )
                }
            }
            vif({ this@DshBusHomePage.showAddComputer }) {
                BusAddComputerSheet(
                    busy = this@DshBusHomePage.addComputerBusy,
                    error = this@DshBusHomePage.addComputerError,
                    replaceHint = this@DshBusHomePage.homeView.device != null,
                    colors = this@DshBusHomePage.themeColors,
                    onClose = { this@DshBusHomePage.showAddComputer = false },
                    onScan = { this@DshBusHomePage.scanAddComputer() },
                    onSsh = { this@DshBusHomePage.openSshSetup() },
                )
            }
            vif({ this@DshBusHomePage.showNewTaskSheet }) {
                BusNewTaskSheet(
                    agents = this@DshBusHomePage.startableAgents(),
                    projects = this@DshBusHomePage.homeView.projects,
                    selectedAgentKey = { this@DshBusHomePage.newTaskAgentKey },
                    selectedProjectPath = { this@DshBusHomePage.newTaskProjectPath },
                    modelLabel = { this@DshBusHomePage.newTaskModelLabel() },
                    modelEnabled = { this@DshBusHomePage.newTaskHasModels() },
                    modelListVisible = { this@DshBusHomePage.showNewTaskModels },
                    modelOptions = { this@DshBusHomePage.newTaskModels() },
                    selectedModelId = { this@DshBusHomePage.newTaskModelId },
                    selectedEffort = { this@DshBusHomePage.newTaskEffort },
                    agentName = { this@DshBusHomePage.newTaskAgentName() },
                    busy = { this@DshBusHomePage.newTaskBusy },
                    error = { this@DshBusHomePage.newTaskError },
                    canSubmit = { this@DshBusHomePage.newTaskPrompt.trim().isNotEmpty() },
                    keyboardHeight = { this@DshBusHomePage.newTaskKeyboardHeight },
                    colors = this@DshBusHomePage.themeColors,
                    onClose = {
                        this@DshBusHomePage.showNewTaskSheet = false
                        this@DshBusHomePage.showNewTaskModels = false
                        this@DshBusHomePage.newTaskKeyboardHeight = 0f
                    },
                    onSelectAgent = { this@DshBusHomePage.selectNewTaskAgent(it) },
                    onSelectProject = { this@DshBusHomePage.newTaskProjectPath = it },
                    onPromptChange = { this@DshBusHomePage.newTaskPrompt = it },
                    onModelClick = { this@DshBusHomePage.toggleNewTaskModels() },
                    onSelectModel = { this@DshBusHomePage.selectNewTaskModel(it) },
                    onSelectEffort = { this@DshBusHomePage.selectNewTaskEffort(it) },
                    onKeyboardHeightChange = { this@DshBusHomePage.newTaskKeyboardHeight = it },
                    onSubmit = { this@DshBusHomePage.submitNewTask() },
                )
            }
            vif({ this@DshBusHomePage.showThemePicker }) {
                DshSettingsChoicePicker(
                    title = "外观",
                    options = { this@DshBusHomePage.themeOptions },
                    selectedValue = { this@DshBusHomePage.themePreferenceValue() },
                    busy = { false },
                    onClose = { this@DshBusHomePage.showThemePicker = false },
                    onSelect = { this@DshBusHomePage.applyTheme(it.value) },
                    colors = { this@DshBusHomePage.themeColors },
                )
            }
            vif({ this@DshBusHomePage.projectMenuPath.isNotEmpty() }) {
                BusProjectMenuSheet(
                    name = this@DshBusHomePage.projectMenuName,
                    c = this@DshBusHomePage.themeColors,
                    onClose = { this@DshBusHomePage.closeProjectMenu() },
                    onRemove = { this@DshBusHomePage.requestRemoveProject() },
                )
            }
            DshSessionConfirmDialog(
                visible = { this@DshBusHomePage.showRemoveProject },
                title = BUS_REMOVE_PROJECT_CONFIRM_TITLE,
                message = BUS_REMOVE_PROJECT_CONFIRM_MESSAGE,
                busyLabel = "移除中...",
                confirmLabel = "从列表移除",
                confirmColor = { this@DshBusHomePage.themeColors.stateErrorPrimary },
                busy = { this@DshBusHomePage.removeProjectBusy },
                error = { this@DshBusHomePage.removeProjectError },
                onCancel = {
                    this@DshBusHomePage.showRemoveProject = false
                    this@DshBusHomePage.removeProjectError = ""
                    this@DshBusHomePage.removeProjectPath = ""
                },
                onConfirm = { this@DshBusHomePage.removeProject() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
            )
            DshSessionConfirmDialog(
                visible = { this@DshBusHomePage.restartConfirmAgentKey.isNotEmpty() },
                title = BUS_RESTART_CONNECTOR_CONFIRM_TITLE,
                message = BUS_RESTART_CONNECTOR_CONFIRM_MESSAGE,
                busyLabel = "重启中...",
                confirmLabel = "重启",
                confirmColor = { this@DshBusHomePage.themeColors.stateErrorPrimary },
                busy = { this@DshBusHomePage.restartBusy },
                error = { this@DshBusHomePage.restartError },
                onCancel = {
                    this@DshBusHomePage.restartConfirmAgentKey = ""
                    this@DshBusHomePage.restartError = ""
                },
                onConfirm = { this@DshBusHomePage.confirmRestartConnector() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
            )
            DshSessionRenameDialog(
                visible = { this@DshBusHomePage.showRenameComputer },
                draft = { this@DshBusHomePage.renameDraft },
                busy = { this@DshBusHomePage.renameBusy },
                error = { this@DshBusHomePage.renameError },
                onDraftChange = { this@DshBusHomePage.renameDraft = it },
                onCancel = { this@DshBusHomePage.showRenameComputer = false },
                onSave = { this@DshBusHomePage.saveComputerName() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
                title = "重命名电脑",
                placeholder = "电脑名称",
            )
            DshSessionConfirmDialog(
                visible = { this@DshBusHomePage.showRemoveComputer },
                title = "移除这台电脑?",
                message = "移除后需要重新扫码配对；电脑上的 Agent 和任务不会被删除。",
                busyLabel = "移除中...",
                confirmLabel = "移除连接",
                confirmColor = { this@DshBusHomePage.themeColors.stateErrorPrimary },
                busy = { this@DshBusHomePage.removeBusy },
                error = { this@DshBusHomePage.removeError },
                onCancel = {
                    this@DshBusHomePage.showRemoveComputer = false
                    this@DshBusHomePage.removeError = ""
                },
                onConfirm = { this@DshBusHomePage.removeCurrentComputer() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
            )
            DshSessionConfirmDialog(
                visible = { this@DshBusHomePage.showRemovePhone },
                title = "移除这台手机?",
                message = "移除后，这台手机需要重新扫码才能连上；其他手机不受影响。",
                busyLabel = "移除中...",
                confirmLabel = "移除手机",
                confirmColor = { this@DshBusHomePage.themeColors.stateErrorPrimary },
                busy = { this@DshBusHomePage.removePhoneBusy },
                error = { this@DshBusHomePage.removePhoneError },
                onCancel = {
                    this@DshBusHomePage.showRemovePhone = false
                    this@DshBusHomePage.removePhoneError = ""
                },
                onConfirm = { this@DshBusHomePage.removePhone() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
            )
            DshSessionConfirmDialog(
                visible = { this@DshBusHomePage.showRevokeGroup },
                title = "解散整组?",
                message = "所有手机和这台电脑都会回到未配对状态，需要重新扫码。",
                busyLabel = "解散中...",
                confirmLabel = "解散整组",
                confirmColor = { this@DshBusHomePage.themeColors.stateErrorPrimary },
                busy = { this@DshBusHomePage.revokeGroupBusy },
                error = { this@DshBusHomePage.revokeGroupError },
                onCancel = {
                    this@DshBusHomePage.showRevokeGroup = false
                    this@DshBusHomePage.revokeGroupError = ""
                },
                onConfirm = { this@DshBusHomePage.revokeGroup() },
                pageViewWidth = this@DshBusHomePage.pagerData.pageViewWidth,
                colors = { this@DshBusHomePage.themeColors },
            )
        }
    }

    companion object {
        private const val BUS_VIEW_MODE_KEY = "bus_home_view_mode"

        /** 首屏最多先建多少行；400 个任务的其余行按滚动创建。 */
        private const val BUS_HOME_INITIAL_RENDER_ROWS = 20

        /** 列表里最多保留多少行节点。 */
        private const val BUS_HOME_MAX_RENDERED_ROWS = 60
    }
}


/** vbind 绑定值：只放会改变页面结构的字段，任一变化都会重建主页内容 */
private data class BusHomeBindKey(
    val pageWidth: Float,
    val selectedAgentKeys: Set<String>,
    val palette: BusHomePalette,
    val hasDevice: Boolean,
    val hasConnection: Boolean,
)

private data class GuideHomeOverlayBinding(
    val revision: Int,
    val width: Float,
    val height: Float,
)

/** 「按项目」组标题菜单；目前只有协议 3.8 的移出列表一项。 */
private fun ViewContainer<*, *>.BusProjectMenuSheet(
    name: String,
    c: DshColorTokens,
    onClose: () -> Unit,
    onRemove: () -> Unit,
) {
    DshBottomSheet(
        colors = { c },
        onClose = onClose,
        initialDetent = DshSheetDetent.MEDIUM,
        panelHeight = 220f,
        panelBackground = { c.bgBase },
    ) {
        View {
            attr {
                height(busHomePx(42f))
                flexDirectionRow()
                alignItemsCenter()
                paddingLeft(busHomePx(20f))
                paddingRight(busHomePx(20f))
                marginTop(busHomePx(6f))
            }
            Text {
                attr {
                    text(name.ifBlank { "项目" })
                    fontSize(busHomePx(15f))
                    fontWeightBold()
                    color(c.labelPrimary)
                    flex(1f)
                    lines(1)
                }
            }
            View {
                attr {
                    size(busHomePx(30f), busHomePx(30f))
                    borderRadius(busHomePx(15f))
                    backgroundColor(homeSurface(c))
                    alignItemsCenter()
                    justifyContentCenter()
                }
                event { click { onClose() } }
                Image {
                    attr {
                        src(ImageUri.commonAssets("x.svg"))
                        size(busHomePx(13f), busHomePx(13f))
                        tintColor(c.labelSecondary)
                    }
                }
            }
        }
        View {
            attr {
                marginTop(busHomePx(8f))
                marginLeft(busHomePx(20f))
                marginRight(busHomePx(20f))
                height(busHomePx(52f))
                borderRadius(busHomePx(14f))
                backgroundColor(homeSurface(c))
                alignItemsCenter()
                paddingLeft(busHomePx(16f))
            }
            event { click { onRemove() } }
            Text {
                attr {
                    text("从列表移除项目")
                    fontSize(busHomePx(15f))
                    fontWeightMedium()
                    color(c.stateErrorPrimary)
                }
            }
        }
    }
}

private fun homeSurface(c: DshColorTokens): Color =
    if (c.isDark) Color(0xFF2A2A31) else Color(0xFFF5F5F5)

/** 把 Kuikly relay / timer 适配成 BusCommandSender 的平台无关边界；演示态优先走进程内会话。 */
private class HomeBusCommandTransport(
    private val relay: DshRelayModule,
    private val pagerId: String,
) : BusCommandTransport {
    override fun send(json: String, onAck: (BusCommandAck) -> Unit) {
        if (BusDemoController.sendCommand(json, onAck)) return
        relay.busCommand(json) { ack -> onAck(BusCommandAck(ack.status, ack.body)) }
    }

    override fun snapshotJson(): String? =
        BusDemoController.snapshotJson() ?: runCatching { relay.busHomeJson() }.getOrNull()

    override fun schedule(delayMs: Long, action: () -> Unit) {
        if (BusDemoController.schedule(delayMs, action)) return
        setTimeout(pagerId, delayMs.toInt()) { action() }
    }
}
