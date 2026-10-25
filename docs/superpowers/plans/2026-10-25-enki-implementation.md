# Enki Android App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a portrait-only, offline Android e-ink flashcard app that imports bilingual CSV decks over a temporary LAN HTTP server, schedules two independent card directions with FSRS-6, and records immutable daily star history.

**Architecture:** One native Kotlin Android app module using XML Views, Room, and a small manual application container. Pure domain classes own FSRS, planning, option generation, review mapping, and scoring; Room repositories make session creation, answer submission, import, and result settlement transactional. NanoHTTPD exists only while the import screen is visible.

**Tech Stack:** JDK 17, Android Gradle Plugin 9.3.3, Gradle 9.5.0, compile/target SDK 37, min SDK 26, Kotlin built into AGP, KSP 2.3.12, AndroidX XML Views/Navigation/Room 2.8.5, Kotlin coroutines, Apache Commons CSV 1.14.1, NanoHTTPD 2.3.1, JUnit 4, Truth, Robolectric, AndroidX Test/Espresso.

## Global Constraints

- Android 8.0（API 26）及以上；compile/target SDK 37。
- 仅竖屏；不实现横屏布局。
- 原生 Kotlin + XML Views；单一 Android app module；不使用 Jetpack Compose。
- 本地单用户、离线使用；不实现账号、云同步、在线大模型、音频、图片、在线词典、词库删除或导出。
- FSRS-6，默认目标记忆保持率 0.90；不叠加固定“艾宾浩斯日程”。
- 正反向卡分别保存状态，每个方向各计一张每日计划卡。
- 墨水屏使用黑字白底、无动画、无渐变、无阴影、无波纹、至少 48dp 触控区域。
- 单词默认 56sp，最小 40sp；目标字体 Helvetica，未提供可分发授权字体时回退 Android `sans-serif`。
- CSV 为 UTF-8；20 MiB 上限；任何错误都整批回滚。
- HTTP 服务只在导入页前台开放；按用户决定不使用密码或临时验证码。
- Android 17 / target SDK 37 必须在导入页按需请求 `ACCESS_LOCAL_NETWORK`，拒绝时不启动服务器。
- 每日星级只统计每张计划卡当天首次作答；当天重练不补分；历史星级不因阈值修改而重算。

---

## Scope Check

CSV import, HTTP serving, scheduling, session persistence, and UI are separate review gates but not separate deployable products: they share one Room schema and one transactional study contract. Keep one ordered plan so the schema and interfaces are defined once; Tasks 2–11 remain independently testable and commit-sized.


## File Structure

All production Kotlin lives under `app/src/main/java/com/enki/app/`.

- `EnkiApplication.kt`, `AppContainer.kt` — process-level construction of Room, repositories, scheduler, settings, and clock.
- `MainActivity.kt` — one portrait activity hosting `NavHostFragment`.
- `scheduler/FsrsScheduler.kt`, `scheduler/FsrsTypes.kt` — pure FSRS-6 formulas and immutable scheduling types.
- `study/ReviewDecision.kt`, `study/OptionBuilder.kt`, `study/DailyPlanner.kt` — pure review mapping, deterministic choices, and daily queue rules.
- `data/db/*.kt` — Room entities, DAOs, and database only.
- `data/WordRepository.kt` — transactional word upsert and progress preservation.
- `data/StudyRepository.kt` — transactional session creation, answer submission, card scheduling, result settlement, and resume.
- `data/HistoryRepository.kt` — daily result and seven-day summary reads.
- `settings/SettingsRepository.kt` — `SharedPreferences` target and star thresholds with validation.
- `importing/CsvWordParser.kt`, `importing/CsvImporter.kt` — RFC 4180 parsing, row validation, and atomic import.
- `importing/ImportHttpServer.kt`, `importing/LanAddressProvider.kt` — three-route temporary HTTP surface and LAN addresses.
- `ui/home/*`, `ui/study/*`, `ui/completion/*`, `ui/history/*`, `ui/settings/*`, `ui/importing/*` — one Fragment, ViewModel, and layout per screen.
- `ui/common/EnkiViewModelFactory.kt`, `ui/common/Helvetica.kt` — manual ViewModel construction and licensed-font/system fallback.
- `app/src/test/` — pure domain, repository, CSV, HTTP, ViewModel, and Robolectric tests.
- `app/src/androidTest/` — Room persistence, navigation, process-recreation, and critical UI-flow tests.
- `app/schemas/` — checked-in Room schema JSON.

## Task 1: Bootstrap a Portrait XML-Views Android App

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `gradle/libs.versions.toml`
- Create: `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/enki/app/EnkiApplication.kt`
- Create: `app/src/main/java/com/enki/app/AppContainer.kt`
- Create: `app/src/main/java/com/enki/app/MainActivity.kt`
- Create: `app/src/main/java/com/enki/app/ui/home/HomeFragment.kt`
- Create: `app/src/main/res/layout/fragment_home.xml`
- Create: `app/src/main/res/layout/activity_main.xml`
- Create: `app/src/main/res/navigation/nav_graph.xml`
- Create: `app/src/main/res/values/{strings,colors,dimens,themes}.xml`
- Create: `app/src/test/java/com/enki/app/MainActivityTest.kt`

**Interfaces:**
- Consumes: no application code.
- Produces: `EnkiApplication`, `AppContainer`, `MainActivity`, resource IDs, View Binding, and `R.id.nav_host` for every UI task.

- [ ] **Step 1: Generate the Gradle wrapper**

Run:

```bash
gradle wrapper --gradle-version 9.5.0
```

Expected: `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.properties` reference Gradle 9.5.0.

- [ ] **Step 2: Write the build configuration**

Use this catalog and module configuration; keep the dependency set flat and do not add DI, networking-client, image, or serialization frameworks.

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Enki"
include(":app")
```

```kotlin
// build.gradle.kts
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
}
```

```properties
# gradle.properties
org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
```

```toml
# gradle/libs.versions.toml
[versions]
agp = "9.3.3"
ksp = "2.3.12"
room = "2.8.5"
core = "1.17.0"
appcompat = "1.7.1"
fragment = "1.8.9"
lifecycle = "2.9.4"
navigation = "2.9.5"
recyclerview = "1.4.0"
coroutines = "1.10.2"
csv = "1.14.1"
nanohttpd = "2.3.1"
junit = "4.13.2"
truth = "1.4.4"
robolectric = "4.16"
androidxTest = "1.7.0"
espresso = "3.7.0"

