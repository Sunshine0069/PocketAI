# PocketAI 开发进度日志

- 更新日期：2026-12-20
- 当前阶段：阶段 1–9 已完成；阶段 10 已实现待 Redmi 真机端到端验收；阶段 11 进行中（会话列表/切换/删除已完成，其余发布准备待做）
- 当前结论：Debug 构建、Room/KSP 注解处理、语音输入与播报、模型切换引导、本地推理与模型管理、会话历史管理、LiteRT-LM 双机 POC 和现有 JVM 单元测试均通过
- 目标设备：Redmi K80P / K40S（手机端）
- 工程结构：单模块 `:app`，Kotlin + Jetpack Compose + MVVM + Repository
- 当前状态：2026-12-20 阶段 10 核心接入完成，并已开始阶段 11（会话历史列表/切换/删除）

## 0. 交接摘要（给下一个开发账号，2026-12-20）

1. **已完成功能**：阶段 1–10 功能实现全部完成，并开始阶段 11：新增会话历史列表、会话切换与删除入口；此前已完成应用架构、Compose 聊天界面、安全设置与 API Key 加密、云端聊天链路、Room 多轮历史、语音输入、语音播报、模型切换引导、本地模型选型与双机真机 POC，以及主应用的 `LocalAiEngine`、模型导入/下载/校验/删除与设置/聊天联动。详见第 1 节。
2. **修改和新增文件**：阶段 11 修改会话模型/映射/DAO/仓库、聊天 ViewModel/状态/界面与字符串，并新增 `ChatRepositoryImplTest`；阶段 10 新增本地模型管理、`LocalAiEngine` 及配套测试。完整清单见第 3 节。
3. **当前编译状态**：可以正常编译。2026-12-20 `:app:testDebugUnitTest :app:assembleDebug` 为 `BUILD SUCCESSFUL`，24 项 JVM 单元测试全部通过；Debug APK 约 84 MB（包含 `arm64-v8a` 与 `x86_64` LiteRT-LM 原生库）。详见第 4 节。
4. **未完成任务**：阶段 10 真机端到端验收（本地模型下载/导入、校验、聊天、停止、删除与重启恢复）；阶段 11 剩余任务（会话历史真机验收、聊天流式展示/失败重试、全量真机测试、正式包名/签名/隐私配置与 ABI 拆分）；K80 Pro 的 Qwen3.5-0.8B INT8 可选质量模型。详见第 5 节。
5. **下一步开发顺序**：先在 Redmi K80P / K40S 上完成阶段 10 主应用端到端验收和阶段 11 会话历史人工验收，再处理聊天流式展示/失败重试与发布前配置、ABI 拆分和全量测试。详见第 6 节。
6. **未解决与注意问题**：阶段 10 主应用本地链路与会话历史 UI 尚未真机实测；Debug APK 因双 ABI 原生库增至约 84 MB，发布需拆分；0.6B 仅 1280 tokens 上下文且准确性有限；0.8B 冷启动约 16 秒、内存约 2.1 GiB；模型在线下载依赖 Hugging Face 网络；工作区尚未提交 Git；部分语音、TTS、Room 人工验收仍待补。详见第 7 节。

### 交接必读（下一个开发/AI 账号）

