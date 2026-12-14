package com.kuikagentbus.base

import com.kuikagentbus.data.connection.DshRelayModule
import com.tencent.kuikly.core.pager.Pager

/**
 * 鸿蒙在页面创建时注册本地 Relay 委托；其他端实现为空。
 * 这里只负责把 Kuikly 的 module 入口交给平台侧，运行时不在这里建。
 */
internal expect fun installPlatformRelayRuntime(pager: Pager, relayModule: DshRelayModule)
