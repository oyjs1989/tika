# 设计走查清单（Stage 1 用）

每条发现必须记录：证据位置（文件:行号 或 截图）+ 违反的定律/启发式 + 修复建议 + 严重度（P0 用户任务受阻 / P1 显著摩擦 / P2 打磨项）。

## 1a 样式 token 走查

### 提取（全量，不抽查）
对项目代码用正则全量提取并统计分布：
- 颜色：硬编码色值（如 `Color(0x...)`、`#[0-9A-F]{6}`）与语义色引用（`colorScheme.*` / `MaterialTheme` / CSS 变量）的比例
- 字号：所有 sp/px/pt 值分布；screens/页面层硬编码 fontSize 计数
- 间距：所有 dp/px 值分布；对 4/8pt 网格的偏离值清单（如 5/9/11/13/15）
- 圆角、阴影、动效时长、触控目标（`heightIn(min=)`、`sizeIn`、CSS `min-height` 等显式声明计数）

Python 提取骨架（Compose 项目示例，其他平台替换正则即可）：
```python
import re, glob, collections
sp = collections.Counter(); dp = collections.Counter(); colors = collections.Counter()
for f in glob.glob('**/ui/**/*.kt', recursive=True):
    src = open(f, encoding='utf-8').read()
    for m in re.findall(r'(\d+)\.sp', src): sp[int(m)] += 1
    for m in re.findall(r'(\d+)\.dp', src): dp[int(m)] += 1
    for m in re.findall(r'Color\(0x[0-9A-Fa-f]{8}\)', src): colors[m] += 1
print(sorted(sp.items()), sorted(dp.items()), colors.most_common())
```

### WCAG 对比度定量（不许目测）
```python
def lum(h):
    r,g,b=[int(h[i:i+2],16)/255 for i in (0,2,4)]
    f=lambda c: c/12.92 if c<=0.03928 else ((c+0.055)/1.055)**2.4
    return 0.2126*f(r)+0.7152*f(g)+0.0722*f(b)
def ratio(a,b):
    la,lb=sorted([lum(a),lum(b)],reverse=True); return (la+0.05)/(lb+0.05)
```
标准：正文 ≥4.5:1，大字（≥18pt 或 14pt 加粗）≥3:1。明暗主题各测一遍；强调色若只作装饰（alpha 叠加）不算文字违规，但要标注"仅大字/装饰"。

### 纪律检查
- [ ] screens/页面层硬编码颜色 = 0（装饰色也走 theme 常量）
- [ ] 硬编码 fontSize = 0（走排版阶梯）
- [ ] 圆角走 Shapes/变量，无魔法数
- [ ] 明暗主题完整覆盖
- [ ] 字号层级 ≤3 档规则（字号/字重/灰度）
- [ ] 主色 + 强调色 ≤2+2

## 1b IxD 走查（逐屏）

### 反馈层
- [ ] 关键操作有动效（150~300ms）；**Peak-End 时刻**（完成/揭晓瞬间）有仪式感——瞬变即缺口
- [ ] 触觉反馈：翻面/成功/评分类操作有 haptic 映射（平台规范）
- [ ] 三态齐全：空态（含下一步指引）、加载态、错误态（含恢复动作）
- [ ] 长时操作有进度与可取消

### 容错层
- [ ] 破坏性操作（删除/重置/清空）有确认，后果文案具体（说清删什么、留什么、能否恢复）
- [ ] 不可逆操作有 undo 或等价恢复路径；无法 undo 的操作预览后果
- [ ] 错误信息说"发生了什么+怎么办"，不暴露技术细节

### 流程层
- [ ] 中断恢复：长流程可暂停且位置保留（Zeigarnik/Goal-Gradient）
- [ ] 主路径步数收敛；选项收敛（Hick）；高频操作近手+大热区（Fitts，≥48dp/7~9mm）
- [ ] 语义一致性（Norman 映射）：图标=文案=行为三者一致；返回/暂停/关闭不混用
- [ ] 每屏一个视觉重点；次要信息退后（Selective Attention）
- [ ] 术语符合用户心智，专业参数默认可用、说明可展开（Mental Model/Jakob）
- [ ] 信息分块 ≤7±2（Miller）；每页自解释不依赖说明书（Paradox of Active User）

### 定律速查（12 条高频）
| 定律 | 一句话 | 走查动作 |
|------|--------|---------|
| Jakob | 用户偏好熟悉模式 | 新交互是否必要 |
| Hick | 选项越多越慢 | 菜单/表单减法 |
| Fitts | 目标大而近才快 | 触控目标实测 |
| Miller | 工作记忆 7±2 | 每屏分块 |
| Peak-End | 记峰值与结尾 | 完成时刻设计 |
| Doherty | <400ms 生产力飙升 | 关键路径实测 |
| Goal-Gradient | 越近越有动力 | 进度可见+临近提示 |
| Zeigarnik | 未完成记得牢 | 断点续做 |
| Von Restorff | 相似中不同被记住 | 对比是层级的杠杆 |
| Prägnanz | 人脑取最简解读 | 去视觉噪声 |
| Selective Attention | 注意只给相关 | 删无关元素 |
| Tesler | 复杂度守恒 | 复杂搬到系统侧 |

### 数据走查
- [ ] 埋点覆盖关键路径；无埋点列为 Stage 6 缺口
- [ ] 日志/客服/商店评论中的高频抱怨与代码发现互证
