package com.kuikagentbus.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/** 快照里用于恢复隐藏任务的最小身份 */
internal data class BusLocalTaskVersion(
    val agentId: String,
    val taskId: String,
    val updatedAt: String,
)

/** FR-5.6：只存在手机上的任务隐藏基线 */
internal data class BusLocalHiddenTask(
    val agentId: String,
    val taskId: String,
    val updatedAt: String,
)

/** 当前 Relay 连接优先于“最近配对”档案，避免切换后仍按旧电脑写本机状态 */
internal fun busHomeKnownHostId(
    activeRelayHostId: String,
    profileHostId: String,
    routeHostId: String,
    defaultRemoteProfileId: String,
): String {
    if (activeRelayHostId.isNotEmpty()) return activeRelayHostId
    if (profileHostId.isNotEmpty()) return profileHostId
    return routeHostId.takeIf { it.isNotEmpty() && it != defaultRemoteProfileId }.orEmpty()
}

/** Relay 隐藏基线只认当前连接；状态未就绪时返回空，禁止回退到旧档案 */
internal fun busHomeHiddenHostId(
    connectionMode: String,
    activeRelayHostId: String,
    cachedHostId: String,
    knownHostId: String,
    snapshotAgentId: String,
): String {
    if (connectionMode == "relay") return activeRelayHostId
    return cachedHostId.ifBlank { knownHostId }.ifBlank { snapshotAgentId }
}

/**
 * Relay hostId 是配对身份，Bus device.agentId 是电脑运行时身份，两者不要求相等
 *
 * 原生断开会清空实时快照，新连接开始也会清空；持久缓存按 Relay hostId 分桶
 * 因此这里只要求当前宿主已知且快照带 device，不再用两个独立标识做相等校验
 */
internal fun busHomeSnapshotUsable(
    connectionMode: String,
    activeRelayHostId: String,
    hasDevice: Boolean,
): Boolean = connectionMode != "relay" ||
    (activeRelayHostId.isNotEmpty() && hasDevice)

/**
 * 按电脑保存 `(agentId, taskId, updatedAt)`，不发任何 Bus 命令
 *
 * 任务只是从本机列表消失；快照里的 updatedAt 变新后清掉基线并恢复显示
 */
internal class BusLocalHiddenTasks(private val cache: BusSnapshotCache) {
    fun hide(
        hostId: String,
        agentId: String,
        taskId: String,
        updatedAt: String,
    ): BusLocalHiddenTask? {
        if (hostId.isBlank() || agentId.isBlank() || taskId.isBlank() || updatedAt.isBlank()) return null
        val baseline = BusLocalHiddenTask(agentId, taskId, updatedAt)
        val next = load(hostId).orEmpty()
            .filterNot { it.agentId == agentId && it.taskId == taskId } + baseline
        return if (save(hostId, next)) baseline else null
    }

    fun undo(hostId: String, agentId: String, taskId: String): BusLocalHiddenTask? {
        if (hostId.isBlank()) return null
        val current = load(hostId) ?: return null
        val removed = current.firstOrNull { it.agentId == agentId && it.taskId == taskId } ?: return null
        return if (save(hostId, current - removed)) removed else null
    }

    fun isHidden(hostId: String, agentId: String, taskId: String, updatedAt: String): Boolean {
        val baselines = snapshot(hostId) ?: return false
        return isHidden(baselines, agentId, taskId, updatedAt)
    }

    /** 一次读取后批量判断，避免每个任务都重新查库和解析 JSON */
    fun snapshot(hostId: String): List<BusLocalHiddenTask>? = load(hostId)

    fun isHidden(
        baselines: List<BusLocalHiddenTask>,
        agentId: String,
        taskId: String,
        updatedAt: String,
    ): Boolean {
        if (agentId.isBlank() || taskId.isBlank()) return false
        val baseline = baselines.firstOrNull {
            it.agentId == agentId && it.taskId == taskId
        } ?: return false
        return updatedAt <= baseline.updatedAt
    }

    /** 暂时没有这条任务时保留基线，只有明确观察到更新的快照才恢复 */
    fun reconcile(hostId: String, tasks: List<BusLocalTaskVersion>): Boolean {
        if (hostId.isBlank()) return false
        val current = load(hostId) ?: return false
        if (current.isEmpty()) return false
        val latest = tasks.groupBy { it.agentId to it.taskId }
            .mapValues { (_, versions) -> versions.maxOf { it.updatedAt } }
        val next = current.filterNot { baseline ->
            val updatedAt = latest[baseline.agentId to baseline.taskId]
            updatedAt != null && updatedAt > baseline.updatedAt
        }
        if (next.size == current.size) return false
        return save(hostId, next)
    }

    fun clear(hostId: String) {
        if (hostId.isBlank()) return
        cache.clear(BusCacheScope.hiddenTasks(hostId))
    }

    private fun load(hostId: String): List<BusLocalHiddenTask>? {
        if (hostId.isBlank()) return null
        val raw = cache.load(BusCacheScope.hiddenTasks(hostId)) ?: return emptyList()
        val root = runCatching { busParse(raw) as? JsonArray }.getOrNull() ?: return null
        return root.mapNotNull(::parseBaseline)
    }

    private fun save(hostId: String, baselines: List<BusLocalHiddenTask>): Boolean {
        val scopeId = BusCacheScope.hiddenTasks(hostId)
        if (baselines.isEmpty()) {
            cache.clear(scopeId)
            return cache.load(scopeId) == null
        }
        val payload = buildJsonArray {
            baselines.forEach { baseline ->
                add(
                    buildJsonObject {
                        put("agentId", JsonPrimitive(baseline.agentId))
                        put("taskId", JsonPrimitive(baseline.taskId))
                        put("updatedAt", JsonPrimitive(baseline.updatedAt))
                    },
                )
            }
        }.toString()
        cache.save(scopeId, payload)
        return cache.load(scopeId) == payload
    }

    private fun parseBaseline(element: JsonElement): BusLocalHiddenTask? {
        val obj = element as? JsonObject ?: return null
        val agentId = (obj["agentId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val taskId = (obj["taskId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val updatedAt = (obj["updatedAt"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return if (agentId.isBlank() || taskId.isBlank()) null else BusLocalHiddenTask(agentId, taskId, updatedAt)
    }
}
