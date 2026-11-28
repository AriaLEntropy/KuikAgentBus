package com.kuikagentbus.ui.chat

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageRole
import com.kuikagentbus.ui.home.BusApprovalPhase
import com.kuikagentbus.ui.home.BusApprovalRequestState
import com.kuikagentbus.ui.home.BusHomeModelOption
import com.kuikagentbus.theme.DshDefaultDarkTokens
import com.kuikagentbus.theme.DshDefaultLightTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 对话页纯函数断言：模型芯片、工具摘要、正文分块、审批文案与深浅色映射
 *
 * 这些都决定屏幕上「字写成什么、卡片落在哪一档灰」，样式回归先在这里拦住
 */
class BusChatModelTest {

    private fun tool(name: String, content: String, failed: Boolean = false) = DshMessage(
        id = "tool-$name",
        role = DshMessageRole.TOOL,
        content = content,
        toolName = name,
        toolError = failed,
    )

    @Test
    fun composerAccessSeparatesOfflineAndReadOnlyReasons() {
        val available = busChatComposerAccess(controllable = true, computerOnline = true)
        assertFalse(available.blocked)
        assertEquals("", available.hint)

        val offline = busChatComposerAccess(controllable = true, computerOnline = false)
        assertTrue(offline.blocked)
        assertEquals("电脑离线", offline.hint)

        val readOnly = busChatComposerAccess(controllable = false, computerOnline = true)
        assertTrue(readOnly.blocked)
        assertEquals(BUS_CHAT_READONLY_HINT, readOnly.hint)

        val both = busChatComposerAccess(controllable = false, computerOnline = false)
        assertTrue(both.blocked)
        assertEquals("电脑离线", both.hint)
    }

    @Test
    fun historyNoticePrefersOfflineCacheOverStaleRetry() {
        assertEquals(
            BusChatHistoryNotice.OFFLINE_CACHE,
            busChatHistoryNotice(computerOnline = false, recordsStale = true),
        )
        assertEquals(
            BusChatHistoryNotice.OFFLINE_CACHE,
            busChatHistoryNotice(computerOnline = false, recordsStale = false),
        )
        assertEquals(
            BusChatHistoryNotice.STALE,
            busChatHistoryNotice(computerOnline = true, recordsStale = true),
        )
        assertEquals(
            BusChatHistoryNotice.NONE,
            busChatHistoryNotice(computerOnline = true, recordsStale = false),
        )
    }

    @Test
    fun modelChipKeepsSuffixAndEffort() {
        assertEquals("V4-Flash · 高", busChatModelChipLabel("DeepSeek-V4-Flash", "m", "high"))
        assertEquals("Claude Opus 4.1", busChatModelChipLabel("Claude Opus 4.1", "m", ""))
        assertEquals("v4-pro · 中", busChatModelChipLabel("", "deepseek-v4-pro", "medium"))
        assertEquals("默认模型", busChatModelChipLabel("", "", ""))
    }

    @Test
    fun modelSelectorVisibilityFollowsConnectorModelList() {
        assertFalse(busChatModelSelectionAvailable(emptyList()))
        assertTrue(
            busChatModelSelectionAvailable(
                listOf(BusHomeModelOption(id = "model-1", displayName = "Model 1")),
            ),
        )
    }

    @Test
    fun unavailableModelSnapshotKeepsLastKnownSelection() {
        val known = listOf(
            BusHomeModelOption(
                id = "model-1",
                displayName = "Model 1",
                defaultEffort = "low",
                efforts = listOf("low", "high"),
            ),
        )
        val refresh = busChatModelRefresh(known, null, "model-1", "high")
        assertEquals(known, refresh.models)
        assertTrue(refresh.available)
        assertEquals(BusChatModelSelection("model-1", "high"), refresh.selection)
    }

    @Test
    fun authoritativeEmptyModelListHidesSelection() {
        val known = listOf(BusHomeModelOption(id = "model-1", displayName = "Model 1"))
        val refresh = busChatModelRefresh(known, emptyList(), "model-1", "")
        assertTrue(refresh.models.isEmpty())
        assertFalse(refresh.available)
        assertEquals(BusChatModelSelection("", ""), refresh.selection)
    }

