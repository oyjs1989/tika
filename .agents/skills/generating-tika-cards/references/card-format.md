# 题卡（Tika）卡片格式参考

本文件对应 `app/src/main/java/com/tika/app/parser/QuestionParser.kt` 与 `README.md` 的「题库格式」章节。应用导入器接受别名和类型推断，但**生成时统一使用规范字段**，不要依赖别名或推断。校验脚本按同一规则检查，并额外给出质量提示。

## JSON

### 顶层结构

应用接受四种顶层写法：

- 题目数组：`[ { ... }, { ... } ]`（本 skill 默认使用）
- `{ "questions": [ ... ] }`；`cards`、`items` 也可代替 `questions`
- 牌组对象：`{ "decks": [ { "name": "牌组名", "questions": [ ... ] } ] }`；牌组名也可写 `deck` 或 `title`，题目数组也可写 `cards` 或 `items`
- 单个题目对象：`{ "question": "...", "answer": "..." }`

嵌套在 `decks` 下时，题目如果没有自己的 `deck`，就使用外层牌组名；题目自带 `deck` 时，以题目字段为准。生成时更推荐顶层数组 + 每张卡显式 `deck`，避免混淆。

### 字段

| 字段 | 适用 | 必需 | 说明 |
| --- | --- | --- | --- |
| `deck` | 全部 | 否 | 牌组名。省略时用 JSON 文件名（不含扩展名）；建议总是显式写出。 |
| `type` | 全部 | 否 | `single`、`multiple`、`true_false`、`fill`、`flashcard`。省略时会推断；建议总是显式写出。 |
| `question` | 单选 / 多选 / 判断 / 填空 | 是 | 题干。也接受 `stem`、`front`、`text`、`title`，生成时只用 `question`。 |
| `front` | 记忆卡 | 是 | 记忆卡正面。也可以写 `question` 或 `stem`。 |
| `options` | 单选 / 多选 | 是 | 字符串数组。也可以写成 `{ "A": "...", "B": "..." }` 对象，或 `optionA`…`optionH` 字段；生成时统一用数组。选项文本不要带 `A.`、`(A)` 等前缀。 |
| `answer` | 单选 / 多选 / 判断 / 填空 | 是 | 答案，写法见下节。也接受 `answers`、`correct`，但不要用 `correct` 命名导入答案。 |
| `back` | 记忆卡（填空可回退） | 是（记忆卡） | 记忆卡背面。也接受 `answerText`、`backText`。生成记忆卡时统一用 `back`。 |
| `explanation` | 全部 | 否 | 解析，支持重点标记。也接受 `analysis`、`rationale`；生成时用 `explanation`。 |
| `tags` | 全部 | 否 | 字符串数组，或按 `|`、`｜`、`,`、`，`、`；`、`;` 分隔的字符串。开头的 `#` 和多出的空白会被去掉，重复标签会去重。生成时用数组。 |

不要写 `id`：应用根据题目内容自动生成稳定 ID，额外的 `id` 字段会被忽略。

### 各题型的规范写法

**单选**：`options` 至少 2 个、最多 26 个；`answer` 只能对应一个选项。

```json
{
  "deck": "计算机网络",
  "type": "single",
  "question": "HTTP 状态码 404 表示什么？",
  "options": ["请求成功", "重定向", "客户端错误", "服务端错误"],
  "answer": "C",
  "explanation": "4xx 表示客户端错误，404 表示资源未找到。",
  "tags": ["HTTP", "状态码"]
}
```

**多选**：`answer` 对应至少两个正确选项。多选题建议用数组写字母，位置和顺序不影响判题。

```json
{
  "deck": "计算机网络",
  "type": "multiple",
  "question": "下列哪些是 HTTP 安全方法？",
  "options": ["GET", "HEAD", "POST", "DELETE"],
  "answer": ["A", "B"],
  "explanation": "安全方法在语义上不改变服务器状态，GET、HEAD 属于安全方法。",
  "tags": ["HTTP"]
}
```

**判断**：`answer` 写布尔值；不需要 `options`，App 固定显示「正确 / 错误」。

```json
{
  "deck": "计算机网络",
  "type": "true_false",
  "question": "TCP 是面向连接的可靠传输协议。",
  "answer": true,
  "explanation": "TCP 通过握手、确认和重传保证可靠传输。",
  "tags": ["TCP"]
}
```

**填空**：题干中用 `____` 表示空；`answer` 是字符串，多个可接受答案用 `|` 分隔。判题时忽略大小写、首尾空白和连续空白。

```json
{
  "deck": "计算机网络",
  "type": "fill",
  "question": "OSI 模型中负责路由选择的是 ____ 层。",
  "answer": "网络层|网络",
  "explanation": "网络层负责寻址和路由选择。",
  "tags": ["OSI"]
}
```

**记忆卡**：`front` 是正面，`back` 是背面；不需要 `options` 或 `answer`。

