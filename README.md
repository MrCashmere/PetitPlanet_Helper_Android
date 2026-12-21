# 星谷小帮手 · Android

星谷小帮手是一款 Android 游戏资料与辅助工具，使用 Kotlin 和 Jetpack Compose 开发，支持 Android 8.0（API 26）及以上版本。图鉴、菜谱、花卉、友邻等核心资料完全离线可用，米游社登录、星谷战绩与兑换码联网功能仅在用户主动操作时发起。

[下载最新版正式签名 APK](https://github.com/MrCashmere/PetitPlanet_Helper_Android/releases/latest)。在发布页的 Assets 中选择 `.apk` 文件即可下载安装。

## 功能

- 按名称或分类检索图鉴，查看物品详情及同套装物品。
- 在万象图鉴的「家具」分类中查看获取途径、占地尺寸、颜色、材质、常驻/限时、相关活动与友邻、购买价、售价和收藏状态，并查看手工图桌制作材料、创想卡及其来源。
- 在万象图鉴的「种植」分类中查找蔬菜、水果、谷物和鲜花，查看获取途径、收藏积分、力气恢复量和售价。
- 在「采集」分类中查找树木、灌木、野草、矿产、木材、野果与蘑菇、海滩材料等 171 项资料，基础材料可查看品质、获取途径、描述与售价。
- 按食材反查菜谱，也可组合搜索风味、耗时和食用效果。详情列出厨具、备选食材、力气恢复量和售价。
- 查询花卉杂交组合和友邻喜好。
- 记录友邻送礼历史，支持新增、编辑、删除与撤销，并按本地图鉴或菜谱联想选择礼物。
- 按区服筛选和复制兑换码，并支持在应用内完成国服内嵌兑换、粘贴单码兑换与防限流批量兑换；使用标记、友邻收集进度和主题设置均保存在本机。
- 可选接入米游社账号（扫码、短信验证码、Cookie 粘贴及多账号切换，凭据使用 Android Keystore 加密存储）与星布谷地战绩页（入住天数、露卡树等级、万象收藏进度与友邻好感）。

## 构建和测试

安装 JDK 17 或更高版本，以及 Android SDK Platform 36。在 Android Studio 中打开项目，或在配置好 Android SDK 路径后执行：

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 输出到 `app/build/outputs/apk/debug/`。`./gradlew :app:assembleRelease` 生成未签名的发行 APK。

开源仓库中的外部接口配置均已替换为脱敏占位符，无需额外配置即可直接编译并通过单元测试。如需在本地接入自定义接口，可参考 `api.local.properties.example` 复制并填写被 `.gitignore` 忽略的 `api.local.properties`。

## 项目结构

- `app/src/main/java/com/cashmere/svt/` 包含 Compose 界面、查询模型和本机存储。
- `app/src/main/assets/data/` 包含随包分发的图鉴和菜谱 JSON。
- `app/src/test/` 包含数据读取、筛选、导航和外观设置的单元测试。

## 许可证

本项目的原创程序代码按 GNU 通用公共许可证第 3 版或任何后续版本授权（`GPL-3.0-or-later`）。游戏名称、商标及资料涉及的第三方权利归各自权利人。完整条款见 [LICENSE](LICENSE)。

随仓库提供的 Gradle Wrapper 采用 [Apache License 2.0](LICENSES/Apache-2.0.txt)。
