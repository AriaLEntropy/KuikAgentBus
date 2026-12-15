package com.kuikagentbus.data.connection

import com.tencent.kuikly.core.module.CallbackFn
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

enum class DshRelayPhase {
    IDLE, SCANNING, PAIRING, CONNECTING, HANDSHAKING, READY, RECONNECTING, ERROR, STOPPED, REMOVED,
}

data class DshRelayState(
    val phase: DshRelayPhase = DshRelayPhase.IDLE,
    val message: String = "",
    val localPort: Int = 0,
    val localToken: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val relayOrigin: String = "",
    val clientId: String = "",
    val paired: Boolean = false,
    val generation: Long = 0,
    val retryAt: Long = 0L,
    val upgrade: String = "",
)

data class DshBusCommandAck(
    val status: Int,
    val body: String = "",
)

/**
 * 产物字节取回的结果（FR-9.2）
 *
 * state 只有四种：ready / offline / not_found / failed。
 * ready 时 path 是本机可读路径；not_found 表示电脑那边 7 天保留期已过或从没写过
 */
data class DshBusArtifactResult(
    val state: String,
    val path: String = "",
    val reason: String = "",
) {
    val ready: Boolean get() = state == "ready" && path.isNotBlank()
}

/**
 * 图片上传的结果（FR-9.1）
 *
 * state 四种：uploaded / offline / rejected / failed。
 * uploaded 时 artifactId 就是刚写进电脑的那个 id，可以直接放进 attachments；
 * rejected 的 reason 是电脑回的错误码（too_large / unsupported_media_type / invalid_artifact_id）
 */
data class DshBusUploadResult(
    val state: String,
    val artifactId: String = "",
    val size: Long = 0L,
    val reason: String = "",
) {
    val uploaded: Boolean get() = state == "uploaded" && artifactId.isNotBlank()
}

data class DshRelayPairResult(
    val ok: Boolean,
    val message: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val relayOrigin: String = "",
    val pairedAt: Long = 0,
)

class DshRelayModule : Module() {
    override fun moduleName(): String = MODULE_NAME

    fun scanAndPair(onResult: (DshRelayPairResult) -> Unit) {
        callNativeOrLocal(true, "scanAndPair", null, { value ->
            onResult(
                DshRelayPairResult(
                    ok = value?.optBoolean("ok") == true,
                    message = value?.optString("message").orEmpty(),
                    hostId = value?.optString("hostId").orEmpty(),
                    hostName = value?.optString("hostName").orEmpty(),
                    relayOrigin = value?.optString("relayOrigin").orEmpty(),
                    pairedAt = value?.optLong("pairedAt") ?: 0L,
                ),
            )
        }, false)
    }

    fun connect(onState: (DshRelayState) -> Unit) {
        callNativeOrLocal(true, "connect", null, { value -> onState(value.toRelayState()) }, false)
    }

    fun retryNow() {
        callNativeOrLocal(false, "retryNow", null, null, false)
    }

    fun disconnect() {
        callNativeOrLocal(false, "disconnect", null, null, false)
    }

    fun forget(onDone: (Boolean) -> Unit) {
        callNativeOrLocal(false, "forget", null, { value ->
            onDone(value?.optBoolean("ok") == true)
        }, false)
    }

    fun status(): DshRelayState {
        val raw = callNativeOrLocal(false, "status", null, null, true).toString()
        return runCatching { JSONObject(raw).toRelayState() }.getOrDefault(DshRelayState())
    }

