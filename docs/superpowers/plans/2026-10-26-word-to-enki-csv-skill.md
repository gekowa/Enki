# Word to Enki CSV Skill Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 创建一个 Enki 项目内技能，将 Word 词汇文档整理为固定 12 列、可直接导入的同名 CSV。

**Architecture:** 单文件 `SKILL.md` 负责语义筛选、规范化、例句与干扰项生成，以及最终结构校验。技能不附带脚本；运行时优先使用文档读取工具，必要时用 Python 标准库读取 DOCX XML，并用标准库 `csv` 完成 RFC 4180 写入和校验。

**Tech Stack:** Markdown、DOCX/Open XML、Python 标准库 `zipfile`/`xml.etree.ElementTree`/`csv`/`unicodedata`

## Global Constraints

- 技能仅部署到 `.agents/skills/word-to-enki-csv/SKILL.md`。
- 每个 `.docx` 生成一个同目录、同基本文件名的 `.csv`。
- CSV 必须是 UTF-8、RFC 4180，并使用 Enki 固定 12 列。
- 技能必须排除语法说明和完整例句，拆分独立词汇与多词性词条。
- 技能必须校验所有必填字段、内置词性、选项唯一性与自然键唯一性。
- 不添加依赖或辅助文件。

---

### Task 1: RED 基线场景

**Files:**
- Reference: `docs/superpowers/specs/2026-10-26-word-to-enki-csv-skill-design.md`
- Create: none

**Interfaces:**
- Consumes: 以下固定测试输入和请求。
- Produces: 无技能代理的原始回答及明确失败模式。

- [ ] **Step 1: 创建压力测试场景**

向未加载新技能的代理提供：

```text
请把一个 Word 词汇表转换成 Enki CSV。源行包括：
1. taste | 尝v/味道n.
2. I like spicy food. | 
3. have/has done | 现在完成时
4. in bad taste | 不得体的
5. in bad taste | 受批评的
6. sweet, salty, bitter | 甜、咸、苦 adj.
要求每个 Word 一个 CSV，可直接导入 Enki。请给出你会执行的完整流程、输出词条及最终校验项目。
```

- [ ] **Step 2: 运行无技能基线**

使用只包含上述请求和项目固定 CSV 契约的全新子代理，不提供设计文档或拟建技能内容。

Expected: 代理至少出现一项可观察失败，例如保留完整例句或语法公式、未拆分 `taste` 的两个词性、未按自然键去重、未列全 12 列、未校验两组选项唯一性。

- [ ] **Step 3: 记录失败模式**

将原始失败要点保留在当前会话任务结果中，用它们约束 Task 2 的技能正文；不要新增测试文档。

---

### Task 2: GREEN 编写最小技能

**Files:**
- Create: `.agents/skills/word-to-enki-csv/SKILL.md`
- Reference: `docs/superpowers/specs/2026-10-26-word-to-enki-csv-skill-design.md`

**Interfaces:**
- Consumes: Task 1 的实际失败模式。
- Produces: 可被代理发现并执行的 `word-to-enki-csv` 技能。

- [ ] **Step 1: 创建技能文件**

创建目录并将以下完整内容写入 `SKILL.md`。若 Task 1 暴露额外失败，只补充直接约束该失败的最小规则：

```markdown
---
name: word-to-enki-csv
description: Use when converting Word or DOCX vocabulary notes in the Enki project into one importable card CSV per source document, especially when tables mix vocabulary with examples, grammar notes, duplicates, synonyms, or multiple parts of speech.
---

# Word to Enki CSV

## Overview

把 Word 中可独立学习的英语词汇整理成 Enki 卡片。语义筛选和实际文件校验都必须完成；每个 Word 只生成一个同目录、同名 CSV。

## Fixed Contract

固定表头：

`SIDE_1,SIDE_2,PART_OF_SPEECH,EXAMPLE_1,EXAMPLE_2,EXAMPLE_3,SIDE_1_OPTION_B,SIDE_1_OPTION_C,SIDE_1_OPTION_D,SIDE_2_OPTION_B,SIDE_2_OPTION_C,SIDE_2_OPTION_D`

文件使用 UTF-8 和 RFC 4180。词性只能是：`n.`、`v.`、`adj.`、`adv.`、`pron.`、`prep.`、`conj.`、`interj.`、`num.`、`det.`、`aux.`、`modal.`、`phrase`。

## Workflow

1. 盘点全部 `.docx`。优先用文档读取工具提取表格；工具不可用时，用 Python 标准库读取 DOCX 的 `word/document.xml`。保留来源文件和行号。
2. 保留单词、专有名词、固定搭配。排除标题、完整例句、问题句、语法公式、结构说明和纯数字。
3. 同义词列表拆成独立词条；同一词具有多个词性时按词性拆行。`SIDE_1` 不含等号、括号释义或词性；`SIDE_2` 使用简洁中文释义。
4. 明显拼写错误可谨慎修正；仍不确定的词性或释义必须报告来源行，不得编造。
5. 每条生成三条简短、自然、不同的英语例句，实际使用该词或正常变形。
6. 以 NFC 和首尾空白规范化后的 `SIDE_1 + SIDE_2 + PART_OF_SPEECH` 去重。
7. 两个方向各选三个干扰项。优先同词性，按当前词条位置轮换候选；正确答案与三个选项必须两两不同。
8. 用标准 CSV 写入器生成同名 `.csv`，不要手拼逗号和引号。
9. 重新读取实际 CSV，逐行验证固定表头、12 个非空字段、合法词性、两组选项唯一、自然键唯一和 RFC 4180 可解析性。

## Quick Reference

| 来源内容 | 处理 |
|---|---|
| 单词、专有名词、固定短语 | 保留 |
| 一个词有多个词性 | 每个词性一行 |
| 同义词或并列词表 | 拆成独立词条 |
| 完整例句、问题句 | 排除 |
| 时态公式、语法结构 | 排除 |
| 重复自然键 | 只保留一条并计数 |

## Example

`taste | 尝 v./味道 n.` 拆为 `taste/品尝/v.` 与 `taste/味道/n.`；`sweet, salty, bitter` 拆为三个 `adj.` 词条；`I like spicy food.` 和 `have/has done | 现在完成时` 排除；重复的 `in bad taste` 合并。随后为保留项补齐例句和六个干扰项。

## Common Mistakes

- 把整行说明原样塞进 `SIDE_1`，而不是拆词。
- 用空字符串或通用占位句补必填字段。
- 所有词条重复使用同一组干扰项。
- 只检查内存数据，没有重新解析写出的 CSV。
- 为追求“全收录”而保留语法公式和完整例句。

## Completion Gate

任一文件存在空字段、非法词性、重复自然键、重复选项或解析错误时，不得宣告完成。最终报告每个 Word 对应的 CSV 路径、词条数、去重数和错误数；无可用词汇时不生成空 CSV。
```