- **先读文件**：根目录 `AGENTS.md`（项目规范）、本日志、`tools/local-model-poc/README.md`（阶段 9 模型/运行时选型与双机实测数据）。
- **构建命令**：

  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio1\jbr'
  .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
  ```

  最近一次结果：`BUILD SUCCESSFUL`，24 项 JVM 单元测试通过，Debug APK 约 84 MB（双 ABI 原生库）。NDK `28.2.13676358` 缺少 `source.properties` 仅是环境警告，不影响当前构建。
- **关键版本约束**：
  - Gradle 9.6.0 / AGP 9.5.3 / Kotlin 2.2.10 不要随意升级。
  - LiteRT-LM 固定 **0.16.1**；不要直接升到 0.17+（使用 Kotlin 2.4 元数据，与当前 Kotlin 2.2.10 不兼容）。
  - coroutines 保持 **1.11.0**；LiteRT-LM 0.16.1 的 `sendMessageAsync` 在 1.9/1.10 下会报 `SendChannel.close$default` 的 `NoSuchMethodError`。
- **安全与数据约束**：
  - API Key 继续使用 Android Keystore 保存，禁止硬编码、写日志或提交到 Git。
  - 模型文件禁止进入 APK、Git 和系统备份；当前存放于应用 `filesDir/models/`，并已在备份规则中排除。
  - 本地模型上下文 1280 tokens：当前 `ChatRepositoryImpl` 本地裁剪为最近 10 条消息、最多 800 字符，`LocalAiEngine` 限制输出 256 tokens；修改提示词/历史逻辑时不要突破预算。
- **Git 状态**：当前只有初始提交 `7a8b161`；阶段 1–11 的所有源码、测试、schema、POC 工程和本日志均未提交/未跟踪。接手后先查看 `git status` 与 diff，再按功能拆分提交；`.idea/misc.xml` 属于 IDE 自动改动，不应混入功能提交。
- **设备状态**：阶段 9 POC 已在 Redmi K40S 与 K80 Pro 完成真机验收（数据见 POC README）；主应用阶段 10 本地模型链路、阶段 11 会话历史尚未完成真机端到端/界面验收。检查时 K80 Pro 通过 ADB 在线但处于锁屏，K40S 未连接。
- **接手后的第一优先级**：不要重复实现已完成功能。先在 Redmi 设备上完成阶段 10 主应用本地模型链路验收和阶段 11 会话历史验收并修复问题，再按“流式展示/重试 → 发布配置/ABI 拆分/隐私与签名 → 全量真机测试”的顺序推进。

## 1. 已完成的功能

### 阶段 1：应用基础架构

- 建立应用级依赖容器 `PocketAiApplication` 与 `AppContainer`。
- 添加 Coroutines、Lifecycle ViewModel/Compose 依赖。
- `MainActivity` 只负责 edge-to-edge 和 Compose 根界面承载。
- 保持现有 Gradle、AGP、Kotlin 版本，不随意升级基础构建版本。

### 阶段 2：聊天界面

- 实现 Material 3 聊天页面：
  - 顶部标题、当前引擎显示、“设置”和“新对话”入口。
  - 空对话引导页。
  - 用户/助手消息气泡。
  - 支持多行输入、发送按钮、生成中停止按钮。
  - 软键盘和系统栏 Insets 处理。
  - 新消息自动滚动到底部。
- 实现基础 `ChatViewModel` 和 `StateFlow` 状态管理。
- 建立 `ChatMessage`、`ChatRole`、`AiEngineType` 等模型。

### 阶段 3：安全设置存储

- 使用 DataStore Preferences 保存普通设置：
  - Base URL。
  - 模型名称。
  - 云端/本地运行方式。
  - 自动播报开关。
- 使用 Android Keystore + AES-256-GCM 加密保存 API Key：
  - 本地只保存密文和随机 IV。
  - API Key 不回显、不写日志、不硬编码。
  - 密钥损坏或丢失时自动清除无效密文。
- 设置页支持保存、替换和清除 API Key。
- 配置备份排除规则，将 `secure_api_key.preferences_pb` 从云备份和设备迁移中排除。
- Base URL 进行 HTTPS 校验。
- 设置页模型名称已改为下拉列表，目前只有：
  - `deepseek-flash`
  - `deepseek-v4-pro`
- 旧配置中的无效模型名称（如 `deepseek`、`gpt-4o-mini`）会归一化为 `deepseek-flash`。

### 阶段 4：云端 AI 聊天链路

- 建立统一 `AiEngine` 接口和 `AiEngineProvider`。
- 实现 `RemoteAiEngine`，从安全设置读取 Base URL、模型名称和 API Key。
- 使用 OkHttp 调用 OpenAI 兼容接口：
  - 请求地址：`<Base URL>/chat/completions`。
  - 请求体：`model` + `messages`。
  - 读取 `choices[0].message.content`。
- 使用 `kotlinx.serialization` 完成请求/响应 JSON 处理。
- 配置 OkHttp 超时：
  - 连接 15 秒。
  - 写入 15 秒。
  - 读取 60 秒。
  - 总超时 90 秒。
- 支持请求取消：点击“停止”或开始新对话时取消 OkHttp Call。
- 完成错误类型与界面提示映射：
  - 缺少 API Key。
  - 配置错误。
  - 网络异常。
  - 超时。
  - 401/403 鉴权失败。
  - 429 限流。
  - 5xx 服务端错误。
  - 服务端拒绝请求（显示服务端错误详情，最多 200 字符，并遮蔽可能回显的 API Key）。
  - 响应格式错误和空回复。
- 请求期间显示进度条，失败时在输入栏上方显示可关闭的错误提示。
- 选择“本地模型”时目前已由阶段 10 的 `LocalAiEngine` 实现；未安装本地模型时返回明确的“尚未导入本地模型”错误。

### 阶段 5：Room 与多轮历史

- 添加 Room 数据库 `pocketai.db`，数据库版本为 1。
- 新增表：
  - `conversations`：会话 ID、标题、创建时间、更新时间。
  - `chat_messages`：消息 ID、会话 ID、角色、内容、创建时间。
- 消息表使用外键关联会话，删除会话时级联删除消息。
- 消息表建立 `conversation_id + created_at_millis` 组合索引。
- 启动时读取最近更新的会话并恢复消息。
- 发送流程：
  1. 用户消息先写入 Room。
  2. 调用云端模型。
  3. 成功后将助手回复写入 Room。
  4. 请求失败时保留用户消息，不保存不存在的助手回复。
- 点击“新对话”会创建并保存新的空会话；重启后仍恢复这个最新会话。
- 实现 `PromptBuilder` 裁剪多轮上下文：
  - 默认保留最近 20 条非系统消息。
  - 默认字符上限 8000。
  - 系统消息始终保留在请求开头。
  - 最新用户消息始终保留；单条消息超长时截断到剩余字符预算。
- Room 数据库结构已导出到 `app/schemas/`。

### 阶段 6：语音输入

- 使用 Android 系统 `SpeechRecognizer`，不引入第三方语音识别库。
- Manifest 增加：
  - `RECORD_AUDIO` 权限。
  - `RecognitionService` 的 `queries` 声明。
- 在 Compose 中使用 `ActivityResultContracts.RequestPermission` 申请麦克风运行时权限。
- 新增 `VoiceRecognizer` 封装：
  - 检查系统语音识别服务是否可用。
  - 启动、停止、取消和销毁识别器。
  - 返回部分识别结果、最终结果和统一错误类型。
  - 默认识别语言为简体中文 `zh-CN`。
  - 映射无匹配、网络、音频、服务忙碌、权限拒绝和语言不可用等错误。
- `ChatViewModel` 接入语音事件：
  - 开始识别时保存当前输入作为前缀。
  - 部分结果实时更新输入框。
  - 最终结果追加到原有输入内容，不自动发送。
  - 取消识别时恢复到开始前的输入内容。
  - 开始新对话、离开聊天页或 ViewModel 销毁时停止并释放语音识别器。
- 聊天输入栏增加：
  - 空闲时“语音”按钮。
  - 聆听中“正在聆听…”、“完成”和“取消”。
  - 聆听时禁止手动编辑输入框和发送。
  - 语音错误提示条。
- 新增“语音输入中”Compose 预览并完成视觉检查。

### 阶段 7：语音播报

- 使用 Android 系统 `TextToSpeech`，不引入第三方 TTS 库。
- 新增 `TextToSpeechSpeaker` 封装：
  - 按需初始化，首次自动播报时才绑定系统语音引擎。
  - 使用简体中文 `zh-CN`，通过 `TextToSpeech.QUEUE_FLUSH` 打断旧播报并播放最新回复。
  - 初始化完成前暂存待播报文本，初始化完成后自动播放。
  - `stop()` 停止当前播报并丢弃未开始的待播报文本。
  - `release()` 在离开聊天页或应用退到后台时释放引擎，回到页面后可再次按需初始化。
  - `destroy()` 在 ViewModel 销毁时回收 TTS，并通过初始化编号忽略过期回调。
  - 错误通过 `VoiceOutputError` 反馈：服务不可用、中文语音不可用、合成失败。
- Manifest 的 `queries` 增加 `android.intent.action.TTS_SERVICE`，保证 Android 11+ 能发现系统语音引擎。
- `ChatViewModel` 接入：
  - 观察设置中的 `autoSpeak`，仅在开启时自动播报本次新生成的助手回复。
  - 播报前确认聊天页可见且消息仍在当前会话，避免切到设置页或新建对话后误播报。
  - 发送新消息、开始语音输入、点击“新对话”时停止播报，保证录音与播报互斥。
  - 聊天页进入后台、进入设置页或销毁时停止语音输入并释放 TTS。
- 聊天页增加“播报失败”可关闭提示条和 Compose 预览。

### 阶段 8：云端/本地模型切换体验

- 新增 `AiEngineAvailability` Domain 接口，由 `AiEngineProvider` 实现，统一判断某个引擎是否已注册可用。
- `AppContainer` 共享同一个 `AiEngineProvider`，向 `ChatRepository`、`ChatViewModel` 和 `SettingsViewModel` 暴露引擎可用性。
- 设置页改进：
  - “云端模型”和“本地模型”下方增加用途说明。
  - 本地模型尚未注册时禁用单选，并显示“本地推理尚未接入，当前暂不可用”。
  - 对旧版本已保存本地模型的配置，保留选中状态并显示错误提示，引导用户切换为云端模型后保存。
  - ViewModel 拦截不可用引擎的选择和保存，并返回明确提示。
- 聊天页改进：
  - 选中的引擎不可用时，顶部副标题显示“本地模型（暂不可用）”。
  - 顶部下方显示引导条“本地模型暂不可用，请前往设置切换为云端模型。”并提供“去设置”按钮。
  - 发送按钮在引擎不可用时禁用，`sendMessage()` 中也增加兜底校验，防止误请求。
  - 新对话重置状态时保留当前引擎可用性。
- 新增“本地模型不可用”和“设置页面（本地不可用）”Compose 预览。
- 阶段 10 更新说明：本地模型已通过 `LocalAiEngine` 接入；导入/下载模型后本地引擎可用，不可用引导文案已更新为“本地模型暂不可用，请前往设置导入模型或切换为云端模型。”。

### 阶段 9：本地模型技术验证

- 选型结论：**LiteRT-LM Android 0.16.1（CPU / XNNPACK）+ Qwen3-0.6B INT4 no-think**（`qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm`，347,251,840 字节，约 331.2 MiB，Apache-2.0，1280 tokens 上下文）。
- 选型原因：
  - LiteRT-LM 0.16.1 AAR 同时提供 `arm64-v8a` 与 `x86_64` 原生库，minSdk 24，满足 minSdk 33。
  - 0.16.1 使用 Kotlin 2.2.21 元数据，与项目 Kotlin 2.2.10 兼容；0.17.1 使用 Kotlin 2.4.0 元数据，当前工程编译失败。
  - 0.6B INT4 模型仅约 331 MiB，社区基准与模拟器实测峰值内存约 1 GB，适合 K80P/K40S 双机型首轮验证。
- 兼容性发现：
  - LiteRT-LM 0.16.1 的 `sendMessageAsync` 流结束回调会调用 `SendChannel.close$default`，运行时要求 coroutines 1.11.0。
  - 项目当前 coroutines 1.10.2 会在流结束时抛出 `NoSuchMethodError`。
  - 已验证 coroutines 1.11.0 可与 Kotlin 2.2.10 一同编译，并在模拟器上正常运行。
- 新增独立 POC 工程 `tools/local-model-poc/`（不参与主应用 Gradle 构建，不把模型或 LiteRT-LM 依赖带入正式 APK）：
  - `MainActivity.kt` 使用 `Engine`、`EngineConfig(Backend.CPU())` 加载模型，通过 `Conversation.sendMessageAsync` 流式收集 `Content.Text`。
  - 支持通过 Intent 覆盖 prompt 与模型路径，输出初始化耗时、首字耗时、总耗时、分片数、VmHWM/VmRSS 和中文回复。
  - `README.md` 记录选型、兼容性矩阵、模拟器与 Redmi K40S / K80 Pro 实测结果及复测命令。
- Android 16 x86_64 模拟器实测（多次冷启动）：
  - 初始化 1.25–1.37 秒；首字 0.77–1.04 秒；总耗时 0.87–2.63 秒；峰值 VmHWM 约 990–993 MB。
  - 中文自我介绍、节日祝福可正常生成；Kotlin 协程解释出现事实错误，17×23 回答 221，说明 0.6B 模型推理与准确性有限。
- Redmi K40S 真机验收（2026-12-19）：
  - 设备：Redmi K40S（`22021211RC` / `munch`），Android 14（API 34），骁龙 870（`SM8250` / `arm64-v8a`），12 GB 内存，剩余存储约 99 GB，测试开始电量 99%、电池温度 19.6°C。
  - 7 个单轮中文用例：初始化 1.69–1.92 秒；首字 1.08–1.22 秒；短回答总耗时 1.5–4.0 秒；长回答（88/120 分片）5.3–6.9 秒；峰值 VmHWM 719–754 MB。
  - 10 次连续 88 分片长文本稳定性测试：初始化 1.69–2.26 秒；总耗时稳定在 5.28–5.44 秒；解码约 20–21 分片/秒；峰值 VmHWM 最低 652 MB、最高约 1020 MB（多数运行 699–739 MB，5 次约 1008–1020 MB）。
  - 温度：整轮约 2 分钟主动推理期间电池温度从 19.6°C 升至 22.6°C（约 +3.0°C），`dumpsys thermalservice` 的 Thermal Status 始终为 0，10 次连续推理未观察到降频。
  - 中文质量：自我介绍、节日祝福通顺；Kotlin 协程解释较泛；17×23 本次回答 391（采样有随机性，模拟器上曾答 221）；西湖短文出现“龙井山水”等事实错误；周末计划未按要求给出三个景点，复杂指令跟随较弱。
  - 结论：0.6B INT4 在 K40S 12GB 上性能、内存和温升满足可用门槛，但准确性更适合轻量对话/回退模型。
- Redmi K80 Pro 真机验收（2026-12-19）：
  - 设备：Redmi K80 Pro（`24122RKC7C` / `miro`），Android 17（API 37 / HyperOS 4.0），骁龙 8 Elite（`SM8750` / `arm64-v8a`），16 GB 内存，剩余存储约 144 GB，测试开始电量 38%、电池温度 24.5°C。
  - Qwen3-0.6B INT4 单轮测试：初始化 0.88–1.44 秒；首字 0.58–0.68 秒；总耗时 0.79–3.02 秒；峰值 VmHWM 1.07–1.13 GB；电池温度 24.5 → 25.5°C，Thermal Status 始终为 0。
  - Qwen3-0.6B INT4 连续 10 次 88 分片长文本：初始化 0.81–1.37 秒；总耗时稳定在 2.34–2.39 秒（未降频）；解码约 49–50 分片/秒；峰值 VmHWM 1.07–1.12 GB；电池温度 25.5 → 27.3°C，热状态始终为 0。
  - 0.6B 中文质量与 K40S 一致：简单对话可用；西湖短文仍有“龙井山水”等事实错误，周末计划未按要求给出三个景点；17×23 在 K40S 与 K80 Pro 上都回答 391，模拟器曾回答 221，说明采样存在随机性。
  - 对比 K40S：K80 Pro 初始化快约 1.7–2.2 倍、首字快约 1.8 倍、88 分片解码快约 2.4 倍（约 49–50 对 20–21 分片/秒）。
  - Qwen3.5-0.8B INT8 补测（模型 964,657,152 字节，约 920 MiB，SHA-256 `D6702088983B3A997DB5299558A37D2FD924A94DAF2B09BD42C4E618C6F694A4`，Apache-2.0，4096 tokens；POC 设置 `maxOutputToken = 512` 与 `ThinkingConfig(enableThinking = false)`）：
    - 初始化：首次 17.9 秒，后续冷启动 15.7–15.8 秒，远慢于 0.6B 的 0.8–1.4 秒。
    - 首字 0.60–0.77 秒；解码约 40–41 分片/秒；总耗时 0.68–8.42 秒；峰值 VmHWM 2.09–2.17 GiB（约为 0.6B 的 2 倍）。
    - 电池温度 26.0 → 28.1°C（约 +2.1°C），Thermal Status 始终为 0，未观察到降频。
    - 中文质量：写作、结构和指令跟随明显优于 0.6B（多轮上下文给出三个使用场景，旅行计划列出三个地点和两条注意事项）；但仍有事实错误（“天堑变通途”、苏东坡/苏轼重复、“飞流直下三千尺”、“苏州留白”及不现实的一日路线），且 17×23 回答 441 错误。
  - 双机结论：
    - 阶段 10 MVP 建议 K40S 与 K80 Pro 均默认使用 **Qwen3-0.6B INT4 no-think**，启动快、内存低，K40S 已验证可用；本地模式上下文需限制在约 1000 tokens（模型上限 1280）。
    - **Qwen3.5-0.8B INT8** 作为 K80 Pro 的“高质量”可选模型，需先实现后台预热或 Engine 常驻、加载进度 UI，并接受约 2.2 GB 内存；K40S 暂不建议使用 0.8B。
- 同时评估：
  - 新版 `litert-community/Qwen3-0.6B` 动态 INT4（4096 上下文）要求 LiteRT-LM 0.18.0+，在 0.21.0 CLI 默认思考模式下只得到空白正文，不兼容当前 Kotlin 2.2.10 工程。
  - `Qwen3.5-0.8B_int8.litertlm`（约 920 MiB，4096 上下文，要求 LiteRT-LM ≥ 0.15，约 2 GB 内存）已在 K80 Pro 上完成补测，结果见上。
  - `Gemma3-1B-IT` 仓库下载需要 Hugging Face 授权（401），未选用。

### 阶段 10：LocalAiEngine 与本地模型管理

- 依赖调整：
  - coroutines 从 1.10.2 升级到 **1.11.0**（LiteRT-LM 0.16.1 的 `sendMessageAsync` 在流结束回调中需要 `SendChannel.close$default`，已验证兼容 Kotlin 2.2.10）。
  - 引入 **`com.google.ai.edge.litertlm:litertlm-android:0.16.1`**；Gradle、AGP、Kotlin 版本保持不变。
- 模型管理：
  - 新增 `LocalModelSpec`（Qwen3-0.6B INT4 no-think：文件名、347,251,840 字节、SHA-256、1280 上下文、Hugging Face 下载地址）。
  - 新增 `LocalModelInstaller`：流式复制、磁盘空间检查、进度回调、提前大小校验、复制后大小与 SHA-256 校验；校验通过后替换目标文件，失败/取消自动清理 `.part`。
  - 新增 `LocalModelDownloader`：使用独立 OkHttpClient 从 Hugging Face 下载模型并复用安装器校验。
  - 新增 `LocalModelRepositoryImpl`：支持系统文件选择器导入（`content://`）、在线下载、刷新时完整校验、删除，模型存放于 `filesDir/models/`。
  - `backup_rules.xml` 与 `data_extraction_rules.xml` 增加排除 `models/`，模型不进入 APK、云备份和设备迁移。
