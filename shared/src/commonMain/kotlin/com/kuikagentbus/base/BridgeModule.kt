package com.kuikagentbus.base

import com.tencent.kuikly.core.base.toInt
import com.tencent.kuikly.core.module.CallbackFn
import com.tencent.kuikly.core.module.CallbackRef
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import com.kuikagentbus.log.shareExportFile

class BridgeModule : Module() {

    private var voiceEventCallbackRef: CallbackRef? = null

    override fun moduleName(): String {
        return MODULE_NAME
    }

    fun closePage() {
        callNativeMethod(CLOSE_PAGE, null, null)
    }

    fun log(content: String) {
        val methodArgs = JSONObject()
        methodArgs.put("content", content)
        callNativeMethod(LOG, methodArgs, null)
    }

    fun copyToPasteboard(content: String) {
        val methodArgs = JSONObject()
        methodArgs.put("content", content)
        callNativeMethod("copyToPasteboard", methodArgs, null)
    }

    /**
     * 打开系统分享面板分享导出文件（Android 已实现；iOS 接入后同名校名）。
     * [mime] 留空时由原生按扩展名推断。
     */
    fun shareExportFile(
        path: String,
        mime: String = "",
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        val methodArgs = JSONObject()
        methodArgs.put("path", path)
        if (mime.isNotEmpty()) methodArgs.put("mime", mime)
        callNativeMethod("shareExportFile", methodArgs) { value ->
            onResult(value?.optBoolean("ok") == true, value?.optString("message").orEmpty())
        }
    }

    /**
     * 把自包含 HTML 渲染为 PDF 并写入导出目录，由各端原生实现。
     * 回调：成功 {"ok":true,"path":"..."}；失败 / 不支持 {"ok":false,"message":"..."}。
     */
    fun htmlToPdf(html: String, filename: String, onResult: (Boolean, String, String) -> Unit) {
        val methodArgs = JSONObject()
        methodArgs.put("html", html)
        methodArgs.put("filename", filename)
        callNativeMethod("htmlToPdf", methodArgs) { value ->
            onResult(
                value?.optBoolean("ok") == true,
                value?.optString("path").orEmpty(),
                value?.optString("message").orEmpty(),
            )
        }
    }

    /** 读取上次崩溃栈（无则空串）；由各端 native 在崩溃时写入。 */
    fun readLastCrash(): String = syncCallNativeMethod("readLastCrash", null, null)

    /** 鸿蒙 HRBridgeModule 在 UI 线程运行，必须通过异步回调读取。 */
    fun readLastCrashAsync(onResult: (String) -> Unit) {
        callNativeMethod("readLastCrash", null) { value ->
            onResult(value?.optString("raw").orEmpty())
        }
    }

    /** 清除已上报的崩溃记录。 */
    fun clearLastCrash(onResult: (Boolean) -> Unit = {}) {
        callNativeMethod("clearLastCrash", null) { value -> onResult(value?.optBoolean("ok") == true) }
    }

    /** 同步获取设备本地时区偏移（毫秒，UTC→本地为正）；原生未实现时返回 null。 */
    fun timezoneOffsetMillis(): Long? =
        syncCallNativeMethod("timezoneOffset", null, null).toLongOrNull()

    /** 用系统浏览器打开链接；回 opened / no_handler / failed，原生未实现时为 failed。 */
    fun openUrl(url: String): String {
        val args = JSONObject().apply { put("url", url) }
        return syncCallNativeMethod("openUrl", args, null).ifBlank { "failed" }
    }

    /** 设备屏幕圆角半径（dp）；原生未实现或读取失败时返回 0。 */
    fun screenCornerRadius(): Float =
        syncCallNativeMethod("getScreenCornerRadius", null, null).toFloatOrNull() ?: 0f

    /** 是否允许显示开发调试入口；原生未实现时按 release 处理。 */
    fun isDebugBuild(): Boolean =
        syncCallNativeMethod("isDebugBuild", null, null) == "true"

    /**
     * 当前 IME 底边 inset（dp，含导航栏）。
     *
     * Kuikly 的 keyboardHeightChange 在 Android 11+ 上报的是 `ime - navigationBars`，
     * 只适合窗口自己会 resize 的页面；整屏沉浸 + adjustNothing 的页面需要完整 inset。
     * 原生取不到（iOS/JS 或 API 30 以下）时返回 -1，调用方退回 Kuikly 上报值。
     */
    fun imeInsetBottom(): Float =
        syncCallNativeMethod("imeInsetBottom", null, null).toFloatOrNull() ?: -1f

