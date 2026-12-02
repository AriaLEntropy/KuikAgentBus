package com.kuikagentbus.demo

import com.kuikagentbus.data.message.DshMessage
import com.kuikagentbus.data.message.DshMessageAttachment
import com.kuikagentbus.data.message.DshMessageFileRef
import com.kuikagentbus.data.message.DshMessageRole

/** 演示任务的对话内容：与快照状态配合，批准后按状态追加系统回复 */
internal object DemoChatMessages {

    fun forTask(
        taskId: String,
        status: String,
        title: String,
        lastMessage: String,
    ): List<DshMessage> = when (taskId) {
        DemoBusData.APPROVAL_TASK_ID -> approvalTimeline(status)
        DemoBusData.QUESTION_TASK_ID -> listOf(
            message("demo-q-user", DshMessageRole.USER, "连接一直超时，帮我看看是哪里的问题。"),
            message(
                "demo-q-assistant",
                DshMessageRole.ASSISTANT,
                "需要先确认看哪份日志，relay.log 是本次握手记录，tunnel.log 是上一轮。",
            ),
        )

        DemoBusData.RUNNING_TASK_ID -> listOf(
            message("demo-r-user", DshMessageRole.USER, "把缓存层重构一下，补上单测。"),
            message("demo-r-assistant", DshMessageRole.ASSISTANT, "正在补单元测试…"),
        )

        DemoBusData.COMPLETED_TASK_ID -> listOf(
            message("demo-c-user", DshMessageRole.USER, "更新组件库文档，顺便把截图和发布说明带上。"),
            message(
                id = "demo-c-assistant",
                role = DshMessageRole.ASSISTANT,
                content = "3 个文件已更新：组件说明、发布说明和界面截图。",
                attachments = listOf(
                    DshMessageAttachment(
                        artifactId = "demo-artifact-image",
                        contentType = "image/png",
                        size = 204_800,
                        width = 800,
                        height = 600,
                    ),
                ),
                fileRefs = listOf(
                    DshMessageFileRef(
                        path = "/demo/release-notes.md",
                        name = "release-notes.md",
                        contentType = "text/markdown",
                        size = 4_096,
                        artifactId = "demo-artifact-file",
                    ),
                ),
            ),
        )

        DemoBusData.FAILED_TASK_ID -> listOf(
            message("demo-f-user", DshMessageRole.USER, "把这次的学习笔记整理一下。"),
            message("demo-f-assistant", DshMessageRole.ASSISTANT, "session/prompt timed out"),
        )

        DemoBusData.INTERRUPTED_TASK_ID -> listOf(
            message("demo-i-user", DshMessageRole.USER, "把旧主题变量迁到新命名。"),
            message("demo-i-assistant", DshMessageRole.ASSISTANT, "迁移到一半被中断。"),
        )

        DemoBusData.IDLE_TASK_ID -> listOf(
            message("demo-idle-user", DshMessageRole.USER, "先到这里，等我下一步指令。"),
            message("demo-idle-assistant", DshMessageRole.ASSISTANT, "好的，暂无进行中的工作。"),
        )

        else -> genericTimeline(taskId, status, title, lastMessage)
    }

    /** 演示中新任务没有固定夹具：用任务标题和当前状态拼一条可看的对话 */
    private fun genericTimeline(
        taskId: String,
        status: String,
        title: String,
        lastMessage: String,
    ): List<DshMessage> {
        val base = buildList {
            if (title.isNotBlank()) {
                add(message("$taskId-user", DshMessageRole.USER, title))
            }
            add(
                message(
                    "$taskId-assistant",
                    DshMessageRole.ASSISTANT,
                    lastMessage.ifBlank { "演示任务" },
                ),
            )
        }
        return when (status) {
            "completed" -> base + message("$taskId-done", DshMessageRole.ASSISTANT, "演示任务已完成。")
            "interrupted" -> base + message("$taskId-done", DshMessageRole.ASSISTANT, "任务已中断。")
            else -> base
        }
    }

    private fun approvalTimeline(status: String): List<DshMessage> {
        val base = listOf(
            message("demo-a-user", DshMessageRole.USER, "帮我把发布前的改动合一下。"),
            message(
                "demo-a-assistant",
                DshMessageRole.ASSISTANT,
                "需要执行 git merge release/2026-12，请先批准。",
            ),
        )
        return when (status) {
            "running" -> base + message(
                "demo-a-running",
                DshMessageRole.ASSISTANT,
                "已批准，开始执行演示命令。",
            )

            "completed" -> base + listOf(
                message("demo-a-running", DshMessageRole.ASSISTANT, "已批准，开始执行演示命令。"),
                message("demo-a-completed", DshMessageRole.ASSISTANT, "演示任务已完成。"),
            )

            else -> base
        }
    }

    private fun message(
        id: String,
        role: DshMessageRole,
        content: String,
        attachments: List<DshMessageAttachment> = emptyList(),
        fileRefs: List<DshMessageFileRef> = emptyList(),
    ) = DshMessage(
        id = id,
        role = role,
        content = content,
        attachments = attachments,
        fileRefs = fileRefs,
    )
}