    @Test
    fun refreshedModelListPreservesChoiceOrFallsBackToFirst() {
        val first = BusHomeModelOption(
            id = "model-1",
            displayName = "Model 1",
            defaultEffort = "low",
            efforts = listOf("low", "high"),
        )
        val second = BusHomeModelOption(
            id = "model-2",
            displayName = "Model 2",
            defaultEffort = "medium",
            efforts = listOf("medium", "high"),
        )

        assertEquals(
            BusChatModelSelection("model-2", "high"),
            busChatModelSelection(listOf(first, second), "model-2", "high"),
        )
        assertEquals(
            BusChatModelSelection("model-1", "low"),
            busChatModelSelection(listOf(first), "model-2", "high"),
        )
        assertEquals(
            BusChatModelSelection("", ""),
            busChatModelSelection(emptyList(), "model-2", "high"),
        )
        assertEquals(
            BusChatModelSelection("model-2", "medium"),
            busChatModelSelection(listOf(first, second), "model-2", "removed-effort"),
        )
    }

    @Test
    fun modelSuffixStripsOnlyVendorPrefix() {
        assertEquals("V4-Flash", busChatModelSuffix("DeepSeek-V4-Flash"))
        assertEquals("5.1", busChatModelSuffix("gpt-5.1"))
        assertEquals("Claude Opus 4.1", busChatModelSuffix("Claude Opus 4.1"))
    }

    @Test
    fun agentSubtitleUsesProviderThenLocal() {
        assertEquals("OpenAI · 本机", busChatAgentSubtitle("codex"))
        assertEquals("Anthropic · 本机", busChatAgentSubtitle("claude"))
        assertEquals("DeepSeek · 本机", busChatAgentSubtitle("dsh"))
        assertEquals("通用 ACP 连接器", busChatAgentSubtitle("acp"))
        assertEquals("本机 Agent", busChatAgentSubtitle("other"))
    }

    @Test
    fun effortLabelTranslatesKnownTiersAndKeepsUnknownTier() {
        assertEquals("极低", busChatEffortLabel("minimal"))
        assertEquals("低", busChatEffortLabel("low"))
        assertEquals("中", busChatEffortLabel("medium"))
        assertEquals("高", busChatEffortLabel("high"))
        assertEquals("极高", busChatEffortLabel("xhigh"))
        assertEquals("最高", busChatEffortLabel("max"))
        assertEquals("custom-tier", busChatEffortLabel("custom-tier"))
        assertEquals("", busChatEffortLabel("  "))
    }

    @Test
    fun selectingAnotherModelUsesItsDefaultEffortBeforeTheOldChoice() {
        val model = BusHomeModelOption(
            id = "model-2",
            displayName = "Model 2",
            defaultEffort = "medium",
            efforts = listOf("low", "medium", "high"),
        )

        assertEquals("medium", busChatModelEffortSelection(model, "high"))
        assertEquals("medium", busChatModelEffortSelection(model, ""))
        assertEquals(
            "high",
            busChatModelEffortSelection(model.copy(defaultEffort = "missing"), "high"),
        )
        assertEquals(
            "low",
            busChatModelEffortSelection(model.copy(defaultEffort = "missing"), "missing"),
        )
        assertEquals("", busChatModelEffortSelection(model.copy(efforts = emptyList()), "high"))
    }

    @Test
    fun lateReceiptClearsOnlyTheSelectionThatWasActuallySubmitted() {
        val submitted = BusChatStagedSelection("model-b", "high", false)
        val changed = BusChatStagedSelection("model-c", "low", true)

        assertTrue(busChatCanClearStaged(submitted, submitted))
        assertFalse(busChatCanClearStaged(submitted, changed))
        assertFalse(busChatCanClearStaged(submitted, changed.copy(effort = "high")))
        assertFalse(busChatCanClearStaged(submitted, changed.copy(autoApprove = false)))
    }

    @Test
    fun rejectedModelRollbackIgnoresUnrelatedStagedChanges() {
        val submitted = BusChatStagedSelection("model-b", "high", true)

        assertTrue(
            busChatCanClearRejectedModel(
                submitted,
                submitted.copy(effort = "low", autoApprove = false),
            ),
        )
        assertFalse(
            busChatCanClearRejectedModel(
                submitted,
                submitted.copy(modelId = "model-c"),
            ),
        )
    }

    @Test
    fun interruptRetryIdentitySeparatesRunningRounds() {
        assertEquals(
            busChatInterruptRetryKey("agent-1", "task-1", 1),
            busChatInterruptRetryKey("agent-1", "task-1", 1),
        )
        assertTrue(
            busChatInterruptRetryKey("agent-1", "task-1", 1) !=
                busChatInterruptRetryKey("agent-1", "task-1", 2),
        )
    }