[libraries]
core-ktx = { module = "androidx.core:core-ktx", version.ref = "core" }
appcompat = { module = "androidx.appcompat:appcompat", version.ref = "appcompat" }
fragment-ktx = { module = "androidx.fragment:fragment-ktx", version.ref = "fragment" }
lifecycle-viewmodel-ktx = { module = "androidx.lifecycle:lifecycle-viewmodel-ktx", version.ref = "lifecycle" }
navigation-fragment-ktx = { module = "androidx.navigation:navigation-fragment-ktx", version.ref = "navigation" }
navigation-ui-ktx = { module = "androidx.navigation:navigation-ui-ktx", version.ref = "navigation" }
recyclerview = { module = "androidx.recyclerview:recyclerview", version.ref = "recyclerview" }
room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }
room-testing = { module = "androidx.room:room-testing", version.ref = "room" }
coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
commons-csv = { module = "org.apache.commons:commons-csv", version.ref = "csv" }
nanohttpd = { module = "org.nanohttpd:nanohttpd", version.ref = "nanohttpd" }
junit = { module = "junit:junit", version.ref = "junit" }
truth = { module = "com.google.truth:truth", version.ref = "truth" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
androidx-test-core = { module = "androidx.test:core", version.ref = "androidxTest" }
androidx-test-runner = { module = "androidx.test:runner", version.ref = "androidxTest" }
espresso-core = { module = "androidx.test.espresso:espresso-core", version.ref = "espresso" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
room = { id = "androidx.room", version.ref = "room" }
```

```kotlin
// app/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.enki.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.enki.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { viewBinding = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    room { schemaDirectory("$projectDir/schemas") }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.appcompat)
    implementation(libs.fragment.ktx)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)
    implementation(libs.recyclerview)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.commons.csv)
    implementation(libs.nanohttpd)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.room.testing)
}
```

- [ ] **Step 3: Write a failing activity contract test**

```kotlin
@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @Test fun locksPortraitAndHostsNavigation() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertThat(activity.requestedOrientation)
            .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        assertThat(activity.findViewById<View>(R.id.nav_host)).isNotNull()
    }
}
```

- [ ] **Step 4: Verify the shell test fails**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.MainActivityTest`

Expected: FAIL because `MainActivity` and `R.id.nav_host` do not exist.

- [ ] **Step 5: Implement the application shell**

`AndroidManifest.xml` must declare `INTERNET`, `ACCESS_NETWORK_STATE`, and `ACCESS_LOCAL_NETWORK`, set `android:screenOrientation="portrait"`, use `EnkiApplication`, and use a no-action-bar black-on-white theme. `MainActivity` contains only the generated `ActivityMainBinding` and `setContentView(binding.root)`. `activity_main.xml` contains a full-screen `FragmentContainerView` named `nav_host` with `androidx.navigation.fragment.NavHostFragment`. Start `nav_graph.xml` with a temporary `HomeFragment` placeholder created in the same step.

```kotlin
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        setContentView(ActivityMainBinding.inflate(layoutInflater).root)
    }
}

class HomeFragment : Fragment(R.layout.fragment_home)
```

- [ ] **Step 6: Run the shell checks**

Run: `./gradlew testDebugUnitTest lintDebug assembleDebug`

Expected: `BUILD SUCCESSFUL`; the launcher activity is portrait and contains the navigation host.

- [ ] **Step 7: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle app
git commit -m "build: bootstrap Enki Android app"
```

## Task 2: Implement and Verify FSRS-6

**Files:**
- Create: `app/src/main/java/com/enki/app/scheduler/FsrsTypes.kt`
- Create: `app/src/main/java/com/enki/app/scheduler/FsrsScheduler.kt`
- Create: `app/src/test/java/com/enki/app/scheduler/FsrsSchedulerTest.kt`
- Create: `app/src/test/resources/fsrs6-default-fixtures.csv`

**Interfaces:**
- Consumes: `Instant` and `Duration` available from API 26.
- Produces: `FsrsRating`, `MemoryState`, `FsrsCardState`, `ScheduleResult`, and `FsrsScheduler.schedule(previous, rating, reviewedAt)`.

- [ ] **Step 1: Write the FSRS contract test**

```kotlin
class FsrsSchedulerTest {
    private val scheduler = FsrsScheduler()
    private val now = Instant.parse("2026-10-25T12:00:00Z")

    @Test fun newGoodUsesDefaultInitialState() {
        val result = scheduler.schedule(null, FsrsRating.GOOD, now)
        assertThat(result.state.stability).isWithin(1e-6).of(2.3065)
        assertThat(result.state.difficulty).isWithin(1e-6).of(2.118103970459015)
        assertThat(result.intervalDays).isEqualTo(2)
        assertThat(result.dueAt).isEqualTo(now.plus(2, ChronoUnit.DAYS))
    }

    @Test fun againUsesTenMinuteRelearningStep() {
        val previous = FsrsCardState(MemoryState(2.3065, 2.118103970459015), now.minus(2, ChronoUnit.DAYS))
        val result = scheduler.schedule(previous, FsrsRating.AGAIN, now)
        assertThat(result.state.stability).isWithin(1e-6).of(0.6075801062519337)
        assertThat(result.state.difficulty).isWithin(1e-6).of(7.3945027412797177)
        assertThat(result.intervalDays).isEqualTo(0)
        assertThat(result.dueAt).isEqualTo(now.plus(10, ChronoUnit.MINUTES))
    }

    @Test fun goodAfterTwoDaysProducesElevenDayInterval() {
        val previous = FsrsCardState(MemoryState(2.3065, 2.118103970459015), now.minus(2, ChronoUnit.DAYS))
        val result = scheduler.schedule(previous, FsrsRating.GOOD, now)
        assertThat(result.state.stability).isWithin(1e-6).of(10.964332335820703)
        assertThat(result.state.difficulty).isWithin(1e-6).of(2.1112142357853942)
        assertThat(result.intervalDays).isEqualTo(11)
    }
}
```

- [ ] **Step 2: Verify the scheduler test fails**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.scheduler.*'`

Expected: FAIL with unresolved `FsrsScheduler` and FSRS types.

- [ ] **Step 3: Add immutable FSRS types**

```kotlin
enum class FsrsRating(val grade: Int) { AGAIN(1), HARD(2), GOOD(3), EASY(4) }
data class MemoryState(val stability: Double, val difficulty: Double)
data class FsrsCardState(val memory: MemoryState, val lastReviewAt: Instant)
data class ScheduleResult(
    val state: MemoryState,
    val intervalDays: Int,
    val dueAt: Instant,
    val reviewedAt: Instant,
)
```

- [ ] **Step 4: Implement the FSRS-6 formulas**

Use the 21 official default weights below. Follow official FSRS-6 update order: compute stability from the pre-review difficulty, then compute the new difficulty; use unclamped `D0(Easy)` inside mean reversion; clamp final stability to at least 0.001 and cap post-lapse stability with the official short-term bound. Clamp final difficulty to 1–10, clamp non-Again intervals to 1–36,500 days, and use a 10-minute relearning step for `Again`.

