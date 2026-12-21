# 题卡（Tika）

一个 Android 刷题应用：像 Anki 一样按记忆节奏复习，同时可以把当前题目交给 AI 助教追问。

- **本地题库**：通过系统文件选择器导入 JSON / CSV，不需要服务器，也不需要存储权限。
- **从微信 / 文件管理器直接打开**：在微信里点「用其他应用打开」并选择题卡，即可直接导入 JSON / CSV；也支持把文件分享给题卡。这样不需要先去找微信的内部下载目录。
- **间隔重复**：到期复习 + 每日新题上限，按「重来 / 困难 / 良好 / 简单」评分安排下一次复习。
- **多种题型**：单选、多选、判断、填空、记忆卡。
- **AI 对话**：任意 OpenAI 兼容的 `/chat/completions` 接口（DeepSeek、通义、OpenAI、Ollama、自建服务等）。
- **离线优先**：题库、复习进度、统计和聊天记录都保存在手机应用私有目录。
- **题库浏览**：查看每个牌组、展开题目看答案与解析、重置进度或删除牌组。

## 快速开始

环境要求：

- JDK 17 或更高（已在 JDK 21 上构建）
- Android SDK Platform 35（`compileSdk = 35`）
- 最低 Android 8.0（API 26）
- 工程自带 Gradle Wrapper（Gradle 8.9）、AGP 8.7.3、Kotlin 2.0.21、Compose BOM 2024.12.01

克隆并构建：

```powershell
git clone https://github.com/oyjs1989/tika.git
cd tika
.\gradlew.bat assembleDebug
```

macOS / Linux 使用 `./gradlew assembleDebug`。

APK 输出：

```
app/build/outputs/apk/debug/app-debug.apk
```

已构建的 v1.0.1 debug APK 也可以在 GitHub Releases 下载：

<https://github.com/oyjs1989/tika/releases/tag/v1.0.1>

安装到真机（开启 USB 调试）：

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

也可以把 APK 复制到手机后手动安装。

> 当前输出为 debug 构建，使用调试签名，适合自用和测试；如果要上架应用商店，需要配置自己的 release 签名。

首次构建前，在项目根目录创建 `local.properties`，写入你的 Android SDK 路径：

```properties
sdk.dir=C\:\\Users\\yourname\\AppData\\Local\\Android\\Sdk
```

也可以直接设置 `ANDROID_HOME` 环境变量。`local.properties` 已被 `.gitignore` 忽略，不会提交到仓库。

## 使用流程

1. 打开应用，在「题库」或「设置 → 本地数据」里点击「导入」，选择一个或多个 `.json` / `.csv` 文件。
   - 也可以不打开应用：在微信或文件管理器里点 JSON / CSV 文件 →「用其他应用打开」→「题卡」；应用会自动导入并弹出导入结果。
   - 多选文件后分享给题卡也可以导入。
2. 先体验的话，可以点「载入示例题库」，会导入 2 个牌组共 10 道题。
3. 在「学习」页点击「开始复习」。每张卡选择答案或翻面，再看解析并评价掌握程度。
4. 复习中如果想让 AI 解释，点结果下方的「问 AI 这道题」。AI 页面会自动带上题目、你的作答、答案和解析作为上下文。
5. 在「设置」中选择 AI 服务商、粘贴对应的 API Key、选择模型，点击「保存并测试」。

## AI 接口配置

在「设置 → AI 接口」里先选「服务商」。常用服务商已内置接口地址和模型列表，选中后只需要粘贴 API Key，再选择模型即可：

