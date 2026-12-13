package com.kuikagentbus.relay

/** 推送账号到位后由 Firebase/AGC 服务写入；为空时不登记设备 */
internal object PushTokenProvider {
    @Volatile
    var token: String? = null
}
