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

文件使用 UTF-8 和 RFC 4180。词性只能是：`n.`、`v.`、`adj.`、`adv.`、`pron.`、`prep.`、`conj.`、`interj.`、`num.`、`det.`、`aux.`、`modal.`。

## 字段解释

SIDE_1 通常是英文单词或短语
SIDE_2 通常是中文释义
PART_OF_SPEECH 词性
EXAMPLE_1,EXAMPLE_2,EXAMPLE_3 3个例句
SIDE_1_OPTION_B,SIDE_1_OPTION_C,SIDE_1_OPTION_D 中译英的3个干扰选项
SIDE_2_OPTION_B,SIDE_2_OPTION_C,SIDE_2_OPTION_D 英译中的3个干扰选项

## Workflow

1. 盘点全部 `.docx`。优先用文档读取工具提取表格；工具不可用时，用 Python 标准库读取 DOCX 的 `word/document.xml`。保留来源文件和行号。
2. 保留单词、专有名词、固定搭配。排除标题、完整例句、问题句、语法公式、结构说明和纯数字。
3. 同义词列表拆成独立词条；同一词具有多个词性时按词性拆行。`SIDE_1` 不含等号、括号释义或词性；`SIDE_2` 使用简洁中文释义。
4. 明显拼写或释义错误可谨慎修正。同一 `SIDE_1` 出现冲突释义时先做语义一致性检查：错误明显则规范化，仍不确定则报告来源行并排除，绝不编造。
5. 每条生成三条简短、自然、不同的英语例句，实际使用该词或正常变形。
6. 以 NFC 和首尾空白规范化后的 `SIDE_1 + SIDE_2 + PART_OF_SPEECH` 去重。不要只按 `SIDE_1` 合并不同词性或不同释义。
7. 两个方向各选三个干扰项。候选只能来自当前文件的最终词条：优先同词性，不足时再用其他词性，并按当前词条位置轮换；正确答案与三个选项必须两两不同。候选不足四个不同值时报告错误，不得临时发明词条。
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

`taste | 尝 v./味道 n.` 拆为 `taste/品尝/v.` 与 `taste/味道/n.`；`sweet, salty, bitter` 拆为三个 `adj.` 词条；`I like spicy food.` 和 `have/has done | 现在完成时` 排除。`in bad taste | 受批评的` 与短语含义冲突：若可明确规范为“不得体的”，再按自然键与正确词条去重；否则报告并排除。随后只从最终词条中选取干扰项。

## Common Mistakes

| 错误 | 正确动作 |
|---|---|
| 猜成两列表头 | 始终使用固定 12 列 |
| 多词性仍放一行 | 按词性拆行 |
| 只按英文合并 | 按完整自然键去重 |
| 用空值或通用占位句补列 | 生成真实释义与自然例句 |
| 所有词条使用同一组干扰项 | 按位置轮换且保证四项互异 |
| 从来源外发明干扰项 | 只从当前文件最终词条中选择 |
| 只检查内存数据 | 重新解析写出的 CSV |
| 为“全收录”保留语法公式 | 排除并计入处理统计 |

## Completion Gate

出现空字段、非法词性、重复自然键、重复选项、解析错误或未处理的不确定来源行时，立即停止完成声明并修正或报告。最终报告每个 Word 对应的 CSV 路径、词条数、去重数和错误数；无可用词汇时不生成空 CSV。
