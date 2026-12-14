# KuikAgentBus

在手机上接手电脑上正在跑的 AI 编程 Agent。

电脑上跑着 Codex、Claude Code、DeepSeek Harness、Hermes、Pi、OpenClaw 这类 Agent 时，AgentBus 让你在手机上看到每个任务的进度和完整对话，处理审批和提问，续聊或者新建任务。手机不执行 Agent，它只是你电脑的遥控器；配对之后走加密链路，不需要账号，也不经过第三方服务。

> 状态：早期开发版（Android）。

| 任务列表 | 集中审批 | 对话与审批 |
|---|---|---|
| <img src="images/home.png" width="230" /> | <img src="images/approvals.png" width="230" /> | <img src="images/chat-approval.png" width="230" /> |

| 新建任务 | 设备与安全 | 整页引导 |
|---|---|---|
| <img src="images/new-task.png" width="230" /> | <img src="images/settings.png" width="230" /> | <img src="images/guide.png" width="230" /> |

截图来自应用内的演示模式：任务、对话、审批和设备列表是 Mock 数据，整页引导是应用自己的新手指引。

## 它怎么工作

1. 电脑上运行 Agent-host，并连一个本机 Relay（同一局域网）。
2. 手机扫码配对，拿到这台电脑的凭据。
3. 之后手机上的操作经 Relay 加密传回电脑，由 Agent-host 转给对应的 Agent。

电脑离线时，手机显示上一次同步的快照，只能看不能操作。

## 能做什么

- 任务列表按最近或按项目分组，标出待审批、等待输入、运行中、失败、已中断。
- 打开任务看完整对话：Markdown、代码块、图片；可以续聊、中断、删除（删除取决于 Agent 是否支持）。
- 新建任务：选电脑、Agent 和项目，附图片或文件。
- 审批与提问：允许或拒绝，带选项的问题直接点选。
- 设备与安全：本组手机列表、移除手机或电脑、解散整组。
- 通知：前台横幅；Android 后台本地通知按类别分渠道。
- 电脑离线时只读最后快照。
- 新手引导使用 [KuiklyGuide](https://github.com/AriaLEntropy/KuiklyGuide)：首页 Spotlight 和整页引导。

## 平台与要求

- Android 7.0+（minSdk 24），构建产物只含 `arm64-v8a`。
- 电脑：Windows 10/11、Node.js 22.5+，运行 [Agent-host](https://github.com/AriaLEntropy/Agent-host)。
- 手机和电脑在同一局域网，电脑上运行本机 Relay。

## 安装与配对

目前没有应用商店版本。从源码构建 debug APK（见下一节），安装后：

1. 电脑上启动 Relay 和 Agent-host（步骤见 Agent-host 的 README）。
2. 打开 App 扫码配对；电脑终端出现 `Paired as ...` 即成功。
3. 之后打开 App 会自动重连，不用重新扫码。

## 构建

在仓库根目录写 `local.properties`，指向本机 Android SDK：

```properties
sdk.dir=/path/to/Android/Sdk
```

然后：

```bash
./gradlew :androidApp:assembleDebug
```

APK 在 `androidApp/build/outputs/apk/debug/`。release 构建在本机存在 `keystore/preview.jks` 时使用预览签名，否则产出未签名 APK；`keystore/` 不入库，正式分发前换成自己的签名。

## 测试

```bash
./gradlew :shared:testDebugUnitTest   # 协议加密、快照、配对、命令的单元测试
./gradlew :shared:compileKotlinJs     # JS 目标可编译
./gradlew checkLayering               # 检查 UI / 组件 / 数据层的依赖方向
```

模拟器端到端在 `.github/workflows/e2e-emulator.yml`，需要自托管的 Windows runner 和一套能装 arm64 APK 的模拟器；它会检出 Agent-host 与 Relay，跑配对、快照、新建、续聊、审批和产物往返。

## 架构

| 模块 | 内容 |
|---|---|
| `:shared` | Kuikly 页面与协议层：Relay 快照解封、命令封装、配对与设备管理、Markdown 渲染。引导组件从 GitHub Pages 的 Maven 仓库依赖 `io.github.arialentropy:KuiklyGuide`。 |
| `:androidApp` | Android 宿主：扫码、OkHttp Relay/隧道传输、Keystore 凭据、通知与前台服务；`src/debug` 里有 CI 用的 E2E 驱动。 |
| `:core:platform`、`:core:log`、`:core:data` | 平台能力、日志、本地数据与设置。 |

环境：JDK 17（AGP 8.4）、compileSdk 34。

## 已知限制

- 只支持 Android arm64；`iosApp`、`ohosApp` 目录保留，但未验收。
- 没有接入厂商推送；后台提醒依赖前台服务保持运行。
- 发布包未做正式签名。
- 电脑端需要自建本机 Relay，没有内置公网 Relay。
