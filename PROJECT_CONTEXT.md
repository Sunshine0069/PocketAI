# PocketAI 项目上下文（PROJECT_CONTEXT）

> 生成日期：2026-12-20  
> 适用对象：接手 PocketAI 的下一个开发者 / AI 账号  
> 配套文档：根目录 `AGENTS.md`（开发规范）、`DEVELOPMENT_LOG.md`（逐阶段进度日志）、`tools/local-model-poc/README.md`（本地模型 POC 数据与命令）

## 1. 项目概览

PocketAI 是一个运行在 Android 手机上的 AI 助手 App，目标设备为 **Redmi K80 Pro（常称 K80P）与 Redmi K40S**。

核心能力：

- AI 文字聊天、多轮流式上下文、会话历史管理
- OpenAI 兼容的云端大模型 API 调用
- 本地轻量模型推理（LiteRT-LM + Qwen 系列）
- 云端 / 本地模型切换
- 系统语音输入（SpeechRecognizer）与语音播报（TextToSpeech）
- API Key 使用 Android Keystore 加密保存
- Room 本地会话与消息持久化

工程基本信息：

| 项目 | 值 |
|---|---|
| Gradle 工程名 | `pocketai` |
| 模块 | 单模块 `:app`（另有独立验证工程 `tools/local-model-poc`，不参与主应用构建） |
| namespace / applicationId | `com.example.pocketai` |
| 最低系统 | Android 13（minSdk 33） |
| compileSdk / targetSdk | 37 / 37 |
| 语言 | Kotlin（2.2.10） |
| UI | Jetpack Compose + Material 3 |
| 架构 | MVVM + Repository + StateFlow / Flow |
| 目标设备 | Redmi K80 Pro（实测 Android 17 / 骁龙 8 Elite / 16GB）、Redmi K40S（实测 Android 14 / 骁龙 870 / 12GB） |

## 2. 当前状态速览

- **阶段 1–9：已完成**（含阶段 9 在 Redmi K40S 与 K80 Pro 上的真机 POC 验收）。
- **阶段 10：功能代码已完成，待 Redmi 真机端到端验收**。已完成 LocalAiEngine、模型导入/下载/校验/删除、本地上下文裁剪、设置页与聊天页联动。
- **阶段 11：进行中**。
  - 已完成：会话历史列表、会话切换、删除会话、删除确认弹窗、空态/错误态、历史页返回聊天。
  - 未完成：聊天流式展示、失败重试、发布配置（包名/应用名/签名/隐私）、APK ABI 拆分与体积控制、全量真机端到端测试。
- **当前构建**：`:app:testDebugUnitTest :app:assembleDebug` 通过（`BUILD SUCCESSFUL`）。
- **单元测试**：24 项 JVM 单元测试全部通过。
- **Debug APK**：约 84 MB（因同时包含 `arm64-v8a` 与 `x86_64` 的 LiteRT-LM 原生库）。
- **Git 状态**：仓库仅有初始提交 `7a8b161`；阶段 1–11 的全部代码、测试、schema、POC 工程与本日志均尚未提交。
- **最近设备状态**：Redmi K80 Pro 曾通过 ADB 在线但处于锁屏；Redmi K40S 未连接。主应用阶段 10 本地链路与阶段 11 会话历史 UI 尚未完成真机验收。

## 3. 技术版本与依赖

版本来源：`gradle/libs.versions.toml`、`app/build.gradle.kts`。

| 依赖 / 配置 | 版本 / 值 | 用途 |
|---|---|---|
| Gradle Wrapper | 9.6.0 | 构建工具 |
| Android Gradle Plugin | 9.5.3 | Android 构建 |
| Kotlin | 2.2.10 | 编译（AGP 内置 Kotlin） |
| Compose BOM | 2026.02.01 | Compose / Material 3 版本对齐 |
| Lifecycle | 2.6.1 | ViewModel / Compose 状态收集 |
| Activity Compose | 1.8.0 | Compose Activity、权限、文件选择器 |
| Coroutines Android | **1.11.0** | 异步与 Flow；LiteRT-LM 0.16.1 运行时要求 |
| LiteRT-LM Android | **0.16.1** | 端侧本地模型推理 |
| DataStore Preferences | 1.0.0 | 普通设置与加密 API Key 存储 |
| OkHttp / MockWebServer | 4.12.0 | 云端 API、模型下载与网络测试 |
| kotlinx.serialization JSON | 1.9.0 | 云端 API 的 JSON 编解码 |
| Room | 2.8.5 | 本地会话 / 消息数据库 |
| KSP | 2.3.16 | Room 注解处理 |
| compileSdk / targetSdk / minSdk | 37 / 37 / 33 | Android 平台版本 |
| Java 编译目标 | Java 11 | 源码 / 字节码兼容性 |

**关键版本约束（务必保持）：**

1. `Gradle 9.6.0 / AGP 9.5.3 / Kotlin 2.2.10` 不要随意升级。
2. `LiteRT-LM` 必须保持 **0.16.1**。0.17.1 的 AAR / `kotlin-reflect 2.4.0` 使用 Kotlin 2.4 元数据，当前 Kotlin 2.2.10 编译器最多读取 2.3.0，直接引入会编译失败。
3. `coroutines` 必须保持 **1.11.0**（或至少满足 LiteRT-LM 0.16.1 的 ABI）。LiteRT-LM 0.16.1 的 `sendMessageAsync` 在流结束回调中调用 `SendChannel.close$default`，在 coroutines 1.9/1.10 下会触发 `NoSuchMethodError`；已验证 1.11.0 与 Kotlin 2.2.10 可一起编译运行。
4. 不要重新引入已被否定的模型/运行时组合（详见第 8 节）。

## 4. 工程目录与职责

