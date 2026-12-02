package io.github.arialentropy.guide

import io.github.arialentropy.guide.core.GuideProgress
import io.github.arialentropy.guide.core.GuideProgressStatus
import io.github.arialentropy.guide.core.GuideProgressStorage

import com.tencent.kuikly.core.module.SharedPreferencesModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 引导进度的 SharedPreferences 适配；key 前缀由宿主决定，便于按业务隔离 */
class GuidePreferencesStorage(
    private val prefs: SharedPreferencesModule,
    private val keyPrefix: String = "guide_progress_",
) : GuideProgressStorage {

    override fun load(sessionId: String): GuideProgress? = runCatching {
        decodeGuideProgress(prefs.getItem(key(sessionId)).orEmpty())
    }.getOrNull()

    override fun save(progress: GuideProgress) {
        runCatching {
            prefs.setItem(key(progress.sessionId), encodeGuideProgress(progress))
        }
    }

    override fun clear(sessionId: String) {
        runCatching {
            prefs.setItem(key(sessionId), "")
        }
    }

    private fun key(sessionId: String): String = "$keyPrefix$sessionId"
}

fun encodeGuideProgress(progress: GuideProgress): String = JSONObject().apply {
    put("sessionId", progress.sessionId)
    put("specVersion", progress.specVersion)
    put("lastStepIndex", progress.lastStepIndex)
    put("status", progress.status.name)
    put("updatedAt", progress.updatedAt)
}.toString()

fun decodeGuideProgress(raw: String): GuideProgress? {
    if (raw.isBlank()) return null
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val sessionId = json.optString("sessionId")
    if (sessionId.isEmpty()) return null
    val status = runCatching {
        GuideProgressStatus.valueOf(json.optString("status"))
    }.getOrNull() ?: return null
    return GuideProgress(
        sessionId = sessionId,
        specVersion = json.optInt("specVersion"),
        lastStepIndex = json.optInt("lastStepIndex"),
        status = status,
        updatedAt = json.optLong("updatedAt"),
    )
}