```kotlin
class FsrsScheduler(
    private val desiredRetention: Double = 0.90,
    private val maximumIntervalDays: Int = 36_500,
    private val weights: DoubleArray = DEFAULT_WEIGHTS,
) {
    init {
        require(desiredRetention in 0.70..0.99)
        require(weights.size == 21)
    }

    fun schedule(previous: FsrsCardState?, rating: FsrsRating, reviewedAt: Instant): ScheduleResult {
        val grade = rating.grade
        val elapsedDays = previous?.let {
            Duration.between(it.lastReviewAt, reviewedAt).toDays().coerceAtLeast(0).toDouble()
        } ?: 0.0
        val next = when {
            previous == null -> MemoryState(max(0.001, weights[grade - 1]), initialDifficulty(grade))
            elapsedDays == 0.0 -> MemoryState(
                sameDayStability(previous.memory.stability, grade),
                nextDifficulty(previous.memory.difficulty, grade),
            )
            else -> {
                val oldDifficulty = previous.memory.difficulty
                val retrievability = retrievability(elapsedDays, previous.memory.stability)
                val stability = if (rating == FsrsRating.AGAIN) {
                    forgettingStability(oldDifficulty, previous.memory.stability, retrievability)
                } else {
                    recallStability(oldDifficulty, previous.memory.stability, retrievability, rating)
                }
                MemoryState(
                    max(0.001, stability),
                    nextDifficulty(oldDifficulty, grade),
                )
            }
        }
        val interval = if (rating == FsrsRating.AGAIN) 0 else nextInterval(next.stability)
        val due = if (rating == FsrsRating.AGAIN) reviewedAt.plus(10, ChronoUnit.MINUTES)
                  else reviewedAt.plus(interval.toLong(), ChronoUnit.DAYS)
        return ScheduleResult(next, interval, due, reviewedAt)
    }

    private fun initialDifficultyRaw(grade: Int) =
        weights[4] - exp(weights[5] * (grade - 1)) + 1

    private fun initialDifficulty(grade: Int) =
        initialDifficultyRaw(grade).coerceIn(1.0, 10.0)

    private fun nextDifficulty(difficulty: Double, grade: Int): Double {
        val delta = -weights[6] * (grade - 3)
        val damped = difficulty + delta * (10 - difficulty) / 9
        return (weights[7] * initialDifficultyRaw(4) + (1 - weights[7]) * damped).coerceIn(1.0, 10.0)
    }

    private fun sameDayStability(stability: Double, grade: Int): Double {
        val increase = exp(weights[17] * (grade - 3 + weights[18])) * stability.pow(-weights[19])
        return max(0.001, stability * if (grade >= 2) max(1.0, increase) else increase)
    }

    private fun retrievability(elapsedDays: Double, stability: Double): Double {
        val factor = 0.9.pow(-1 / weights[20]) - 1
        return (1 + factor * elapsedDays / stability).pow(-weights[20])
    }

    private fun recallStability(difficulty: Double, stability: Double, retrievability: Double, rating: FsrsRating): Double {
        val hardPenalty = if (rating == FsrsRating.HARD) weights[15] else 1.0
        val easyBonus = if (rating == FsrsRating.EASY) weights[16] else 1.0
        return stability * (exp(weights[8]) * (11 - difficulty) * stability.pow(-weights[9]) *
            (exp(weights[10] * (1 - retrievability)) - 1) * hardPenalty * easyBonus + 1)
    }

    private fun forgettingStability(difficulty: Double, stability: Double, retrievability: Double): Double {
        val longTerm = weights[11] * difficulty.pow(-weights[12]) *
            ((stability + 1).pow(weights[13]) - 1) * exp(weights[14] * (1 - retrievability))
        val shortTerm = stability / exp(weights[17] * weights[18])
        return min(longTerm, shortTerm)
    }

    private fun nextInterval(stability: Double): Int {
        val factor = 0.9.pow(-1 / weights[20]) - 1
        val days = stability / factor * (desiredRetention.pow(-1 / weights[20]) - 1)
        return round(days).toInt().coerceIn(1, maximumIntervalDays)
    }

    companion object {
        val DEFAULT_WEIGHTS = doubleArrayOf(
            0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194,
            0.001, 1.8722, 0.1666, 0.796, 1.4835, 0.0614, 0.2629,
            1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
        )
        const val ALGORITHM_VERSION = "FSRS-6"
        const val PARAMETER_VERSION = "FSRS-6-default-2024-11-09"
    }
}
```

- [ ] **Step 5: Add conformance fixtures**

Write this exact fixture file, then add a parameterized test that reads each row and compares state values at `1e-6` tolerance:

```csv
case,previous_stability,previous_difficulty,elapsed_days,rating,expected_stability,expected_difficulty,expected_interval_days
new_good,,,0,GOOD,2.3065,2.118103970459015,2
review_good,2.3065,2.118103970459015,2,GOOD,10.964332335820703,2.1112142357853942,11
review_again,2.3065,2.118103970459015,2,AGAIN,0.6075801062519337,7.3945027412797177,0
```

The test constructs `reviewedAt` at `2026-10-25T12:00:00Z`; for nonblank prior state it sets `lastReviewAt = reviewedAt.minus(elapsed_days, DAYS)`. This keeps formula refactors tied to independent expected outputs.

- [ ] **Step 6: Run scheduler tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.scheduler.*'`

Expected: PASS for new-card, lapse, recall, same-day, and fixture cases.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/enki/app/scheduler app/src/test/java/com/enki/app/scheduler app/src/test/resources
git commit -m "feat: add verified FSRS-6 scheduler"
```

## Task 3: Create the Room Schema and Repositories

**Files:**
- Create: `app/src/main/java/com/enki/app/data/db/WordEntryEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/StudyCardEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/ReviewLogEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/DailySessionEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/DailySessionItemEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/DailyResultEntity.kt`
- Create: `app/src/main/java/com/enki/app/data/db/WordDao.kt`
- Create: `app/src/main/java/com/enki/app/data/db/StudyDao.kt`
- Create: `app/src/main/java/com/enki/app/data/db/HistoryDao.kt`
- Create: `app/src/main/java/com/enki/app/data/db/EnkiDatabase.kt`
- Create: `app/src/main/java/com/enki/app/data/WordRepository.kt`
- Create: `app/src/main/java/com/enki/app/data/WordModels.kt`
- Create: `app/src/test/java/com/enki/app/data/WordRepositoryTest.kt`

**Interfaces:**
- Consumes: FSRS state and version constants from Task 2.
- Produces: schema version 1; `WordDao`, `StudyDao`, `HistoryDao`; `WordRepository.upsert(rows)`; two cards per new word; stable progress on content update.

- [ ] **Step 1: Write a failing repository test**

Create an in-memory Room database. Insert one row, update the same normalized natural key with new examples/options, and assert: one word remains, exactly two directions exist, content changed, and card stability/due date did not change.

```kotlin
@Test fun upsertPreservesBothCardStates() = runTest {
    val first = sampleWord(example1 = "First example")
    val added = repository.upsert(listOf(first))
    assertThat(added).isEqualTo(ImportSummary(1, 0, 0, 2))
    studyDao.setMemory(cardId(Direction.SIDE_1_TO_SIDE_2), 3.5, 4.0, fixedInstant)

    val updated = repository.upsert(listOf(first.copy(example1 = "Changed example")))

    assertThat(updated).isEqualTo(ImportSummary(0, 1, 0, 0))
    assertThat(wordDao.count()).isEqualTo(1)
    assertThat(studyDao.cardsForWord(wordDao.all().single().id)).hasSize(2)
    assertThat(studyDao.card(cardId(Direction.SIDE_1_TO_SIDE_2)).stability).isEqualTo(3.5)
}
```

- [ ] **Step 2: Verify the repository test fails**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.data.WordRepositoryTest`