```text
pocketai/
├─ AGENTS.md                          # 项目开发规范
├─ DEVELOPMENT_LOG.md                 # 逐阶段开发进度日志
├─ PROJECT_CONTEXT.md                 # 本文档
├─ build.gradle.kts / settings.gradle.kts
├─ gradle/libs.versions.toml
├─ app/
│  ├─ build.gradle.kts
│  ├─ schemas/com.example.pocketai.data.local.ChatDatabase/1.json
│  └─ src/
│     ├─ main/
│     │  ├─ AndroidManifest.xml
│     │  ├─ java/com/example/pocketai/
│     │  │  ├─ PocketAiApplication.kt
│     │  │  ├─ AppContainer.kt
│     │  │  ├─ MainActivity.kt
│     │  │  ├─ model/
│     │  │  ├─ domain/
│     │  │  ├─ data/
│     │  │  ├─ ui/
│     │  │  └─ viewmodel/
│     │  └─ res/
│     │     ├─ values/strings.xml, colors.xml, themes.xml
│     │     └─ xml/backup_rules.xml, data_extraction_rules.xml
│     └─ test/java/com/example/pocketai/
│        ├─ data/engine/AiEngineProviderTest.kt
│        ├─ data/model/LocalModelInstallerTest.kt
│        ├─ data/model/LocalModelDownloaderTest.kt
│        ├─ data/network/CloudApiClientTest.kt
│        ├─ data/repository/ChatRepositoryImplTest.kt
│        ├─ domain/chat/PromptBuilderTest.kt
│        └─ ExampleUnitTest.kt
└─ tools/
   └─ local-model-poc/                 # 阶段 9 独立 POC，不参与 :app 构建
```

### 4.1 应用装配与入口

| 文件 | 职责 |
|---|---|
| `PocketAiApplication.kt` | 在 `onCreate` 创建 `AppContainer` |
| `AppContainer.kt` | 懒加载单例：OkHttpClient、Room 数据库、SettingsRepository、LocalModelRepository、EngineProvider、EngineAvailability、ChatRepository；工厂方法 `createVoiceRecognizer()`、`createTextToSpeechSpeaker()` |
| `MainActivity.kt` | 只负责 edge-to-edge 与承载 `PocketAiApp()` |
| `ui/PocketAiApp.kt` | `rememberSaveable` 控制 ChatRoute / SettingsRoute 切换；系统返回键关闭设置页 |

`AppContainer` 关键依赖关系：

- `settingsRepository` → `SettingsRepositoryImpl`（DataStore `settings` + `SecureApiKeyStore` 的 `secure_api_key`）
- `localModelRepository` → `LocalModelRepositoryImpl`（`filesDir/models` + 独立模型下载 OkHttpClient）
- `engineProvider` → `AiEngineProvider`，注册：
  - `AiEngineType.REMOTE` → `RemoteAiEngine`
  - `AiEngineType.LOCAL` → `LocalAiEngine`
- `engineAvailability` → `AiEngineProvider`（合并各引擎的动态可用性 Flow）
- `chatRepository` → `ChatRepositoryImpl`（Room DAO + SettingsRepository + AiEngineProvider + PromptBuilder）

### 4.2 model 数据模型

| 文件 | 内容 |
|---|---|
| `model/AiEngineType.kt` | `REMOTE` / `LOCAL` |
| `model/AiError.kt` | `AiErrorKind`、`AiError`、`AiException`；错误类型见第 6.5 节 |
| `model/AppSettings.kt` | 设置模型；默认 Base URL `https://api.openai.com/v1`、默认模型 `deepseek-flash`、支持模型 `deepseek-flash` / `deepseek-v4-pro` |
| `model/ChatMessage.kt` | `ChatMessage(id, role, content, createdAtMillis)`；`ChatRole.USER / ASSISTANT / SYSTEM` |
| `model/Conversation.kt` | `Conversation`（含 messages）与 `ConversationSummary`（列表用，不含消息） |
| `model/VoiceInputError.kt` | 语音识别错误枚举 |
| `model/VoiceOutputError.kt` | TTS 错误枚举：`NOT_AVAILABLE` / `LANGUAGE_UNAVAILABLE` / `SYNTHESIS_FAILED` |
| `model/LocalModelSpec.kt` | 本地模型元数据；当前唯一模型 `QWEN3_0_6B_INT4_NOTHINK`（= `DEFAULT`） |
| `model/LocalModelState.kt` | `InstalledLocalModel`、`LocalModelState.NotInstalled / Ready`、`LocalModelError`、`LocalModelInstallResult` |

当前唯一本地模型 `LocalModelSpec.DEFAULT`：

| 字段 | 值 |
|---|---|
| id | `qwen3-0.6b-int4-nothink` |
| displayName | `Qwen3-0.6B INT4` |
| fileName | `qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm` |
| expectedSizeBytes | `347,251,840`（约 331.2 MiB） |
| sha256 | `2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139` |
| contextTokens | `1280` |
| downloadUrl | `https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/main/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm` |

### 4.3 domain 层

| 文件 | 职责 |
|---|---|
| `domain/engine/AiEngine.kt` | 统一 AI Engine 接口：`type`、`isAvailable(): Boolean`（默认 true）、`availability(): Flow<Boolean>`（默认 flowOf(true)）、`suspend generate(messages): String` |
| `domain/engine/AiEngineAvailability.kt` | `availableEngines: Flow<Set<AiEngineType>>`、`isAvailable(type): Boolean` |
| `domain/chat/PromptBuilder.kt` | 多轮上下文裁剪：保留系统消息；默认最多 20 条消息、8000 字符；最新用户消息始终保留，超长时按剩余预算截断 |
| `domain/repository/ChatRepository.kt` | 会话与消息：`getConversations`、`getLatestConversation`、`getConversation(id)`、`createConversation`、`deleteConversation`、`saveMessage`、`generateReply` |
| `domain/repository/SettingsRepository.kt` | `settings: Flow<AppSettings>`、保存普通设置、保存/读取/清除 API Key |
| `domain/repository/LocalModelRepository.kt` | 本地模型规格、`state: StateFlow<LocalModelState>`、`refresh`、`importModel(sourceUri)`、`downloadModel`、`deleteModel`、`installedModel()` |

### 4.4 data 层