    /** 设备与 App 信息（version/model/os），供问题反馈包使用；不支持时返回 null。 */
    fun getDeviceInfo(): JSONObject? {
        val raw = syncCallNativeMethod("getDeviceInfo", null, null)
        return raw.takeIf { it.isNotEmpty() }?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    fun showAlert(
        title: String?,
        message: String?,
        leftBtnTitle: String?,
        rightBtnTitle: String?,
        responseCallbackFn: CallbackFn
    ) {
        val methodArgs = JSONObject()
        val buttonArray = JSONArray()
        leftBtnTitle?.also {
            buttonArray.put(it)
        }
        rightBtnTitle?.also {
            buttonArray.put(it)
        }

        methodArgs.put("buttons", buttonArray)
        title?.also {
            methodArgs.put("title", it)
        }
        message?.also {
            methodArgs.put("message", it)
        }
        callNativeMethod("showAlert", methodArgs) {
            responseCallbackFn(it)
        }
    }

    // 拨打电话
    fun callPhone(phoneNumber: String) {
        val methodArgs = JSONObject()
        methodArgs.put("phoneNumber", phoneNumber)
        callNativeMethod("callPhone", methodArgs, null)
    }

    fun toast(content: String) {
        val methodArgs = JSONObject()
        methodArgs.put("content", content)
        callNativeMethod("toast", methodArgs, null)
    }

    fun openPage(
        url: String,
        closeCurPage: Boolean = false,
        closeSamePage: Boolean = false,
        userData: JSONObject? = null,
        callbackFn: CallbackFn? = null
    ) {
        val methodArgs = JSONObject()
        methodArgs.put("url", url)
        methodArgs.put("closeCurPage", closeCurPage.toInt())
        methodArgs.put("closeSamePage", closeSamePage.toInt())
        userData?.also {
            methodArgs.put("userData", it)
        }
        callNativeMethod(OPEN_PAGE, methodArgs, callbackFn)
    }

    suspend fun ssoRequest(cmd: String, reqParams: JSONObject): JSONObject? {
        return suspendCoroutine<JSONObject?> { continuation ->
            ssoRequest(cmd, reqParams) {
                continuation.resume(it)
            }
        }
    }

    fun ssoRequest(cmd: String, reqParams: JSONObject, responseCallbackFn: CallbackFn) {
        val methodArgs = JSONObject()
        methodArgs.put("cmd", cmd)
        methodArgs.put("reqParam", reqParams)
        callNativeMethod(SSO_REQUEST, methodArgs, responseCallbackFn)
    }

    fun qqLiveSSORequest(
        service: String,
        method: String,
        reqParams: JSONObject,
        responseCallbackFn: CallbackFn
    ) {
        val methodArgs = JSONObject()
        methodArgs.put("service", service)
        methodArgs.put("method", method)
        methodArgs.put("reqParams", reqParams)
        callNativeMethod(QQ_LIVE_SSO_REQUEST, methodArgs, responseCallbackFn)
    }

    // 灯塔上报
    fun reportDT(eventCode: String, data: JSONObject) {
        val methodArgs = JSONObject()
        methodArgs.put("eventCode", eventCode)
        methodArgs.put("data", data)
        // methodArgs.put("realtime", 1)
        callNativeMethod(REPORT_DT, methodArgs, null)
    }

    // 实时上报
    fun reportRealTime(eventCode: String, data: JSONObject) {
        val methodArgs = JSONObject()
        methodArgs.put("eventCode", eventCode)
        methodArgs.put("data", data)
        callNativeMethod(REPORT_REALTIME, methodArgs, null)
    }

    // 页面首屏（有内容，来自缓存）耗时上报
    fun reportPageCostTimeForCache() {
        callNativeMethod(REPORT_PAGE_COST_TIME_FOR_CACHE, null, null)
    }

    // 页面首屏（有内容，来自后台）耗时上报
    fun reportPageCostTimeForSuccess() {
        callNativeMethod(REPORT_PAGE_COST_TIME_FOR_SUCCESS, null, null)
    }

    // 页面首屏耗时上报 - 加载失败
    fun reportPageCostTimeForError() {
        callNativeMethod(REPORT_PAGE_COST_TIME_FOR_ERROR, null, null)
    }

    fun openSelectAddressView(addressData: JSONObject?, callbackFn: CallbackFn) {
        val methodArgs = JSONObject()
        addressData?.apply {
            methodArgs.put("addressData", addressData)
            methodArgs.put("from", 5)
        }

        callNativeMethod("openSelectAddressView", methodArgs) {
            callbackFn(it)
        }
    }

    fun openApplySampleSuccessPage(
        orderId: String,
        shopId: String,
        spuId: String,
        skuId: String,
        priSortId: String
    ) {
        val methodArgs = JSONObject()
        methodArgs.put("orderId", orderId)
        methodArgs.put("shopId", shopId)
        methodArgs.put("spuId", spuId)
        methodArgs.put("skuId", skuId)
        methodArgs.put("priSortId", priSortId)

        callNativeMethod("openApplySampleSuccessPage", methodArgs, null)
    }

    // 异步获取本地服务器时间戳
    fun localServeTime(cb: CallbackFn) {
        callNativeMethod(LOCAL_SERVE_TIME, null, cb)
    }

    //同步获取本地服务器时间戳
    suspend fun localServeTime(): JSONObject? {
        return suspendCoroutine<JSONObject?> { continuation ->
            localServeTime() {
                continuation.resume(it)
            }
        }
    }

    // 同步获取时间戳（毫秒）
    // 注：一般不用于业务，仅为本地性能耗时测试
    fun currentTimeStamp(): Long {
        val timestamp = syncCallNativeMethod(CURRENT_TIMESTAMP, null, null)
        if (timestamp.isNotEmpty()) {
            return timestamp.toLong()
        } else {
            return 0
        }
    }

    // 同步获取日期格式化
    fun dateFormatter(timeStamp: Long, format: String): String {
        val params = JSONObject()
        params.put("timeStamp", timeStamp)
        params.put("format", format)
        return syncCallNativeMethod(DATE_FORMATTER, params, null)
    }

    /**
     * 根据 [key] 获取本地缓存的数据, 异步返回
     */
    fun fetchCachedFromNative(key: String, callbackFn: CallbackFn) {
        val param = JSONObject().apply {
            put("key", key)
        }
        callNativeMethod("fetchCachedFromNative", param) {
            callbackFn(it)
        }
    }

    /**
     * 根据 [key] 获取本地缓存的数据, 同步返回
     */
    fun getCachedFromNative(key: String): String {
        val param = JSONObject().apply {
            put("key", key)
        }
        return syncCallNativeMethod("getCachedFromNative", param, null)
    }

    /**
     * 向 native 写入 [key] 对应的缓存
     */
    fun setCachedToNative(key: String, value: String, callbackFn: CallbackFn? = null) {
        val param = JSONObject().apply {
            put("key", key)
            put("value", value)
        }
        callNativeMethod("setCachedToNative", param) {
            callbackFn?.invoke(it)
        }
    }

    /**
     * 预下载图片、PAG、APNG资源
     * */
    fun preDownloadImage(url: String, callbackFn: CallbackFn? = null) {
        val params = JSONObject().apply {
            put("url", url)
        }
        callNativeMethod("preDownloadImage", params) {
            if (callbackFn != null) {
                callbackFn(it)
            }
        }
    }

    fun preDownloadPAGResource(url: String) {
        val params = JSONObject().apply {
            put("url", url)
        }
        callNativeMethod("preDownloadPAGResource", params, null)
    }

    fun preDownloadAPNGResource(url: String) {
        val params = JSONObject().apply {
            put("url", url)
        }
        callNativeMethod("preDownloadAPNGResource", params, null)
    }

    // 更新离线包
    fun updateOfflineIfNeed(bid: String) {
        val params = JSONObject().apply {
            put("bid", bid)
        }
        callNativeMethod("updateOfflineIfNeed", params, null)
    }

    fun showSignJumpAlert(params: JSONObject): String {
        return syncCallNativeMethod(SIGN_ALERT, params, null)
    }

    fun closeKeyboard(data: JSONObject? = null, callbackFn: CallbackFn? = null): String {
        return syncCallNativeMethod(CLOSE_KEYBOARD, data, callbackFn)
    }

    /**
     * 关闭原生输入框的 IME 联想与拼写检查（去掉系统红色波浪下划线、候选条），
     * 使输入表现与 web 输入框一致。原生未实现的端为 no-op。
     */
    fun disableInputSuggestions() {
        callNativeMethod("disableInputSuggestions", null, null)
    }

    fun setSystemBarsDimmed(dimmed: Boolean, colorArgb: Long? = null) {
        callNativeMethod(
            SET_SYSTEM_BARS_DIMMED,
            JSONObject().apply {
                put("dimmed", dimmed)
                colorArgb?.let { put("color", it) }
            },
            null,
        )
    }

    /** 设置系统导航栏底色（ARGB）与图标明暗，用于让全屏页面与底部导航栏无缝衔接。 */
    fun setNavigationBarColor(colorArgb: Long, isDark: Boolean) {
        callNativeMethod(
            SET_NAVIGATION_BAR_COLOR,
            JSONObject().apply {
                put("color", colorArgb)
                put("isDark", isDark)
            },
            null,
        )
    }

    fun pickSshKey(callback: (String) -> Unit) {
        callNativeMethod("pickSshKey", null) { value ->
            callback(value?.optString("uri").orEmpty())
        }
    }
    /**
     * 平台取图（相册/拍照）。回调返回 JSON 字符串：
     * 成功 {"ok":true,"images":[{"dataUrl":"data:image/jpeg;base64,...","mediaType":"image/jpeg","name":"x.jpg","bytes":123,"width":100,"height":80}]}
     * 取消 {"ok":false,"cancelled":true}
     * 失败 {"ok":false,"error":"可读原因"}
     *
     * [compress] 为 true 时原生按 FR-9.1 压到长边 2048、JPEG 逐级降质直到 ≤2 MiB；
     * 只给聊天附件用，其他取图场景不要开，避免无谓转码。
     */
    fun pickImage(source: String, compress: Boolean = false, callback: (String) -> Unit) {
        callNativeMethod(
            "pickImage",
            JSONObject().apply {
                put("source", source)
                put("compress", compress)
            },
        ) { value ->
            callback(value?.toString().orEmpty())
        }
    }

    /**
     * 平台选择通用文件（文档选择器）。回调返回 JSON 字符串：
     * 成功 {"ok":true,"files":[{"name":"a.pdf","mediaType":"application/pdf","bytes":123,"dataUrl":"data:...;base64,..."}]}
     * 取消 {"ok":false,"cancelled":true}
     * 失败 {"ok":false,"error":"可读原因"}
     */
    fun pickFile(callback: (String) -> Unit) {
        callNativeMethod("pickFile", null) { value ->
            callback(value?.toString().orEmpty())
        }
    }

    /**
     * 保存图片到系统相册。回调返回 JSON 字符串：
     * 成功 {"ok":true}
     * 取消 {"ok":false,"cancelled":true}
     * 失败 {"ok":false,"error":"可读原因"}
     */
    fun saveImage(dataUrl: String, callback: (String) -> Unit) {
        callNativeMethod("saveImage", JSONObject().apply { put("dataUrl", dataUrl) }) { value ->
            callback(value?.toString().orEmpty())
        }
    }

    /**
     * 启动语音识别（语音转文字），原生通过 [onEvent] 持续回传 JSON 字符串事件：
     * - `{"event":"ready"}`                  麦克风就绪、开始采集
     * - `{"event":"level","level":0.0~1.0}`  实时音量，驱动录音浮层波形
     * - `{"event":"partial","text":"..."}`   中间识别结果
     * - `{"event":"final","text":"..."}`     最终识别结果
     * - `{"event":"error","message":"..."}`  失败（含权限被拒 / 设备不支持）
     * - `{"event":"end"}`                    会话结束
     *
     * 同一时刻只保留一个识别会话，重复调用会先释放旧回调。
     * 回调需跨多次事件保活，故使用 `keepCallbackAlive`。
     */
    fun startVoiceRecognition(onEvent: (String) -> Unit) {
        releaseVoiceCallback()
        val result = toNative(
            keepCallbackAlive = true,
            methodName = VOICE_RECOGNITION_START,
            param = null,
            callback = { value -> onEvent(value?.toString().orEmpty()) },
        )
        voiceEventCallbackRef = result.callbackRef
    }

    /** 停止采集并等待最终结果（识别可能有延迟，结果经 `final`/`end` 事件回传）。 */
    fun stopVoiceRecognition() {
        callNativeMethod(VOICE_RECOGNITION_STOP, null, null)
    }

    /** 取消本次识别并丢弃结果，同时释放跨事件回调。 */
    fun cancelVoiceRecognition() {
        callNativeMethod(VOICE_RECOGNITION_CANCEL, null, null)
        releaseVoiceCallback()
    }

    /** 仅释放跨事件回调（不触发原生取消）；会话自然结束后调用，避免回调泄漏。 */
    fun releaseVoiceRecognition() {
        releaseVoiceCallback()
    }

    private fun releaseVoiceCallback() {
        voiceEventCallbackRef?.let { removeCallback(it) }
        voiceEventCallbackRef = null
    }

    fun importSshKey(uri: String, callback: (String) -> Unit) {
        callNativeMethod("importSshKey", JSONObject().apply { put("uri", uri) }) { value ->
            callback(value?.optString("keyId").orEmpty())
        }
    }

    fun validateSshKey(keyId: String, callback: (Boolean) -> Unit) {
        callNativeMethod("validateSshKey", JSONObject().apply { put("keyId", keyId) }) { value ->
            callback(value?.optBoolean("valid") == true)
        }
    }

    fun humanVerification(params: JSONObject, callbackFn: CallbackFn? = null): String {
        return syncCallNativeMethod(HUMAN_VERIFICATION, params, callbackFn)
    }

    fun urlEncode(string: String): String {
        val params = JSONObject()
        params.put("string", string)
        return syncCallNativeMethod(URL_ENCODE, params, null)
    }

    fun urlDecode(string: String): String {
        val params = JSONObject()
        params.put("string", string)
        return syncCallNativeMethod(URL_DECODE, params, null)
    }

    private fun callNativeMethod(methodName: String, data: JSONObject?, callbackFn: CallbackFn?) {
        toNative(
            false,
            methodName,
            data?.toString(),
            callbackFn,
            false
        )
    }

    // --------- 同步调用Native方法 -------
    private fun syncCallNativeMethod(
        methodName: String,
        data: JSONObject?,
        callbackFn: CallbackFn?
    ): String {
        return toNative(
            false,
            methodName,
            data?.toString(),
            callbackFn,
            true
        ).toString()
    }

    companion object {
        const val MODULE_NAME = "HRBridgeModule"
        const val OPEN_PAGE = "openPage"
        const val CLOSE_PAGE = "closePage"
        const val LOG = "log"
        const val SSO_REQUEST = "ssoRequest"
        const val QQ_LIVE_SSO_REQUEST = "qqLiveSSORequest"
        const val REPORT_DT = "reportDT"
        const val LOCAL_SERVE_TIME = "localServeTime"
        const val CURRENT_TIMESTAMP = "currentTimestamp"
        const val DATE_FORMATTER = "dateFormatter"
        const val REPORT_REALTIME = "reportRealTime"
        const val REPORT_PAGE_COST_TIME_FOR_CACHE = "reportPageCostTimeForCache"
        const val REPORT_PAGE_COST_TIME_FOR_SUCCESS = "reportPageCostTimeForSuccess"
        const val REPORT_PAGE_COST_TIME_FOR_ERROR = "reportPageCostTimeForError"
        const val REMOTE_CONFIG = "loadRemoteConfig"
        const val SIGN_ALERT = "signAlert"
        const val CLOSE_KEYBOARD = "closeKeyboard"
        const val SET_SYSTEM_BARS_DIMMED = "setSystemBarsDimmed"
        const val SET_NAVIGATION_BAR_COLOR = "setNavigationBarColor"
        const val URL_ENCODE = "urlEncode"
        const val URL_DECODE = "urlDecode"
        const val SHOW_PHOTO_BROWSER = "showPhotoBrowser"
        const val HUMAN_VERIFICATION = "humanVerification"
        const val VOICE_RECOGNITION_START = "startVoiceRecognition"
        const val VOICE_RECOGNITION_STOP = "stopVoiceRecognition"
        const val VOICE_RECOGNITION_CANCEL = "cancelVoiceRecognition"
    }

}