Expected: FAIL because the schema and repository do not exist.

- [ ] **Step 3: Add normalized entities and constraints**

Use `Long` generated IDs, epoch milliseconds for instants, ISO `yyyy-MM-dd` strings for local dates, and enum names for directions/status. `WordEntryEntity` carries `normalizedKey` with a unique index. `StudyCardEntity` carries nullable `stability`, nullable `difficulty`, `dueAt`, `lastReviewAt`, repetitions, lapses, and FSRS version strings. `DailySessionEntity` stores `SessionKind.PLANNED` or `SessionKind.EXTRA` and has a unique `(localDate, kind)` index. `DailySessionItemEntity` stores prompt, answer, POS, three examples, ordered POS options, ordered meaning options, `countsForScore`, first-attempt completion, and first score so later imports cannot mutate an active session.

Define the shared import types in `WordModels.kt` before either repository or CSV code uses them:

```kotlin
enum class Direction { SIDE_1_TO_SIDE_2, SIDE_2_TO_SIDE_1 }

data class ValidatedWordRow(
    val side1: String,
    val side2: String,
    val partOfSpeech: String,
    val examples: List<String>,
    val side1Distractors: List<String>,
    val side2Distractors: List<String>,
)

data class ImportSummary(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val cardsCreated: Int,
)
```

- [ ] **Step 4: Add focused DAOs and database**

`WordDao` owns natural-key reads/upserts. `StudyDao` owns card, review, session, and session-item transactions. `HistoryDao` owns `DailyResult`. Add `EnkiDatabase` version 1 with `exportSchema = true`, no destructive migration fallback, and an `inMemory(context)` factory used only by tests.

Required signatures:

```kotlin
@Dao interface WordDao {
    @Query("SELECT * FROM word_entries WHERE normalizedKey = :key") suspend fun byKey(key: String): WordEntryEntity?
    @Insert suspend fun insert(entity: WordEntryEntity): Long
    @Update suspend fun update(entity: WordEntryEntity)
    @Query("SELECT * FROM word_entries ORDER BY id") suspend fun all(): List<WordEntryEntity>
    @Query("SELECT COUNT(*) FROM word_entries") suspend fun count(): Int
}

@Dao interface StudyDao {
    @Insert suspend fun insertCards(cards: List<StudyCardEntity>)
    @Query("SELECT * FROM study_cards WHERE wordEntryId = :wordId ORDER BY direction") suspend fun cardsForWord(wordId: Long): List<StudyCardEntity>
    @Query("SELECT * FROM study_cards WHERE repetitions > 0 AND dueAt <= :now ORDER BY dueAt, id") suspend fun dueCards(now: Long): List<StudyCardEntity>
    @Query("SELECT * FROM study_cards WHERE repetitions = 0 ORDER BY id") suspend fun newCards(): List<StudyCardEntity>
    @Query("SELECT * FROM study_cards WHERE id = :id") suspend fun card(id: Long): StudyCardEntity
    @Query("UPDATE study_cards SET stability = :stability, difficulty = :difficulty, lastReviewAt = :reviewedAt WHERE id = :id")
    suspend fun setMemory(id: Long, stability: Double, difficulty: Double, reviewedAt: Long)
    @Update suspend fun updateCard(card: StudyCardEntity)
    @Insert suspend fun insertReview(log: ReviewLogEntity): Long
}
```

- [ ] **Step 5: Implement transactional word upsert**

`WordRepository.upsert(List<ValidatedWordRow>): ImportSummary` must call `database.withTransaction`, normalize with `Normalizer.normalize(value.trim(), Normalizer.Form.NFC)`, update only content fields for an existing key, create two cards for a new key, and count an exact content match as unchanged.

```kotlin
suspend fun upsert(rows: List<ValidatedWordRow>): ImportSummary = database.withTransaction {
    var added = 0
    var updated = 0
    var unchanged = 0
    var cardsCreated = 0
    rows.forEach { row ->
        val key = naturalKey(row.side1, row.side2, row.partOfSpeech)
        val existing = wordDao.byKey(key)
        if (existing == null) {
            val wordId = wordDao.insert(row.toEntity(key))
            studyDao.insertCards(Direction.entries.map { StudyCardEntity.new(wordId, it) })
            added += 1
            cardsCreated += 2
        } else if (existing.hasSameContent(row)) {
            unchanged += 1
        } else {
            wordDao.update(existing.withContent(row))
            updated += 1
        }
    }
    ImportSummary(added, updated, unchanged, cardsCreated)
}
```

- [ ] **Step 6: Run schema and repository tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.data.*' && ./gradlew kspDebugKotlin`

Expected: PASS and `app/schemas/com.enki.app.data.db.EnkiDatabase/1.json` exists.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/enki/app/data app/src/test/java/com/enki/app/data app/schemas
git commit -m "feat: persist words cards and study history"
```

## Task 4: Parse and Atomically Import CSV

**Files:**
- Create: `app/src/main/java/com/enki/app/importing/CsvColumns.kt`
- Create: `app/src/main/java/com/enki/app/importing/CsvWordParser.kt`
- Create: `app/src/main/java/com/enki/app/importing/CsvImporter.kt`
- Create: `app/src/test/java/com/enki/app/importing/CsvWordParserTest.kt`
- Create: `app/src/test/java/com/enki/app/importing/CsvImporterTest.kt`

**Interfaces:**
- Consumes: `ValidatedWordRow`, `WordRepository.upsert`, and `ImportSummary` from Task 3.
- Produces: `CsvWordParser.parse(InputStream): ParseResult`, row/column errors, and `CsvImporter.import(InputStream, contentLength): ImportResult`.

- [ ] **Step 1: Write parser boundary tests**

Cover quoted commas/newlines, missing headers, blank required cells, unknown POS, duplicate natural keys, equal correct/distractor values, and a valid two-row file. Assert exact row number and column name for every failure.

```kotlin
@Test fun rejectsDuplicateMeaningOptionWithLocation() {
    val csv = validCsv().replace("保留；维持", "放弃；抛弃")
    val result = parser.parse(csv.byteInputStream())
    assertThat(result.errors).containsExactly(
        CsvError(row = 2, column = "SIDE_2_OPTION_B", message = "释义选项必须两两不同")
    )
}
```

- [ ] **Step 2: Verify parser tests fail**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.importing.*'`

Expected: FAIL because CSV types and parser do not exist.

- [ ] **Step 3: Implement fixed columns and validation**

Define exactly these 12 headers: `SIDE_1`, `SIDE_2`, `PART_OF_SPEECH`, `EXAMPLE_1`, `EXAMPLE_2`, `EXAMPLE_3`, `SIDE_1_OPTION_B/C/D`, `SIDE_2_OPTION_B/C/D`. Define the POS set exactly as the spec. Use `CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).get()`. Accumulate all parse/validation errors, but return no validated rows if any error exists.

```kotlin
data class ParseResult(val rows: List<ValidatedWordRow>, val errors: List<CsvError>)
data class CsvError(val row: Long, val column: String?, val message: String)
sealed interface ImportResult {
    data class Success(val summary: ImportSummary) : ImportResult
    data class Failure(val errors: List<CsvError>) : ImportResult
}
```