| 文件 | 职责 |
|---|---|
| `data/engine/RemoteAiEngine.kt` | 读取设置和 API Key，调用 `CloudApiClient` |
| `data/engine/LocalAiEngine.kt` | LiteRT-LM 端侧推理，CPU 后端，关闭思考，上下文/取消/资源释放 |
| `data/engine/AiEngineProvider.kt` | 按 `AiEngineType` 取引擎；将各引擎可用性合并为 `availableEngines` Flow |
| `data/network/CloudApiClient.kt` | OpenAI 兼容 `/chat/completions` 请求、超时、取消、错误码映射、错误详情脱敏（最多 200 字符） |
| `data/network/dto/ChatCompletionDto.kt` | 请求/响应与错误 JSON DTO |
| `data/local/AppDataStore.kt` | DataStore：`settings`、`secure_api_key` |
| `data/local/ChatDatabase.kt` | Room 数据库 `pocketai.db`，版本 1，导出 schema，启用 `ConversationEntity` / `ChatMessageEntity` |
| `data/local/ChatDao.kt` | 会话/消息增删查与按更新时间排序 |
| `data/local/ChatMappers.kt` | Entity ↔ Model 映射（含 `ConversationEntity.toSummary()`） |
| `data/local/entity/ConversationEntity.kt` | 表 `conversations`：id、title、created_at_millis、updated_at_millis |
| `data/local/entity/ChatMessageEntity.kt` | 表 `chat_messages`：id、conversation_id、role、content、created_at_millis；外键到 conversations，`onDelete = CASCADE`；索引 `(conversation_id, created_at_millis)` |
| `data/repository/ChatRepositoryImpl.kt` | 会话/消息持久化、回复生成、本地模式单独 Prompt 裁剪 |
| `data/repository/SettingsRepositoryImpl.kt` | DataStore 读取/保存设置；模型名归一化；API Key 委托 SecureApiKeyStore |
| `data/security/SecureApiKeyStore.kt` | Android Keystore + AES-256-GCM；只保存 Base64 密文与随机 IV；损坏密文自动清理 |
| `data/voice/VoiceRecognizer.kt` | 系统 SpeechRecognizer 封装：可用性、启动/停止/取消/销毁、部分/最终结果、错误映射，语言 `zh-CN` |
| `data/voice/TextToSpeechSpeaker.kt` | 系统 TextToSpeech 封装：延迟初始化、`zh-CN`、`QUEUE_FLUSH`、待播报文本、stop/release/destroy、错误 Flow |
| `data/model/LocalModelInstaller.kt` | 模型文件复制/下载写入：存储空间检查、提前大小检查、2MB 进度回调、大小/SHA-256 校验、原子替换、失败/取消清理 `.part` |
| `data/model/LocalModelDownloader.kt` | 独立 OkHttpClient 从 Hugging Face 下载模型，交由 Installer 校验 |
| `data/model/LocalModelRepositoryImpl.kt` | 模型导入（SAF `content://`）、下载、刷新校验、删除、状态 StateFlow，存放于 `filesDir/models/` |

### 4.5 UI 与 ViewModel

| 文件 | 职责 |
|---|---|
| `ui/chat/ChatScreen.kt` | `ChatRoute` / `ChatScreen`：聊天主界面、语音权限请求、页面生命周期（ON_START/ON_STOP/Dispose）、顶栏（历史/设置/新对话）、消息列表、输入栏、错误/语音错误/播报错误/本地引擎不可用横幅、会话历史页面与删除确认弹窗、多个 Compose 预览 |
| `ui/settings/SettingsScreen.kt` | `SettingsRoute` / `SettingsScreen`：模型配置、运行方式（云端/本地）、本地模型下载/导入/进度/取消/删除、自动播报开关、API Key 保存/替换/清除、设置提示、预览 |
| `viewmodel/ChatUiState.kt` | 聊天状态：messages、input、selectedEngine、isSelectedEngineAvailable、isGenerating、isLoadingHistory、isListening、conversations、currentConversationId、showConversationList、isLoadingConversations、deletingConversationId、conversationError、error、voiceError、speechError；计算属性 `canSend` |
| `viewmodel/ChatViewModel.kt` | 协调设置/引擎可用性/历史/会话切换/删除/语音事件/TTS 错误/生成任务/首字与停止/自动播报 |
| `viewmodel/SettingsUiState.kt` | 设置状态、`LocalModelOperation`（IMPORTING/DOWNLOADING/DELETING）、`SettingsNotice`（含本地模型成功与错误提示） |
| `viewmodel/SettingsViewModel.kt` | 加载设置、监听引擎可用性与模型状态、刷新校验模型、导入/下载/取消/删除、保存设置/API Key |

### 4.6 测试文件

| 文件 | 覆盖内容 |
|---|---|
| `AiEngineProviderTest.kt`（4） | 引擎可用性、未注册引擎错误、动态 `availableEngines` |
| `LocalModelInstallerTest.kt`（7） | 有效安装、上报大小不符、复制后大小不符、校验和不符、源不可用、损坏检测、删除 |
| `LocalModelDownloaderTest.kt`（2） | MockWebServer 成功下载校验、HTTP 404 → `DOWNLOAD_FAILED` |
| `CloudApiClientTest.kt`（3） | 成功请求与解析、401 映射、HTTP 拒绝 |
| `ChatRepositoryImplTest.kt`（3） | 会话列表排序、指定会话消息加载、删除会话及消息 |
| `PromptBuilderTest.kt`（4） | 上下文裁剪规则 |
| `ExampleUnitTest.kt`（1） | 原模板测试 |

测试总计：**24 项，全部通过**（最近一次 2026-12-20）。

### 4.7 独立本地模型 POC

`tools/local-model-poc/` 是阶段 9 的独立 Gradle Android 应用（applicationId `com.example.litertpoc`），不包含在根 `settings.gradle` 中，不影响主应用依赖与 APK。

- `app/src/main/java/com/example/litertpoc/MainActivity.kt`：加载 `.litertlm`、CPU 后端、`sendMessageAsync` 流式收集、输出初始化/首字/总耗时/分片数/VmHWM/回复；支持 `prompt` 与 `model_path` Intent extra；配置 `maxOutputToken = 512`、`ThinkingConfig(enableThinking = false)`。
- `README.md`：选型依据、兼容性矩阵、模拟器、K40S、K80 Pro 实测数据与复测命令。
- 构建：`.\gradlew.bat -p tools\local-model-poc :app:assembleDebug --console=plain`

## 5. 核心业务流程

### 5.1 应用启动

1. `PocketAiApplication.onCreate()` 创建 `AppContainer`。
2. `PocketAiApp` 默认展示 `ChatRoute`，`ChatViewModel` 初始化：
   - 观察设置（`selectedEngine`、`autoSpeak`）与 `engineAvailability.availableEngines`；
   - 观察语音识别事件与 TTS 错误；
   - `loadLatestConversation()` 从 Room 读取最近更新会话及消息。
3. 首次打开设置页时 `SettingsViewModel`：
   - 监听引擎可用性与本地模型状态；
   - 后台 `refresh()` 对已有模型文件做完整 SHA-256 校验（无效则清理）；
   - 加载保存的设置与 API Key 存在状态。

### 5.2 云端聊天请求