| 服务商 | 内置接口地址 | 内置模型（可直接选择） |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com` | `deepseek-flash`、`deepseek-v4-pro` |
| 阿里云百炼（通义千问） | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus`、`qwen-max`、`qwen4-max`、`qwen3.8-max` 等 |
| 火山方舟（豆包） | `https://ark.cn-beijing.volces.com/api/v3` | `doubao-seed-2-2-turbo-261215` 等 |
| 智谱 AI（GLM） | `https://open.bigmodel.cn/api/paas/v4` | `glm-5.4`、`glm-5.3`、`glm-5.3-flash` 等 |
| Kimi（月之暗面） | `https://api.moonshot.cn/v1` | `kimi-k3.1-pro`、`kimi-k3` 等 |
| 硅基流动 | `https://api.siliconflow.cn/v1` | `deepseek-ai/DeepSeek-V3.1-Terminus` 等 |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini`、`gpt-4o` |

说明：

- 服务商预设会自动填好 Base URL，并在模型下拉框里提供常用模型；**只有 API Key 需要手动粘贴**。
- 模型列表找不到需要的模型时，在模型下拉框选「自定义模型 ID…」，手动填服务商当前的模型 ID 即可。
- 只有选择「自定义（自己填 Base URL）」时，才需要自行填写 Base URL、API Key 和模型，适用于 Ollama、自建网关或未列出的服务商。
- 阿里云百炼请填写百炼控制台创建的 **API Key**，不是阿里云 RAM AccessKey。
- 切换服务商时会清空已填的 API Key，避免把 A 服务商的 Key 发给 B 服务商；重新粘贴并保存即可。
- 模型下拉列表是内置的常用起点，服务商的新模型可在「自定义模型 ID…」里填写。

其他说明：

- 应用直接请求所选服务商的接口，不经过中间服务器。
- 「保存并测试」会向模型发送一条很短的测试消息，可能产生少量 Token 消耗。
- 对话非流式返回：等待期间会显示「AI 正在思考…」。
- 请求会携带最近 16 条非错误消息作为上下文；带上题目上下文时，还会附带当前题目信息。
- API Key 存在应用私有的 SharedPreferences 中，**没有额外加密**。请使用权限受限的 Key，不要使用主账号的长期全权限密钥。
- 为支持 Ollama / 局域网服务，应用允许明文 HTTP；如果使用云端服务，请使用 HTTPS。
- API Key 不会随系统备份离开设备（`android:allowBackup="false"`）。

## 本地联调 AI（可选）

仓库自带一个不依赖第三方包的 OpenAI 兼容 Mock 服务，用于在没有真实 API Key 时验证对话链路：

```powershell
node scripts\mock-openai-server.mjs
```

- Android 模拟器：Base URL 填 `http://10.0.2.2:18080/v1`，模型填 `mock`，API Key 留空。
- 真机同局域网：Base URL 填 `http://<电脑局域网 IP>:18080/v1`，模型填 `mock`，API Key 留空。
- 需要 Node.js 18+。

## 题库格式

### JSON

顶层支持：

- 题目数组：`[ {...}, {...} ]`
- `{ "questions": [...] }`、`{ "cards": [...] }`、`{ "items": [...] }`
- `{ "decks": [ { "name": "牌组名", "questions": [...] }, ... ] }`
- 单个题目对象

题目字段：

| 字段 | 必需 | 说明 |
| --- | --- | --- |
| `deck` | 否 | 牌组名；省略时使用文件名（不含扩展名）。嵌套在 `decks` 中时使用牌组名。 |
| `type` | 否 | `single`、`multiple`、`true_false`、`fill`、`flashcard`。省略时会根据字段推断。 |
| `question` / `stem` | 是 | 题干。记忆卡也可以用 `front`。 |
| `options` | 选择题 | 选项数组，或 `{ "A": "...", "B": "..." }` 形式的对象。 |
| `answer` | 是 | 见下方答案写法。 |
| `explanation` | 否 | 解析。 |
| `tags` | 否 | 字符串数组。 |
| `back` | 记忆卡 | 记忆卡背面。也可以放在 `answer` 中。 |

答案写法：

- 单选 / 多选：字母或字母数组，例如 `"A"`、`["A", "C"]`、`"A|C"`，也可以直接写选项原文。
- 判断：`true` / `false`，或者 `"对"` / `"错"` 等。
- 填空：字符串；多个可接受答案用 `|` 分隔，例如 `"网络层|网络"`。
- 记忆卡：`front` 放正面，`back` 放背面。

示例：

