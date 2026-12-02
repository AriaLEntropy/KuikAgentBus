package com.kuikagentbus.demo

import com.kuikagentbus.protocol.BusCommandAck

/**
 * 页面与数据源之间的演示会话边界。
 *
 * 真实实现包装 Relay，演示实现包装进程内脚本。页面只读快照、发命令、
 * 订阅变化，不直接接触传输层。
 */
internal interface BusDemoSession {
    val id: String
    fun homeJson(): String?
    fun subscribeSnapshots(listener: (String?) -> Unit): () -> Unit
    fun sendCommand(json: String, onAck: (BusCommandAck) -> Unit)
    fun schedule(delayMs: Long, action: () -> Unit)
    fun close()
}

internal object DemoBusData {
    const val SESSION_ID: String = "agentbus-demo"
    const val HOST_ID: String = "demo-host"

    const val APPROVAL_TASK_ID: String = "demo:approve"
    const val APPROVAL_REQUEST_ID: String = "demo-approve-request"
    const val QUESTION_TASK_ID: String = "demo:question"
    const val RUNNING_TASK_ID: String = "demo:running"
    const val COMPLETED_TASK_ID: String = "demo:completed"
    const val FAILED_TASK_ID: String = "demo:failed"
    const val INTERRUPTED_TASK_ID: String = "demo:interrupted"
    const val IDLE_TASK_ID: String = "demo:idle"

    const val COMPLETION_DELAY_MS: Long = 1_600L
}