1. `ChatViewModel.sendMessage()` 读取输入，校验非空/非生成中/非历史页/引擎可用，停止 TTS，生成/使用当前 `conversationId`。
2. 先将用户消息乐观加入 UI 状态，协程内：
   - `ChatRepository.saveMessage(conversationId, userMessage)`：按需插入会话、插入消息、更新会话时间与标题（首条用户消息前 30 字符）。
   - `ChatRepository.generateReply(messages)`：读取 `selectedEngine`，按引擎选择 PromptBuilder（见 5.3），调用 `engineProvider.getEngine(type).generate(promptMessages)`。
   - `RemoteAiEngine` 校验 Base URL/模型名，读取加密 API Key，调用 `CloudApiClient.complete`：
     - 请求：`POST <BaseURL>/chat/completions`，JSON 字段 `model` + `messages`（system/user/assistant）。
     - OkHttp 超时：连接 15s、写入 15s、读取 60s、总超时 90s；支持协程取消时 `call.cancel()`。
     - 响应取 `choices[0].message.content`，trim 后非空返回。
   - 成功后生成助手消息并保存 Room，更新 UI，若 `autoSpeak` 开启且聊天页可见且历史页未打开则 TTS 播报。
   - 失败时保留用户消息、不保存不存在的助手回复，映射错误到 UI。

云端错误类型（`AiErrorKind`）：

`MISSING_API_KEY`、`INVALID_CONFIGURATION`、`NETWORK`、`TIMEOUT`、`AUTHENTICATION`（401/403）、`RATE_LIMITED`（429）、`SERVER_ERROR`（5xx）、`API_REJECTED`（400/其他，带脱敏 detail）、`INVALID_RESPONSE`、`EMPTY_RESPONSE`、`ENGINE_UNAVAILABLE`、`UNKNOWN`。

### 5.3 上下文裁剪

- **云端模式**：`ChatRepositoryImpl` 使用默认 `PromptBuilder`（最多 20 条非系统消息、8000 字符，系统消息保留，最新消息优先）。
- **本地模式**：使用单独的 `PromptBuilder(maxMessages = 10, maxCharacters = 800)`，为 1280 tokens 模型预算留出系统指令、聊天模板与 `maxOutputToken = 256` 的空间。
- 注意：这是偏保守的字符预算，英文场景不会用满 1280 tokens；修改时需同时考虑模板开销和输出长度，避免超出模型上下文。

### 5.4 本地模型管理与 LocalAiEngine

模型存储：

- 目录：`context.filesDir/models/`（应用私有存储）。
- 最终文件名：`qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm`；下载/导入时先写 `<fileName>.part`，校验通过后重命名替换。
- `backup_rules.xml` 与 `data_extraction_rules.xml` 均排除 `models/`；模型不在 APK 中，也不进入应用仓库。

导入与下载：

1. **导入模型文件（SAF）**：设置页 `ActivityResultContracts.OpenDocument()`（MIME `*/*`）→ ViewModel `importLocalModel(uriString)` → Repository 通过 `ContentResolver.openInputStream` 复制 → Installer 校验。
2. **在线下载**：设置页“下载模型（约 331 MB）” → `downloadModel()` → OkHttp GET Hugging Face 重定向后的文件流 → 同一 Installer。
3. Installer 流程：
   - 创建/检查 `models/` 目录与可用空间（要求至少模型大小 + 32MB）；
   - 若内容提供者上报大小或 HTTP Content-Length 与期望不符，提前返回 `SIZE_MISMATCH`；
   - 流式复制并同时计算 SHA-256，每 2MB 回调进度；
   - 复制后检查实际大小、SHA-256；不匹配返回 `SIZE_MISMATCH` / `CHECKSUM_MISMATCH`；
   - 通过后删除旧目标并重命名为最终文件；任何失败或协程取消都在 `finally` 删除 `.part`；
   - 成功后 `LocalModelRepository.state = Ready`，`installedModel()` 可取到文件路径。
4. `refresh()` 对已有模型做完整校验；无效则清理并置为 `NotInstalled`。
5. 删除：`deleteModel()` 删除文件并置为 `NotInstalled`。

`LocalAiEngine`：

- `isAvailable()`：`modelRepository.installedModel() != null`。
- `availability()`：`modelRepository.state.map { it is LocalModelState.Ready }`。
- `generate(messages)`：
  - 在 `withContext(Dispatchers.IO)` 中执行，不在主线程阻塞；
  - 从最近会话取系统指令（默认“你是一个简洁、可靠的中文 AI 助手。”）、历史消息（`Message.user` / `Message.model`）与最后一条用户消息；
  - `Engine(EngineConfig(modelPath, Backend.CPU(), cacheDir = cacheDir/litert-lm))`；
  - `engine.initialize()` → `createConversation(ConversationConfig(systemInstruction, initialMessages, SamplerConfig(topK=40, topP=0.95, temperature=0.7), maxOutputToken=256, thinkingConfig=ThinkingConfig(enableThinking=false)))`；
  - `sendMessageAsync(lastUser.content).collect` 拼接所有 `Content.Text`；
  - 空回复抛 `EMPTY_RESPONSE`；
  - 取消时调用 `conversation.cancelProcess()` 并重新抛出取消；`finally` 关闭 `conversation` 与 `engine`；
  - 加载阶段异常 → `LOCAL_MODEL_LOAD_FAILED`；生成阶段异常 → `LOCAL_MODEL_INFERENCE_FAILED`；模型未安装/文件不存在 → `LOCAL_MODEL_NOT_INSTALLED`。
- 实现取舍：当前每次生成都新建并关闭 Engine/Conversation，避免跨会话状态污染，且 0.6B 冷启动约 1–2 秒；后续若接入 0.8B（冷启动约 16 秒）需改为后台预热/Engine 常驻策略。

动态引擎可用性：

- `AiEngine.availability()`：远端默认 `flowOf(true)`；本地由模型状态 StateFlow 映射。
- `AiEngineProvider.availableEngines`：`combine` 所有引擎可用性 Flow，产出当前可用引擎集合。
- `ChatViewModel.observeSettings()`：`combine(settingsRepository.settings, engineAvailability.availableEngines)` 更新 `selectedEngine` 与 `isSelectedEngineAvailable`。
- `SettingsViewModel`：分别收集 `availableEngines` 与 `localModelRepository.state`，导入/删除模型后本地单选实时启用/禁用。

### 5.5 会话历史、切换与删除