    @Test
    fun runningRoundAdvancesOnlyWhenTaskEntersRunning() {
        assertEquals(1L, busChatRunningRound("", "running", 0L))
        assertEquals(1L, busChatRunningRound("running", "running", 1L))
        assertEquals(1L, busChatRunningRound("running", "interrupted", 1L))
        assertEquals(2L, busChatRunningRound("interrupted", "running", 1L))
    }

    @Test
    fun approvalCardShowsOnlyOpenRequestPhases() {
        val open = listOf(
            BusApprovalPhase.Pending,
            BusApprovalPhase.Submitting,
            BusApprovalPhase.Failed,
        )
        open.forEach { phase ->
            assertTrue(busChatApprovalCardVisible("request-1", BusApprovalRequestState("content", phase)))
        }
        assertFalse(
            busChatApprovalCardVisible(
                "request-1",
                BusApprovalRequestState(
                    key = "content",
                    phase = BusApprovalPhase.Submitting,
                    missingFromLiveSnapshot = true,
                ),
            ),
        )
        listOf(
            BusApprovalPhase.Answered,
            BusApprovalPhase.DesktopHandled,
            BusApprovalPhase.Invalid,
        ).forEach { phase ->
            assertFalse(busChatApprovalCardVisible("request-1", BusApprovalRequestState("content", phase)))
        }
        assertFalse(busChatApprovalCardVisible("", BusApprovalRequestState("content")))
        assertFalse(busChatApprovalCardVisible("request-1", BusApprovalRequestState("")))
    }

    @Test
    fun blocksSplitParagraphHeadingListAndCode() {
        val blocks = busChatBlocks(
            """
            # 结论
            第一段
            第二行

            - 条目一
            - 条目二

            1. 读文件
            2. 改文件

            ```
            npm run build
            ```
            """.trimIndent(),
        )
        assertEquals(5, blocks.size)
        assertEquals(BusChatBlock.Heading("结论"), blocks[0])
        assertEquals(BusChatBlock.Paragraph("第一段\n第二行"), blocks[1])
        assertEquals(BusChatBlock.Bullets(listOf("条目一", "条目二")), blocks[2])
        assertEquals(BusChatBlock.Numbered(listOf("读文件", "改文件")), blocks[3])
        assertEquals(BusChatBlock.Code("npm run build"), blocks[4])
    }

    @Test
    fun inlineMarkdownIsStripped() {
        assertEquals("看这里 完整说明", busChatPlainInline("**看这里** [完整说明](https://example.com)"))
        assertEquals("code 不换字体", busChatPlainInline("`code` 不换字体"))
        val block = busChatBlocks("正文里有 `npm run build` 和 **加粗**").single()
        assertEquals(BusChatBlock.Paragraph("正文里有 npm run build 和 加粗"), block)
    }

    @Test
    fun toolSummaryCountsWritesAndEdits() {
        val tools = listOf(
            tool("read_file", "读取 a.kt"),
            tool("write_file", "写入 b.kt"),
            tool("apply_patch", "编辑 c.kt"),
            tool("bash", "ls -lh"),
        )
        assertEquals("查看 4 次工具调用，写入 1 个文件，编辑 1 个文件", busChatToolSummary(tools))
        assertEquals("查看 1 次工具调用", busChatToolSummary(listOf(tool("bash", "ls"))))
        val parts = busChatToolSummaryParts(tools)
        assertEquals("查看 4 次工具调用", parts.head)
        assertEquals("，写入 1 个文件，编辑 1 个文件", parts.tail)
        assertEquals("查看 1 次工具调用", busChatToolSummaryParts(listOf(tool("bash", "ls"))).head)
    }

    @Test
    fun expandedToolGroupHeadSwapsToCollapse() {
        val head = busChatToolSummaryParts(listOf(tool("bash", "ls"))).head
        assertEquals("查看 1 次工具调用", head)
        assertEquals("收起 1 次工具调用", busChatToolSummaryHead(head, true))
        assertEquals(head, busChatToolSummaryHead(head, false))
        // 补充段不参与替换，展开后仍是「，写入 N 个文件」
        val group = busChatToolSummaryParts(listOf(tool("write", "a.ts"), tool("bash", "ls")))
        assertEquals("收起 2 次工具调用", busChatToolSummaryHead(group.head, true))
        assertEquals("，写入 1 个文件", group.tail)
    }

