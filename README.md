# 题卡（Tika）

一个 Android 刷题应用：像 Anki 一样按记忆节奏复习，同时可以把当前题目交给 AI 助教追问。

- **本地题库**：通过系统文件选择器导入 JSON / CSV，不需要服务器，也不需要存储权限。
- **从微信 / 文件管理器直接打开**：在微信里点「用其他应用打开」并选择题卡，即可直接导入 JSON / CSV；也支持把文件分享给题卡。这样不需要先去找微信的内部下载目录。
- **间隔重复**：到期复习 + 每日新题上限，按「重来 / 困难 / 良好 / 简单」评分安排下一次复习。
- **多种题型**：单选、多选、判断、填空、记忆卡。
- **AI 对话**：任意 OpenAI 兼容的 `/chat/completions` 接口（DeepSeek、通义、OpenAI、Ollama、自建服务等）。**联网搜索优先使用模型服务商自带能力**（已接入火山方舟、OpenAI、Kimi、阿里云百炼、DeepSeek、智谱原生联网），原生不可用时使用博查 Web Search 兜底。
- **AI 记忆教练**：复习结果页可一键进入「用记忆法记住」，AI 会按题目类型选择记忆宫殿、故事链、首字口诀、关键词联想、数字编码、对比或费曼复述等方法，生成后引导闭卷回忆和延迟复习；通用的「问 AI」对话也支持记忆方法请求。
- **AI 操作卡片**：AI 可以提议把记忆提示保存到当前卡片、给卡片加标签，或生成一道新的单选题/多选题加入当前牌组；App 会解析成带确认按钮的操作卡片，用户点击确认后才真正写入。已有记忆提示会直接复用，不必每次重新调用 AI。
- **AI 会话隔离**：每道题拥有独立的 AI 对话会话，切换题目不会带上其他题目的聊天历史；从复习页进入某道题的 AI 页面时会恢复该题自己的会话。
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
5. 如果想让 AI 帮你记住这道题，点结果下方的「用记忆法记住」。AI 会先确认核心含义，再选择合适的记忆方法并生成记忆线索，然后请你闭卷回忆；`记忆教练` 模式要求一次最多 5–7 个要点，使用记忆宫殿时先由你提供 5–7 个熟悉地点，最后还会提醒到点复习。AI 生成可复用的记忆提示后，会在聊天里提议「保存记忆提示到卡片」，点击确认后才会写入当前卡片。之后再次点「用记忆法记住」会直接显示已保存的提示，不会重复调用 AI；确实要更新时，在聊天里回复「重新生成记忆提示」即可。
6. 在「设置」中选择 AI 服务商、粘贴对应的 API Key、选择模型，点击「保存并测试」。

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
- 「保存并测试」会向模型发送一条很短的测试消息，可能产生少量 Token 消耗；复习结果页的「用记忆法记住」会立即发起一次记忆教练请求，同样可能产生 Token 消耗。
- 对话非流式返回；联网检索阶段会显示「AI 正在联网检索…」，模型生成阶段显示「AI 正在思考…」。
- 请求会携带当前会话最近 16 条非错误消息作为上下文；开启联网搜索时会追加搜索提示或检索到的资料；带上题目上下文时，还会附带当前题目信息。系统提示中固定附带「记忆教练」规则和卡片操作协议，因此普通对话请求用户记忆时也会按记忆方法流程回答。
- **AI 对话按会话隔离**：每道题有独立的会话（按题目 ID 区分），从复习页点「问 AI 这道题」或「用记忆法记住」会进入该题自己的对话，不会携带其他题目的历史；没有题目上下文时的通用 AI 对话使用独立的 `general` 会话。请求只发送当前会话的历史。旧版本的单条全局聊天记录会自动迁移到 `general` 会话；对话记录文件会按会话分组保存。
- API Key（模型接口和博查搜索）存在应用私有的 SharedPreferences 中，**没有额外加密**。请使用权限受限的 Key，不要使用主账号的长期全权限密钥。
- 为支持 Ollama / 局域网服务，应用允许明文 HTTP；如果使用云端服务，请使用 HTTPS。
- API Key 不会随系统备份离开设备（`android:allowBackup="false"`）。

## AI 操作卡片

AI 通过回答末尾的 `tika-action` JSON 块提议卡片操作。App 会剥离这个块、校验字段，并在聊天里展示「应用到卡片」按钮；只有用户确认后才会改本地数据，AI 本身不能直接写入。

目前支持的动作：

- `save_memory_cue`：把一段记忆提示保存到当前卡片（会替换已有提示）。提示会显示在复习结果页的「记忆提示」卡片里，也会显示在牌组题目展开后的内容里。保存后再次进入「用记忆法记住」会直接复用旧提示，不再请求 AI。
- `add_tags`：给当前卡片追加标签（例如「难记」「易混」）。
- `create_question`：在当前牌组创建一道新的单选题或多选题（当前支持 `single` / `multiple`），由 AI 生成题干、选项、正确答案、解析和标签。用户确认后加入题库，作为新题参与后续复习；同一道题不会重复创建。