- `ChatDao`：
  - `getConversations()`：`SELECT * FROM conversations ORDER BY updated_at_millis DESC`；
  - `getConversation(id)`：按 id 查询；
  - `deleteConversation(id)`：删除会话，`chat_messages` 通过外键 `CASCADE` 自动删除消息。
- `ChatViewModel`：
  - `openConversationList()`：停止语音/TTS，显示历史页并异步加载会话摘要；
  - `closeConversationList()`：取消加载并回到聊天；
  - `selectConversation(id)`：若为当前会话则直接关闭历史页；否则取消语音/TTS/生成/新建会话任务，清空输入，加载目标会话消息；
  - `deleteConversation(id)`：删除中状态互斥；若删除当前会话，取消语音/TTS/生成并自动加载最近剩余会话（无剩余则回空态）；隐藏页保持历史页显示；
  - `retryLoadConversations()` / `dismissConversationError()`：处理加载/删除失败。
- `ChatScreen`：
  - 顶栏 `navigationIcon` 为“历史”入口；
  - 历史页含返回、新对话（删除中禁用）、列表（标题、更新时间、当前标记、删除按钮）、加载中/空态/错误重试、删除确认 `AlertDialog`；
  - `BackHandler` 在历史页返回聊天；
  - 自动播报条件包含 `!updatedState.showConversationList`。

### 5.6 设置与安全存储

- `SettingsRepositoryImpl` 使用 DataStore `settings`：
  - `base_url`（默认 `https://api.openai.com/v1`）
  - `model_name`（`deepseek-flash` / `deepseek-v4-pro`，无效值归一化到默认）
  - `selected_engine`（`REMOTE` / `LOCAL`，默认 `REMOTE`）
  - `auto_speak`（默认 false）
- API Key：
  - `SecureApiKeyStore` 使用 Android Keystore AES-256-GCM；DataStore `secure_api_key` 仅存 Base64 密文与 IV；
  - 不回显，不写日志，不硬编码；
  - Keystore 密钥不可用/密文损坏时自动清除无效密文；
  - 备份规则排除 `datastore/secure_api_key.preferences_pb`（以及 `models/`）。
- 设置页:
  - Base URL 必须以 `https://` 开头且存在有效主机/路径；
  - 运行方式：云端/本地单选；本地仅在模型 Ready 时可选；保存时再校验；
  - 本地模型区块：模型名、约 331 MB / 1280 tokens、状态、导入/下载/进度/取消/删除；
  - API Key：支持保存、替换、清除；
  - 自动播报开关。

### 5.7 语音输入与语音播报

- `VoiceRecognizer`：
  - `SpeechRecognizer.isRecognitionAvailable` 检查服务；
  - 创建系统识别器，使用 `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`、自由形式、`zh-CN`、部分结果启用；
  - 回调部分结果/最终结果/错误（无匹配、网络、音频、忙碌、权限、语言不可用等）；
  - `destroy()` 释放。
- `ChatScreen` 权限：点击“语音”时检查 `RECORD_AUDIO`；未授权时 `ActivityResultContracts.RequestPermission` 弹窗；授权后开始，拒绝后显示权限错误。
- `ChatViewModel`：
  - 开始识别保存原输入前缀；部分结果实时更新；最终结果追加到原输入，不自动发送；取消恢复原输入；
  - 正在聆听时禁止手动输入/发送；生成中禁止语音；
  - 开始语音前停止 TTS（录音与播报互斥）。
- `TextToSpeechSpeaker`：
  - 首次播报时延迟初始化；`zh-CN`；`QUEUE_FLUSH` 打断旧播报；状态在主线程串行处理；
  - 初始化完成前保存 pendingText，完成后播放；`stop()` 清除 pending；
  - `release()` 关闭引擎（页面隐藏/应用后台），再次播报可按需重新初始化；`destroy()` 永久销毁；
  - 监听 `UtteranceProgressListener.onError` 和 `speak` 返回错误；通过 `errors` SharedFlow 上报；
  - `ChatRoute` 在 `ON_STOP`/`onDispose` 调用 `onChatScreenHidden()` 停止语音/释放 TTS；`ON_START` 恢复可见标记。
- TTS 仅在 `autoSpeak` 开启、当前回复是刚生成并仍在当前会话、聊天页可见、未在聆听、未打开历史页时触发。

### 5.8 页面生命周期与 Insets

- `ChatRoute` 使用 `LocalLifecycleOwner` + `LifecycleEventObserver`：
  - `ON_START` → `onChatScreenVisible()`；
  - `ON_STOP` → `onChatScreenHidden()`（取消语音输入、释放 TTS）；
  - `onDispose` → 移除观察者并调用 `onChatScreenHidden()`。
- `ChatRoute` 的 `DisposableEffect` 同时负责离开聊天页（含进入设置）时清理语音/TTS。
- `ChatInputBar` 使用 `navigationBarsPadding()` + `imePadding()`；主 `Scaffold` 处理系统栏。
- `MainActivity` 启用 edge-to-edge；Manifest 中 Activity `windowSoftInputMode="adjustResize"`。

## 6. 持久化数据与安全规则

### 6.1 Room（`pocketai.db`，版本 1）

`conversations` 表：

| 列 | 类型 | 说明 |
|---|---|---|
| id | String (PK) | 会话 UUID |
| title | String | 默认 ""；首条用户消息前 30 字符，触达时仅当原标题为空才写入 |
| created_at_millis | Long | 创建时间 |
| updated_at_millis | Long | 最近消息时间；会话列表排序字段 |

`chat_messages` 表：

| 列 | 类型 | 说明 |
|---|---|---|
| id | String (PK) | 消息 UUID |
| conversation_id | String (FK) | 关联 `conversations.id`，`onDelete = CASCADE` |
| role | String | `USER` / `ASSISTANT` / `SYSTEM` 的 name |
| content | String | 消息内容 |
| created_at_millis | Long | 创建时间 |

索引：`(conversation_id, created_at_millis)`。  
Schema 导出：`app/schemas/com.example.pocketai.data.local.ChatDatabase/1.json`。  
阶段 11 只新增 DAO 查询，未改表结构，数据库版本仍为 1，不需要 migration。

### 6.2 DataStore 文件

- `settings` → `filesDir/datastore/settings.preferences_pb`
- `secure_api_key` → `filesDir/datastore/secure_api_key.preferences_pb`（已从备份/迁移排除）

### 6.3 本地模型文件