- 本地推理引擎：
  - 新增 `LocalAiEngine`：在 `Dispatchers.IO` 初始化 LiteRT-LM `Engine`/`Conversation`，关闭思考，`maxOutputToken = 256`，通过 `sendMessageAsync` 收集 `Content.Text` 后返回完整回复；取消时调用 `cancelProcess()`，`finally` 中关闭 Conversation 与 Engine。
  - 本地上下文由 `ChatRepositoryImpl` 单独裁剪：最近 10 条消息、最多 800 字符，与系统指令和 256 输出 token 共同控制在 1280 token 预算内。
  - `AiEngine` 增加动态可用性（`isAvailable` 与 `availability()` Flow）；`AiEngineProvider` 暴露 `availableEngines` Flow；Chat/Settings ViewModel 实时响应模型安装与删除。
  - `AiErrorKind` 增加 `LOCAL_MODEL_NOT_INSTALLED`、`LOCAL_MODEL_LOAD_FAILED`、`LOCAL_MODEL_INFERENCE_FAILED` 及对应聊天错误提示。
- 设置页：
  - 新增“本地模型”区块：显示模型名称、约 331 MB / 1280 tokens 信息与安装状态。
  - 未安装时提供“下载模型（约 331 MB）”和“导入模型文件”；安装期间显示进度与取消按钮；已就绪时提供“删除本地模型”。
  - 本地模型就绪后“本地模型”单选可用；模型不可用时禁用并提示原因；保存设置时校验所选引擎可用性。