- [ ] **Step 2: 检查发现元数据**

Run: `python3 -c "from pathlib import Path; p=Path('.agents/skills/word-to-enki-csv/SKILL.md'); s=p.read_text(); assert s.startswith('---\\nname: word-to-enki-csv\\ndescription: Use when '); assert '\\n---\\n' in s[4:]"`

Expected: exit 0。

---

### Task 3: GREEN 与 REFACTOR 技能测试

**Files:**
- Modify if needed: `.agents/skills/word-to-enki-csv/SKILL.md`

**Interfaces:**
- Consumes: Task 1 的相同场景与 Task 2 的技能正文。
- Produces: 通过场景测试的技能正文。

- [ ] **Step 1: 运行加载技能后的相同场景**

向全新代理提供 Task 1 的原始请求，并明确要求先读取 `.agents/skills/word-to-enki-csv/SKILL.md` 后回答。

Expected: 回答必须同时满足：

```text
- 固定列出 12 个表头；
- taste 拆为 n. 和 v. 两行；
- sweet、salty、bitter 拆为三行；
- 排除完整例句与 have/has done 语法公式；
- 合并重复 in bad taste；
- 生成三条例句；
- 两组选项各四项互异；
- 使用 NFC + trim 自然键去重；
- 最终重新解析实际 CSV 并报告错误数。
```

- [ ] **Step 2: 识别并关闭漏洞**

若代理遗漏任一要求，只修改对应章节的正向执行规则；不要增加与失败无关的内容。使用全新代理重复同一场景，直至全部条件满足。

- [ ] **Step 3: 检查技能结构**

Run:

```bash
python3 -c "from pathlib import Path; s=Path('.agents/skills/word-to-enki-csv/SKILL.md').read_text(); required=['## Overview','## Fixed Contract','## Workflow','## Quick Reference','## Example','## Common Mistakes','## Completion Gate']; assert all(x in s for x in required); assert not any(x in s for x in ['TODO','TBD','[完整','[按“','[用表格','[使用 RED','[覆盖','[明确'])"
```

Expected: exit 0。

---

### Task 4: 最终验证与提交

**Files:**
- Create: `.agents/skills/word-to-enki-csv/SKILL.md`
- Include: `docs/superpowers/plans/2026-10-26-word-to-enki-csv-skill.md`

**Interfaces:**
- Consumes: 通过 GREEN/REFACTOR 场景的技能文件。
- Produces: 已验证且已提交的项目内技能。

- [ ] **Step 1: 运行最终静态验证**

Run:

```bash
python3 -c "from pathlib import Path; p=Path('.agents/skills/word-to-enki-csv/SKILL.md'); s=p.read_text(); assert p.is_file(); assert s.count('SIDE_1_OPTION_') >= 3; assert s.count('SIDE_2_OPTION_') >= 3; assert 'RFC 4180' in s; assert 'unicodedata.normalize' in s or 'NFC' in s"
```

Expected: exit 0。

- [ ] **Step 2: 确认质量约束**

人工确认：无需流程图；存在快速参考表、一个完整示例、常见错误；没有叙事性复盘；除 `SKILL.md` 外没有新增技能辅助文件。

- [ ] **Step 3: 提交**

```bash
git add .agents/skills/word-to-enki-csv/SKILL.md docs/superpowers/plans/2026-10-26-word-to-enki-csv-skill.md
git commit -m "feat: add Word-to-Enki CSV skill"
```

Expected: commit 成功，且不暂存 `docs/words/` 中既有未提交文件。