- 目录：`filesDir/models/`
- 临时文件：`<fileName>.part`
- 已从 `backup_rules.xml` 与 `data_extraction_rules.xml` 的云备份、设备迁移中排除 `models/`
- 不包含在 APK；Git 中不提交模型文件

### 6.4 Manifest 权限与查询

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<queries>
    <intent><action android:name="android.speech.RecognitionService" /></intent>
    <intent><action android:name="android.intent.action.TTS_SERVICE" /></intent>
</queries>
```

- Activity：`.MainActivity`（launcher，`adjustResize`）
- Application：`.PocketAiApplication`
- 备份：`allowBackup=true`，但显式排除安全 API Key 文件与模型目录。

### 6.5 错误类型

`AiErrorKind`：

| 类型 | 触发 |
|---|---|
| `MISSING_API_KEY` | 云端请求但没有配置 API Key |
| `INVALID_CONFIGURATION` | Base URL 无效、模型名为空、本地引擎调用参数不合法 |
| `NETWORK` / `TIMEOUT` | 云端网络异常/超时 |
| `AUTHENTICATION` / `RATE_LIMITED` / `SERVER_ERROR` | HTTP 401/403、429、5xx |
| `API_REJECTED` | HTTP 400 或其他拒绝，detail 最多 200 字符且遮蔽 API Key |
| `INVALID_RESPONSE` / `EMPTY_RESPONSE` | 响应无法解析/模型返回空内容 |
| `ENGINE_UNAVAILABLE` | AiEngineProvider 未注册所选引擎 |
| `LOCAL_MODEL_NOT_INSTALLED` | 本地模型未安装或文件丢失 |
| `LOCAL_MODEL_LOAD_FAILED` | 本地模型初始化/创建失败（含 OOM） |
| `LOCAL_MODEL_INFERENCE_FAILED` | 本地模型生成阶段异常 |
| `UNKNOWN` | 未归类异常 |

本地模型管理操作错误 `LocalModelError`：`SOURCE_UNAVAILABLE`、`INSUFFICIENT_STORAGE`、`SIZE_MISMATCH`、`CHECKSUM_MISMATCH`、`DOWNLOAD_FAILED`、`IO_ERROR`，对应设置页提示。

## 7. 阶段完成情况

| 阶段 | 内容 | 状态 |
|---|---|---|
| 1 | 应用基础架构（Application、AppContainer、Compose 根界面） | 完成 |
| 2 | Material 3 聊天界面与 ChatViewModel | 完成 |
| 3 | DataStore 设置 + Keystore API Key + 备份排除 + 模型下拉 | 完成 |
| 4 | 云端聊天链路、统一 AiEngine、超时/取消/错误映射 | 完成 |
| 5 | Room 会话/消息、多轮历史恢复、PromptBuilder | 完成 |
| 6 | 语音输入、权限、生命周期 | 完成 |
| 7 | TTS 播报、autoSpeak、录音互斥、生命周期释放 | 完成 |
| 8 | 云端/本地模型切换引导（本地不可用提示） | 完成；行为在阶段 10 升级为模型可用性驱动 |
| 9 | 本地模型技术验证（LiteRT-LM、Qwen3-0.6B、模拟器、K40S、K80 Pro） | 完成（POC 数据见第 8 节） |
| 10 | LocalAiEngine、模型导入/下载/校验/删除、动态可用性、设置/聊天接入、本地上下文裁剪 | 功能完成；待真机端到端验收 |
| 11 | 稳定性与发布准备 | 进行中：会话历史/切换/删除已完成；流式展示/重试、发布配置/ABI/全量测试待做 |

各阶段更细的实现记录与验证清单见 `DEVELOPMENT_LOG.md` 第 1、4、6、8 节。

## 8. 本地模型选型与真机数据

### 8.1 选型与兼容性

- 选定运行时：**LiteRT-LM Android 0.16.1**（CPU / XNNPACK）。
- 默认模型：**Qwen3-0.6B INT4 no-think**（Apache-2.0，1280 tokens，331.2 MiB）。
- 兼容性结论：
  - LiteRT-LM 0.17.1 + Kotlin 2.2.10：**编译失败**（AAR / kotlin-reflect 2.4.0 元数据版本 2.4.0，编译器最多读 2.3.0）。
  - LiteRT-LM 0.16.1 + Kotlin 2.2.10：**编译通过**（元数据 2.2.21）。
  - LiteRT-LM 0.16.1 + coroutines 1.9/1.10：**运行时崩溃** `SendChannel.close$default NoSuchMethodError`。
  - LiteRT-LM 0.16.1 + coroutines **1.11.0** + Kotlin 2.2.10：**通过**并成功运行于模拟器、K40S、K80 Pro。
  - AAR 0.16.1 含 `arm64-v8a` 与 `x86_64`，minSdk 24。
- 新版 Qwen3-0.6B 4096 上下文动态 INT4 要求 LiteRT-LM 0.18+，在 0.21.0 CLI 默认思考模式下只输出空白正文，不采用。
- Qwen3.5-0.8B INT8（`Qwen3.5-0.8B_int8.litertlm`，964,657,152 字节，SHA-256 `D6702088983B3A997DB5299558A37D2FD924A94DAF2B09BD42C4E618C6F694A4`，Apache-2.0，4096 上下文，要求 LiteRT-LM ≥ 0.15）已在 K80 Pro 上作为可选质量模型验证，但**尚未加入主应用模型目录**。
- Gemma3-1B-IT 下载需 Hugging Face 授权（401），未采用。

### 8.2 真机实测摘要（Qwen3-0.6B INT4）

| 指标 | Redmi K40S（SM8250 / Android 14 / 12GB） | Redmi K80 Pro（SM8750 / Android 17 / 16GB） |
|---|---|---|
| 初始化 | 1.69–2.26 秒 | 0.81–1.44 秒 |
| 首字耗时 | 1.08–1.22 秒 | 0.58–0.68 秒 |
| 88 分片长文本总耗时 | 5.28–5.44 秒（稳定） | 2.34–2.39 秒（稳定） |
| 解码速度 | 约 20–21 分片/秒 | 约 49–50 分片/秒 |
| 峰值 VmHWM | 652 MB–1.02 GB（多数 700–770 MB） | 1.07–1.13 GB |
| 测试期间电池温升 | 19.6 → 22.6°C（+3.0°C） | 24.5 → 27.3°C（+2.8°C） |
| Thermal Status | 始终 0，无降频 | 始终 0，无降频 |
| 中文质量 | 简单对话可用；西湖短文出现“龙井山水”等事实错误；周末计划未给出三个景点 | 同样出现相同质量局限；17×23 回答 391（模拟器曾答 221，采样有随机性） |

Android 16 x86_64 模拟器参考：初始化 1.25–1.37 秒，首字 0.77–1.04 秒，峰值约 990–993 MB。

### 8.3 Qwen3.5-0.8B INT8 补测（K80 Pro）

- 初始化：首次 17.9 秒，后续 15.7–15.8 秒（远慢于 0.6B）。
- 首字 0.60–0.77 秒；解码约 40–41 分片/秒；总耗时 0.68–8.42 秒。
- 峰值 VmHWM：2.09–2.17 GiB（约 2 倍于 0.6B）。
- 电池温度 26.0 → 28.1°C（+2.1°C），Thermal Status 始终 0。
- 中文写作、结构、指令跟随明显优于 0.6B（多轮上下文能给出三个场景、旅行计划能列三个地点），但仍有事实错误（“天堑变通途”、苏东坡/苏轼重复、“飞流直下三千尺”、“苏州留白”）和算术错误（17×23 回答 441）。
- 结论：0.6B 适合作为双机默认/轻量对话/回退模型；0.8B 仅建议作为 K80 Pro 未来可选质量档，且需先解决约 16 秒冷启动（后台预热/Engine 常驻/加载进度 UI）与约 2.1 GiB 内存成本。

详细原始数据与复测命令见 `tools/local-model-poc/README.md`。

## 9. 构建、测试与运行

### 9.1 环境与命令

本地终端（外置 PowerShell）中曾出现 `JAVA_HOME` 指向不存在路径的问题，可临时设置：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio1\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

最近一次验证（2026-12-20）：

- `BUILD SUCCESSFUL`
- Room/KSP 注解处理成功，schema 保持版本 1。
- 24 项 JVM 单元测试全部通过。
- Debug APK 约 84 MB：`app/build/outputs/apk/debug/app-debug.apk`。
- 已知环境警告：NDK `28.2.13676358` 缺少 `source.properties`，导致无法 strip `liblitertlm_jni.so` / `libandroidx.graphics.path.so`；当前无项目原生代码，不影响 Debug 构建。可在 Android SDK Manager 修复或移除该 NDK。
- Manifest 中已有 `TTS_SERVICE` 与 `RecognitionService` 查询，构建合并正常。

独立 POC 构建：

```powershell
.\gradlew.bat -p tools\local-model-poc :app:assembleDebug --console=plain
```

### 9.2 运行配置

- 安装 Debug APK 后，在设置页配置 Base URL、模型名称、API Key；默认 Base URL 是 OpenAI，但默认模型名为 `deepseek-flash`，实际使用需按服务商修改，例如 DeepSeek 兼容网关的 `https://.../v1`。
- 云端请求要求 HTTPS；测试用 MockWebServer，未使用真实 API Key 做过端到端请求。
- 本地模型：设置页“本地模型”区块可下载（约 331 MB，来自 Hugging Face）或通过系统文件选择器导入同名 `.litertlm` 文件；校验通过后选择“本地模型”并保存，返回聊天页即可使用。
- 若网络无法访问 Hugging Face，请先手动下载模型再导入。
- 模型文件校验必须匹配 `LocalModelSpec.DEFAULT` 的文件名/大小/SHA-256；当前主应用只支持 Qwen3-0.6B INT4 no-think 这一模型规格。