- 聊天页：
  - 选择并保存“本地模型”后，聊天请求通过 `LocalAiEngine` 推理，复用现有生成中进度、停止、自动播报与错误提示。
  - 本地模型被删除或不可用时，聊天页恢复“本地模型（暂不可用）”提示条并禁用发送。
- 暂未加入主应用：K80 Pro 的 `Qwen3.5-0.8B INT8` 可选质量模型（因冷启动约 16 秒、内存约 2.1 GiB，后续需后台预热与加载体验方案）。

### 阶段 11：稳定性与发布准备（进行中）

#### 已完成：会话历史列表、切换与删除

- 数据层：
  - `ChatDao` 新增 `getConversations()`（按 `updated_at_millis` 倒序）、`getConversation(id)`、`deleteConversation(id)`；删除会话沿用 `chat_messages` 外键 `CASCADE` 级联删除消息。
  - 新增 `ConversationSummary` 模型与 `ConversationEntity.toSummary()`；`ChatRepository` 新增 `getConversations`、`getConversation`、`deleteConversation`。
- 状态与逻辑：
  - `ChatUiState` 新增会话列表、当前会话 ID、历史页显示状态、列表加载状态、删除中 ID 与会话错误状态；移除 ViewModel 私有 `currentConversationId`，统一由 StateFlow 管理。
  - `ChatViewModel` 新增打开/关闭/重试会话历史、切换会话、删除会话：切换时取消语音识别、TTS 与当前生成，清空未发送输入并加载目标会话消息；删除当前会话后自动切换到最近剩余会话或回到空态；历史页打开时暂停自动播报。
