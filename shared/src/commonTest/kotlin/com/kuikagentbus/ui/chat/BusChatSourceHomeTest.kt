package com.kuikagentbus.ui.chat

import com.kuikagentbus.ui.home.BUS_HOME_FIXTURE_JSON
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 新建任务页在断网时也要能列出 Agent：
 * 实时快照为空 → 退回首页缓存；有实时快照 → 不看缓存
 */
class BusChatSourceHomeTest {
    @Test
    fun invalidSnapshotIsRejected() {
        assertNull(busChatHomeView(null))
        assertNull(busChatHomeView(""))
        assertNull(busChatHomeView("{"))
    }

    @Test
    fun cachedSnapshotFillsAgentsWhenLiveIsMissing() {
        var cacheReads = 0
        val view = busChatResolveHomeView(live = null) {
            cacheReads++
            BUS_HOME_FIXTURE_JSON
        }
        assertEquals(1, cacheReads)
        assertNotNull(view)
        assertEquals(
            listOf("acp:claude-code", "codex", "dsh"),
            view.agents.filter { it.canStartTask }.map { it.key },
        )
    }

    @Test
    fun liveSnapshotWinsOverCache() {
        var cacheReads = 0
        val view = busChatResolveHomeView(live = BUS_HOME_FIXTURE_JSON) {
            cacheReads++
            "not-a-snapshot"
        }
        assertEquals(0, cacheReads)
        assertNotNull(view)
    }
}