## 10. 当前未完成任务与建议开发顺序

### 10.1 阶段 10 真机端到端验收（优先）

在 Redmi K40S / K80 Pro 上验证主应用（不是 POC）：

1. 设置页点击“下载模型（约 331 MB）”或“导入模型文件”，检查进度、大小与 SHA-256 校验、最终状态“本地模型已就绪”。
2. 选择错误或不完整文件，确认返回大小/校验失败提示，且 `filesDir/models/` 不残留 `.part`。
3. 选择“本地模型”并保存，返回聊天页发送中文问题，确认本地加载、完整回复、停止生成和错误提示正常。
4. 生成中点击“停止”，确认推理能取消、应用不崩溃。
5. 删除本地模型，确认设置页本地选项禁用、聊天页引导条恢复、发送按钮禁用；重启应用确认模型状态和设置恢复正确。
6. 确认模型文件不在 APK 与系统备份中（`backup_rules.xml` / `data_extraction_rules.xml` 已配置排除 `models/`）。

### 10.2 阶段 11 剩余任务

1. **会话历史真机验收**：
   - 聊天页左上角“历史”打开列表；
   - 多会话按更新时间倒序、标题/时间/当前标记正确；
   - 切换会话加载对应消息，并停止当前生成/语音/TTS；
   - 删除非当前与当前会话、删除确认/取消、返回键返回聊天、重启恢复；
   - 加载/删除失败提示与重试。
2. **聊天流式展示与失败重试**：
   - 当前 `RemoteAiEngine` 返回一次性字符串；`LocalAiEngine` 已在内部用 Flow 收集但返回完整字符串后才更新 UI；尚无增量 UI 渲染、SSE 流式解析或单独重试按钮。
3. **发布前配置**：
   - 确定正式应用名、包名（目前仍是 `com.example.pocketai`）、发布签名；
   - 隐私说明与发布检查；
   - 发布构建 ABI 拆分（App Bundle 或仅保留 `arm64-v8a`），减小约 84 MB 的 Debug APK 体积；
   - 全量真机端到端/异常测试。
4. **可选质量模型**：
   - 如需在 K80 Pro 提供 0.8B 选项，先设计后台预热/Engine 常驻/加载进度 UI，再扩展模型目录与设置页；K40S 暂不建议 0.8B。

### 10.3 推荐开发顺序

1. 阅读 `AGENTS.md`、`DEVELOPMENT_LOG.md`、本文件与 `tools/local-model-poc/README.md`。
2. 检查 `git status` / diff，确认用户是否有新改动；不要覆盖未提交工作。
3. 运行 Debug 构建/单测，确认环境正常。
4. 连接 Redmi K80 Pro / K40S，完成阶段 10 本地模型链路真机验收并修复问题。
5. 验证阶段 11 会话历史功能并修复问题。
6. 实现聊天流式展示与失败重试。
7. 完成发布配置、ABI 拆分、隐私/签名与全量真机测试。
8. 如需提升 K80 Pro 本地质量，再评估 Qwen3.5-0.8B INT8 可选模式。

## 11. 已知问题、限制与风险

