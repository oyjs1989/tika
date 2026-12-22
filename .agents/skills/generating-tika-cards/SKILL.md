---
name: generating-tika-cards
description: 用于题卡（Tika）的卡片生成与格式校验：当用户要求出题、生成或补充题库、把资料转成可导入的 JSON 或 CSV，或检查题卡文件格式时使用；覆盖单选、多选、判断、填空和记忆卡。
---

# 生成题卡（Tika）卡片

题卡 App 只从 JSON / CSV 文件导入题库。这个 skill 负责把知识写成可导入的卡片，并用仓库自带校验器检查。字段和答案解析见 [card-format.md](references/card-format.md)；写入前先读它，不要凭直觉使用 `id`、`correct` 等字段。

## 流程

1. **确定范围。** 从请求中取出：主题或资料、数量、牌组名、题型、语言。缺失项直接采用默认值并在开场说明，不反复追问：JSON、跟随用户语言、牌组名取主题、数量 10 题、每题带解析和 1–4 个标签；题型按内容需要选择。完成标准：知道要写什么主题、多少题、写到哪里。
2. **按知识形态选题型。** 用下面的表决定每道题的题型；同一主题需要混合题型时按内容分配，不硬凑。完成标准：每道题都有明确题型。
3. **写题。** 遵守下面的质量约束；同一事实只出一张卡。完成标准：每张卡满足自身题型和全部质量约束。
4. **写文件。** 默认写入 `sample-data/<topic-slug>.json`（与现有题库并列），用户指定路径时以用户为准。使用 UTF-8 JSON，顶层用题目数组，每张卡显式写 `deck`。目标文件已存在时先读后追加，保留原有内容，不要重写已有卡片。完成标准：文件已写入，且没有覆盖无关内容。
5. **校验。** 在仓库根目录运行：

   ```powershell
   node .agents/skills/generating-tika-cards/scripts/validate-cards.mjs <题库文件>
   ```

   出现 `[error]` 就修复并重跑；`[warn]` 尽量修，修不了在报告里说明。完成标准：输出 `PASS` 且退出码为 0。
6. **报告。** 给出文件路径、总题数、各题型数量、警告（如果有）。实际题数少于请求时说明原因。不要说已经导入 App；导入由用户在应用里完成。

## 题型选择

| 要考的内容 | 题型 | 规范写法 |
| --- | --- | --- |
| 概念、定义、工具选择、参数差异 | `single` | `question` + 4 个互斥 `options` + 一个字母 `answer` |
| 一组并列要点、清单、条件集合 | `multiple` | `options` + 至少 2 个正确字母，答案用数组 |
| 一个可判定的事实或常见误区 | `true_false` | `question` + 布尔 `answer`，不要 `options` |
| 术语、名称、数字、公式补全 | `fill` | 一个 `____`，`answer` 中用 `|` 列同义答案 |
| 解释、比较、步骤、场景应用 | `flashcard` | `front` 一个问题，`back` 简明答案 |

## 写题规则

- 一卡一考点；题干自足，不写“上图”“上述材料”这类没有随文内容的指代。
- 答案确定且唯一。事实不确定时查资料、删题或问用户，不编造。
- 单选：4 个选项（最少 2、最多 26，按导入格式）；干扰项和正确答案同类型、同粒度；不要“以上都对/都不对”，题干不暗示答案，正确项位置要分散。
- 多选：至少 2 个正确答案；同一道题的选项文本互不重复。
- 判断：陈述只含一个可判定事实；`answer` 写 `true` / `false`，不写 `"对"`。
- 填空：一题一个空；答案短而明确；同义答案用 `|` 相连（例如 `"网络层|网络"`）。填空答案不要放 `**` / `==` 重点标记。
- 记忆卡：正面只问一件事；背面 1–3 个要点，不要粘贴整段资料；用 `==重点==` 或 `**重点**` 标出关键词。
- 解析：每张卡都写 `explanation`，1–3 句，说明正确答案以及关键干扰项错在哪里；解析和记忆卡背面支持重点标记。
- 选项文本不要带 `A.`、`B.`、`(A)` 等前缀，App 会自己显示字母；`answer` 用字母（单选 `"A"`，多选 `["A","C"]`）。
- 标签写 1–4 个，牌组内保持一致；不要重复。
- 不生成换汤不换药的近似重复题。

## 格式速查

生成时只使用下面这些规范字段。完整规则（顶层结构、答案别名、CSV、重点标记、去重 ID）见 [card-format.md](references/card-format.md)。

- 单选 / 多选：`deck`、`type`、`question`、`options`、`answer`、`explanation`、`tags`
- 判断：`deck`、`type`、`question`、`answer`、`explanation`、`tags`
- 填空：`deck`、`type`、`question`、`answer`、`explanation`、`tags`
- 记忆卡：`deck`、`type`、`front`、`back`、`explanation`、`tags`

```json
[
  {"deck":"计算机基础","type":"single","question":"HTTP 状态码 404 表示什么？","options":["请求成功","重定向","客户端错误","服务端错误"],"answer":"C","explanation":"4xx 表示客户端错误，404 表示资源未找到。","tags":["HTTP","状态码"]},
  {"deck":"计算机基础","type":"multiple","question":"下列哪些是 HTTP 安全方法？","options":["GET","HEAD","POST","DELETE"],"answer":["A","B"],"explanation":"安全方法在语义上不改变服务器状态，GET、HEAD 属于安全方法。","tags":["HTTP"]},
  {"deck":"计算机基础","type":"true_false","question":"TCP 是面向连接的可靠传输协议。","answer":true,"explanation":"TCP 通过握手、确认和重传保证可靠传输。","tags":["TCP"]},
  {"deck":"计算机基础","type":"fill","question":"OSI 模型中负责路由选择的是 ____ 层。","answer":"网络层|网络","explanation":"网络层负责寻址和路由选择。","tags":["OSI"]},
  {"deck":"计算机基础","type":"flashcard","front":"进程与线程的核心区别是什么？","back":"进程是==资源分配==的基本单位，线程是==CPU 调度==的基本单位。","explanation":"可记为：进程管资源，线程管执行。","tags":["操作系统"]}
]
```

CSV 只在用户要求或适合表格批处理时使用。通用表头（同时兼容记忆卡）：

```csv
deck,type,question,options,answer,back,explanation,tags
计算机基础,single,"HTTP 状态码 404 表示什么？",请求成功|重定向|客户端错误|服务端错误,C,,4xx 表示客户端错误。,HTTP|状态码
```

记忆卡行把背面写在 `back` 列；纯记忆卡 CSV 也可使用 `front,back,tags` 表头。

## 与 App 内 AI 出题动作区分

这个 skill 生成的是**可导入文件**。App 对话里的 `tika-action` `create_question` 是另一套协议：字段是 `questionType`、`stem`、`correct`（从 0 开始的选项下标）等，只支持单选和多选，选项 2–8 个且必须唯一。用户明确要求生成应用内 AI 动作时，读 `app/src/main/java/com/tika/app/ai/CardActionProtocol.kt`，不要把两套结构混用。

## 常见错误

- 把 `correct` 当下标写入导入 JSON；导入格式用 `answer` 字母。
- 在 `options` 里写 `"A. ..."` 又在 `answer` 里写序号；选项写纯文本，答案写字母。
- 多选题只给 1 个正确答案，或单选题给多个。
- 记忆卡把内容写进 `answer` 却没有 `back`；生成时统一写 `back`。
- 在填空题答案和选项里加 `**` / `==`；这些标记只用于显示。
- 声称已把卡片导入 App；导入只能在应用里完成。