Tika 本身已支持单选、多选、判断、填空和记忆卡题型；记忆教练上下文、记忆提示和卡片标签操作对这些题型都适用。

限制：一次最多 2 个动作；除 `create_question` 会向当前牌组加题外，动作只能操作题目上下文中的当前卡片；非法 JSON、未知动作、空提示、过长提示、选项少于 2 个或超过 8 个、选项重复、单题答案数量不合法等都会被忽略。动作协议由 [CardActionProtocol.kt](app/src/main/java/com/tika/app/ai/CardActionProtocol.kt) 校验，聊天记录会保存待应用/已应用状态。记忆提示按题目 ID 独立保存，重新导入同一道题不会丢失；删除牌组或清空数据时会一起清理。旧版数据文件缺少 `memoryNotes` 或 `cardActions` 字段时按空值读取。

## 联网搜索

设置 → AI 接口中的「联网搜索」默认开启，按以下顺序选择搜索方式：

1. **模型服务商原生搜索（优先）**：当前版本已接入所有提供原生联网能力的预置服务商：
   - **火山方舟**：Responses API 的 `web_search` 工具，使用「豆包搜索 Custom 版」并开启 `auth_info_level=1` 的权威等级过滤；原生请求设置 `store: false`。需要先在方舟控制台开通「豆包搜索 Custom 版」。
   - **OpenAI**：Responses API 的 `web_search` 工具，并请求返回搜索来源。
   - **Kimi**：Responses API 的 `web_search` 工具；当前支持 kimi-k3 系列（`kimi-k3.1-pro`、`kimi-k3.1-pro-highspeed`、`kimi-k3`）。
   - **阿里云百炼**：OpenAI 兼容 Responses API 的 `web_search` 工具；部分模型（如 Qwen-Max、qwen-long）不支持时会走兜底。
   - **DeepSeek**：Responses API 的联网工具；`deepseek-v4-pro` 使用 `web_search`，其他模型（如 `deepseek-flash`）使用 `deepseek_web_search`。
   - **智谱**：Chat Completions 的 `web_search` 工具，来源从响应顶层 `web_search` 读取。
   - 是否需要开通对应组件、是否按次计费以及模型支持范围，以各服务商控制台和官方文档为准。
2. **博查 Web Search 兜底**：以下情况会使用博查（需要填写「博查搜索 API Key」）：
   - 当前服务商没有已接入的原生适配器，例如硅基流动、自定义 / Ollama / 本地接口；
   - 原生搜索请求因当前模型不支持、接口地址不兼容、搜索组件未开通等原因返回 400 / 403 / 404 / 422。
   App 会调用博查 Web Search API 取回最多 5 条网页结果，并将其作为上下文发送给当前模型。回答下方显示「已联网搜索（原生）」或「已联网搜索（博查兜底）」以及可点击的来源链接。
3. 原生搜索和博查兜底都不可用时，不进行联网搜索，AI 页面会显示「联网搜索未生效」，按普通对话处理。

如果服务商在请求中返回类似 `403 Access denied for web search. Please go to the Volcano Ark Console to verify the activation status.` 的错误，说明**服务商账号侧没有开通联网搜索**（火山方舟需要到控制台确认「豆包搜索 Custom 版」的开通状态），不是 App 本地数据问题。当前版本会自动降级：配置了博查 API Key 时切换到博查兜底；未配置时改用普通对话回答，并在 AI 页面顶部显示联网搜索提示，不会再让整条回答失败。降级后同一进程内不会反复触发同一个原生搜索错误；修复控制台权限或关闭/重新打开「联网搜索」并保存设置后可以重试原生搜索。

原生搜索适配器位于 `app/src/main/java/com/tika/app/ai/NativeWebSearchAdapters.kt`，后续可以继续扩展。硅基流动和其他自定义接口目前没有接入原生联网，使用博查兜底。

当前使用火山方舟上的 DeepSeek 时，Base URL 填 `https://ark.cn-beijing.volces.com/api/v3`、模型填方舟的 DeepSeek 模型 ID（或 endpoint ID）；服务商可选「火山方舟（豆包）」，模型选「自定义模型 ID…」，也可以直接选「自定义」。App 会根据 Base URL 识别方舟并启用原生联网。