### 11.1 功能/模型

- 0.6B 模型仅 1280 tokens 上下文；本地模式采用 10 条/800 字符的保守裁剪，长对话会被截断。
- 0.6B 事实性与算术准确性有限；0.8B 写作与指令跟随更好但冷启动约 16 秒、内存约 2.1 GiB，且仍有幻觉/算术错误。
- 主应用当前每次本地生成都新建 Engine 并在结束后关闭；0.6B 约 1–2 秒初始化可接受，但 0.8B 若接入需要常驻/预热方案。
- 聊天尚未流式展示，用户需等待完整回复；请求失败后无独立“重试”按钮（需重新发送或新建对话）。
- 会话历史列表目前每次打开时重新加载（非实时 Room Flow）；标题取首条用户消息前 30 字，空会话显示“新对话”，可能积累多个空会话（可删除）。
- 模式切换本地引擎时如有正在生成的回答，切换/删除会取消生成；这是预期行为。
- 云端 API 没有真实 API Key 端到端测试记录，仅用 MockWebServer；不同服务商响应格式/错误码差异待验证。
- 默认 Base URL（OpenAI）与默认模型名（deepseek-flash）不一致，实际使用前需要用户配置正确服务商地址。

### 11.2 构建与发布

- Debug APK 约 84 MB，因为同时打包 `arm64-v8a` 与 `x86_64` 的 LiteRT-LM 原生库（`liblitertlm_jni.so` 等）；发布前必须做 ABI 拆分或仅保留 `arm64-v8a`。
- 正式发布仍是 `com.example.pocketai`，无发布签名配置，需确认最终包名/签名/隐私配置。
- NDK `28.2.13676358` 缺失 `source.properties` 的环境警告仍在，不影响 Debug 构建但会跳过原生库裁剪；如需处理可在 SDK Manager 修复/移除该 NDK。
- 在线模型下载依赖 Hugging Face 网络可达性，国内网络可能较慢/失败；离线使用“导入模型文件”。
- 模型文件约 331 MB，必须保持在应用私有存储且排除备份；不要提交到 Git 或打包进 APK。

### 11.3 Git/工作区

- 当前只有初始提交 `7a8b161`；所有新增/修改未提交、未跟踪。
- `.idea/misc.xml` 是 IDE 自动改动，不应混入功能提交。
- `tools/local-model-poc/` 是独立 POC 工程（有自己的 `.gitignore`），不要把它加入根 `settings.gradle` 或带入正式 APK 依赖。

### 11.4 待人工验收/验证缺口

- 主应用阶段 10 本地模型链路真机端到端验收（见 10.1）。
- 阶段 11 会话历史 UI 真机验收（见 10.2；检查时 K80 Pro 锁屏）。
- 语音输入真机验收：权限拒绝、中文识别、部分/最终结果、取消恢复、无服务/网络/音频/忙碌错误、离开页面停止。
- TTS 真机验收：自动播报开关、中文发音、打断旧播报、语音输入与播报互斥、离开页面/后台释放、无引擎/语言缺失提示。
- Room 真机持久化、进程重启恢复、Database Inspector 检查、会话删除级联。
- 阶段 8 模型切换引导回归（当前已升级为阶段 10 动态可用性；按第 6 节/日志清单验证云端/本地切换、旧配置 LOCAL 处理）。
- 真实云端 API Key 端到端请求与错误码差异。
- 正式发布签名/隐私/ABI 拆分/全量回归测试。

## 12. 新账号接手检查清单

- [ ] 阅读 `AGENTS.md`、`DEVELOPMENT_LOG.md`、`PROJECT_CONTEXT.md`、`tools/local-model-poc/README.md`。
- [ ] 执行 `git status`、`git diff --stat`，确认没有用户新改动被覆盖。
- [ ] 执行 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain`，确认 24 项测试通过。
- [ ] 检查 ADB 设备（`adb devices -l`）；Redmi K80 Pro 可能需要解锁。
- [ ] 先在真机完成阶段 10 本地模型链路验收（第 10.1 节）并修复问题。
- [ ] 再完成阶段 11 会话历史验收（第 10.2 节）与剩余发布任务。
- [ ] 保持依赖版本约束：LiteRT-LM 0.16.1、coroutines 1.11.0、Kotlin 2.2.10；不要随意升级 Gradle/AGP。
- [ ] 每次只做一个明确功能；修改后运行 Gradle 编译/单测，更新 `DEVELOPMENT_LOG.md`；不要删除已有功能来绕过编译错误。
- [ ] 提交 Git 前排除 `.idea/misc.xml`、模型文件、构建产物；按功能拆分提交。

## 13. 快速索引

- 开发规范：[AGENTS.md](AGENTS.md)
- 逐阶段进度日志：[DEVELOPMENT_LOG.md](DEVELOPMENT_LOG.md)
- 本地模型 POC 数据与复测命令：[tools/local-model-poc/README.md](tools/local-model-poc/README.md)
- 主应用入口与装配：[AppContainer.kt](app/src/main/java/com/example/pocketai/AppContainer.kt)、[PocketAiApplication.kt](app/src/main/java/com/example/pocketai/PocketAiApplication.kt)
- 聊天与设置：[ChatScreen.kt](app/src/main/java/com/example/pocketai/ui/chat/ChatScreen.kt)、[SettingsScreen.kt](app/src/main/java/com/example/pocketai/ui/settings/SettingsScreen.kt)
- 引擎与模型管理：[LocalAiEngine.kt](app/src/main/java/com/example/pocketai/data/engine/LocalAiEngine.kt)、[RemoteAiEngine.kt](app/src/main/java/com/example/pocketai/data/engine/RemoteAiEngine.kt)、[LocalModelRepositoryImpl.kt](app/src/main/java/com/example/pocketai/data/model/LocalModelRepositoryImpl.kt)、[LocalModelInstaller.kt](app/src/main/java/com/example/pocketai/data/model/LocalModelInstaller.kt)
- 数据持久化：[ChatDatabase.kt](app/src/main/java/com/example/pocketai/data/local/ChatDatabase.kt)、[ChatDao.kt](app/src/main/java/com/example/pocketai/data/local/ChatDao.kt)、[SettingsRepositoryImpl.kt](app/src/main/java/com/example/pocketai/data/repository/SettingsRepositoryImpl.kt)、[SecureApiKeyStore.kt](app/src/main/java/com/example/pocketai/data/security/SecureApiKeyStore.kt)