    /** 当前 agent-host 快照；没有连接或还没收到快照时返回 null。 */
    fun busHomeJson(): String? {
        val raw = callNativeOrLocal(false, "busHome", null, null, true).toString()
        return runCatching { JSONObject(raw).optString("json") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** FR-3.6：同一台电脑上的手机列表；返回原始 JSON，页面按字段渲染。 */
    fun busDevices(onResult: (String) -> Unit) {
        callNativeOrLocal(true, "busDevices", null, { value ->
            onResult(value?.optString("json").orEmpty())
        }, false)
    }

    /** FR-3.6：移除另一台手机；回 HTTP 状态码，0 表示隧道未就绪。 */
    fun busRemoveDevice(clientId: String, onResult: (Int) -> Unit) {
        val params = JSONObject().apply { put("clientId", clientId) }
        callNativeOrLocal(true, "busRemoveDevice", params.toString(), { value ->
            onResult(value?.optInt("status") ?: 0)
        }, false)
    }

    /** FR-3.6：解散整组；成功后所有手机和电脑都会回到未配对状态。 */
    fun busRevokeGroup(onResult: (Int) -> Unit) {
        callNativeOrLocal(true, "busRevokeGroup", null, { value ->
            onResult(value?.optInt("status") ?: 0)
        }, false)
    }

    /** FR-3.6：本组手机列表（Relay /pair/clients，手机名已解密） */
    fun pairClients(onResult: (status: Int, json: String) -> Unit) {
        callNativeOrLocal(true, "pairClients", null, { value ->
            onResult(value?.optInt("status") ?: 0, value?.optString("json").orEmpty())
        }, false)
    }

    /** FR-3.6：移除另一台手机 */
    fun pairRemoveClient(clientId: String, onResult: (Int) -> Unit) {
        val params = JSONObject().apply { put("clientId", clientId) }
        callNativeOrLocal(true, "pairRemoveClient", params.toString(), { value ->
            onResult(value?.optInt("status") ?: 0)
        }, false)
    }

    /** FR-3.6：解散整组 */
    fun pairRevokeGroup(onResult: (Int) -> Unit) {
        callNativeOrLocal(true, "pairRevokeGroup", null, { value ->
            onResult(value?.optInt("status") ?: 0)
        }, false)
    }

    /** FR-3.6：移除电脑 */
    fun pairRemoveAgent(agentId: String, onResult: (Int) -> Unit) {
        val params = JSONObject().apply { put("agentId", agentId) }
        callNativeOrLocal(true, "pairRemoveAgent", params.toString(), { value ->
            onResult(value?.optInt("status") ?: 0)
        }, false)
    }

    /** FR-10.1：取最近一条 notify 的 JSON；读完即清。 */
    fun busTakeNotify(): String? {
        val raw = callNativeOrLocal(false, "busTakeNotify", null, null, true).toString()
        return runCatching { JSONObject(raw).optString("json") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** FR-3.5：切到另一台已保存的电脑。 */
    fun switchToHost(hostId: String): Boolean {
        val params = JSONObject().apply { put("hostId", hostId) }
        val raw = callNativeOrLocal(false, "switchTo", params.toString(), null, true).toString()
        return runCatching { JSONObject(raw).optBoolean("ok") }.getOrDefault(false)
    }

    /** "agent-host" / "dsh-plugin" / "unknown"；还没探测完时返回 null。 */
    fun busHostKind(): String? {
        val raw = callNativeOrLocal(false, "busHostKind", null, null, true).toString()
        return runCatching { JSONObject(raw).optString("kind") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** POST /bus/commands；202 表示电脑已接收，结果通过快照的 recentResults 返回。 */
    fun busCommand(json: String, onResult: (DshBusCommandAck) -> Unit) {
        val params = JSONObject().apply { put("json", json) }
        callNativeOrLocal(true, "busCommand", params.toString(), { value ->
            onResult(
                DshBusCommandAck(
                    status = value?.optInt("status") ?: 0,
                    body = value?.optString("body").orEmpty(),
                ),
            )
        }, false)
    }

    /**
     * 按需取一个产物的字节（FR-9.2）
     *
     * 原生层负责下载、写缓存和淘汰，这里只回状态与本机可读路径。
     * `offline` 表示隧道还没就绪，界面按需求写「电脑离线，暂时无法加载」
     */
    fun busFetchArtifact(artifactId: String, contentType: String, onResult: (DshBusArtifactResult) -> Unit) {
        val params = JSONObject().apply {
            put("artifactId", artifactId)
            put("contentType", contentType)
        }
        callNativeOrLocal(true, "busFetchArtifact", params.toString(), { value ->
            onResult(
                DshBusArtifactResult(
                    state = value?.optString("state").orEmpty(),
                    path = value?.optString("path").orEmpty(),
                    reason = value?.optString("reason").orEmpty(),
                ),
            )
        }, false)
    }

    /**
     * 传一张图到电脑（FR-9.1）
     *
     * 字节由原生层负责 PUT 到 `/bus/uploads/:id`，id 也在那边生成（16 随机字节的 base64url）；
     * 这里只送 base64 文本与类型，回 artifactId 给上层拼进 attachments
     */
    fun busUploadArtifact(
        dataBase64: String,
        contentType: String,
        name: String = "",
        onResult: (DshBusUploadResult) -> Unit,
    ) {
        val params = JSONObject().apply {
            put("dataBase64", dataBase64)
            put("contentType", contentType)
            if (name.isNotBlank()) put("name", name)
        }
        callNativeOrLocal(true, "busUploadArtifact", params.toString(), { value ->
            onResult(
                DshBusUploadResult(
                    state = value?.optString("state").orEmpty(),
                    artifactId = value?.optString("artifactId").orEmpty(),
                    size = value?.optString("size")?.toLongOrNull() ?: 0L,
                    reason = value?.optString("reason").orEmpty(),
                ),
            )
        }, false)
    }

    /**
     * 把已经取回本机的文件交给系统应用打开（FR-9.4 的终点）
     *
     * 原生层用 FileProvider 换成 content:// 并只给读权限。
     * 回的状态串：`opened` / `missing` / `no_handler` / `failed`
     */
    fun busOpenFile(path: String, contentType: String, onResult: (String) -> Unit) {
        val params = JSONObject().apply {
            put("path", path)
            put("contentType", contentType)
        }
        callNativeOrLocal(true, "busOpenFile", params.toString(), { value ->
            onResult(value?.optString("state").orEmpty())
        }, false)
    }

    /** 读取某任务通过 `taskMessages` 事件缓存下来的消息 JSON；身份不符时由原生层返回空。 */
    fun busTaskMessages(agentId: String, taskId: String): String? {
        val params = JSONObject().apply {
            put("agentId", agentId)
            put("taskId", taskId)
        }
        val raw = callNativeOrLocal(false, "busTaskMessages", params.toString(), null, true).toString()
        return runCatching { JSONObject(raw).optString("json") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** 读取某个技能上下文最近一次 `skillList` 的 JSON；没有收到过返回 null */
    fun busSkillList(key: String): String? {
        val params = JSONObject().apply { put("key", key) }
        val raw = callNativeOrLocal(false, "busSkillList", params.toString(), null, true).toString()
        return runCatching { JSONObject(raw).optString("json") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** 读取某个技能最近一次 `skillContent` 的 JSON；没有收到过返回 null */
    fun busSkillContent(skillId: String): String? {
        val params = JSONObject().apply { put("skillId", skillId) }
        val raw = callNativeOrLocal(false, "busSkillContent", params.toString(), null, true).toString()
        return runCatching { JSONObject(raw).optString("json") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    fun subscribe(onState: (DshRelayState) -> Unit) {
        callNativeOrLocal(true, "subscribe", null, { value -> onState(value.toRelayState()) }, false)
    }

    /** 鸿蒙注册了本地实现就在进程内处理，否则照旧走 Kuikly 原生桥 */
    private fun callNativeOrLocal(
        keepCallbackAlive: Boolean,
        methodName: String,
        param: Any?,
        callback: CallbackFn?,
        syncCall: Boolean,
    ): Any? {
        val local = DshRelayLocal.handler
        if (local != null) {
            val result = local.handle(keepCallbackAlive, methodName, param as? String, callback, syncCall)
            if (result is DshRelayLocalResult.Value) {
                return result.value
            }
        }
        return toNative(keepCallbackAlive, methodName, param, callback, syncCall)
    }

    companion object {
        const val MODULE_NAME = "DshRelayModule"
    }
}

private fun JSONObject?.toRelayState(): DshRelayState {
    val value = this ?: return DshRelayState()
    return DshRelayState(
        phase = runCatching { DshRelayPhase.valueOf(value.optString("phase", "IDLE")) }
            .getOrDefault(DshRelayPhase.IDLE),
        message = value.optString("message"),
        localPort = value.optInt("localPort"),
        localToken = value.optString("localToken"),
        hostId = value.optString("hostId"),
        hostName = value.optString("hostName"),
        relayOrigin = value.optString("relayOrigin"),
        clientId = value.optString("clientId"),
        paired = value.optBoolean("paired"),
        generation = value.optLong("generation"),
        retryAt = value.optLong("retryAt"),
        upgrade = value.optString("upgrade"),
    )
}
