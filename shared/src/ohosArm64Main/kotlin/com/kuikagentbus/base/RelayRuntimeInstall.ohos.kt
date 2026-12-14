package com.kuikagentbus.base

import com.kuikagentbus.data.connection.DshRelayModule
import com.tencent.kuikly.core.pager.Pager

internal actual fun installPlatformRelayRuntime(pager: Pager, relayModule: DshRelayModule) {
    // 协议运行时接入后在这里注册 DshRelayLocal.handler；当前还没有可委托的实现
}
