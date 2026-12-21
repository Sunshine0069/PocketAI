# PocketAI 开发进度日志

## 2026-12-21 阶段 18 · 联网工具

跳过 15–17，后台唤醒保留原状。未新增依赖。设置 → 联网工具 → 允许联网查询，默认关闭，开关单独即时保存。

- 18.1　OnlineRouter 在本机匹配明确指令，ChatRepositoryImpl 在拼接记忆前分流文字和语音。工具只使用当前查询所需参数，直接返回结果，支持停止和重试。普通对话仍由原模型处理。工具回复会进入聊天历史，后续云端对话仍按原有上下文策略处理。
- 18.2　联网搜索 安卓开发、今日科技新闻、/search Android、/news Android 通过 Tavily 获取摘要或片段，显示 HTTPS 原文和可用发布日期。搜索密钥单独用 Android Keystore 保护，关闭联网不会清除密钥。使用前请确认服务额度。
- 18.3　北京明天天气怎么样、/weather Beijing 由 Open-Meteo 按地点当地时间查询今天、明天或后天。按服务端排序选择首个地点，注意核对同名城市。100 美元兑人民币、USD/CNY 使用 Frankfurter 最近公布的参考汇率，金额在本机换算。
- 验证　assembleDebug、assembleDebugAndroidTest 和 testDebugUnitTest 成功，163 项单测通过。API 36.1 模拟器实测默认关闭、开启后重试、北京天气、汇率、缺少搜索密钥提示和测试密钥保存与清除。已修正英文 Beijing 选错同名地点的问题。
- 待验收　用真实 Tavily 密钥检查网页和新闻的来源、日期、链接与额度。用 Redmi K80P/K40S 复测语音查询、打断、弱网、同名地点和本地模型模式。当前以规则识别单轮查询，暂不自动补全“那后天呢”等追问。


## 2026-12-21 阶段 14.2D · 锁屏唤醒与后台漏听调整

**当前状态**　已实现本次运行内可选的锁屏监听。后台和锁屏唤醒均通过系统通知进入语音聊天。新版尚未安装到 Redmi，上一版的真人漏听问题仍待复测。

### 使用方式

