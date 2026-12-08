# Study UI and Session Order Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为所有非首页提供可见返回入口，并修正 Session 卡片顺序、选项大小写、分组、双向选择及 Phrase 作答与评分。

**Architecture:** 在 `MainActivity` 提供共享返回栏，点击仍走 Android 返回分发。新 Session 在快照写入前通过纯 Kotlin 排序器重排；学习页继续由 `StudyViewModel` 管理选择状态，Phrase 是否考词性显式进入作答与评分模型。

**Tech Stack:** Kotlin、Android Views/ViewBinding、Navigation Component、Room、JUnit4、Truth、Robolectric、AndroidX Espresso。

**Spec:** `docs/superpowers/specs/2026-12-08-study-ui-and-session-order-design.md`

## Global Constraints

- 不重排已经存在的进行中 Session；只处理新建或重新生成快照的 Session。
- 保持每日选卡规则、冻结选项及进程恢复行为不变。
- 普通词条第二项选择后自动提交，不增加提交按钮；Phrase 选择释义后直接提交。
- 学习页 UI 返回必须复用现有退出确认框。
- 若 Session 只有同一词条的正反两张卡，保持确定顺序，不制造无法满足的“不相邻”保证。
- 新测试使用确定性内存数据；真机未执行的项目只能记录为“未执行”。

## Review Focus

- **只有同一词条两张卡：** 无法隔开时不得丢卡、死循环或随机换序；Task 2 的 `singleWordPairKeepsDeterministicOrder` 覆盖。
- **先选释义后修改再提交：** 第一次选择不得提前评分，第二次选择只能提交一次；Task 4 的双顺序及重复点击测试覆盖。
- **Phrase 的 UNKNOWN、正确和错误释义：** UNKNOWN 仍直接判 AGAIN，其他自评只看释义且词性结果必须为 `null`；Task 5 的评分与 ViewModel 测试覆盖。
- **既有 Session 恢复：** 新排序不得改写旧快照或冻结选项；Task 2 保留并运行 `processRecreationReloadsSameItemAndFrozenOptions`，Task 5 保留恢复测试。
- **所有非首页及学习确认：** 返回按钮不能只处理普通 `popBackStack`；Task 1 验证 destination 可见性和返回分发，Task 5 的最终 UI 测试验证学习页弹框。

---

### Task 1: Activity 级共享返回导航

**Files:**
- Modify: `app/src/main/java/com/enki/app/MainActivity.kt`
- Modify: `app/src/main/res/layout/activity_main.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/enki/app/MainActivityTest.kt`

**Interfaces:**
- Produces: `R.id.main_back`；点击调用 `MainActivity.onBackPressedDispatcher.onBackPressed()`。
- Produces: `@string/back` 的显示文本为 `← 返回`。

- [ ] **Step 1: 写失败的 Robolectric 导航测试**

在 `MainActivityTest` 新增：初始 `homeFragment` 时 `main_back` 为 `GONE`；导航到 `historyFragment` 后为 `VISIBLE`；点击后回到首页。另注册一个最高优先级的 `OnBackPressedCallback`，点击 `main_back`，断言回调收到事件，以证明按钮没有绕过 Fragment 的返回处理。

- [ ] **Step 2: 运行测试并确认失败**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.MainActivityTest`
Expected: FAIL，找不到 `R.id.main_back`。

- [ ] **Step 3: 实现共享返回栏**

将 `activity_main.xml` 根节点改为竖向 `LinearLayout`，顶部放置 `main_back`，`nav_host` 使用 `layout_height="0dp"`、`layout_weight="1"`。在 `MainActivity` 给按钮设置返回分发点击监听，并用 `NavController.addOnDestinationChangedListener` 在 `homeFragment` 隐藏、其他 destination 显示。

- [ ] **Step 4: 运行测试并确认通过**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.MainActivityTest`
Expected: PASS；原竖屏与导航宿主断言继续通过。

