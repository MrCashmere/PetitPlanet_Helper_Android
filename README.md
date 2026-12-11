# 星谷小帮手 · Android

星谷小帮手是一款使用 Kotlin 和 Jetpack Compose 开发的离线游戏资料工具，提供图鉴、菜谱、花卉、友邻及兑换码查询。图鉴和菜谱数据位于 `app/src/main/assets/data/`，最低支持 Android 8.0（API 26）。

## 构建和测试

安装 JDK 17 或更高版本，以及 Android SDK Platform 36。在 Android Studio 中打开项目，或在配置好 Android SDK 路径后执行：

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 输出到 `app/build/outputs/apk/debug/`。`./gradlew :app:assembleRelease` 生成未签名的发行 APK。

## 许可证

本项目的原创程序代码按 GNU 通用公共许可证第 3 版或任何后续版本授权（`GPL-3.0-or-later`）。游戏名称、商标及资料涉及的第三方权利归各自权利人。完整条款见 [LICENSE](LICENSE)。

随仓库提供的 Gradle Wrapper 采用 [Apache License 2.0](LICENSES/Apache-2.0.txt)。