1. 在 Android Studio 运行最新 Debug，进入设置 → 语音唤醒，开启“后台语音唤醒”，允许麦克风和通知。要在锁屏、熄屏后继续检测，需另行开启“锁屏时继续唤醒”并确认。默认锁屏暂停，停止后台服务或进程结束会重置此选项。
2. 回到桌面，看到“正在聆听唤醒词”后说“傻妞”。识别成功后，在 30 秒内点提醒或状态通知进入语音聊天。锁屏时按系统要求解锁。不会绕过锁屏、强制点亮屏幕或直接发送问题。锁屏通知是否可见还取决于[系统通知设置](https://developer.android.com/develop/ui/compose/notifications/create-notification#lockscreenNotification)。
3. 在设置或状态通知中停止后台唤醒。若首页唤醒独立开启，在聊天首页仍会按首页开关工作。

### 排查和修改

- 旧版 Redmi 现场记录显示麦克风及通知权限已授权，应用退后台后服务可启动，系统记录录音未被静音。所查时段仅见状态通知，无法证明当时每次说话都已被模型接收。未采集用户声音或修改手机配置。
- `WakeWordDetector.kt` 联合调整关键词分数和阈值，`BackgroundWakeSession.kt` 把后台启动等待从 700 毫秒缩至 100 毫秒。桌面使用同一模型，3 条目标样本和 5 条对照样本各按 16 个不同开口时间回放。目标命中由 36/48 提高到 46/48，对照误触由 1/80 降至 0/80。这是固定合成样本的调参数据，仍有两次漏检，不能推算真人成功率。
- 后台控制器和服务按窗口、锁屏与主动授权状态控制录音。设置页与语音设置 ViewModel 增加本次授权，通知增加锁屏简要内容和状态通知备用入口。主界面恢复时检查设备锁定状态。沿用原有录音前台服务、离线模型和权限，无新增依赖。

### 验证与下一步

- Debug 和仪器测试 APK 构建成功，155 项 JVM 单测及 4 项 API 36 模拟器仪器测试通过。包含不同开口时间、近音对照、锁屏授权重置、通知内容和通知点击进入聊天。模拟器手动确认默认熄屏停止录音，授权后从桌面或设置页熄屏均保持录音，返回应用释放后台录音，停止服务后开关重置。
- 当前验证分别覆盖离线模型、熄屏录音与通知跳转，尚未在带安全锁的 Redmi 上完整走通真人喊话、点击锁屏通知、解锁、开场白和自动聆听。
- 下一步优先在 Redmi K80 Pro、K40S 上复测亮屏与锁屏。分别记录安静和噪声下的命中、近音误触、通知是否可见、解锁跳转、后台驻留和耗电。若状态通知一直为“正在聆听唤醒词”，优先排查录音与识别。若已显示“傻妞在这里”，优先检查通知显示和点击跳转。

---

## 2026-12-21 阶段 14.2C · 后台语音唤醒

**已实现后台监听与点击通知进入语音聊天。** 仅在本次运行中由用户主动开启，默认关闭，独立于聊天首页唤醒和 15 秒测试。尚未验收 Redmi 真机，暂不支持锁屏唤醒。

### 使用与行为

1. 在设置 → 语音唤醒 → 后台语音唤醒中确认开启，允许麦克风和通知。为了显示状态、提醒和停止入口，应用会在缺少授权或通知渠道关闭时停用这项功能。
2. 按 Home 或切换到其他应用，亮屏解锁状态下使用现有离线模型检测“傻妞”。回到应用、熄屏或锁屏暂停后台录音。首页开关开启时，首页仍可按 14.2B 直接唤醒。
3. 命中后先释放麦克风，再发出“傻妞在这里”提醒。30 秒内点提醒进入语音聊天，播放开场白并自动聆听。未点击时不打开页面、不发送问题，超时后在符合条件时恢复检测。检测音频不保存、不上传，进入聊天后的识别与模型请求沿用原有网络设置。
4. 在设置关闭、从通知栏点击“停止后台唤醒”、滑掉可清除的状态通知或移除应用任务可停止后台服务。进程被终止后不自动重启。未添加开机自启、悬浮窗或强制弹窗。

### 本阶段文件与实现

- 修改 `app/src/main/AndroidManifest.xml`，声明非导出的麦克风前台服务、前台服务权限与通知权限。沿用现有录音权限，未新增依赖。实现参考 [Android 麦克风前台服务类型](https://developer.android.com/develop/background-work/services/fgs/service-types#microphone) 与 [后台启动界面限制](https://developer.android.com/guide/components/activities/secure-bal)。
- 新增 `data/voice/BackgroundWakeController.kt`、`BackgroundWakeService.kt`、`BackgroundWakeSession.kt`、`WakeNotifications.kt`。复用共享唤醒引擎和录音互斥。通知使用限时、单次有效的邀请，返回前台时在系统交付通知点击后再清理。
- 修改 `AppContainer.kt`、`MainActivity.kt`、`ui/PocketAiApp.kt`、`ui/voice/VoiceChatRoute.kt`、`viewmodel/VoiceSettingsViewModel.kt` 和 `ui/settings/WakeWordOptions.kt`。新增 `ui/settings/BackgroundWakeOption.kt`、`res/drawable/ic_wake_mic.xml`，更新 `res/values/strings.xml`。
- 新增 JVM 测试 `BackgroundWakeSessionTest.kt` 和设备测试 `BackgroundWakeNotificationTest.kt`。交接时 main 分支相对 45b136c 累计 24 个已修改、36 个未跟踪文件，含前期未提交内容。提交前核对本地 AAR、模型、许可证、图片和测试样本。

### 验证结果与待办

- Gradle 任务 `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:assembleDebugAndroidTest` 通过。154 项 JVM 测试通过，无失败或跳过。API 36 只读模拟器 2 项仪器测试通过，覆盖离线模型样本和系统通知点击。通知测试在已授予麦克风、通知权限的解锁模拟器上单独构造提醒。
- 手动验证拒绝通知权限后重试、前后台录音交接、锁屏暂停与解锁恢复、通知栏停止、滑掉状态通知释放录音。曾出现点击提醒返回设置页的问题，调整清理时机后，虚拟麦克风输入“傻妞” → 提醒 → 点击 → 语音聊天开场白已跑通。
- 虚拟麦克风音频注入存在漏检、超时和模拟器异常退出，原因未确认。通过一次流程无法评估实际命中率或持续运行稳定性。本轮未测真机、真实云端通话、耗电和温升。
- **下一步**　用 Android Studio 分别在 Redmi K80 Pro、K40S 上运行 Debug。先复验 14.2B，再分别只开后台唤醒和同时开启两种唤醒。记录不同距离与噪声下的命中、误触发、通知到达和点击延迟，核对超时重听、开场白、挂断、撤权和移除任务。对比开启与关闭时的耗电、温升及小米系统后台留存情况。稳定后再评估 14.2D 锁屏场景。

---

## 2026-12-21 开发交接存档 · 阶段 14.2B

> 以下六节为 14.2B 当时的功能、构建和文件清单。最新进度及下一步以本文开头的 14.2C 记录为准。

### 1. 已完成的功能

- **聊天与会话**　云端与本地模型切换、多轮上下文、流式回复、停止生成、失败重试、重新生成、复制、Markdown 展示。Room 保存聊天记录，支持新建、切换、删除和重启恢复。
- **配置与隐私**　DataStore 保存配置，Android Keystore 保护用户密钥。已有会话首次转云端发送前请求确认。长期记忆可手动编辑和清空，记忆开关与云端使用授权默认关闭。
- **本地推理**　已接入 LiteRT-LM 和 Qwen3-0.6B INT4，支持导入、下载、校验、删除、上下文裁剪和引擎复用。独立模型验证工程已在两台 Redmi 上测试，主应用仍需整体验收。
- **语音聊天**　支持语音输入、系统与百炼音色、流式播报、连续问答、静音、挂断、音频设备切换和说话打断。助手已更名为“傻妞”，使用 `sn.png` 配合表情、眨眼和口型动画。
- **开场白**　每次新进入语音聊天时播放“华人牌，二零六零款手机傻妞为您服务，请问有什么可以帮您？”。合成时用顿号轻停，整句合成，按台词和音色缓存。支持点击头像跳过，结束后自动聆听。
- **应用内唤醒**　设置 → 语音唤醒 → 聊天首页语音唤醒，默认关闭。开启并授权后，仅在聊天首页位于前台、有焦点且空闲时本机检测“傻妞”。命中后释放麦克风，再进入语音聊天。独立的 15 秒测试只检测唤醒词。唤醒检测不上传录音，后续语音识别可能联网。

### 2. 修改与新增文件

以 `main` 分支 `45b136c` 为基准，交接时有 **21 个已修改文件和 28 个未跟踪文件**，暂存区为空。下表覆盖整个工作区尚未提交的变更，包含之前开发的功能和用户提供的素材。目录相对项目根目录，`./` 表示根目录。

<details>
<summary>展开查看全部 49 个文件</summary>

| 状态 | 目录 | 文件 |
|---|---|---|
| 修改 | `./` | `DEVELOPMENT_LOG.md` |
| 修改 | `app/` | `build.gradle.kts` |
| 修改 | `app/src/main/java/com/example/pocketai/` | `AppContainer.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/data/voice/` | `PcmPlayer.kt`、`ReplySpeaker.kt`、`TextToSpeechSpeaker.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/domain/chat/` | `VoiceConversation.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/ui/chat/` | `ChatScreen.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/ui/settings/` | `MemoryOptions.kt`、`SettingsScreen.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/ui/voice/` | `VoiceChatRoute.kt`、`VoiceChatScreen.kt`、`VoiceOrb.kt`、`XiaoYueExpression.kt` |
| 修改 | `app/src/main/java/com/example/pocketai/viewmodel/` | `ChatViewModel.kt`、`VoiceSession.kt`、`VoiceSettingsViewModel.kt` |
| 修改 | `app/src/main/res/values/` | `strings.xml` |
| 修改 | `app/src/test/java/com/example/pocketai/data/network/` | `QwenSpeechClientTest.kt` |
| 修改 | `app/src/test/java/com/example/pocketai/data/voice/` | `SpokenTextTest.kt` |
| 修改 | `app/src/test/java/com/example/pocketai/domain/chat/` | `VoiceConversationTest.kt` |
| 新增 | `app/libs/` | `sherpa-onnx-static-link-onnxruntime-2.0.4.aar` |
| 新增 | `app/src/androidTest/assets/wake/` | `shanniu.pcm`、`xiaoniu.pcm` |
| 新增 | `app/src/androidTest/java/com/example/pocketai/data/voice/` | `WakeWordDetectorTest.kt` |
| 新增 | `app/src/main/assets/kws/` | `LICENSE.txt`、`NOTICE.txt`、`ONNXRuntime-LICENSE.txt`、`decoder.onnx`、`encoder.onnx`、`joiner.onnx`、`keywords.txt`、`tokens.txt` |
| 新增 | `app/src/main/java/com/example/pocketai/data/repository/` | `WakeWordPreferences.kt` |
| 新增 | `app/src/main/java/com/example/pocketai/data/voice/` | `GreetingCache.kt`、`WakeWordDetector.kt`、`WakeWordEngine.kt`、`WakeWordSession.kt` |
| 新增 | `app/src/main/java/com/example/pocketai/ui/settings/` | `WakeWordOptions.kt` |
| 新增 | `app/src/main/java/com/example/pocketai/ui/voice/` | `ShanNiuMotion.kt`、`ShanNiuPortrait.kt` |
| 新增 | `app/src/main/java/com/example/pocketai/viewmodel/` | `HomeWake.kt` |
| 新增 | `app/src/main/res/drawable/` | `sn.png` |
| 新增 | `app/src/test/java/com/example/pocketai/data/repository/` | `WakeWordPreferencesTest.kt` |
| 新增 | `app/src/test/java/com/example/pocketai/data/voice/` | `GreetingCacheTest.kt`、`WakeWordSessionTest.kt` |
| 新增 | `app/src/test/java/com/example/pocketai/ui/voice/` | `GreetingTest.kt`、`ShanNiuMotionTest.kt` |
| 新增 | `app/src/test/java/com/example/pocketai/viewmodel/` | `HomeWakeTest.kt` |

</details>

恢复开发前执行 `git status --short --untracked-files=all`。离线唤醒依赖本地 AAR 和模型资源，头像、许可证、测试代码及样本也尚未跟踪。仅检出当前提交无法还原本次验收版本。测试目录未被忽略，本次未暂存或提交文件。

### 3. 编译与测试状态

| 验证内容 | 结果 |
|---|---|
| 2026-12-21 Debug 编译与打包 | 成功，`app/build/outputs/apk/debug/app-debug.apk` 为 200,978,930 字节，约 201 MB |
| 2026-12-21 JVM 单元测试 | 报告共 151 项，全部通过，0 失败、0 错误、0 跳过 |
| 2026-12-21 仪器测试 APK | 构建成功。本次未重新运行设备测试或验证 Release 构建 |
| 2026-12-20 API 36 模拟器 | 离线模型仪器测试通过。合成“傻妞”触发跳转，“小妞”未触发。验证了授权、前后台切换、手动录音接管及挂断恢复 |

在 Android Studio 的项目根目录终端复查可执行以下命令。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest --console=plain
```

### 4. 未完成任务

- [ ] 完成 14.2B 双机真人验收，记录唤醒距离、噪声、延迟、功耗以及系统与百炼音色的开场白听感。
- [ ] 验证主应用本地模型安装、连续推理、停止、空闲释放、删除与重启恢复，补齐会话历史、流式重试、记忆授权和真实云端服务回归。
- [ ] 评估 14.2C 后台监听的启动、停止、通知、耗电与系统限制。锁屏场景单独验证。
- [ ] 发布前完成正式应用标识、签名、隐私与备份检查，评估按 ABI 拆分、安装包体积和 Release 回归。

### 5. 建议的下一步开发顺序

1. **先验收 14.2B**。在 Android Studio 依次选择 K80 Pro、K40S 运行 Debug。确认默认关闭，开启后回首页等待“唤醒监听中”。分别在安静和有背景声的环境说“傻妞”“小妞”，记录每组尝试数、命中数和误触发数。核对一次命中只进入一次，唤醒词不作为提问发送。
2. **再验证录音与播报交接**。比较首播和缓存重播，检查“华人牌”后轻停、“二零六零”读音、自动聆听与连续两轮问答。测试跳过、手动录音、挂断、历史页、切后台、撤销授权和重启，确认录音及时释放。先修复可复现问题。
3. **进入 14.2C**。先做用户主动开启、可见且可随时停止的后台监听原型。在两台设备上验证切后台后能否持续检测、命中后如何提示进入语音聊天、关闭后是否释放麦克风。比较开启前后的耗电和温升。如果系统限制直接打开界面，验证点击通知进入的路径。锁屏自动进入暂不承诺。
4. **最后完成全链路回归与发布准备**。先补本地与云端、语音打断、蓝牙耳机及历史会话测试，再验证发布包和安装升级。

### 6. 未解决的问题与限制

- **语音服务可用性**　模拟器 Google 在线语音合成曾超时，联网识别也出现过网络错误。中文离线音色就绪后开场白合成和缓存成功。“华人牌”后约 170–180 毫秒是该样本的测量值，实际音色和停顿取决于引擎。
- **验证范围**　模拟器注入音频后出现过进程异常退出，原因未确认。后续播放验证在独立模拟器完成。合成样本无法证明真实环境的识别率，真机回声、抢麦和长时间耗电仍待测。
- **交付风险**　通用 Debug APK 包含多种架构的原生库。本地 AAR 约 40.1 MiB，仍未纳入版本控制。换电脑或清理工作区前先核对第 2 节清单。

---

## 阶段 14.2B 聊天首页语音唤醒与开场白轻停（2026-12-20）

- 设置 → 语音唤醒 → 聊天首页语音唤醒，默认关闭。授权后回到首页，看到“唤醒监听中”即可说“傻妞”。本地命中后先释放录音，再进入原语音聊天流程，播放开场白并自动聆听。保留单独的 15 秒测试。
- 仅在首页有焦点、前台且空闲时检测。切换页面、打开历史记录、请求云端确认、手动语音输入、生成或播报以及退后台时暂停。无后台服务，不支持锁屏唤醒。语音识别可能联网，沿用原有模型发送与确认逻辑。
- 开场白字幕不变。合成文本改用“华人牌、二零六零”，系统与百炼均整句合成，取消两段之间固定的 280 毫秒等待。按合成文本匹配缓存，旧录音失效。
- Debug 和仪器测试 APK 构建成功，151 项 JVM 测试通过，模拟器离线模型仪器测试通过。API 36 模拟器验证了授权拒绝和重试、持续监听、关闭开关、历史页和后台释放、手动语音接管及挂断恢复。向虚拟麦克风输入合成样本，“小妞”留在首页，“傻妞”触发语音聊天。音频注入后模拟器进程异常退出，后续播放验证在独立模拟器上完成。
- 模拟器 Google 在线合成首次超时，开场白失败后仍进入聆听。中文离线语音可用后成功播放并缓存，24 kHz 录音中品牌后的低音量间隔约 170–180 毫秒，后一句逗号约 320–330 毫秒。不同引擎的节奏可能不同。待 Redmi K80P / K40S 验证真人唤醒、误触发、系统与百炼音色的实际听感以及连续问答。

## 阶段 14.2A 离线唤醒词测试与开场停顿（2026-12-20）

- 设置 → 语音唤醒 → 测试唤醒词。手动启动后在本机检测“傻妞”，识别成功、超时 15 秒、主动停止或离开前台时释放麦克风和模型。不保存、不上传录音，不自动跳转聊天，未新增权限或后台服务。
- Sherpa-ONNX 2.0.4 与中文 WenetSpeech 3.3M 移动模型来源见 app/src/main/assets/kws/NOTICE.txt。触发阈值 0.35 为初值。包含四种 ABI 的通用 Debug APK 从约 88 MB 增至 201 MB。
- “华人牌，二零六零款手机傻妞为您服务，请问有什么可以帮您？”两段间加入 280 毫秒停顿，旧缓存因文字变化失效。百炼首次分两次合成后再播放，缓存包含停顿。系统语音可能自行延长停顿。
- Debug 构建和 146 项 JVM 测试通过。桌面同模型的 8 条合成样本中，3 条含目标词命中，5 条对照未触发。API 36 x86_64 只读模拟器仪器测试通过，加载打包模型识别“傻妞”且未命中“小妞”。另外验证了授权拒绝、重试、超时、手动停止和退后台释放麦克风。
- 待 Redmi K80P / K40S 断网真人测试不同距离与环境噪声、相近发音，以及手机和百炼语音首播和缓存的停顿。

## 阶段 14.1C 傻妞动态人物与开场白读音（2026-12-20）

- 开场白字幕和语音统一为“华人牌二零六零款手机傻妞为您服务，请问有什么可以帮您？”。沿用台词和音色校验，首次播放新版会重新合成，成功缓存后可复用。不需要手动清缓存。
- 保留原始 sn.png，在与图片取景一致的坐标系内绘制眼睑、睫毛、眉毛、腮红和嘴唇。加入呼吸起伏、轻微转头、聆听点头、自然眨眼及偶尔双眨。开心、关心、害羞沿用现有文字规则。静音时闭眼保持静止。
- 开场白和正常回复的嘴型使用现有播报音量或系统语音节奏估计，按帧平滑开合。非播报状态立即闭嘴。未新增依赖、权限或网络请求。未接入语音唤醒。
- Debug 构建成功，140 项 JVM 测试全部通过。新增 5 项动作测试和 1 项缓存回归测试。已检查眼部和嘴部特写、三种表情、开场白、深色播报、聆听、思考与小屏静音预览。
- Redmi K80P / K40S 待测。保留旧版缓存升级，在手机语音和百炼语音下分别核对“二零六零”读音和二次播放。检查开场白、普通回答、停顿、打断、静音、挂断及切后台时的嘴型、眨眼和呼吸。真机音画同步和耗电尚未实测。

## 阶段 14.1A–14.1B 傻妞形象与专属开场白（2026-12-20）

- 助手显示名称、文字和语音身份提示、停顿指令、试听及记忆设置统一为“傻妞”。保留既有声音偏好键、历史消息和记忆内容。语音页使用用户提供的 drawable/sn.png，采用玫瑰红主题、环形光效和随播报变化的声波。图片本身是静态的，面部动画留待 14.1C。
- 每次进入语音页独立播放“华人牌2060款手机傻妞为您服务，请问有什么可以帮您？”。不受普通回复自动播报开关影响，不写入对话、不调用聊天模型。可轻触头像跳过，播放完毕后检查权限，再开始聆听。静音、挂断和切后台取消流程，页面重组及恢复不重复播放。
- 首次按已选音色合成。百炼首次合成可能联网计费，尚未开始播放就失败时尝试手机轻柔语音。成功播放后按音色、台词校验并缓存单声道 PCM16。系统引擎没有提供兼容音频时下次重新合成。缓存可由系统回收。
- Debug 构建和 134 项 JVM 测试通过，新增 8 项覆盖缓存、取消、跳过、权限和播放顺序。已预览浅色开场、深色播报及小屏静音。没有新增依赖或权限，没有启用后台唤醒。
- 真机待测。分别使用手机语音和已授权的百炼音色，在普通自动播报开关两种状态下反复进出语音页。核对首播、断网复用、数字发音、自动聆听、跳过、静音、挂断、切后台和权限拒绝。新头像文件应随功能一并纳入版本控制。

## 阶段 13.1H 小悦个性化与长期记忆（2026-12-20）

- 设置页新增“小悦的长期记忆”。可手动保存姓名、称呼、爱好、偏好和一个续聊话题。话题可从历史对话最后一轮提取为草稿，用户编辑确认后保存。不自动收集聊天中的个人资料。记忆与历史记录独立，删除其中一项不会同步删除另一项。
- 主开关和云端使用默认关闭。使用独立的 DataStore，位于应用私有免备份目录。关闭主开关保留条目并撤销云端授权。支持逐项修改、确认删除和一键清空，清空同时关闭功能。
- 文字、语音和重新生成共用请求入口。启用后本地模型可使用资料，另行允许后云端模型也可使用，包括新对话和之后更换的云端服务。记忆只加入请求，不保存为系统聊天消息。回答中提及的内容仍可能进入聊天记录或发送给云端播报。优先保留本轮问题，剩余上下文不足时跳过放不下的条目。
- 未新增权限、依赖或修改 Room 表结构。Debug 构建成功，126 项 JVM 测试全部通过，新增 8 项覆盖 DataStore 重新打开、开关和删除、云端授权、模拟请求、语音风格、长问题与话题摘录。已检查设置页及 320 dp 管理界面和编辑内容预览。完整弹窗未能在 Compose 预览中渲染，需真机检查。
- 真机验证建议：填写称呼并保存，选取一次历史话题并修改草稿。重启后在新会话分别用文字和语音询问称呼、上次的话题。用测试资料核对云端开关、切换模型、逐条删除和清空。关闭记忆后用新会话验证，避免当前聊天上下文影响判断。

## 阶段 13.1G 小悦动态表情与语音联动（2026-12-20）

- 原有 Compose 矢量头像增加独立眨眼、偶尔双眨和肩部呼吸。聆听时微微点头，思考时抬眼，静音时闭眼静止。依据当前问题和回复开头的本地关键词选择开心、关心、害羞或日常表情，可能误判语境，不新增模型请求。
- 百炼语音按已经写入的 PCM16 音频计算 40 毫秒窗口的均方根音量，依据播放头位置更新口型，只保留有限窗口的能量值。系统语音按句启动，收到朗读范围回调时校正进度，缺少回调时按文字节奏估算。两种方式均不提供精确音素口型。停止、取消或切换时清零，文字聊天和设置试听不启动口型采样。
- 未新增权限或依赖。Debug 构建成功，118 项 JVM 测试全部通过，新增 8 项覆盖音频分块、回绕、静音、朗读节奏、表情优先级、双眨及状态重置。已检查待机、聆听、思考、深色播报、小屏静音和三种表情并排预览。
- 真机待测。在 Redmi K80P 和 K40S 分别使用系统语音与百炼女声，测试“我今天特别开心”“我今天不开心”“小悦，你真温柔”。观察短句、长句、句间停顿、打断、静音、挂断和切后台时的口型及恢复情况，留意蓝牙音频延迟。继续验收 13.1F 首句保留及回退。

## 阶段 13.1F 连续自然对话（2026-12-20）

- 说话打断仍默认关闭。开启时可选“仅打断”或“保留首句”。后者在内存中保留触发前约 0.4 秒的声音，打断后用同一录音器继续采集，静音约 640 毫秒结束，最多继续 20 秒。录音不写入文件，系统识别可能联网。超长时丢弃本次录音并提示重说。
- 通过 Android 13 的 EXTRA_AUDIO_SOURCE 提交首句。系统服务未读取首句或读取、识别超时，退回“仅打断”并提示重说。过滤单独的“等一下”等指令和与小悦回复重合的长片段。增加噪声过滤，保留外放回声消除检查。
- 语音聊天使用单独的口语风格提示，不写入历史。首段在较短停顿处即可开始播报，缩短耳机播报后和手动打断后的等待时间。文字聊天分句规则不变。
- Debug 重新构建成功，110 项 JVM 测试全部通过，新增 11 项。已检查小屏重说提示和深色播报预览。未新增依赖或权限。
- Redmi K80P / K40S 待测。打开自动播报，分别用耳机和外放测试连续提问、只说“等一下”、带问题打断、重说回退、长句及环境噪声。核对第一句话是否完整、是否只发送一次。采集和识别期间分别测试静音、挂断、切后台和耳机断开。用系统语音及百炼女声实测响应时间、音色、回声和误触发。

## 阶段 13.1E 通话设备与说话打断（2026-12-20）

- 开启自动播报后，语音页可切换自动、扬声器、听筒、有线耳机与蓝牙通话耳机。只列出系统提供的通话设备。自动模式优先有线、蓝牙、扬声器和听筒。正在使用的耳机断开或播报丢失音频焦点时暂停对话。
- 语音聊天使用通话音频属性，文字聊天朗读和设置试听保留媒体音频。新增普通权限 MODIFY_AUDIO_SETTINGS，沿用麦克风授权。静音、挂断、切后台及会话结束时清理音频资源和通话设备请求。
- 说话打断默认关闭，退出语音页或切后台后重置。开启时只在小悦播报期间使用本地短帧检测持续声音，使用可用的回声消除和噪声抑制。外放无法启用回声消除时退回点击打断。检测音频不保存、不上传。触发后取消生成与播放，释放录音器，再启动系统语音识别。先出声打断，看到“正在聆听”后再提问，触发声音不作为问题提交。
- Debug 构建成功，99 项 JVM 测试全部通过，新增 7 项覆盖设备优先级、手动选择、检测启用条件、短噪声和外放阈值。已预览浅色、深色、320 dp 小屏及设备选项内容。
- Redmi K80P 和 K40S 待验证。分别使用系统语音和百炼女声，检查扬声器、听筒、蓝牙通话耳机切换，耳机断开暂停，打断成功率、误触发、外放回声和首句是否截断。检查挂断、切后台、静音、来电后的麦克风和通话音频释放。

## 阶段 13.1D 小悦流式语音播报（2026-12-20）

- 文字聊天与语音聊天共用逐句朗读流程，沿用自动播报开关。收到完整句子即可排队，长句优先在停顿处分段，正常结束时补读无标点的尾句。记录原文位置，播放慢时只保留最新累计文本。识别代码块、链接、小数和跨片段的 UTF-16 字符。
- 百炼语音使用同一条回复内的 PCM16 音频流，按网络事件拼接完整采样并有序写入 AudioTrack，等待播放头到达末尾后再恢复聆听。手机语音引擎按句等待完成回调。生成后续文本时继续显示字幕。
- 打断、静音、挂断、切换会话或页面离开时取消待播内容。生成结束后文字输入栏保留停止朗读入口。新建对话保留自动播报设置。播报出错不影响文字回复保存。
- Debug 构建成功，92 项 JVM 测试通过，无失败或跳过。新增 9 项测试覆盖模型尚未结束时播出首句、慢速消费、取消与错误、分段边界、模拟百炼首块音频及跨事件采样。已检查 320 dp 停止朗读入口。
- 真机待测。分别使用手机轻柔和已授权的百炼女声，发送多句长问题，确认第一句在文字生成期间开始播放，尾句只读一次。测试生成中和生成后停止、语音页打断与静音、切后台、重新进入和新建对话。真实服务延迟、外放回声与播放流畅度未实测。

## 阶段 13.1C 小悦女声与脸型调整（2026-12-20）

- 设置页语音播报区域新增四种声音，可独立试听及应用。手机轻柔是默认音色，优先选择明确标注的中文离线女声，语速 0.95、音调 1.05。没有合适语音包时沿用手机中文音色。系统原声可恢复默认语速和音调。
- 云端提供苏瑶（Serena）与芊悦（Cherry），使用阿里云百炼北京地域 Qwen3-TTS-Flash。用户主动启用后才用于自动播报。试听只提交示例句。云端合成会发送待朗读文本，包括本地模型的回复，可能计费。语音密钥与聊天密钥使用独立 Android Keystore 别名和存储字段，支持单独清除。
- 文字和语音聊天共用播报逻辑。完整回复生成后清理 Markdown 并分段，云端按段合成和播放 24 kHz 单声道 PCM16，音频仅在内存处理。中断、退出及后台切换取消播放，播放结束再恢复聆听。未增加依赖或权限。
- 收窄小悦的两颊与下颌，调整脸侧发束和腮红，保留耳机、发夹与动态表情。检查了深浅色、小屏、语音状态和设置预览。
- Debug 构建成功，83 项 JVM 测试全部通过，其中新增 12 项覆盖模拟合成响应、请求取消、异常映射、分段和手机音色筛选。尚未使用真实密钥请求或在真机上试听。
- 真机验收建议先在设置中比较手机轻柔与系统原声，再输入独立的百炼北京地域密钥试听两款云端女声。启用选中的音色，开启自动播报并保存。检查长回复、连续追问、打断、挂断与后台停止，确认重启后选择保留，清除语音密钥不影响聊天。

## 阶段 13.1B 连续语音对话与小悦卡通形象（2026-12-20）

- 点击耳机进入语音页，轻触小悦后按需请求麦克风权限。系统中文识别可能联网，部分识别结果只展示字幕，最终非空句子自动发送。每轮独立释放识别器，连续三次无有效语音后停止，轻触头像可重新开始。
- 复用当前模型、会话历史、流式生成和消息保存流程，保留文字草稿。涉及旧会话云端历史时先征求同意。取消确认、静音、挂断或切到后台均停止当前语音流程。
- 自动播报开启时使用系统中文 TTS，等待播放完成再恢复聆听。关闭时保留回答字幕。轻触头像可结束本轮聆听或打断回答，恢复聆听前等待上一轮结束。专属甜美女声留到 13.1C。
- 小悦采用 Compose 绘制，栗色长发、薄荷绿耳机和雏菊发夹，随状态侧头、眨眼、抬眼、张嘴或闭眼。嘴型是状态动画，未做音素同步。未增加权限或依赖。
- Debug 构建通过，71 项 JVM 单测通过，含 9 项语音会话测试，无失败或跳过。Compose 预览覆盖待机、聆听、思考、回答、静音、深色模式和 320 dp 小屏。
- Redmi K80P 和 K40S 待验收。先保留一段文字草稿，分别用本地和云端模型连续追问三轮。检查拒绝和恢复麦克风权限、云端历史确认与取消、系统中文识别及播报、外放回声、静音与打断、切后台和挂断后麦克风释放、返回后的草稿和消息记录。

## 阶段 13.1A 语音聊天界面与动画（2026-12-20）

- 聊天输入栏新增耳机入口，保留原有麦克风输入。独立页面显示当前模型类型，助手暂名“小悦”。
- 轻触光球演示聆听、思考、回答和回到待机。支持模拟打断、静音暂停、字幕开关、挂断和系统返回。退出页面时取消演示计时。
- 新页面只展示示例字幕和动画，不录音、不请求模型、不播放声音。未新增依赖。后续 13.1B 接入连续识别与自动发送，13.1C 接入甜美女声播报。
- Debug 构建成功，66 项 JVM 单测全部通过，含 4 项演示状态切换测试。Compose 预览检查了深浅色、320 dp 小屏及各演示状态。
- 待在 Redmi K80P 和 K40S 验证光球动画、静音与恢复、字幕开关、挂断和系统返回后的草稿保留，以及原有语音输入。

## 阶段 13 界面与交互优化（2026-12-20）

- 采用青绿色浅色与深色主题，跟随系统明暗模式，默认关闭壁纸动态取色，保留动态主题参数。统一排版、圆角与矢量图标，未新增依赖。
- 首页显示三个示例问题，只填入空白草稿。聊天页改用图标顶栏、紧凑多行输入栏、分角色气泡，保留录音、停止、重试和复制。
- 会话历史按今天、昨天、更早分组，当前会话有文字标识。设置页按运行方式、语音播报、本地模型、云端连接和密钥分组，固定保存与反馈区域，密钥单独保存。删除模型和清除密钥前增加确认。
- Android Studio Gradle 构建通过，62 项 JVM 测试通过，无失败或跳过。Compose 预览覆盖首页、聊天、语音、历史、设置及异常状态，包括 320–360 dp 小屏和深色模式。
- 真机待测：系统深浅色切换、软键盘弹出与多行编辑、语音输入、长回复跟随、历史切换和删除确认、设置保存提示及模型下载进度。

## 阶段 12 本地推理引擎复用（2026-12-20）

- 首次本地请求按需初始化 LiteRT-LM Engine。连续正常请求复用单个引擎，每一轮仍按裁剪后的历史创建独立 Conversation 并在结束时关闭，保留原有 CPU 后端、模型规格、采样和流式输出。
- 默认空闲 2 分钟后释放。切换至云端或系统发出界面隐藏的内存回收通知时，排队等待正在使用的引擎空闲后释放。取消、加载失败或推理异常后清除缓存，下次重新加载。
- 模型导入、下载、删除或校验失败后的清理与推理互斥，修改模型前释放缓存。使用相同路径重新安装也不会复用旧引擎。
- 验证通过：`:app:testDebugUnitTest :app:assembleDebug`，62 项 JVM 单测全部通过。新增 8 项缓存测试，模拟连续 10 轮初始化 1 次、独立关闭 10 个会话，并覆盖并发、取消、空闲超时、异常恢复和模型变更。
- 待真机验证：两台设备分别比较首次、连续请求和空闲超过 2 分钟后的首字耗时。测试新建对话无上下文串用、停止后再发、切换云端与后台、删除重装。记录连续 10 轮的内存变化。当前没有新增真机性能数据。

## 阶段 11.3–11.6 聊天操作与隐私（2026-12-20）

- 11.3 重试复用最后一个问题的 ID。重新生成时保留旧回答，提示词不含旧回答，成功后按相同 ID 替换。中途停止重新生成只保留临时片段，旧回答不变。普通发送后主动停止仍保留非空回复。Room 写入和标题、更新时间更新使用同一事务，数据库仍为 v1。
- 11.4 点击或长按气泡打开操作菜单，复制原文并标记剪贴板敏感内容。最后一条消息可重试或重新生成。
- 11.5 新增 org.commonmark:commonmark:0.24.0。完整助手回复在后台解析为 Compose 富文本，支持标题、列表、强调、引用、链接地址和代码。生成中显示原文，图片只显示替代文本，存储及复制保留原文。
- 11.6 在已有对话中首次向云端发送、重试或重新生成前询问。可取消、允许发送或新建对话保留输入草稿。授权仅在当前会话内有效，切换引擎、服务地址、会话或进程重启后重置。若发送时设置与所选引擎不一致则阻止请求。
- Android Studio Gradle 同步成功，`:app:testDebugUnitTest :app:assembleDebug` 通过。54 项 JVM 测试，0 失败、0 跳过，新增 13 项。已有 NDK 28.2.13676358 缺少 source.properties 的警告仍在，原生库未裁剪。
- 真机回归：断网后恢复并重试，重启核对无重复消息；重新生成时停止与成功替换；检查长按复制及 Markdown 代码缩进；本地转云端后分别验证取消、新对话、允许发送和重新打开历史后的提示。未在本轮使用真实 API 或设备。

## 阶段 11.2C 流式交互优化（2026-12-20）

- 聊天列表跟随长回复，拖动阅读时暂停。滚到底部或点击“回到最新消息”恢复跟随。首个分片和回复保存沿用同一轮的跟随状态。
- 首段立即显示，后续分片按约 50 毫秒合并更新。结束、主动停止或异常时刷新剩余文字。
- 主动停止时将收到的非空内容作为助手消息保存一次，纳入上下文，不自动播报。没有正文时不创建空回复。请求失败时只显示临时片段。切换、新建或删除当前会话取消整个生成任务。
- `:app:testDebugUnitTest :app:assembleDebug` 通过，41 项 JVM 测试全部通过。新增 6 项覆盖分片合并、暂停刷新、主动停止、父任务取消和异常传播。
- 待真机验证：长文本跟随、上滑暂停、返回底部、停止后重启恢复、断网片段不入库和语音播报。下一阶段为 11.3 失败重试与重新生成。

## 阶段 11.2B 本地流式回复（2026-12-20）

- LocalAiEngine 按顺序发送 LiteRT-LM 文本分片，保留空格和换行。整段调用通过收集同一条流返回结果，模型参数和上下文预算未变。
- 每次收集使用独立推理会话。取消时请求停止推理，结束或异常时释放 Conversation 和 Engine。复用聊天页现有的临时回复、完整回复保存和播报逻辑。
- 验证通过：`:app:testDebugUnitTest :app:assembleDebug`，35 项 JVM 测试通过，0 失败、0 跳过。新增 5 项模拟会话测试，未运行真机 LiteRT-LM。
- 真机回归：离线多轮、长回复逐步显示、生成中停止并再次发送、切换会话、历史恢复和自动播报。

## 阶段 11.2A 云端流式回复（2026-12-20）

- 引擎和聊天仓储新增 Flow 增量接口，保留整段调用。本地引擎当前仍一次返回完整回复。
- 云端发送 stream=true，在 OkHttp 回调中读取 SSE 文本，支持 [DONE] 或带 finish_reason 的正常结束。若服务端直接返回普通 JSON，则读取单条回复，不重复请求。
- 聊天页用同一条临时消息展示分片。停止或中断后，片段仅保留在当前界面，下一次发送或切换会话时清除，不参与后续上下文。只有完整回复才写入 Room 并按设置播报。
- 验证通过：`:app:testDebugUnitTest :app:assembleDebug`，30 项 JVM 测试全部通过。新增 6 项 MockWebServer 测试，覆盖增量、提前结束收集、截断、异常和 JSON 兼容。
- 下一步在真机验证长回复、停止、断网、重启后历史和自动播报。随后接入阶段 11.2B 本地模型流式回复。

---

以下为阶段 11.2A 之前的开发记录，验收状态和测试数量以上方更新为准。

## 早期交接存档（阶段 11 初期，2026-12-20）

> 以下第 0–8 节保留早期实现细节和回归用例。最新进度、构建结果及下一步安排见本文开头的 2026-12-21 交接记录。

## 0. 早期交接摘要

1. **已完成功能**：阶段 1–10 功能实现全部完成，并开始阶段 11：新增会话历史列表、会话切换与删除入口；此前已完成应用架构、Compose 聊天界面、安全设置与 API Key 加密、云端聊天链路、Room 多轮历史、语音输入、语音播报、模型切换引导、本地模型选型与双机真机 POC，以及主应用的 `LocalAiEngine`、模型导入/下载/校验/删除与设置/聊天联动。详见第 1 节。
2. **修改和新增文件**：阶段 11 修改会话模型/映射/DAO/仓库、聊天 ViewModel/状态/界面与字符串，并新增 `ChatRepositoryImplTest`；阶段 10 新增本地模型管理、`LocalAiEngine` 及配套测试。完整清单见第 3 节。
3. **当前编译状态**：可以正常编译。2026-12-20 `:app:testDebugUnitTest :app:assembleDebug` 为 `BUILD SUCCESSFUL`，24 项 JVM 单元测试全部通过；Debug APK 约 84 MB（包含 `arm64-v8a` 与 `x86_64` LiteRT-LM 原生库）。详见第 4 节。
4. **未完成任务**：阶段 10 真机端到端验收（本地模型下载/导入、校验、聊天、停止、删除与重启恢复）；阶段 11 剩余任务（会话历史真机验收、聊天流式展示/失败重试、全量真机测试、正式包名/签名/隐私配置与 ABI 拆分）；K80 Pro 的 Qwen3.5-0.8B INT8 可选质量模型。详见第 5 节。
5. **下一步开发顺序**：先在 Redmi K80P / K40S 上完成阶段 10 主应用端到端验收和阶段 11 会话历史人工验收，再处理聊天流式展示/失败重试与发布前配置、ABI 拆分和全量测试。详见第 6 节。
6. **未解决与注意问题**：阶段 10 主应用本地链路与会话历史 UI 尚未真机实测；Debug APK 因双 ABI 原生库增至约 84 MB，发布需拆分；0.6B 仅 1280 tokens 上下文且准确性有限；0.8B 冷启动约 16 秒、内存约 2.1 GiB；模型在线下载依赖 Hugging Face 网络；工作区尚未提交 Git；部分语音、TTS、Room 人工验收仍待补。详见第 7 节。

### 交接必读（下一个开发/AI 账号）

- **先读文件**：根目录 `AGENTS.md`（项目规范）、`PROJECT_CONTEXT.md`（完整项目上下文）、本日志、`tools/local-model-poc/README.md`（阶段 9 模型/运行时选型与双机实测数据）。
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
- `PROJECT_CONTEXT.md`（完整项目上下文，交接用）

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

## 4. 阶段 11 初期编译与测试记录

### 当时的验证结果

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

## 8. 早期回归检查清单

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
- [x] 阶段 11.2A 云端流式展示与单元测试。
- [x] 阶段 11.2B 本地流式展示与单元测试。
- [x] 阶段 11.2C 流式交互优化与单元测试。
- [x] 阶段 11.3–11.6 重试与重新生成、复制、Markdown、云端历史确认及单元测试。
- [ ] 阶段 11 其余任务：云端和本地流式真机联调、新增交互回归、发布配置、ABI 拆分与全量真机测试。