- [ ] **Step 5: 提交本任务**

用 eval `commit.draft()` 只选择本任务四个文件，提交 `feat: add shared back navigation`。

### Task 2: Session 快照前稳定分离同词正反向

**Files:**
- Create: `app/src/main/java/com/enki/app/study/SessionCardOrder.kt`
- Modify: `app/src/main/java/com/enki/app/study/DailyPlanner.kt`
- Modify: `app/src/main/java/com/enki/app/data/StudyRepository.kt`
- Create: `app/src/test/java/com/enki/app/study/SessionCardOrderTest.kt`
- Modify: `app/src/test/java/com/enki/app/study/DailyPlannerTest.kt`
- Modify: `app/src/test/java/com/enki/app/data/StudyRepositoryTest.kt`

**Interfaces:**
- Changes: `CardCandidate` 改为 `CardCandidate(id: Long, wordEntryId: Long, dueAt: Instant)`。
- Produces: `SessionCardOrder.order(cards: List<CardCandidate>): List<CardCandidate>`。
- Consumes: `StudyRepository` 通过 `StudyCardEntity.candidate()` 提供 `wordEntryId`，并在 `insertSnapshot` 的 `mapIndexed` 前调用 `order`。

- [ ] **Step 1: 检查构造器引用并写失败测试**

先用 LSP references 找出 `CardCandidate` 的全部构造引用。`SessionCardOrderTest` 固定断言：
- 输入卡片 ID `1,2,3,4,5,6`，词条 ID `10,10,20,20,30,30`，输出 ID `1,3,2,4,5,6`。
- 不同词卡原本不相邻时保持原顺序。
- `singleWordPairKeepsDeterministicOrder`：输入 `1,2` 均属词条 `10`，输出仍为 `1,2`。
- 空列表和单卡原样返回。

在 `StudyRepositoryTest` 新建含至少两词条的计划 Session，断言快照中相邻 item 的 `wordEntryId` 不同，并验证同一快照重开顺序不变；加练 Session 使用相同断言。

- [ ] **Step 2: 运行测试并确认失败**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.study.SessionCardOrderTest --tests com.enki.app.data.StudyRepositoryTest`
Expected: FAIL，`SessionCardOrder` 尚不存在，且旧仓库快照仍有相邻同词卡。

- [ ] **Step 3: 实现线性稳定排序并接入快照**

`SessionCardOrder` 使用输入队列与临时延迟队列：优先取原计划中更早且与上一张不同词条的卡；暂时没有不同词卡时取最早延迟卡。每张卡最多进入延迟队列一次，结果保留全部卡片且复杂度为 O(n)。

扩展 `CardCandidate` 并迁移所有构造调用；`StudyRepository.insertSnapshot` 对计划和加练共用的入口统一排序。不要修改已有 Session 的 position 或 item。

- [ ] **Step 4: 运行排序、计划和仓库测试**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.study.SessionCardOrderTest --tests com.enki.app.study.DailyPlannerTest --tests com.enki.app.data.StudyRepositoryTest --tests com.enki.app.ui.study.StudyViewModelTest`
Expected: PASS，包括原有进程恢复与冻结选项测试。

- [ ] **Step 5: 提交本任务**

用 eval `commit.draft()` 只选择本任务文件，提交 `fix: separate reverse cards within study sessions`。

### Task 3: 保留选项大小写并显示分组标题

**Files:**
- Modify: `app/src/main/res/values/themes.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/fragment_study.xml`
- Modify: `app/src/main/java/com/enki/app/ui/study/StudyFragment.kt`
- Test: `app/src/androidTest/java/com/enki/app/ui/study/StudyFragmentTest.kt`
- Test: `app/src/androidTest/java/com/enki/app/ui/study/EinkStudyLayoutTest.kt`

**Interfaces:**
- Produces: `R.id.study_pos_group`、`R.id.study_pos_title`、`R.id.study_meaning_title`。
- Keeps: `study_pos_row` 及八个选项按钮 ID，供现有测试和绑定继续使用。