- 界面：
  - 聊天顶栏左侧增加“历史”入口；会话历史页显示标题（空标题显示“新对话”）、更新时间、当前会话“当前”标记、删除按钮与删除确认弹窗，并包含加载中、空列表、失败提示与重试。
  - 系统返回键在历史页返回聊天页；新增“会话历史”“会话历史（空）”Compose 预览。
- 测试：新增 `ChatRepositoryImplTest` 3 项，覆盖会话列表排序、指定会话消息加载、删除会话及其消息。
- 真机验证缺口：新 APK 已安装至 Redmi K80 Pro，但设备处于锁屏，列表/切换/删除 UI 人工验收待解锁后补做。

## 2. 当前技术版本与配置

| 项目 | 当前版本/配置 |
|---|---|
| Gradle Wrapper | 9.6.0 |
| Android Gradle Plugin | 9.5.3 |
| Kotlin | 2.2.10 |
| Compose BOM | 2026.02.01 |
| compileSdk / targetSdk | 37 / 37 |
| minSdk | 33 |
| Java 编译目标 | Java 11 |
| Coroutines Android | 1.11.0 |
| LiteRT-LM Android | 0.16.1 |
| Lifecycle | 2.6.1 |
| DataStore Preferences | 1.0.0 |
| OkHttp / MockWebServer | 4.12.0 |
| kotlinx.serialization JSON | 1.9.0 |
| Room | 2.8.5 |
| KSP | 2.3.16 |

KSP 说明：最初尝试 `2.2.10-2.0.2` 时，旧式 sourceSets 注入与 AGP 9 内置 Kotlin 冲突。改用 KSP 2.3.16 后构建通过，Kotlin 仍保持 2.2.10，未升级或降级。

依赖说明：阶段 10 仅将 coroutines 升级到 1.11.0 以匹配 LiteRT-LM 0.16.1 的运行时 ABI，并新增 `litertlm-android:0.16.1` 用于本地推理；Gradle、AGP、Kotlin 版本未变。

## 3. 修改与新增的文件

### 修改的现有文件

- `gradle/libs.versions.toml`：补充 Coroutines（阶段 10 升至 1.11.0）、Lifecycle Compose、DataStore、OkHttp、Serialization、Room、KSP 与 LiteRT-LM 0.16.1 版本及依赖别名。
- `build.gradle.kts`：应用插件声明，序列化插件和 KSP 插件设为 `apply false`。
- `app/build.gradle.kts`：接入 Compose、Lifecycle、Coroutines、DataStore、OkHttp、Serialization、LiteRT-LM、Room、KSP，并配置 Room schema 导出路径。
- `app/src/main/AndroidManifest.xml`：注册 `PocketAiApplication`，添加 `INTERNET`、`RECORD_AUDIO` 权限与语音识别、语音播报服务 `queries`。
- `app/src/main/java/com/example/pocketai/MainActivity.kt`：移除模板 Greeting，承载 `PocketAiApp`。
- `app/src/main/res/values/strings.xml`：增加聊天、设置、语音输入、语音播报、模型切换与本地模型导入/下载/校验的提示和状态文案。
- `app/src/main/res/xml/backup_rules.xml`：排除安全 API Key DataStore 文件与 `models/` 本地模型目录。
- `app/src/main/res/xml/data_extraction_rules.xml`：在云备份和设备迁移中排除安全 API Key DataStore 文件与 `models/` 本地模型目录。

### 新增的应用与依赖装配文件

- `app/src/main/java/com/example/pocketai/PocketAiApplication.kt`
- `app/src/main/java/com/example/pocketai/AppContainer.kt`

### 新增的模型文件

- `app/src/main/java/com/example/pocketai/model/AiEngineType.kt`
- `app/src/main/java/com/example/pocketai/model/AiError.kt`
- `app/src/main/java/com/example/pocketai/model/AppSettings.kt`
- `app/src/main/java/com/example/pocketai/model/ChatMessage.kt`
- `app/src/main/java/com/example/pocketai/model/Conversation.kt`
- `app/src/main/java/com/example/pocketai/model/VoiceInputError.kt`
- `app/src/main/java/com/example/pocketai/model/VoiceOutputError.kt`
- `app/src/main/java/com/example/pocketai/model/LocalModelSpec.kt`
- `app/src/main/java/com/example/pocketai/model/LocalModelState.kt`

### 新增的 Domain 文件

- `app/src/main/java/com/example/pocketai/domain/engine/AiEngine.kt`
- `app/src/main/java/com/example/pocketai/domain/engine/AiEngineAvailability.kt`
- `app/src/main/java/com/example/pocketai/domain/chat/PromptBuilder.kt`
- `app/src/main/java/com/example/pocketai/domain/repository/ChatRepository.kt`
- `app/src/main/java/com/example/pocketai/domain/repository/SettingsRepository.kt`
- `app/src/main/java/com/example/pocketai/domain/repository/LocalModelRepository.kt`

### 新增的 Data 文件

