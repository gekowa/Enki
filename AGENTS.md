# Enki 仓库协作指南

本指南适用于整个仓库。安装、首次学习和面向用户的 CSV 说明见 [README.md](README.md)。判断现有行为时先看源码和对应测试；`docs/superpowers/` 中的设计与计划用于理解变更背景，不代表功能已经上线。

## 按任务找入口

项目只有一个 Android 应用模块 `:app`。以下包名均相对于 [`com.enki.app`](app/src/main/java/com/enki/app/)：

| 改动 | 先看哪里 |
| --- | --- |
| 页面、导航、学习交互 | `ui/<页面>/` 的 Fragment 与 ViewModel；布局、文案和导航图在 `app/src/main/res/`。沿用 XML Views + View Binding。 |
| 新增应用级依赖 | `AppContainer.kt` 负责组装 Repository、数据库、时钟和调度器；ViewModel 的构造入口在 `ui/common/EnkiViewModelFactory.kt`。 |
| 每日选卡、题序、选项、评分 | `study/` 放规则，`scheduler/` 放 FSRS 算法；`data/StudyRepository.kt` 负责会话快照、答题事务与结算。 |
| 导入、词库更新 | `importing/` 负责 HTTP 接收、大小限制和整份 CSV 校验；`data/WordRepository.kt` 负责事务写入。仅做 Word 笔记转词库时，使用仓库的 [word-to-enki-csv 技能](.agents/skills/word-to-enki-csv/SKILL.md)，不要修改导入器来迁就单份材料。 |
| 存储、设置、构建 | Room 实体和 DAO 在 `data/db/`，导出的 schema 在 `app/schemas/`；每日目标与星级阈值由 `settings/SettingsRepository.kt` 存入 SharedPreferences。依赖版本改 `gradle/libs.versions.toml`，Android 配置改 `app/build.gradle.kts`。 |

## 修改时须保留的行为

- **词库身份与进度。** `naturalWordKey` 对两侧文本和词性分别 trim、做 NFC 规范化，保留大小写。新词建双向卡；相同键重导只更新内容，不重建卡、不重置调度。文件内重复键应报错，不是「最后一行覆盖」。
- **会话可恢复。** 首页预览不创建会话；实际开始时才选卡并冻结顺序、题面、例句和选项。能错开就错开同词的正反向卡，不能错开也不丢卡。恢复会话读取已有快照，不从最新词库重新出题。
- **答题只结算一次。** 普通词的两组选项不限定先后，`phrase` 不要求词性。保持选项原始大小写。一次提交在同一事务内更新卡片、记录复习并完成题项；重复提交不得再次调度或计分。每日计划按首次作答结算并保存当时阈值，加练只更新复习记录和调度，不改历史成绩。
- **局域网接收不是后台服务。** 只由导入页的「开始接收」触发；API 37+ 在此时申请局域网权限。保留 `ImportFragment.onStop()` 关闭监听、清除常亮标志的行为。修改上传路径时保留实际读取字节数限制、先校验后写库和临时文件清理。
- **墨水屏交互。** 状态不能仅靠颜色区分；使用文字、符号或黑白反转，避免动画与频繁刷新。界面返回键与系统返回键应有相同的学习退出确认行为。

## 按改动选择验证

在仓库根目录使用 Gradle Wrapper。优先运行能覆盖变更的测试；跨层改动再扩大范围。

```sh
# 示例：改动 CSV 校验时，仅跑解析器测试
./gradlew :app:testDebugUnitTest --tests 'com.enki.app.importing.CsvWordParserTest'

# 示例：改动持久化或恢复时，在已连接设备上验证完整学习流程
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.EnkiEndToEndTest
```

本地测试位于 [`app/src/test/`](app/src/test/)，覆盖调度、规则、Repository 和 Robolectric 页面行为；FSRS 的对照数据在 `app/src/test/resources/`。设备测试位于 [`app/src/androidTest/`](app/src/androidTest/)，包含端到端流程与墨水屏学习布局检查。Room 结构变化需评估已有数据库的迁移，并同步版本化 schema，不用清库绕过兼容性问题。

涉及真实屏幕、跨设备网络或休眠的结果按[真机清单](docs/manual-test-checklist.md)记录设备、系统、日期与证据；未执行就保留「未执行」，不要用模拟器或单元测试代填。
