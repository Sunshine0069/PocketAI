# PocketAI 项目开发规范

## 1. 项目目标

开发一个运行在 Redmi K80P/K40S 手机上的 AI 助手 App。

主要功能：
- AI 文字聊天
- 多轮上下文对话
- 云端大模型 API
- 语音输入
- 语音播报
- 后续支持手机本地运行轻量化大模型
- 云端和本地模型切换

## 2. 技术要求

- 开发语言：Kotlin
- UI：Jetpack Compose
- 架构：MVVM
- 异步处理：Kotlin Coroutines + Flow
- 网络请求：OkHttp
- 本地数据：Room / DataStore
- 最低支持版本：API 33
- 目标设备：Redmi K80P/K40S

## 3. 代码组织

按照功能和职责划分代码：

- ui：界面层
- viewmodel：状态和业务协调
- data：数据和网络请求
- domain：核心业务逻辑
- model：数据模型

使用 Repository 隔离 UI 和数据来源。

定义统一的 AI Engine 接口：
- RemoteAiEngine：云端模型
- LocalAiEngine：本地模型（后续实现）

## 4. 开发规范

- 使用 Kotlin 编写代码。
- 优先使用 Jetpack Compose。
- 不要把网络请求放在主线程。
- 不要把业务逻辑全部写在 Activity 中。
- ViewModel 通过 StateFlow 向 UI 提供状态。
- 网络请求需要处理异常、超时和取消。
- 依赖版本优先使用项目现有版本和官方兼容版本。
- 不要随意升级 Gradle、AGP 或 Kotlin 版本。
- 添加依赖之前说明用途。

## 5. 安全规范

- 不允许将 API Key 硬编码到源码。
- 不允许将密钥提交到 Git。
- 用户配置的密钥应使用 Android Keystore
  保护后再本地保存。
- 正式发布版本应考虑通过后端代理调用 API。

## 6. 开发流程

每次只完成一个明确的功能。

修改代码之前：
1. 阅读相关文件。
2. 分析现有架构。
3. 说明准备修改哪些文件。

修改代码之后：
1. 执行 Gradle 编译。
2. 修复本次修改造成的编译错误。
3. 检查异常处理。
4. 总结修改内容。
5. 告诉我需要在 Android Studio 中进行什么测试。

不要一次性重构整个项目。
不要为了让编译通过而随意删除功能。