- `app/src/main/java/com/example/pocketai/data/engine/AiEngineProvider.kt`
- `app/src/main/java/com/example/pocketai/data/engine/LocalAiEngine.kt`
- `app/src/main/java/com/example/pocketai/data/engine/RemoteAiEngine.kt`
- `app/src/main/java/com/example/pocketai/data/model/LocalModelInstaller.kt`
- `app/src/main/java/com/example/pocketai/data/model/LocalModelDownloader.kt`
- `app/src/main/java/com/example/pocketai/data/model/LocalModelRepositoryImpl.kt`
- `app/src/main/java/com/example/pocketai/data/local/AppDataStore.kt`
- `app/src/main/java/com/example/pocketai/data/local/ChatDao.kt`
- `app/src/main/java/com/example/pocketai/data/local/ChatDatabase.kt`
- `app/src/main/java/com/example/pocketai/data/local/ChatMappers.kt`
- `app/src/main/java/com/example/pocketai/data/local/entity/ChatMessageEntity.kt`
- `app/src/main/java/com/example/pocketai/data/local/entity/ConversationEntity.kt`
- `app/src/main/java/com/example/pocketai/data/network/CloudApiClient.kt`
- `app/src/main/java/com/example/pocketai/data/network/dto/ChatCompletionDto.kt`
- `app/src/main/java/com/example/pocketai/data/repository/ChatRepositoryImpl.kt`
- `app/src/main/java/com/example/pocketai/data/repository/SettingsRepositoryImpl.kt`
- `app/src/main/java/com/example/pocketai/data/security/SecureApiKeyStore.kt`
- `app/src/main/java/com/example/pocketai/data/voice/TextToSpeechSpeaker.kt`
- `app/src/main/java/com/example/pocketai/data/voice/VoiceRecognizer.kt`

### 新增的 UI / ViewModel 文件

- `app/src/main/java/com/example/pocketai/ui/PocketAiApp.kt`
- `app/src/main/java/com/example/pocketai/ui/chat/ChatScreen.kt`
- `app/src/main/java/com/example/pocketai/ui/settings/SettingsScreen.kt`
- `app/src/main/java/com/example/pocketai/viewmodel/ChatUiState.kt`
- `app/src/main/java/com/example/pocketai/viewmodel/ChatViewModel.kt`
- `app/src/main/java/com/example/pocketai/viewmodel/SettingsUiState.kt`
- `app/src/main/java/com/example/pocketai/viewmodel/SettingsViewModel.kt`

### 新增的测试与数据库结构文件

- `app/src/test/java/com/example/pocketai/data/engine/AiEngineProviderTest.kt`
- `app/src/test/java/com/example/pocketai/data/repository/ChatRepositoryImplTest.kt`
- `app/src/test/java/com/example/pocketai/data/model/LocalModelInstallerTest.kt`
- `app/src/test/java/com/example/pocketai/data/model/LocalModelDownloaderTest.kt`
- `app/src/test/java/com/example/pocketai/data/network/CloudApiClientTest.kt`
- `app/src/test/java/com/example/pocketai/domain/chat/PromptBuilderTest.kt`
- `app/schemas/com.example.pocketai.data.local.ChatDatabase/1.json`
- `DEVELOPMENT_LOG.md`（本进度日志）

阶段 11 会话历史对既有文件做增量修改：`Conversation.kt`、`ChatMappers.kt`、`ChatDao.kt`、`ChatRepository.kt`、`ChatRepositoryImpl.kt`、`ChatUiState.kt`、`ChatViewModel.kt`、`ChatScreen.kt`、`strings.xml`（均为上列文件的增量更新）。

### 新增的本地模型 POC 文件（独立工程，不参与主应用构建）

- `tools/local-model-poc/README.md`
- `tools/local-model-poc/.gitignore`
- `tools/local-model-poc/settings.gradle.kts`
- `tools/local-model-poc/build.gradle.kts`
- `tools/local-model-poc/gradle.properties`
- `tools/local-model-poc/app/build.gradle.kts`
- `tools/local-model-poc/app/src/main/AndroidManifest.xml`
- `tools/local-model-poc/app/src/main/java/com/example/litertpoc/MainActivity.kt`

### 未改动的模板文件

- `ui/theme/Color.kt`、`Theme.kt`、`Type.kt`
- 原有测试示例 `ExampleUnitTest.kt`、`ExampleInstrumentedTest.kt`
- 启动图标、备份资源模板原有部分

## 4. 当前编译与测试状态

### 最近一次验证

在项目根目录执行：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio1\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

结果：

- `BUILD SUCCESSFUL`
- Room KSP 注解处理成功。
- Room schema `1.json` 已生成。
- Debug APK 已生成。
- `CloudApiClientTest`：3 项通过。
- `PromptBuilderTest`：4 项通过。
- `AiEngineProviderTest`：4 项通过。
- `ChatRepositoryImplTest`：3 项通过。
- `LocalModelInstallerTest`：7 项通过。
- `LocalModelDownloaderTest`：2 项通过。
- 原有 `ExampleUnitTest` 保持通过。
- 阶段 6、7、8 代码已通过 Kotlin 编译和 Manifest 合并。
- “语音输入中”Compose 预览渲染正常，输入栏未出现拥挤或遮挡。
- 阶段 7 `TTS_SERVICE` 查询声明已生效，“播报失败”预览已纳入编译检查。
- 阶段 8 模型切换提示与新增的“本地模型不可用”“设置页面（本地不可用）”预览已纳入编译检查。
- 阶段 9 独立 POC 工程 `tools/local-model-poc` 通过 `:app:assembleDebug` 构建（Debug APK 约 54.4 MB，包含 `arm64-v8a` 与 `x86_64` 原生库）。
- 阶段 9 POC 在 Android 16 x86_64 模拟器上完成模型加载、流式中文推理与峰值内存采集，详见 `tools/local-model-poc/README.md`。
- 阶段 9 POC 在 Redmi K40S（Android 14 / 骁龙 870 / 12 GB）完成真机验收：初始化 1.69–2.26 秒、长文本解码约 20–21 分片/秒、峰值 VmHWM 最高约 1.02 GB、电池温升约 +3.0°C、热状态始终为 0。
- 阶段 9 POC 在 Redmi K80 Pro（Android 17 / 骁龙 8 Elite / 16 GB）完成真机补测：Qwen3-0.6B INT4 解码约 49–50 分片/秒、峰值约 1.13 GB；Qwen3.5-0.8B INT8 解码约 40–41 分片/秒、峰值约 2.17 GiB、冷启动 15.7–17.9 秒；两者热状态均为 0。
- 2026-12-20 阶段 10 集成验证：`:app:testDebugUnitTest :app:assembleDebug` 为 `BUILD SUCCESSFUL`，当时 21 项 JVM 单元测试全部通过（阶段 11 新增 3 项后共 24 项）；Debug APK 约 84 MB（包含 arm64-v8a 与 x86_64 LiteRT-LM 原生库）。
- 阶段 10 主应用本地推理、模型导入/下载/校验/删除与设置/聊天联动已通过编译和单元测试；尚未连接真机完成端到端人工验收。
- 2026-12-20 阶段 11 会话历史验证：`:app:testDebugUnitTest :app:assembleDebug` 为 `BUILD SUCCESSFUL`，24 项 JVM 单元测试全部通过；新增“会话历史”“会话历史（空）”预览已纳入编译检查；APK 已安装至 K80 Pro，待解锁后人工验收界面。

