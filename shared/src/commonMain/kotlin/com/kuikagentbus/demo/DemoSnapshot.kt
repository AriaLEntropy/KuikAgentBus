package com.kuikagentbus.demo

/**
 * 演示快照：一台电脑、四个连接器、七种任务状态各一个。
 *
 * 走的是真实 BusStore -> toHomeView 链路，页面不需要演示专用解析。
 */
internal val DEMO_SNAPSHOT_JSON = """
    {
      "agents": [
        {
          "agentId": "demo-host",
          "name": "演示电脑",
          "platform": "windows",
          "online": true,
          "lastSeenAt": "2026-12-02T00:00:00Z",
          "appVersion": "1.0.0-demo",
          "canRemoveProjects": true,
          "canRestartConnectors": true,
          "projectsRoot": "/demo",
          "connectors": [
            {
              "kind": "acp",
              "connectorId": "claude-code",
              "displayName": "Claude Code",
              "available": true,
              "enabled": true,
              "status": "ok",
              "taskCount": 2,
              "canDeleteTasks": true,
              "canAutoApprove": true
            },
            {
              "kind": "acp",
              "connectorId": "opencode",
              "displayName": "OpenCode",
              "available": true,
              "enabled": true,
              "status": "ok",
              "taskCount": 1,
              "canDeleteTasks": true
            },
            {
              "kind": "codex",
              "displayName": "Codex",
              "available": true,
              "enabled": true,
              "status": "ok",
              "taskCount": 1,
              "canDeleteTasks": true
            },
            {
              "kind": "dsh",
              "displayName": "DeepSeek Harness",
              "available": true,
              "enabled": true,
              "status": "ok",
              "taskCount": 3,
              "canDeleteTasks": true
            }
          ]
        }
      ],
      "tasks": [
        {
          "id": "demo:approve",
          "agentId": "demo-host",
          "source": "acp",
          "connectorId": "claude-code",
          "title": "合并发布前变更",
          "projectPath": "/demo/agentbus",
          "projectName": "agentbus",
          "status": "waitingApproval",
          "lastMessage": "请求执行：git merge release/2026-12",
          "pendingRequest": {
            "id": "demo-approve-request",
            "kind": "permission",
            "summary": "请求执行：git merge release/2026-12",
            "detail": "演示数据，不会执行真实命令",
            "questions": [
              {
                "id": "scope",
                "question": "允许范围",
                "options": [
                  {"label": "仅这一次", "description": "只放行本次命令"},
                  {"label": "以后都允许", "description": "写进这台电脑的白名单"}
                ]
              }
            ]
          },
          "origin": "desktop",
          "controllable": true,
          "startedAt": "2026-12-01T23:40:00Z",
          "updatedAt": "2026-12-01T23:58:00Z",
          "taskType": "code"
        },
        {
          "id": "demo:question",
          "agentId": "demo-host",
          "source": "dsh",
          "title": "排查连接超时",
          "projectPath": "/demo/agentbus",
          "projectName": "agentbus",
          "status": "waitingInput",
          "lastMessage": "提问：先看哪份日志？",
          "pendingRequest": {
            "id": "demo-question-request",
            "kind": "input",
            "summary": "先看哪份日志？",
            "detail": "relay.log 是本次握手记录，tunnel.log 是上一轮",
            "questions": [
              {
                "id": "q0",
                "question": "先看哪份日志？",
                "multiSelect": true,
                "options": [
                  {"label": "relay.log"},
                  {"label": "tunnel.log"}
                ]
              }
            ]
          },
          "origin": "watch",
          "controllable": true,
          "startedAt": "2026-12-01T23:10:00Z",
          "updatedAt": "2026-12-01T23:55:00Z",
          "taskType": "diagnose"
        },
        {
          "id": "demo:running",
          "agentId": "demo-host",
          "source": "codex",
          "title": "重构缓存层",
          "projectPath": "/demo/agentbus",
          "projectName": "agentbus",
          "status": "running",
          "lastMessage": "正在补单元测试…",
          "origin": "desktop",
          "controllable": true,
          "startedAt": "2026-12-01T23:20:00Z",
          "updatedAt": "2026-12-01T23:50:00Z",
          "taskType": "code"
        },
        {
          "id": "demo:completed",
          "agentId": "demo-host",
          "source": "acp",
          "connectorId": "opencode",
          "title": "更新组件库文档",
          "projectPath": "/demo/ui-kit",
          "projectName": "ui-kit",
          "status": "completed",
          "lastMessage": "3 个文件已更新",
          "artifacts": [
            {
              "id": "demo-artifact-image",
              "kind": "image",
              "title": "界面截图.png",
              "size": "204800",
              "contentType": "image/png",
              "url": "https://demo.invalid/interface.png"
            },
            {
              "id": "demo-artifact-file",
              "kind": "file",
              "title": "release-notes.md",
              "size": "4096",
              "contentType": "text/markdown",
              "url": "https://demo.invalid/release-notes.md"
            },
            {
              "id": "demo-artifact-link",
              "kind": "link",
              "title": "PR #42",
              "size": "0",
              "contentType": "",
              "url": "https://demo.invalid/pr/42"
            }
          ],
          "origin": "desktop",
          "controllable": true,
          "startedAt": "2026-12-01T21:30:00Z",
          "updatedAt": "2026-12-01T22:05:00Z",
          "taskType": "doc"
        },
        {
          "id": "demo:failed",
          "agentId": "demo-host",
          "source": "dsh",
          "title": "整理学习笔记",
          "projectPath": "/demo/notes",
          "projectName": "notes",
          "status": "failed",
          "lastMessage": "session/prompt timed out",
          "origin": "watch",
          "controllable": true,
          "startedAt": "2026-12-01T20:00:00Z",
          "updatedAt": "2026-12-01T20:20:00Z",
          "taskType": "note"
        },
        {
          "id": "demo:interrupted",
          "agentId": "demo-host",
          "source": "acp",
          "connectorId": "claude-code",
          "title": "迁移旧主题变量",
          "projectPath": "/demo/ui-kit",
          "projectName": "ui-kit",
          "status": "interrupted",
          "lastMessage": "已中断",
          "origin": "phone",
          "controllable": true,
          "startedAt": "2026-12-01T19:00:00Z",
          "updatedAt": "2026-12-01T19:12:00Z",
          "taskType": "code"
        },
        {
          "id": "demo:idle",
          "agentId": "demo-host",
          "source": "dsh",
          "title": "等待下一步指令",
          "projectPath": "/demo/agentbus",
          "projectName": "agentbus",
          "status": "idle",
          "lastMessage": "暂无进行中的工作",
          "origin": "desktop",
          "controllable": true,
          "startedAt": "2026-12-01T18:00:00Z",
          "updatedAt": "2026-12-01T18:30:00Z",
          "taskType": "code"
        }
      ],
      "projects": [
        {"agentId":"demo-host","path":"/demo/agentbus","name":"agentbus","lastUsedAt":"2026-12-01T23:58:00Z","pinned":true},
        {"agentId":"demo-host","path":"/demo/ui-kit","name":"ui-kit","lastUsedAt":"2026-12-01T22:05:00Z","pinned":false},
        {"agentId":"demo-host","path":"/demo/notes","name":"notes","lastUsedAt":"2026-12-01T20:20:00Z","pinned":false}
      ],
      "recentResults": [],
      "recentMessages": [],
      "seq": 1,
      "generatedAt": "2026-12-02T00:00:00Z"
    }
""".trimIndent()