- [ ] **Step 4: Enforce upload size before parsing**

`CsvImporter.import` rejects negative/unknown streamed input only after copying at most `20 * 1024 * 1024 + 1` bytes to a cache file; known `contentLength` above 20 MiB fails immediately. Parse the bounded file, call `WordRepository.upsert` only when there are no errors, and delete the temporary file in `finally`.

- [ ] **Step 5: Verify atomic import**

Add a test where row 1 is valid and row 2 is invalid. Assert `wordDao.count() == 0`. Then run:

`./gradlew testDebugUnitTest --tests 'com.enki.app.importing.*'`

Expected: PASS for syntax, semantic validation, size limits, and all-or-nothing persistence.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/enki/app/importing app/src/test/java/com/enki/app/importing
git commit -m "feat: import validated vocabulary CSV"
```

## Task 5: Expose the Temporary LAN Upload Server

**Files:**
- Create: `app/src/main/java/com/enki/app/importing/ImportHttpServer.kt`
- Create: `app/src/main/java/com/enki/app/importing/LanAddressProvider.kt`
- Create: `app/src/test/java/com/enki/app/importing/ImportHttpServerTest.kt`

**Interfaces:**
- Consumes: `CsvImporter.import` from Task 4.
- Produces: `ImportHttpServer.start`, `stop`, `listeningPort`, a GET form, POST upload, health route, and `LanAddressProvider.ipv4Addresses()`.

- [ ] **Step 1: Write failing HTTP surface tests**

Start on port `0`, call `GET /`, `GET /health`, `POST /upload` with a valid multipart CSV, and `GET /unknown`. Assert HTML-escaped responses, importer invocation, 200/404 status, and that a request after `stop()` fails to connect.

- [ ] **Step 2: Verify server tests fail**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.importing.ImportHttpServerTest`

Expected: FAIL because the server classes do not exist.

- [ ] **Step 3: Implement only three routes**

`GET /` returns a UTF-8 HTML upload form with `accept=".csv,text/csv"`; `GET /health` returns `ok`; `POST /upload` accepts one field named `file`. Reject every other method/path, missing file, wrong extension, and concurrent second upload. Convert `ImportResult` into escaped Chinese HTML showing added/updated/unchanged/card counts or row errors. Never expose database reads or filesystem paths.

- [ ] **Step 4: Resolve LAN IPv4 addresses**

`LanAddressProvider` enumerates active, non-loopback interfaces and returns site-local IPv4 addresses sorted lexicographically. If none exist, the UI will not start the server.

- [ ] **Step 5: Run HTTP tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.importing.ImportHttpServerTest'`

Expected: PASS; server stops accepting connections after `stop()`.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/enki/app/importing app/src/test/java/com/enki/app/importing
git commit -m "feat: accept CSV over temporary LAN server"
```

## Task 6: Plan and Persist Daily Sessions

**Files:**
- Create: `app/src/main/java/com/enki/app/study/DailyPlanner.kt`
- Create: `app/src/main/java/com/enki/app/study/OptionBuilder.kt`
- Create: `app/src/main/java/com/enki/app/data/StudyRepository.kt`
- Create: `app/src/test/java/com/enki/app/study/DailyPlannerTest.kt`
- Create: `app/src/test/java/com/enki/app/data/StudyRepositoryTest.kt`

**Interfaces:**
- Consumes: Room DAOs from Task 3 and `java.time.Clock`.
- Produces: `DailyPlanner.plan`, deterministic four-choice snapshots, `StudyRepository.openOrCreateSession`, `openOrCreateExtraSession`, `currentItem`, and immutable resumed sessions.

- [ ] **Step 1: Write daily planner tests**

Test due-first ordering, new-card fill, due overflow, target larger than all cards, target zero rejection, and no-card behavior.

```kotlin
@Test fun dueOverflowBecomesExtraPractice() {
    val result = planner.plan(due = cards(1, 2, 3), fresh = cards(4, 5), target = 2)
    assertThat(result.planned.map { it.id }).containsExactly(1L, 2L).inOrder()
    assertThat(result.extraDue.map { it.id }).containsExactly(3L)
}
```

- [ ] **Step 2: Verify planner tests fail**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.study.DailyPlannerTest'`

Expected: FAIL because `DailyPlanner` does not exist.

- [ ] **Step 3: Implement the pure planner and deterministic options**

```kotlin
data class CardCandidate(val id: Long, val dueAt: Instant)
data class DailyPlan(val planned: List<CardCandidate>, val extraDue: List<CardCandidate>)
class DailyPlanner {
    fun plan(due: List<CardCandidate>, fresh: List<CardCandidate>, target: Int): DailyPlan {
        require(target > 0)
        val orderedDue = due.sortedWith(compareBy<CardCandidate> { it.dueAt }.thenBy { it.id })
        val plannedDue = orderedDue.take(target)
        val freshNeeded = target - plannedDue.size
        return DailyPlan(plannedDue + fresh.take(freshNeeded), orderedDue.drop(target))
    }
}
```

`OptionBuilder` seeds `kotlin.random.Random` from `sessionId xor cardId`, shuffles correct plus three distractors, and returns immutable lists. POS distractors come only from the spec’s 13-value POS set.

```kotlin
class OptionBuilder {
    fun meaningOptions(sessionId: Long, cardId: Long, correct: String, distractors: List<String>): List<String> {
        require(distractors.size == 3)
        require((distractors + correct).map(String::trim).distinct().size == 4)
        return (distractors + correct).shuffled(Random(sessionId xor cardId))
    }

    fun partOfSpeechOptions(sessionId: Long, cardId: Long, correct: String): List<String> {
        val distractors = PARTS_OF_SPEECH.filterNot { it == correct }
            .shuffled(Random(sessionId xor cardId xor 0x504F53))
            .take(3)
        return (distractors + correct).shuffled(Random(sessionId xor cardId))
    }
}
```

- [ ] **Step 4: Persist session and content snapshots transactionally**

`StudyRepository.openOrCreateSession(localDate, target, now)` first returns an existing `PLANNED` session for that date. Otherwise it queries due/new cards, plans them, inserts `DailySessionEntity(kind = PLANNED)`, and inserts one scoring `DailySessionItemEntity` per planned card with prompt/answer/examples and ordered options. When no cards exist, return `OpenSessionResult.Empty` without inserting a session. `openOrCreateExtraSession(localDate, now)` snapshots every card currently due into `DailySessionEntity(kind = EXTRA)` with `countsForScore = false`; it resumes an existing incomplete extra session, replaces a completed extra session and its items with the newly due snapshot, and returns `Empty` when nothing is due.

- [ ] **Step 5: Test resume after source content changes**

Open a planned session, update the source word through `WordRepository`, reopen the same date, and assert the original prompt/options/examples remain. Assert a new date snapshots the updated content. Complete the planned session, make one failed card due again, open extra practice, and assert its items have `countsForScore = false` and do not appear in the original plan.

- [ ] **Step 6: Run planning and repository tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.study.*' --tests 'com.enki.app.data.StudyRepositoryTest'`

