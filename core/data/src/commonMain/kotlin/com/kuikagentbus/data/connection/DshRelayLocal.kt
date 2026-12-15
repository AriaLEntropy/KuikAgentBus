package com.kuikagentbus.data.connection

import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 鸿蒙侧把 Relay 模块的调用留在 Kotlin 进程内执行的委托。
 *
 * 只有鸿蒙注册实现；Android / iOS / JS 不注册，调用照旧走 Kuikly 的原生桥。
 */
interface DshRelayLocalHandler {
    /**
     * 返回 Unhandled 时落回原生桥。
     * Value 里的同步结果按原方法约定给 JSONObject（异步方法通过 callback 回传）。
     */
    fun handle(
        keepCallbackAlive: Boolean,
        method: String,
        params: String?,
        callback: ((JSONObject?) -> Unit)?,
        sync: Boolean,
    ): DshRelayLocalResult
}

sealed interface DshRelayLocalResult {
    data object Unhandled : DshRelayLocalResult
    data class Value(val value: JSONObject?) : DshRelayLocalResult
}

object DshRelayLocal {
    var handler: DshRelayLocalHandler? = null
}