    @Test
    fun stepRowsCarryLabelSummaryAndFailure() {
        val step = busChatSteps(listOf(tool("bash", "ls -lh /tmp\n", failed = true))).single()
        assertEquals("执行命令", step.label)
        assertEquals("ls -lh /tmp", step.summary)
        assertTrue(step.failed)
    }

    @Test
    fun approvalTitleAndCodeLines() {
        assertEquals("需要批准：写入 src/payment/refund.ts", busChatApprovalTitle("fileChange", "写入 src/payment/refund.ts"))
        assertEquals("需要回复：选哪一项", busChatApprovalTitle("input", "选哪一项"))
        assertEquals(
            listOf("- old", "+ new"),
            busChatApprovalCodeLines("- old\n\n+ new\n+ extra"),
        )
        assertTrue(busChatApprovalCodeLines(" ").isEmpty())
    }

    @Test
    fun approvalProjectionKeepsRequestIdentityQuestionsAndReplyMode() {
        val request = BusChatPendingRequest(
            requestId = "request-1",
            kind = "input",
            summary = "选哪一项",
            detail = "完整说明",
            questions = listOf(
                com.kuikagentbus.ui.home.BusApprovalQuestion(
                    id = "choice",
                    question = "先看哪份日志？",
                    options = listOf("relay.log" to "中继日志"),
                    multiSelect = false,
                ),
            ),
        )

        val item = busChatApprovalItem("task-1", request)

        assertEquals("task-1|request-1", item.key)
        assertEquals("task-1", item.taskId)
        assertEquals("request-1", item.requestId)
        assertTrue(item.replyOnly)
        assertEquals(request.questions, item.questions)
        assertEquals(request.detail, item.detail)
    }

    @Test
    fun autoApproveRequiresSupportAndProject() {
        assertTrue(busChatCanShowAutoApprove(canAutoApprove = true, hasProject = true))
        assertFalse(busChatCanShowAutoApprove(canAutoApprove = true, hasProject = false))
        assertFalse(busChatCanShowAutoApprove(canAutoApprove = false, hasProject = true))
    }

    @Test
    fun rowGapFollowsTurnRules() {
        val user = BusChatRow.Message(DshMessage("u", DshMessageRole.USER, "hi"))
        val assistant = BusChatRow.Message(DshMessage("a", DshMessageRole.ASSISTANT, "yo"))
        val group = BusChatRow.ToolGroup("g", listOf(tool("bash", "ls")))
        assertEquals(0f, busChatRowGap(null, user))
        assertEquals(24f, busChatRowGap(assistant, user))
        assertEquals(8f, busChatRowGap(user, group))
        assertEquals(14f, busChatRowGap(group, assistant))
        assertEquals(8f, busChatRowGap(user, assistant))
    }

    @Test
    fun lightPaletteKeepsMockValues() {
        val p = busChatPalette(DshDefaultLightTokens)
        assertFalse(p.isDark)
        assertEquals(0xFFF4F4F6L, p.bgBase.hexColor)
        assertEquals(0xFF6E5FA3L, p.kuik.hexColor)
        assertEquals(0xFF1D1B20L, p.solid.hexColor)
        assertEquals(0xFFF3F3F6L, p.glassBase.hexColor)
        assertEquals(0xFFF1F0F4L, p.glassTop.hexColor)
    }

    @Test
    fun darkPaletteFollowsThemeTokensAndDropsGlow() {
        val colors = DshDefaultDarkTokens
        val p = busChatPalette(colors)
        assertTrue(p.isDark)
        assertEquals(colors.bgCanvas.hexColor, p.bgBase.hexColor)
        assertEquals(colors.bgModulePlatform.hexColor, p.surface.hexColor)
        assertEquals(colors.labelPrimary.hexColor, p.ink.hexColor)
        assertEquals(colors.labelPrimaryForeground.hexColor, p.onSolid.hexColor)
        assertEquals(0x00000000L, p.glowTop.hexColor)
        assertEquals(0x00000000L, p.glowClear.hexColor)
        // 玻璃必须跟着页面底色走，不能残留浅色的 #F3F3F6
        assertTrue(p.glassBase.hexColor != 0xFFF3F3F6L)
        assertEquals(colors.bgCanvas.hexColor, p.glassTop.hexColor)
    }
}