```json
{
  "deck": "操作系统",
  "type": "flashcard",
  "front": "进程与线程的核心区别是什么？",
  "back": "进程是==资源分配==的基本单位，线程是==CPU 调度==的基本单位。",
  "explanation": "可记为：进程管资源，线程管执行。",
  "tags": ["操作系统"]
}
```

### 答案写法

| 题型 | 规范写法 | 导入器还接受的写法 | 判题 / 导入行为 |
| --- | --- | --- | --- |
| 单选 | 字母字符串，如 `"A"` | 选项原文；数字 | 必须恰好对应 1 个选项；选项前的 `A.`、`(A)` 等标号会被忽略 |
| 多选 | 字母数组，如 `["A","C"]` | `"A|C"`、`"AC"`、选项原文数组、数字数组 | 答案解析后**至少要有 2 个正确选项**（本 skill 约定）；同一个选项重复写只算一次 |
| 判断 | `true` / `false` | `"对"` / `"错"`、`"正确"` / `"错误"`、`"是"` / `"否"`、`"yes"` / `"no"`、`"✓"` / `"×"`、`1` / `0`、`"A"` / `"B"`（A=正确，B=错误） | App 统一显示「正确 / 错误」；生成时用布尔值 |
| 填空 | 字符串，如 `"网络层|网络"` | `back` 可回退为答案 | 判题只按 `|` 和 `｜` 拆同义答案；不会按逗号拆 |
| 记忆卡 | `back` | `answer`、`backText`、`answerText` | 翻面后用户自评，没有客观对错 |

选择题的答案标记字母按 `options` 顺序分配：第 1 个是 A，第 2 个是 B，依此类推。选项最多 26 个，所以最多到 Z。**生成时选项文本不要写标号前缀**；虽然导入器会尝试去掉 `A.`、`(A)`、`A ` 之类前缀，但不要依赖它。

选择题答案接受的分隔符包括 `|`、`｜`、`,`、`，`、`;`、`；`、`、` 和空白；标签只按 `|`、`｜`、`,`、`，`、`;`、`；` 拆分；填空的同义答案只按 `|` 与 `｜` 拆分。

### 题型推断（仅为了兼容旧文件）

`type` 省略时，应用按以下顺序推断。生成时请显式写 `type`，不要依赖推断：

1. 答案是 JSON 布尔值 → `true_false`
2. 有 `options` / `choices` → 答案看起来是多选（多字母、用分隔符拆开、或答案数组长度大于 1）则 `multiple`，否则 `single`
3. 有 `front`，或没有答案但有 `back` → `flashcard`
4. 否则 → `fill`

`type` 可用的别名（导入器接受，生成时不要使用）：`single_choice`、`choice`、`radio`、`单选`、`单选题`；`multiple_choice`、`multi`、`checkbox`、`多选`、`多选题`；`truefalse`、`judge`、`judgment`、`tf`、`boolean`、`判断`、`判断题`；`fill_blank`、`blank`、`cloze`、`填空`、`填空题`；`basic`、`card`、`qa`、`记忆卡`、`问答`、`背诵`。

### 重点标记

- `**重点**`、`<b>重点</b>`、`<strong>重点</strong>`：加粗。
- `==重点==`、`<mark>重点</mark>`：高亮（同时加粗）。
- 可嵌套，例如 `**==重点==**`；未配对的标记会按普通文字显示。
- 要显示字面的 `*`、`=`、`<`，用 `\*`、`\=`、`\<` 转义；反斜杠本身可写 `\\`。
- **只在记忆卡背面和 `explanation` 中渲染**。在选项、填空题答案、记忆卡正面中写这些标记，要么会原样显示，要么会影响判题，因此不要在那些位置使用。

### 题目身份与重复

应用用以下信息生成稳定 ID：

```
牌组 + 题型 + 题干 + 选项列表（按顺序） + 答案
```

题干和选项中的连续空白会归一化；填空和记忆卡的答案会去掉首尾空白并忽略大小写；`explanation` 和 `tags` **不参与** ID。ID 是 SHA-256 的前 12 个字节（24 位十六进制），由应用生成，不需要写入文件。

结果：

- 同一文件内 ID 相同的题目会被跳过，并记为重复错误。
- 再次导入相同 ID 的题目不会产生副本：解析或标签变化时更新内容，已有复习进度保留。
- 改题干、选项、答案、题型或牌组都会产生新题；只改解析或标签不会。
- 不要通过改解析、标签或把同一事实换一种说法来“生成”新卡；那会产生近似重复题。

### 导入限制

- 单个文件最大 20 MB；只支持 JSON 和 CSV。
- 格式不正确的题目会被跳过并列出错误；如果整个文件没有一道有效题，导入失败。
- 支持的题型只有 `single`、`multiple`、`true_false`、`fill`、`flashcard`。不支持 `.apkg`、`.xlsx` 和图片题。
- 应用只读取 JSON / CSV 文件；生成文件不等于已导入 App，用户仍需在应用里导入。

## CSV

通用表头（同时兼容记忆卡；只含客观题时可省略 `back`）：

