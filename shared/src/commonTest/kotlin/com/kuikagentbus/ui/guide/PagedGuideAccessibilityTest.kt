package com.kuikagentbus.ui.guide

import kotlin.test.Test
import kotlin.test.assertEquals

class PagedGuideAccessibilityTest {

    private val pages = listOf(
        PagedGuidePage("one", "01", "第一页\n标题", "正文第一行\n正文第二行", PagedGuideVisual.CONNECT),
        PagedGuidePage("two", "02", "第二页", "正文", PagedGuideVisual.AGENT),
    )

    @Test
    fun announcementIncludesTitleProgressAndBody() {
        assertEquals(
            "第二页。第 2 页，共 2 页。正文",
            pagedGuideAnnouncement(pages, 1),
        )
    }

    @Test
    fun multilineTitleAndBodyAreFlattenedForSpeech() {
        assertEquals(
            "第一页，标题。第 1 页，共 2 页。正文第一行正文第二行",
            pagedGuideAnnouncement(pages, 0),
        )
    }

    @Test
    fun invalidIndexAnnouncesNothing() {
        assertEquals("", pagedGuideAnnouncement(pages, 3))
    }
}