博查 API Key 在[博查 AI 开放平台](https://open.bocha.cn)创建；价格与免费额度以博查平台为准。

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

应用使用基于遗忘曲线的简化间隔重复调度（受 Anki 学习步与 SM-2 启发）：先用短间隔覆盖遗忘最初最快的阶段，再根据每张卡的实际反馈用 ease 因子动态拉长间隔，而不是照搬一张固定的「艾宾浩斯复习表」。

- 新题：「重来」→ 1 分钟；「困难」→ 5 分钟；「良好」→ 10 分钟学习步；「简单」→ 4 天。
- 学习步中的卡（新题或重来后再次出现）：再选「良好」→ 1 天，选「简单」→ 4 天；「重来」→ 1 分钟，「困难」→ 5 分钟。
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
├── ai/              OpenAI 兼容 Chat Completions、多家服务商原生联网适配、博查兜底搜索与能力路由
└── ui/              Compose 界面（首页、题库、复习、AI、设置）
app/src/test/        调度、解析、判题、统计与编码单元测试
sample-data/         示例 JSON / CSV
```

## 验证记录

以下验证在 2026-12-21 的本机环境完成：

| 检查 | 结果 |
| --- | --- |
| `.\gradlew.bat assembleDebug` | 成功，生成 `app/build/outputs/apk/debug/app-debug.apk`（约 10 MB） |
| `.\gradlew.bat testDebugUnitTest` | 87 个测试全部通过：题库解析 16、调度 13、判题 9、队列与统计 9、编码 4、HTTP 客户端 5、AI 服务商 4、搜索能力路由 4、Responses 5、智谱搜索 2、原生适配器 2、博查搜索 2、Go 题库数据 1、金融题库数据 1、记忆教练 2、卡片操作协议 6、对话会话存储 2 |
| 单元测试覆盖 | JSON / CSV 解析、GB18030 回退、选项列、重复题去重、判题、间隔调度、每日新题、连续天数、AI 请求/响应与错误解析、Responses 请求体与来源解析、智谱 web_search 请求与来源解析、博查搜索请求与来源解析、服务商原生适配器选择、搜索能力路由 |
| `.\gradlew.bat lintDebug` | 成功，0 个错误（剩余为依赖版本更新提示与 adaptive icon 目录提示） |
| APK 清单检查 | 包名 `com.tika.app`，版本 `1.0.1`，minSdk 26，targetSdk 35，应用名「题卡」 |
| 系统打开方式 | 已声明 JSON / CSV 的 `VIEW`、`SEND`、`SEND_MULTIPLE` 意图过滤器；微信等只传通用 MIME 时也可在本地文件选择器中列出 |

**未在真机或模拟器上执行 UI 自动化与端到端联调**：本次环境中没有可用真机，模拟器系统镜像下载速度过慢，最终未能启动模拟器。因此上述结果覆盖编译、JVM 单元测试、网络客户端逻辑和 Lint，但不代表所有界面交互都已在设备上点按验证。安装到手机后，建议先按「载入示例题库 → 开始复习 → 问 AI」走一遍。

**联网搜索未做真实接口联调**：本环境没有可用的火山方舟 / OpenAI / Kimi / 阿里云 / DeepSeek / 智谱 / 博查 API Key，只通过 Mock HTTP 服务验证了请求体、来源解析和错误处理。真机使用前请确认所选服务商及模型支持对应的原生搜索能力；火山方舟需要开通「豆包搜索 Custom 版」。原生搜索失败或模型不支持时，需要在设置中填写博查搜索 API Key 才能使用兜底搜索。

## 变更记录

### 未发布

- 新增联网搜索：优先使用模型服务商原生搜索，已接入火山方舟、OpenAI、Kimi、阿里云百炼、DeepSeek、智谱；原生不可用或模型不支持时使用博查 Web Search 兜底。
- 回答下方显示「已联网搜索（原生）」/「已联网搜索（博查兜底）」提示和可点击的参考来源列表；聊天记录会持久化来源和搜索方式。
- 设置页新增「联网搜索」开关，并支持博查搜索 API Key 作为原生搜索失败时的兜底。
- 原生联网搜索返回 403 / 400 / 404 / 422 时自动降级：有博查 Key 走博查，没有则改用普通对话回答，不再让整条 AI 回答失败。
- 复习调度补上学习步：新卡「重来」1 分钟、「困难」5 分钟、「良好」10 分钟，学习步内再次「良好」才毕业到 1 天。
- 新增 AI 记忆教练：支持记忆宫殿、故事链、首字口诀、关键词联想、数字编码、对比和费曼式复述，并引导闭卷回忆与延迟复习。
- AI 可通过确认按钮操作卡片：保存/复用记忆提示、追加标签，以及生成新的单选题或多选题加入当前牌组。
- AI 对话按题目隔离会话；每道题有独立历史，通用对话使用独立 `general` 会话，旧版全局聊天记录自动迁移。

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
- AI 对话目前非流式。普通对话走 OpenAI 兼容的 `/chat/completions`；原生联网主要走 Responses API（智谱走 Chat Completions 的 `web_search` 工具）。不同服务商、不同模型的联网搜索支持范围和计费方式不同，失败时会尝试博查兜底。硅基流动、自定义 / Ollama / 本地接口没有原生联网能力，只能使用博查兜底，需要自备博查 API Key。
- API Key 未额外加密；请使用受限 Key。
- 选择题最多 26 个选项。