Expected: PASS for target edges, snapshot immutability, and same-day resume.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/enki/app/study app/src/main/java/com/enki/app/data/StudyRepository.kt app/src/test/java/com/enki/app/study app/src/test/java/com/enki/app/data/StudyRepositoryTest.kt
git commit -m "feat: create resumable daily study sessions"
```

## Task 7: Map Answers, Update FSRS, and Settle First Attempts

**Files:**
- Create: `app/src/main/java/com/enki/app/study/ReviewDecision.kt`
- Modify: `app/src/main/java/com/enki/app/data/StudyRepository.kt`
- Create: `app/src/test/java/com/enki/app/study/ReviewDecisionTest.kt`
- Modify: `app/src/test/java/com/enki/app/data/StudyRepositoryTest.kt`

**Interfaces:**
- Consumes: `FsrsScheduler`, active `DailySessionItemEntity`, and Room DAOs.
- Produces: `ReviewAnswer.toDecision()`, `StudyRepository.submitFirstAttempt`, `submitExtraAnswer`, `SubmissionResult`, review logs, updated cards, and exactly-once first score.

- [ ] **Step 1: Write the complete decision table test**

```kotlin
@Test fun mapsEveryUserOutcome() {
    assertThat(ReviewAnswer(SelfAssessment.UNKNOWN, null, null).toDecision())
        .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
    assertThat(ReviewAnswer(SelfAssessment.FUZZY, true, true).toDecision())
        .isEqualTo(ReviewDecision(FsrsRating.HARD, 1))
    assertThat(ReviewAnswer(SelfAssessment.KNOWN, true, true).toDecision())
        .isEqualTo(ReviewDecision(FsrsRating.GOOD, 1))
    assertThat(ReviewAnswer(SelfAssessment.KNOWN, false, true).toDecision())
        .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
    assertThat(ReviewAnswer(SelfAssessment.FUZZY, true, false).toDecision())
        .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
}
```

- [ ] **Step 2: Verify decision tests fail**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.study.ReviewDecisionTest`

Expected: FAIL because review decision types do not exist.

- [ ] **Step 3: Implement the explicit mapping**

`UNKNOWN` requires null objective results. `FUZZY` and `KNOWN` require both booleans. Invalid combinations throw `IllegalArgumentException`; there is no `Easy` path.

```kotlin
enum class SelfAssessment { UNKNOWN, FUZZY, KNOWN }
data class ReviewAnswer(
    val assessment: SelfAssessment,
    val partOfSpeechCorrect: Boolean?,
    val meaningCorrect: Boolean?,
)
data class ReviewDecision(val rating: FsrsRating, val firstScore: Int)

fun ReviewAnswer.toDecision(): ReviewDecision = when (assessment) {
    SelfAssessment.UNKNOWN -> {
        require(partOfSpeechCorrect == null && meaningCorrect == null)
        ReviewDecision(FsrsRating.AGAIN, 0)
    }
    SelfAssessment.FUZZY, SelfAssessment.KNOWN -> {
        require(partOfSpeechCorrect != null && meaningCorrect != null)
        if (!partOfSpeechCorrect || !meaningCorrect) ReviewDecision(FsrsRating.AGAIN, 0)
        else ReviewDecision(
            if (assessment == SelfAssessment.FUZZY) FsrsRating.HARD else FsrsRating.GOOD,
            1,
        )
    }
}
```

- [ ] **Step 4: Submit an answer in one Room transaction**

`submitFirstAttempt(itemId, answer, reviewedAt)` must reject an already-completed scoring item, schedule from the card’s prior memory state, update the card, insert a complete `ReviewLogEntity`, mark the session item completed with score 0/1, advance the session position, and return `SubmissionResult.Feedback` containing the frozen correct answer/examples and per-question correctness. `submitExtraAnswer` performs the same FSRS/log transaction only for `countsForScore = false` items, persists no score, and never settles or modifies `DailyResult`.

- [ ] **Step 5: Add exactly-once and rollback tests**

Assert duplicate planned submission does not create a second log or change score. Assert an extra-practice answer updates FSRS and creates a log but leaves planned score and `DailyResult` unchanged. Force a DAO failure after card update and assert the card/log/item all remain unchanged because the transaction rolled back.

- [ ] **Step 6: Run answer submission tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.study.*' --tests 'com.enki.app.data.StudyRepositoryTest'`

Expected: PASS for all decision rows, duplicate protection, and rollback.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/enki/app/study app/src/main/java/com/enki/app/data/StudyRepository.kt app/src/test/java/com/enki/app/study app/src/test/java/com/enki/app/data/StudyRepositoryTest.kt
git commit -m "feat: score answers and update FSRS atomically"
```

## Task 8: Build the Portrait Study Screen

**Files:**
- Create: `app/src/main/java/com/enki/app/ui/common/EnkiViewModelFactory.kt`
- Create: `app/src/main/java/com/enki/app/ui/common/Helvetica.kt`
- Create: `app/src/main/java/com/enki/app/ui/study/StudyViewModel.kt`
- Create: `app/src/main/java/com/enki/app/ui/study/StudyFragment.kt`
- Create: `app/src/main/res/layout/fragment_study.xml`
- Create: `app/src/main/res/drawable/{button_outline,button_selected}.xml`
- Create: `app/src/test/java/com/enki/app/ui/study/StudyViewModelTest.kt`
- Create: `app/src/androidTest/java/com/enki/app/ui/study/StudyFragmentTest.kt`

**Interfaces:**
- Consumes: `StudyRepository.currentItem`, `submitFirstAttempt`, `submitExtraAnswer`, and frozen session snapshots.
- Produces: `StudyUiState` state machine and the approved portrait interaction.

- [ ] **Step 1: Write ViewModel transition tests**

Test: initial prompt → UNKNOWN feedback directly; initial prompt → FUZZY/KNOWN quiz; meaning disabled until POS selected; meaning selection submits once; feedback → next prompt; process recreation reloads the same item/options. Run the same state machine with `StudyMode.EXTRA` and assert it calls `submitExtraAnswer` and completes without score settlement.

- [ ] **Step 2: Verify ViewModel tests fail**

Run: `./gradlew testDebugUnitTest --tests com.enki.app.ui.study.StudyViewModelTest`

Expected: FAIL because `StudyViewModel` and `StudyUiState` do not exist.

- [ ] **Step 3: Implement one immutable UI state machine**

```kotlin
enum class StudyMode { PLANNED, EXTRA }