- [ ] **Step 1: 写失败的 UI 测试**

使用含 `side2="Mixed Case Answer"` 及大小写混合干扰项的词库，进入 Quiz 后断言按钮文本与原文完全一致且 `isAllCaps == false`。断言“词性”和“释义”标题均显示；保留四个词性等宽、释义全宽及最小触控高度断言。

- [ ] **Step 2: 运行 UI 测试并确认失败**

Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.StudyFragmentTest`
Expected: FAIL，选项被自动大写且分组标题不存在。

- [ ] **Step 3: 修改共享按钮样式与学习布局**

在 `EnkiButton` 设置 `android:textAllCaps=false`。用词性外层竖向 `study_pos_group` 包住标题和既有 `study_pos_row`，在 `study_meaning_group` 内顶部加入释义标题；`StudyFragment` 的显隐控制改为操作 `study_pos_group`，不改选项文本。

- [ ] **Step 4: 运行学习 UI 与墨水屏布局测试**

Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.StudyFragmentTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.EinkStudyLayoutTest`
Expected: 两者 PASS，无尺寸或安全区回归。

- [ ] **Step 5: 提交本任务**

用 eval `commit.draft()` 只选择本任务文件，提交 `fix: preserve option casing and label answer groups`。

### Task 4: 允许词性与释义按任意顺序完成

**Files:**
- Modify: `app/src/main/java/com/enki/app/ui/study/StudyViewModel.kt`
- Modify: `app/src/main/java/com/enki/app/ui/study/StudyFragment.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/enki/app/ui/study/StudyViewModelTest.kt`
- Test: `app/src/androidTest/java/com/enki/app/ui/study/StudyFragmentTest.kt`
- Test: `app/src/androidTest/java/com/enki/app/EnkiEndToEndTest.kt`

**Interfaces:**
- Changes: `StudyUiState.Quiz` 增加 `selectedMeaning: String?`。
- Keeps: `onPartOfSpeechSelected(option: String)`、`onMeaningSelected(option: String)`；两者都记录选择并在两项齐备时提交。

- [ ] **Step 1: 用双向选择测试替换旧的单向门禁测试**

将 `quizGatesMeaningUntilPartOfSpeechSelectedThenSubmitsOnce` 改为两个测试：
- 先选词性、再选释义，结果与旧评分一致。
- 先选释义后仍处于 Quiz、按钮保持选中且没有 review log；修改该释义仍不提交；再选词性后只产生一条 log，Feedback 的正误与最终选择一致。
另保留快速重复点击只提交一次的断言。

Fragment 测试断言进入 Quiz 后两组按钮立即可用，先点释义显示选中态，再点词性进入反馈。

- [ ] **Step 2: 运行测试并确认失败**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.ui.study.StudyViewModelTest`
Expected: FAIL，旧实现忽略未选词性时的释义点击。

- [ ] **Step 3: 实现对称选择状态与自动提交**

`onSelfAssessed` 初始化两个选择均为 `null`。两个选择处理函数都更新对应字段；只有另一字段仍为空时返回新的 Quiz，两项齐备后调用同一个提交路径。`StudyFragment` 对两组都调用 `markSelection`，移除禁用释义和 `study_meaning_locked` 状态描述，并删除不再使用的字符串。

- [ ] **Step 4: 运行 ViewModel、Fragment 与端到端回归**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.ui.study.StudyViewModelTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.StudyFragmentTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.EnkiEndToEndTest`
Expected: 全部 PASS；旧学习顺序仍有效，恢复和评分不变。

- [ ] **Step 5: 提交本任务**

用 eval `commit.draft()` 只选择本任务文件，提交 `feat: allow meaning before part of speech`。

### Task 5: Phrase 只考释义并完成全量相关验证