```json
[
  {
    "deck": "计算机网络",
    "type": "single",
    "question": "HTTP 状态码 200 表示什么？",
    "options": ["请求成功", "重定向", "客户端错误", "服务端错误"],
    "answer": "A",
    "explanation": "2xx 表示成功。",
    "tags": ["HTTP"]
  },
  {
    "deck": "计算机网络",
    "type": "true_false",
    "question": "TCP 是面向连接的可靠传输协议。",
    "answer": true,
    "explanation": "TCP 通过三次握手建立连接，并使用确认与重传保证可靠传输。"
  },
  {
    "deck": "操作系统",
    "type": "flashcard",
    "front": "进程和线程的核心区别是什么？",
    "back": "进程是资源分配的基本单位，线程是 CPU 调度的基本单位。"
  }
]
```

### CSV

推荐表头：

```csv
deck,type,question,options,answer,explanation,tags
```

也支持：

- 题目列：`question` / `stem` / `front` / `题目` / `问题` / `题干`
- 答案列：`answer` / `answers` / `correct` / `答案` / `正确答案`；记忆卡可用 `back` / `背面`
- 选项拆成列：`optionA`、`optionB` … `optionH`（或 `选项A` …）
- 字段名大小写不敏感；空格、下划线、连字符会被忽略
- 自动识别逗号、Tab、分号分隔
- 支持标准 CSV 引号转义和字段内换行
- 编码支持 UTF-8（含 BOM）与 GB18030，兼容中文 Excel 导出的 CSV

说明：

- `options` 列中的多个选项用 `|` 分隔，例如 `GET|POST|PATCH|FETCH`。
- 多选答案用 `|` 分隔字母，例如 `A|C`。
- 没有 `type` 列时，会根据是否有选项、答案是否为多字母/布尔值/正误词来推断。
- 表头至少要有题目列和答案列（`answer` 或 `back`）。

示例：

```csv
deck,type,question,options,answer,explanation,tags
示例CSV,single,"下列哪个不是 HTTP 请求方法？",GET|POST|PATCH|FETCH,D,FETCH 不是标准 HTTP 方法。,HTTP|网络
示例CSV,multiple,"下列哪些是 HTTP 安全方法？",GET|HEAD|POST|DELETE,A|B,GET、HEAD 在语义上安全。,HTTP
示例CSV,true_false,"CSV 导入时，空行会被忽略。",,TRUE,解析器会跳过空行。,导入
示例CSV,fill,"Anki 类应用中，把尚未学习的新题称为____。",,"新题|新卡|新卡片",新题会按每日上限加入队列。,学习
```

## 导入规则

- 导入入口使用 Android 系统文件选择器（SAF），可以一次选多个文件，不需要申请存储权限。
- 单个文件最大 20 MB。
- 格式不正确的题目会被跳过，并在导入结果对话框里列出文件与行号/项号，不影响同一文件里的其他题目。
- 重复导入同一道题不会产生副本：题目身份由「牌组 + 题型 + 题干 + 选项 + 答案」生成稳定 ID。
- 如果同一 ID 的解析或标签发生变化，会更新题目内容，但保留已有的复习进度。
- 牌组名来自题目的 `deck` 字段；没有时使用文件名。通过 `decks` 嵌套导入时，使用嵌套牌组名。

## 复习算法

应用使用受 Anki / SM-2 启发的简化间隔重复调度，而不是逐字复刻 Anki。

- 新题：评分「良好」→ 1 天；「简单」→ 4 天；「困难」→ 10 分钟后再次出现。
- 复习题：按 ease 因子增长间隔。
  - 「良好」：`旧间隔 × ease`
  - 「困难」：`旧间隔 × 1.2`，并降低 ease
  - 「简单」：`旧间隔 × ease × 1.3`，并提高 ease
  - 「重来」：回到 10 分钟学习步，ease 降低，复习卡记为一次遗忘
- ease 最低 1.3。
- 本轮复习中，选择「重来」或仍处于学习步的「困难」会在本轮末尾再次出现。
- 已掌握：间隔达到 21 天。
- 每日新题上限默认 20，可在「设置 → 学习计划」修改（0–500）。
- 队列顺序：先安排已到期的复习卡，再按每日新题额度随机加入新题。
- 记忆卡在翻面后由用户自评；选择题、填空题和判断题按实际作答判定正确率。