sealed interface StudyUiState {
    data object Loading : StudyUiState
    data class Prompt(val itemId: Long, val prompt: String, val progress: String) : StudyUiState
    data class Quiz(
        val itemId: Long,
        val prompt: String,
        val assessment: SelfAssessment,
        val partOfSpeechOptions: List<String>,
        val meaningOptions: List<String>,
        val selectedPartOfSpeech: String?,
    ) : StudyUiState
    data class Feedback(
        val answer: String,
        val partOfSpeech: String,
        val examples: List<String>,
        val partOfSpeechCorrect: Boolean?,
        val meaningCorrect: Boolean?,
    ) : StudyUiState
    data object Complete : StudyUiState
}
```

Only `StudyViewModel` calls repository methods. `StudyFragment` renders state and wires clicks; it contains no scheduling or scoring logic.

- [ ] **Step 4: Implement the approved XML layout**

Use `AppCompatTextView` with autosize 40–56sp for the prompt. Use one horizontal `LinearLayout` with four `Button` children, each `layout_width="0dp"` and `layout_weight="1"`, for POS. Use four vertical `Button` children with `match_parent` width for meaning. Use three equal-width self-assessment buttons. Every button is at least 48dp high. Set `android:stateListAnimator="@null"`, remove ripple foregrounds, and use only black/white outline drawables.

- [ ] **Step 5: Add Helvetica fallback without shipping an unlicensed font**

```kotlin
object Helvetica {
    fun apply(view: TextView) {
        view.typeface = Typeface.create("Helvetica", Typeface.NORMAL)
    }
}
```

Apply it to prompt and answer text. Android falls back to sans-serif when Helvetica is absent. Do not add a font binary until a redistribution license and file are supplied.

- [ ] **Step 6: Write the instrumentation layout assertions**

Assert portrait orientation, four visible POS buttons have equal measured width, four meaning buttons equal parent content width, meaning buttons are disabled before POS selection, and prompt autosize remains at least 40sp for `pneumonoultramicroscopicsilicovolcanoconiosis`.

- [ ] **Step 7: Run study UI tests**

Run unit tests: `./gradlew testDebugUnitTest --tests 'com.enki.app.ui.study.*'`

Run on emulator/device: `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.enki.app.ui.study.StudyFragmentTest`

Expected: all transitions and dimensions pass; no animation API is used.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/com/enki/app/ui app/src/main/res/layout/fragment_study.xml app/src/main/res/drawable app/src/test/java/com/enki/app/ui app/src/androidTest/java/com/enki/app/ui
git commit -m "feat: add e-ink study interaction"
```

## Task 9: Add Settings, Daily Stars, and Immutable History

**Files:**
- Create: `app/src/main/java/com/enki/app/settings/SettingsRepository.kt`
- Create: `app/src/main/java/com/enki/app/study/ScoreCalculator.kt`
- Create: `app/src/main/java/com/enki/app/data/HistoryRepository.kt`
- Modify: `app/src/main/java/com/enki/app/data/StudyRepository.kt`
- Create: `app/src/main/java/com/enki/app/ui/settings/SettingsFragment.kt`
- Create: `app/src/main/java/com/enki/app/ui/settings/SettingsViewModel.kt`
- Create: `app/src/main/java/com/enki/app/ui/history/HistoryFragment.kt`
- Create: `app/src/main/java/com/enki/app/ui/history/HistoryViewModel.kt`
- Create: `app/src/main/java/com/enki/app/ui/history/HistoryAdapter.kt`
- Create: `app/src/main/res/layout/{fragment_settings,fragment_history,item_daily_result}.xml`
- Create: `app/src/test/java/com/enki/app/study/ScoreCalculatorTest.kt`
- Create: `app/src/test/java/com/enki/app/settings/SettingsRepositoryTest.kt`
- Create: `app/src/test/java/com/enki/app/data/HistoryRepositoryTest.kt`

**Interfaces:**
- Consumes: completed session items and `HistoryDao`.
- Produces: `StarThresholds`, `ScoreCalculator.stars`, exactly one `DailyResultEntity` per completed date, settings validation, history rows, and seven-day summary.

- [ ] **Step 1: Write scoring boundary tests**

```kotlin
private val thresholds = StarThresholds(two = 40, three = 60, four = 75, five = 90)
@Test fun mapsExactBoundaries() {
    assertThat(ScoreCalculator(thresholds).stars(39)).isEqualTo(1)
    assertThat(ScoreCalculator(thresholds).stars(40)).isEqualTo(2)
    assertThat(ScoreCalculator(thresholds).stars(60)).isEqualTo(3)
    assertThat(ScoreCalculator(thresholds).stars(75)).isEqualTo(4)
    assertThat(ScoreCalculator(thresholds).stars(90)).isEqualTo(5)
}
```

Also test zero planned cards is rejected and thresholds must satisfy `0 <= two < three < four < five <= 100`.

- [ ] **Step 2: Verify scoring tests fail**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.study.ScoreCalculatorTest'`

Expected: FAIL because score/settings types do not exist.

- [ ] **Step 3: Implement settings and score calculation**

Use one named `SharedPreferences` file. Default target is 40 cards; default thresholds are 40/60/75/90. Persist only after validation. Score percentage is integer floor of `correct * 100 / planned`; store correct count and planned count so display can show the exact fraction.

```kotlin
data class StarThresholds(val two: Int, val three: Int, val four: Int, val five: Int) {
    init { require(0 <= two && two < three && three < four && four < five && five <= 100) }
}

class ScoreCalculator(private val thresholds: StarThresholds) {
    fun percentage(correct: Int, planned: Int): Int {
        require(planned > 0 && correct in 0..planned)
        return correct * 100 / planned
    }
    fun stars(percentage: Int): Int = when {
        percentage >= thresholds.five -> 5
        percentage >= thresholds.four -> 4
        percentage >= thresholds.three -> 3
        percentage >= thresholds.two -> 2
        else -> 1
    }
}
```

- [ ] **Step 4: Settle a completed session exactly once**

At the end of `submitFirstAttempt`, when every planned item is complete, calculate with a snapshot of current thresholds and insert `DailyResultEntity` under a unique local-date index using `INSERT ABORT`. If the result already exists, return it without recalculation. Persist threshold snapshot columns with the result.

- [ ] **Step 5: Implement history reads**

`HistoryRepository.month(yearMonth)` returns completed results plus only dates having an incomplete `PLANNED` `DailySession`; extra sessions never create “未完成” history rows, and dates with no planned session are omitted. `recentSevenDays(today)` averages only completed dates and returns completed-day count. Add a test that changes `Clock.zone` after settlement and proves the stored local date and stars stay unchanged; an incomplete planned session remains attached to its original local date.

- [ ] **Step 6: Implement settings and history screens**

Settings uses numeric inputs for target and four thresholds, validates inline, and exposes CSV import navigation. History uses `RecyclerView` rows with date, `correct/planned`, percentage, and Unicode `★/☆`; incomplete rows show `—` and “未完成”. No color-only states.

- [ ] **Step 7: Run settings/history tests**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.study.ScoreCalculatorTest' --tests 'com.enki.app.settings.*' --tests 'com.enki.app.data.HistoryRepositoryTest'`

