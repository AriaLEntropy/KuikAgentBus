package com.kuikagentbus.demo

import com.kuikagentbus.protocol.BusCommandAck

/**
 * 全局演示会话入口：首页和聊天页共用同一个进程内数据源。
 *
 * 页面只通过这里读快照、发命令和订阅变化；退出时统一关闭，未执行的
 * 演示脚本随会话失效。
 */
internal object BusDemoController {
    var session: BusDemoSession? = null
        private set

    private val observers = mutableListOf<(BusDemoSession?) -> Unit>()

    val active: Boolean
        get() = session != null

    fun start(scheduler: (delayMs: Long, action: () -> Unit) -> Unit): BusDemoSession {
        session?.close()
        val next = DemoBusSession(scheduler = scheduler)
        session = next
        observers.toList().forEach { it(next) }
        return next
    }

    fun stop() {
        val current = session ?: return
        session = null
        current.close()
        observers.toList().forEach { it(null) }
    }

    fun observe(onChanged: (BusDemoSession?) -> Unit): () -> Unit {
        observers += onChanged
        onChanged(session)
        return { observers -= onChanged }
    }

    fun snapshotJson(): String? = session?.homeJson()

    fun subscribeSnapshots(listener: (String?) -> Unit): (() -> Unit)? =
        session?.subscribeSnapshots(listener)

    /** 返回 false 表示当前没有演示会话，调用方应走真实 Relay。 */
    fun sendCommand(json: String, onAck: (BusCommandAck) -> Unit): Boolean {
        val current = session ?: return false
        current.sendCommand(json, onAck)
        return true
    }

    fun schedule(delayMs: Long, action: () -> Unit): Boolean {
        val current = session ?: return false
        current.schedule(delayMs, action)
        return true
    }
}