### 结论

当前项目可以正常编译、打包 Debug APK（约 84 MB），并通过现有 JVM 单元测试（共 24 项）。阶段 10 功能实现已完成，阶段 11 已开始并完成会话历史列表/切换/删除；真机端到端与界面人工验收待补。

## 5. 尚未完成的任务

- 阶段 10（收尾）：主应用本地模型链路真机端到端验收。
  - 在 Redmi K40S / K80 Pro 上验证模型下载/导入、校验失败提示、切换本地模型、聊天推理、停止生成、删除模型与重启恢复。
  - K80 Pro 的 Qwen3.5-0.8B INT8 可选质量模型（需后台预热、加载进度与 Engine 常驻策略）。
- 阶段 11：稳定性与发布准备（进行中）。
  - 会话历史列表/切换/删除已实现，待 Redmi 真机人工验收。
  - 聊天流式展示与失败重试等体验增强（当前 LocalAiEngine 内部通过 Flow 收集完整回复后返回 UI，UI 仍非流式）。
  - 全量真机端到端与异常测试。
  - 正式应用名、包名、发布签名、隐私配置与 APK ABI 拆分。

## 6. 建议的下一步开发顺序

### 明天开始前

1. 阅读根目录 `AGENTS.md`。
2. 查看 `git status`，确认用户或 IDE 是否有未提交改动。
3. 运行一次 Debug 构建，确保环境正常。
4. 先在 Redmi K80P / K40S 或模拟器上手动验证阶段 5：
   - 重启恢复历史。
   - 新对话重启后保持空会话。
   - 请求失败时用户消息保留。
   - 停止请求不写入助手回复。
   - Database Inspector 能查看 `pocketai.db`。
5. 在 Redmi K80P / K40S 或模拟器上验证阶段 6：
   - 首次点击“语音”弹出麦克风权限请求。
   - 拒绝权限后显示明确提示。
   - 授权后“正在聆听…”出现，中文识别结果写入输入框。
   - 已有输入内容时，语音结果追加在后面。
   - 点击“完成”和“取消”的结果符合预期。
   - 进入设置页、开始新对话或退出页面时识别停止。
6. 在 Redmi K80P / K40S 或模拟器上验证阶段 7：
   - 设置页开启“自动播报助手回复”并保存后，新的助手回复会自动中文播报。
   - 关闭开关后不再自动播报，历史消息不会在加载时被播报。
   - 播报进行中点击“语音”会先停止播报，再进入语音识别。
   - 播报进行中发送新消息、点击“新对话”、进入设置页或按 Home 退到后台时播报停止。
   - 设备缺少 TTS 引擎或不支持中文时显示对应错误提示。
   - 返回聊天页后发送新消息，TTS 可以重新初始化并正常播报。
7. 模型切换与本地模型回归（阶段 8 + 10）：
   - 未导入本地模型时，设置页“本地模型”单选禁用并提示“尚未导入本地模型，下载或导入后即可使用。”；聊天页顶部显示“本地模型（暂不可用）”并禁用发送。
   - 设置页导入或下载模型并通过校验后，本地选项启用；选择本地并保存后，聊天可调用本地模型。
   - 删除本地模型后，本地选项禁用、聊天页恢复引导条并禁用发送。
   - 云端模型选择、保存和聊天功能不受影响。
8. 阶段 9 真机验收已完成（K40S 与 K80 Pro）：
   - K40S：Qwen3-0.6B INT4，初始化 1.69–2.26 秒，解码约 20–21 分片/秒，峰值 652 MB–1.02 GB，无降频。
   - K80 Pro：Qwen3-0.6B INT4 与 Qwen3.5-0.8B INT8 均已补测；0.8B 冷启动约 15.7–17.9 秒、峰值约 2.1 GiB、解码约 40–41 分片/秒，无降频。
   - 详细数据见 `tools/local-model-poc/README.md`。
9. 在 Redmi K80P / K40S 上验证阶段 10：
   - 在设置页“本地模型”区块点击“下载模型（约 331 MB）”或“导入模型文件”，确认进度、大小/SHA-256 校验与“本地模型已就绪”。
   - 选择错误或不完整的模型文件，确认校验失败提示且不留下 `.part` 临时文件。
   - 在设置中选择“本地模型”并保存，返回聊天页发送中文问题，确认加载、完整回复、停止按钮和错误提示。
   - 在本地模型生成过程中点击“停止”，确认可取消且应用不崩溃。
   - 删除本地模型，确认本地选项禁用、聊天页显示引导条、发送禁用；重启应用确认模型状态与设置恢复正确。
   - 检查系统备份规则不包含 `models/` 目录。
10. 在 Redmi K80P / K40S 上验证阶段 11 会话历史：
   - 聊天页左上角“历史”进入会话历史；已保存会话显示首条用户消息标题和更新时间，当前会话标记“当前”。
   - 创建多个会话，确认按更新时间倒序；点击切换加载对应消息，并停止当前生成、语音识别与播报。
   - 删除非当前会话不影响当前聊天；删除当前会话后自动切换到最近剩余会话或空态。
   - 验证删除确认/取消、返回键返回聊天、加载/删除失败提示；重启应用后历史与删除结果保持。

### 之后按阶段推进