Expected: PASS for thresholds, immutable historical stars, incomplete-date rules, and seven-day averages.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/com/enki/app/settings app/src/main/java/com/enki/app/study/ScoreCalculator.kt app/src/main/java/com/enki/app/data app/src/main/java/com/enki/app/ui/settings app/src/main/java/com/enki/app/ui/history app/src/main/res/layout app/src/test/java/com/enki/app
git commit -m "feat: save daily stars and learning history"
```

## Task 10: Add Home, Completion, Import UI, and Navigation

**Files:**
- Modify: `app/src/main/java/com/enki/app/AppContainer.kt`
- Modify: `app/src/main/java/com/enki/app/ui/home/HomeFragment.kt`
- Create: `app/src/main/java/com/enki/app/ui/home/HomeViewModel.kt`
- Create: `app/src/main/java/com/enki/app/ui/completion/CompletionFragment.kt`
- Create: `app/src/main/java/com/enki/app/ui/completion/CompletionViewModel.kt`
- Create: `app/src/main/java/com/enki/app/ui/importing/ImportFragment.kt`
- Create: `app/src/main/java/com/enki/app/ui/importing/ImportViewModel.kt`
- Modify: `app/src/main/res/layout/fragment_home.xml`
- Create: `app/src/main/res/layout/{fragment_completion,fragment_import}.xml`
- Modify: `app/src/main/res/navigation/nav_graph.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/test/java/com/enki/app/ui/home/HomeViewModelTest.kt`
- Create: `app/src/test/java/com/enki/app/ui/importing/ImportViewModelTest.kt`

**Interfaces:**
- Consumes: all repositories, settings, CSV importer/server, and scheduler.
- Produces: complete navigation graph and the six approved pages.

- [ ] **Step 1: Write HomeViewModel state tests**

Test normal plan counts, due overflow message, empty library, resumed session, recent seven-day summary, and start navigation. The UI label must say “张卡” rather than “个单词”.

- [ ] **Step 2: Write ImportViewModel lifecycle and permission tests**

Test: no LAN address → error; API 37 permission missing → permission request state; denial → no server; grant → server address; `onStop` → server stopped; successful import → server stopped and counts shown.

- [ ] **Step 3: Verify screen ViewModel tests fail**

Run: `./gradlew testDebugUnitTest --tests 'com.enki.app.ui.home.*' --tests 'com.enki.app.ui.importing.*'`

Expected: FAIL because the ViewModels do not exist.

- [ ] **Step 4: Wire the manual application container**

Construct one `EnkiDatabase`, `FsrsScheduler`, `SettingsRepository`, `WordRepository`, `StudyRepository`, `HistoryRepository`, `CsvImporter`, and `LanAddressProvider`. Pass dependencies through `EnkiViewModelFactory`; do not add a dependency-injection framework.

- [ ] **Step 5: Implement import permission and lifecycle**

On API 37+, request `Manifest.permission.ACCESS_LOCAL_NETWORK` only after the user opens import and taps “开始接收”. On older APIs, start directly. Set `FLAG_KEEP_SCREEN_ON` while listening and clear it on stop. `onStop()` always stops the server. Display the explicit warning that any device on the same LAN can upload while the page is open.

- [ ] **Step 6: Implement home and completion screens**

Home shows target, due, new, extra overdue, recent summary, History and Settings links, and one Start/Resume button. Completion shows stored stars, exact correct/planned count, percentage, Finish, and optional “继续加练 N 张”. That button calls `openOrCreateExtraSession` and opens `StudyFragment` with `StudyMode.EXTRA`; completing extra practice returns to Home and never updates `DailyResult`.

- [ ] **Step 7: Finalize navigation**

Use destinations: `homeFragment`, `studyFragment`, `completionFragment`, `historyFragment`, `settingsFragment`, `importFragment`. Back from study asks before abandoning the visible screen but keeps the persisted session. Back/Finish from completion returns home without creating a second result.

- [ ] **Step 8: Run all local checks**

Run: `./gradlew testDebugUnitTest lintDebug assembleDebug`

Expected: `BUILD SUCCESSFUL`; all ViewModel, domain, CSV, HTTP, repository, and lint checks pass.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/enki/app app/src/main/res app/src/test
git commit -m "feat: complete Enki navigation and daily flow"
```

## Task 11: Verify End-to-End Behavior on Emulator and E-Ink Hardware

**Files:**
- Create: `app/src/androidTest/java/com/enki/app/EnkiEndToEndTest.kt`
- Create: `app/src/androidTest/assets/sample_words.csv`
- Create: `docs/manual-test-checklist.md`
- Modify: `docs/superpowers/specs/2026-10-25-enki-design.md` only if verified behavior requires a factual correction.

**Interfaces:**
- Consumes: the complete application.
- Produces: automated critical-path evidence and a repeatable real-device checklist.

- [ ] **Step 1: Add a deterministic end-to-end fixture**

`sample_words.csv` contains two valid words with all 12 required columns. The test clears app data, imports the fixture through `CsvImporter`, opens today with target 2, and asserts two directions exist independently.

- [ ] **Step 2: Automate the critical user path**

The instrumentation test launches Home → Study, answers one KNOWN card with both answers correct and one UNKNOWN card, reaches Completion, verifies `1 / 2`, `50%`, and two stars under default thresholds, relaunches the Activity, and verifies History still shows the same two-star result.

- [ ] **Step 3: Verify process recreation and immutable history**

Start another planned session, answer one item, recreate the Activity, and assert the same prompt/options return. Change star thresholds after completing the first date and assert the stored historical stars do not change. Complete one extra-practice card and assert its FSRS state changes while the saved correct count, percentage, and stars remain byte-for-byte identical.

- [ ] **Step 4: Run automated verification**

Run:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug connectedDebugAndroidTest
```

Expected: `BUILD SUCCESSFUL`; the end-to-end test passes on an API 26 emulator and an API 37 emulator. API 37 shows the local-network permission prompt only when import starts.

- [ ] **Step 5: Run the real e-ink checklist**

Record pass/fail and device model in `docs/manual-test-checklist.md` for:

- 6-inch portrait: no clipping; POS buttons each 25%; meaning buttons full width.
- 8-inch portrait: no stretched/unreachable controls.
- Long word: rendered between 40sp and 56sp.
- Grayscale: selected/correct/error states understandable without color.
- No screen transitions, ripples, gradients, shadows, or repeated redraw flicker.
- Touch targets at least 48dp.
- LAN upload from a second device; service unreachable after leaving import.
- Screen sleep does not interrupt an active upload.
- App kill during study resumes exact prompt and option order.
- Completed stars survive app restart and threshold changes.

- [ ] **Step 6: Commit verification assets**

```bash
git add app/src/androidTest docs/manual-test-checklist.md docs/superpowers/specs/2026-10-25-enki-design.md
git commit -m "test: verify Enki end-to-end flow"
```

## Final Verification

- [ ] Run `./gradlew testDebugUnitTest lintDebug assembleDebug connectedDebugAndroidTest` and require `BUILD SUCCESSFUL`.
- [ ] Inspect `app/build/outputs/apk/debug/app-debug.apk` on API 26 and API 37.
- [ ] Confirm the Room schema file is committed and no destructive migration fallback exists.
- [ ] Confirm `ImportHttpServer` has only `/`, `/health`, and `/upload` routes.
- [ ] Confirm there is no Compose, DI framework, cloud SDK, analytics SDK, vendor e-ink SDK, or unlicensed Helvetica binary.
- [ ] Confirm every acceptance criterion in `docs/superpowers/specs/2026-10-25-enki-design.md` maps to a passing automated check or an explicit real-device checklist item.