## 本地数据与隐私

| 数据 | 位置 |
| --- | --- |
| 题库、进度、每日统计 | 应用私有目录 `filesDir/bank_state.json` |
| AI 聊天记录 | 应用私有目录 `filesDir/chat_history.json` |
| AI 接口配置 | 应用私有 `SharedPreferences`（`tika_settings`） |

- 写入使用「临时文件 + 上一版 `.bak` + 原子替换」，主文件损坏时会尝试读取备份。
- 清空聊天记录或清空全部学习数据时，会同时删除对应备份，避免旧内容残留在备份里。
- 「清空学习数据」会删除题库、进度、每日统计和聊天记录，但保留 AI 接口配置。
- 应用禁止系统备份（`allowBackup=false`）。
- 卸载应用或清除应用数据会丢失全部本地数据；目前没有导出/同步功能。

## 工程结构

```
app/src/main/java/com/tika/app/
├── MainActivity.kt
├── model/           题目、进度、聊天与配置模型
├── parser/          JSON / CSV 解析、编码识别
├── engine/          SM-2 风格调度、判题、队列与统计
├── data/            本地文件与 SharedPreferences 存储
├── ai/              OpenAI 兼容 Chat Completions 客户端
└── ui/              Compose 界面（首页、题库、复习、AI、设置）
app/src/test/        调度、解析、判题、统计与编码单元测试
sample-data/         示例 JSON / CSV
```

## 验证记录

以下验证在 2026-12-21 的本机环境完成：

| 检查 | 结果 |
| --- | --- |
| `.\gradlew.bat assembleDebug` | 成功，生成 `app/build/outputs/apk/debug/app-debug.apk`（约 10 MB） |
| `.\gradlew.bat testDebugUnitTest` | 53 个测试全部通过：题库解析 16、调度 10、判题 9、队列与统计 9、编码 4、HTTP 客户端 5 |
| 单元测试覆盖 | JSON / CSV 解析、GB18030 回退、选项列、重复题去重、判题、间隔调度、每日新题、连续天数、AI 请求/响应与错误解析 |
| `.\gradlew.bat lintDebug` | 成功，0 个错误（剩余为依赖版本更新提示与 adaptive icon 目录提示） |
| APK 清单检查 | 包名 `com.tika.app`，版本 `1.0.1`，minSdk 26，targetSdk 35，应用名「题卡」 |
| 系统打开方式 | 已声明 JSON / CSV 的 `VIEW`、`SEND`、`SEND_MULTIPLE` 意图过滤器；微信等只传通用 MIME 时也可在本地文件选择器中列出 |

**未在真机或模拟器上执行 UI 自动化与端到端联调**：本次环境中没有可用真机，模拟器系统镜像下载速度过慢，最终未能启动模拟器。因此上述结果覆盖编译、JVM 单元测试、网络客户端逻辑和 Lint，但不代表所有界面交互都已在设备上点按验证。安装到手机后，建议先按「载入示例题库 → 开始复习 → 问 AI」走一遍。

## 变更记录

### 1.0.1

- 支持从微信、文件管理器或其它应用通过「用其他应用打开」直接打开 JSON / CSV 并导入。
- 支持把单个或多个文件分享给题卡。
- 为兼容微信可能传入的通用 MIME（如 `application/octet-stream`、`*/*`），本地文件打开过滤器对 `content://` / `file://` 保持宽松；非 JSON / CSV 内容会在导入结果中报错，不会修改现有题库。
- 新增 `android:launchMode="singleTop"`，题卡已打开时再次从外部打开文件会复用当前实例。

### 1.0.0

- 首个版本：本地 JSON / CSV 题库、Anki 风格复习、OpenAI 兼容 AI 对话。

## 已知限制

- 仅支持 Android（API 26+）；不支持 iOS。
- 不支持 `.apkg`（Anki 导出包）、Excel（`.xlsx`）和图片题目。
- 不支持云同步、多设备进度合并。
- AI 对话目前非流式，且只适配 OpenAI 兼容的 `/chat/completions`。
- API Key 未额外加密；请使用受限 Key。
- 选择题最多 26 个选项。