1. **阶段 10：真机验收与问题修复**
   - 完成上述 K40S / K80 Pro 端到端验证，修复发现的问题。
   - 视需要再评估 Qwen3.5-0.8B INT8 作为 K80 Pro 可选质量档。
2. **阶段 11：稳定性与发布准备**
   - 会话列表/切换/删除已实现，待真机验收。
   - 聊天流式展示、失败重试等体验增强。
   - 全量真机端到端/异常测试，备份与隐私检查，正式包名/应用名/签名配置。
   - 发布构建增加 ABI 拆分或仅保留 arm64-v8a，控制 APK 体积。

## 7. 当前未解决或需要注意的问题

### 功能层面

- 阶段 10 主应用本地推理与模型管理已实现并通过编译/单元测试，但尚未在 Redmi 真机完成端到端验收（模型下载/导入、校验失败、本地聊天、停止生成、删除与重启恢复）。0.6B 模型上下文仅 1280 tokens，简单中文对话可用，但复杂指令、事实准确性和算术稳定性有限；Qwen3.5-0.8B INT8 质量更好，但冷启动约 16 秒、内存约 2.1 GiB，暂未加入主应用模型目录。
- 主应用 coroutines 已升级到 1.11.0（已验证与 Kotlin 2.2.10 兼容）；不要直接升级 LiteRT-LM 到 0.17+，否则会与当前 Kotlin 2.2.10 冲突。
- 语音播报使用系统 `TextToSpeech`，中文播报需要设备安装支持 `zh-CN` 的 TTS 引擎及语音数据；缺失时会显示错误提示，仍需在 Redmi 真机上验收实际发音效果和打断行为。
- 语音输入已接入系统 `SpeechRecognizer`，但中文识别效果和离线能力取决于设备上的系统语音服务，仍需 Redmi 真机验收；当前暂未提供识别语言设置。
- 会话历史列表、切换与删除已实现，但尚未在真机完成人工验收；会话标题取首条用户消息前 30 字，空会话显示“新对话”，可能存在多个空会话并通过历史页删除。
- 当前聊天是非流式输出，助手回复一次性返回；流式输出尚未实现。
- 请求失败后没有单独的“重试”按钮，可以重新发送或新建对话。

### 配置与环境

- 新安装的默认 Base URL 仍是 `https://api.openai.com/v1`，默认模型已切换为 `deepseek-flash`。实际使用时应根据服务商修改 Base URL，例如 DeepSeek、百炼或其他兼容网关的根地址。
- 当前测试使用假 token，没有把真实 API Key 写入源码或日志。
- 外置终端中环境变量 `JAVA_HOME` 可能指向不存在的 Android Studio 路径；验证构建时可临时使用：
  `C:\Program Files\Android\Android Studio1\jbr`
- 构建时仍会出现本地 NDK `28.2.13676358` 缺少 `source.properties` 的警告。当前项目没有原生代码，Debug 构建成功，但原生库裁剪会被跳过；后续如需消除警告，可在 Android SDK Manager 中修复或移除该 NDK。
- 工作区仍处于开发中状态：新增源码和 `app/schemas/` 尚未提交到 Git；`.idea/misc.xml` 是 IDE 自动修改，不应混入功能提交。
- 正式应用 ID 仍是 `com.example.pocketai`，正式发布前需要确认最终包名、应用名称和签名配置。
- 主应用 Debug APK 因包含 LiteRT-LM 的 `arm64-v8a` 与 `x86_64` 原生库增至约 84 MB，发布前需要使用 App Bundle / ABI 拆分或仅保留 `arm64-v8a`。
- 本地模型在线下载依赖 Hugging Face 网络可达性；网络不可用时可使用设置页的“导入模型文件”离线导入。

### 验证缺口

- Room 的真实设备持久化、进程重启恢复和 Database Inspector 检查尚未完成人工验收。
- 语音输入与 TTS 依赖设备系统服务，必须在 Redmi 设备上验证中文识别、权限拒绝、无服务、网络异常，以及自动播报开关、播报中断和离开页面释放。
- 阶段 8 的模型切换引导（禁用本地选项、旧配置提示、“去设置”跳转、切换云端后恢复发送）尚未在真机或模拟器上人工验收。
- 阶段 9 的 Redmi K40S 与 K80 Pro 真机验收均已完成，数据见 `tools/local-model-poc/README.md`；无阶段 9 真机验证缺口。
- 阶段 10 主应用本地模型链路尚未在 Redmi 真机完成端到端人工验收（模型下载/导入、校验失败、本地聊天、停止生成、删除与重启恢复）。
- 阶段 11 会话历史（列表排序、切换、删除确认、返回键与重启恢复）尚未在 Redmi 真机或模拟器上人工验收。
- 当前没有 API Key 的真实端到端请求记录，云端测试仅使用 MockWebServer；接入真实服务后需要验证实际服务商响应格式和错误码差异。

## 8. 明日恢复开发时的检查点

- [ ] 阅读 `AGENTS.md` 和本日志。
- [ ] 确认当前分支和未提交文件。
- [ ] 执行 Debug 编译。
- [ ] 真机验证 Room 历史恢复。
- [ ] 真机验证阶段 6 语音输入。
- [ ] 真机验证阶段 7 语音播报。
- [ ] 真机验证阶段 8 模型切换引导。
- [x] Redmi K40S 真机验证阶段 9：完成 7 个中文用例与 10 次连续长文本测试，记录速度、内存、温升和中文质量。
- [x] Redmi K80 Pro 真机补测阶段 9：完成 Qwen3-0.6B INT4 与 Qwen3.5-0.8B INT8 的速度、内存、温升与中文质量测试。
- [x] 阶段 10 代码实现：LocalAiEngine、模型导入/下载/校验/删除、动态可用性、设置/聊天接入与本地上下文裁剪已完成，`:app:testDebugUnitTest :app:assembleDebug` 通过，21 项单测全部通过。
- [ ] 真机端到端验收阶段 10：在 K40S / K80 Pro 验证模型下载与导入、校验失败、本地聊天、停止、删除与重启恢复。
- [x] 阶段 11 子任务：会话列表、切换与删除已实现并通过构建与 3 项仓储单测。
- [ ] 真机验证阶段 11 会话历史：列表排序、切换、删除、返回与重启恢复。
- [ ] 阶段 11 其余任务：聊天流式展示/失败重试、发布配置/ABI 拆分与全量真机测试。