**Files:**
- Modify: `app/src/main/java/com/enki/app/study/ReviewDecision.kt`
- Modify: `app/src/main/java/com/enki/app/ui/study/StudyViewModel.kt`
- Modify: `app/src/main/java/com/enki/app/ui/study/StudyFragment.kt`
- Test: `app/src/test/java/com/enki/app/study/ReviewDecisionTest.kt`
- Test: `app/src/test/java/com/enki/app/ui/study/StudyViewModelTest.kt`
- Test: `app/src/androidTest/java/com/enki/app/ui/study/StudyFragmentTest.kt`
- Test: `app/src/androidTest/java/com/enki/app/EnkiEndToEndTest.kt`
- Modify: `docs/manual-test-checklist.md`

**Interfaces:**
- Changes: `ReviewAnswer` 增加 `partOfSpeechRequired: Boolean = true`，保持现有三参数调用兼容。
- Changes: `StudyUiState.Quiz` 与 `StudyUiState.Feedback` 增加 `partOfSpeechRequired: Boolean`。
- Rule: 仅 `item.partOfSpeech == "phrase"` 时传 `false`；此时 `partOfSpeechCorrect == null`。

- [ ] **Step 1: 写 Phrase 评分和界面失败测试**

`ReviewDecisionTest` 固定：
- Phrase + KNOWN + 释义正确 => GOOD、首次得分 1。
- Phrase + FUZZY + 释义错误 => AGAIN、首次得分 0。
- Phrase + UNKNOWN => AGAIN、首次得分 0。
- Phrase 的词性结果必须为 `null`；普通词条仍要求非空，旧非法组合继续抛错。

`StudyViewModelTest` 增加 Phrase 选释义后立即反馈、`partOfSpeechCorrect == null`、只写一条 log 的测试。`StudyFragmentTest` 断言 Phrase 不显示词性组，释义组可用，反馈不显示词性答案和词性判定。`EnkiEndToEndTest` 增加真实 `MainActivity` 返回回归：首页无返回按钮，历史、设置、导入和完成页显示并可返回；学习页点击 `main_back` 后显示 `study_exit_title`，取消后仍留在学习页。

- [ ] **Step 2: 运行测试并确认失败**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.study.ReviewDecisionTest --tests com.enki.app.ui.study.StudyViewModelTest`
Expected: FAIL，当前评分拒绝 `KNOWN/FUZZY` 的空词性结果，Phrase 仍等待词性选择。

- [ ] **Step 3: 实现显式的 Phrase 作答与评分规则**

`ReviewDecision` 对 FUZZY/KNOWN 强制释义非空，并要求词性结果是否为空与 `partOfSpeechRequired` 一致；不需要词性时只根据释义判分。`StudyViewModel` 从当前 item 计算该标记，Phrase 在释义选择后即可提交，普通词条继续等待两项。`StudyFragment` 根据标记控制词性组、词性答案和词性判定的显隐。

- [ ] **Step 4: 更新手动清单并执行相关自动验证**

在手动清单加入未执行的六项检查：各非首页返回、学习页返回确认、同词卡不相邻、原始大小写与分组、两种作答顺序、Phrase 单词性隐藏及评分；不得填写“通过”。

Run: `./gradlew testDebugUnitTest --tests com.enki.app.MainActivityTest --tests com.enki.app.study.SessionCardOrderTest --tests com.enki.app.study.DailyPlannerTest --tests com.enki.app.study.ReviewDecisionTest --tests com.enki.app.data.StudyRepositoryTest --tests com.enki.app.ui.study.StudyViewModelTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.StudyFragmentTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.EinkStudyLayoutTest`
Run: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.EnkiEndToEndTest`
Expected: 全部 PASS。另在真实 `MainActivity` 流程点击学习页 `main_back`，确认出现 `study_exit_title`；若只有单元测试环境，明确记录该 UI 项未运行，不能声称通过。

- [ ] **Step 5: 提交本任务**

用 eval `commit.draft()` 只选择本任务文件，提交 `feat: make phrase cards meaning-only`。
