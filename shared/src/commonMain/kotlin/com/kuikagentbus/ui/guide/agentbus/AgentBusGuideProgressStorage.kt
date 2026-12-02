package com.kuikagentbus.ui.guide.agentbus

import com.kuikagentbus.ui.guide.GuideProgress
import com.kuikagentbus.ui.guide.GuideProgressStatus
import com.kuikagentbus.ui.guide.GuideProgressStorage
import com.tencent.kuikly.core.module.SharedPreferencesModule
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

internal class AgentBusGuideProgressStorage(
    private val prefs: SharedPreferencesModule,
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

    private fun key(sessionId: String): String = "bus_guide_progress_$sessionId"
}

internal fun encodeGuideProgress(progress: GuideProgress): String = JSONObject().apply {
    put("sessionId", progress.sessionId)
    put("specVersion", progress.specVersion)
    put("lastStepIndex", progress.lastStepIndex)
    put("status", progress.status.name)
    put("updatedAt", progress.updatedAt)
}.toString()

internal fun decodeGuideProgress(raw: String): GuideProgress? {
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