```csv
deck,type,question,options,answer,back,explanation,tags
```

表头大小写不敏感；空格、下划线和连字符会被忽略。支持：

- 题目列：`question`、`stem`、`front`、`题目`、`问题`、`题干`（`front` / `正面` 使该表头按记忆卡正面处理）
- 答案列：`answer`、`answers`、`correct`、`答案`、`正确答案`，或 `back` / `背面`
- 牌组列：`deck`、`牌组`、`分组`、`分类`、`题库`
- 题型列：`type`、`题型`、`类型`
- 选项列：`options` / `option` / `choices` / `选项`，或展开成 `optionA`…`optionH`（也支持 `选项A`…、`A选项`、`A`）
- 解析列：`explanation`、`analysis`、`rationale`、`解析`、`说明`
- 标签列：`tags`、`tag`、`标签`

表头至少要有一个题目列，以及 `answer`（或 `correct`）或 `back`。每行必须写题目和答案；CSV 里的 `front` / `back` 适合记忆卡，但混合题型时建议仍用 `question` + `back`。

CSV 细则：

- `options` 列里多个选项用 `|` 或 `｜` 分隔；选项文本本身含 `|` 时改用 `optionA`…`optionH` 列。
- 多选答案用 `|` 或 `｜` 分隔字母，如 `A|C`；单选写 `C`；判断写 `TRUE` / `FALSE`；填空同义答案写 `新题|新卡|新卡片`。
- `optionA`…`optionH` 必须从 A 开始连续；中间不能有空列或空值。
- 支持标准 CSV 引号转义和字段内换行；含逗号、引号或换行的文本要加引号，字段内的 `"` 写成 `""`。
- 自动识别逗号、Tab、分号分隔；编码支持 UTF-8（含 BOM）、UTF-16 LE/BE（带 BOM）和 GB18030。
- 没有 `type` 列时，应用会按选项和答案推断题型；生成时请显式写 `type`，避免把填空或判断题推断错。

示例（符合规范，可直接保存为 UTF-8 CSV）：

```csv
deck,type,question,options,answer,back,explanation,tags
计算机基础,single,"HTTP 状态码 404 表示什么？",请求成功|重定向|客户端错误|服务端错误,C,,4xx 表示客户端错误。,HTTP|状态码
计算机基础,multiple,"下列哪些是 HTTP 安全方法？",GET|HEAD|POST|DELETE,A|B,,安全方法在语义上不改变服务器状态。,HTTP
计算机基础,true_false,TCP 是面向连接的可靠传输协议。,,TRUE,,TCP 通过握手、确认和重传保证可靠传输。,TCP
计算机基础,fill,OSI 模型中负责路由选择的是 ____ 层。,,"网络层|网络",,网络层负责寻址和路由选择。,OSI
操作系统,flashcard,进程与线程的核心区别是什么？,,,进程是资源分配的基本单位，线程是 CPU 调度的基本单位。,可记为：进程管资源，线程管执行。,操作系统
```

注意：记忆卡行可以通过 `front` / `back` 列写，也可以在 `question` 列写正面、`back` 列写背面；**只有 `answer` 列而没有 `back` 列时**，也能用 `answer` 作为记忆卡背面（导入器会回退），但生成时统一用 `back`。

## 与 App 内 AI 出题动作的区别

导入文件格式和 App 对话里的 `tika-action` 是两套结构：

- 导入 JSON / CSV：答案字段是 `answer`（选择题用字母或选项原文），没有 `correct` 下标。
- App 内动作：`create_question` 使用 `questionType`、`stem`、`options`、`correct`（从 0 开始的选项下标数组）、`explanation`、`tags`；只支持 `single` / `multiple`，选项 2–8 个且必须互不重复，`single` 恰好 1 个正确下标，`multiple` 至少 2 个。动作块还有动作数量、字段长度等限制，见 `app/src/main/java/com/tika/app/ai/CardActionProtocol.kt`。

不要把导入格式的 `answer` 写进 `tika-action`，也不要把 `correct` 下标写进导入 JSON。本 skill 的校验器只检查可导入文件。

## 校验器

```powershell
node .agents/skills/generating-tika-cards/scripts/validate-cards.mjs <文件> [<文件> ...]
```

- 以退出码 0 结束且输出 `PASS` 表示没有错误；有 `[error]` 时退出码为 1。
- `[warn]` 不影响导入，但提示质量问题（如缺少解析、选项重复、题型是推断出来的、多选只有 1 个正确答案）。
- 校验器使用标准 JSON 解析（比 Android 导入器的宽松解析更严格），并支持 UTF-8 / UTF-16 / GB18030 解码；生成时请写标准 UTF-8 JSON / CSV，不要依赖单引号、尾随逗号等非标准写法。
- 校验器按 `QuestionParser.kt` 的导入规则检查 JSON / CSV；有疑问时以应用解析器源码为准。其他字段和质量规则仍以本 skill 的 `SKILL.md` 为准。
