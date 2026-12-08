# Enki

Enki 是面向 Android 电子墨水屏的英语词卡应用。把自己的 CSV 词库导入设备后，即可离线学习。每个词条生成「看英文选释义」和「看释义选英文」两张卡，FSRS-6 分别安排它们的下次复习时间。

## 下载 APK

[直接下载 Enki 测试版 APK](https://github.com/gekowa/Enki/releases/download/preview/Enki-debug.apk)（Android 8.0 或更高版本，无需解压）。`main` 推送后由 [GitHub Actions](https://github.com/gekowa/Enki/actions/workflows/apk.yml) 构建；成功后更新同一链接。[预发布页](https://github.com/gekowa/Enki/releases/tag/preview)标明对应提交。

这是调试签名的测试版，不保证不同构建能覆盖安装。若 Android 提示签名不一致，不要为更新而直接卸载：卸载会删除设备上的学习记录。

## 从源码安装

准备 JDK 17、Android SDK Platform 37，以及一台 Android 8.0（API 26）或更高版本的设备。让 Android Studio 配置 SDK 路径，或设置 `ANDROID_HOME`。从仓库根目录使用自带的 Gradle Wrapper：

```sh
./gradlew :app:assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。要直接装到已开启 USB 调试并授权的设备上，运行 `./gradlew :app:installDebug`。Windows 下将 `./gradlew` 换为 `gradlew.bat`。

## 第一次学习：从两个词条开始

1. 把[示例词库 sample_words.csv](app/src/androidTest/assets/sample_words.csv) 保存到电脑。电脑与阅读器连接同一可信局域网。
2. 阅读器打开 **设置 → CSV 导入 → 开始接收**。若系统询问局域网权限，允许后按页面显示的地址在电脑浏览器上传 CSV。上传期间停留在导入页；离开即停止接收。
3. 首次向空词库导入示例时，结果应为「新增 2」和「新建卡片 4」。回到首页，点 **开始学习**。每日目标默认是 40 **张卡**，不是 40 个词；计划先取到期卡，不足再用新卡补齐。
4. 对提示选择「认识」「模糊」或「不认识」。进入选择题时，普通词条可先选词性或先选释义，两个都选完后提交；`phrase` 只选释义。「不认识」直接看反馈和例句。中途退出后可从首页继续，不会重排本次题目和选项。
5. 完成计划后查看正确率和星级；还有到期卡时可以继续加练。加练影响后续复习时间，不改当天成绩。**学习历史**可查看近 7 天摘要；设置中的星级阈值不会追溯修改已结算的成绩。

## 准备自己的词库

复制示例 CSV 的表头，每行一个词条，保存为 UTF-8 CSV（单次最多 20 MiB）。12 个必填字段分为四组：

| 字段 | 填写内容 |
| --- | --- |
| `SIDE_1`、`SIDE_2` | 英文词或短语、对应释义 |
| `PART_OF_SPEECH` | 内置词性，例如 `n.`、`v.`、`adj.` 或 `phrase`；[完整取值](app/src/main/java/com/enki/app/importing/CsvColumns.kt) |
| `EXAMPLE_1` 至 `EXAMPLE_3` | 三条例句；含英文逗号的单元格用双引号包住 |
| `SIDE_1_OPTION_B` 至 `SIDE_1_OPTION_D`、`SIDE_2_OPTION_B` 至 `SIDE_2_OPTION_D` | 英文侧和释义侧各填三个干扰项；每侧的三个干扰项和正确答案须两两不同 |

同一文件中，「英文 + 释义 + 词性」不能重复。任一行校验失败，整份文件都不会写入。要修订例句或干扰项，保持这三个字段不变后重新上传，原卡的复习进度会保留。仓库的[课堂词库](docs/words/)包含更多示例；App 接收 CSV，不直接读取 Word 笔记。

## 开发与验证

```sh
./gradlew :app:testDebugUnitTest          # 本地 JVM / Robolectric 测试
./gradlew :app:connectedDebugAndroidTest  # 需要已连接的设备或运行中的模拟器
```

改代码前参阅 [AGENTS.md](AGENTS.md)。灰阶、残影、触控和跨设备上传的验证方法及已有记录见[墨水屏真机测试清单](docs/manual-test-checklist.md)。
