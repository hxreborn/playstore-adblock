<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/hxreborn/playstore-adblock/master/assets/banner_dark.png">
    <img src="https://raw.githubusercontent.com/hxreborn/playstore-adblock/master/assets/banner_light.png" alt="Play Store Adblock">
  </picture>
</h1>

<p align="center">
  <a href="https://github.com/hxreborn/playstore-adblock/blob/master/README.md">English</a> | <b>简体中文</b>
</p>

<p align="center">
  移除 Google Play 商店中的广告、赞助应用和推广推荐内容的 Xposed 模块。
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 11+">
  <img src="https://img.shields.io/badge/libxposed-API_101%2B-ff69b4?style=for-the-badge" alt="libxposed API 101+">
  <a href="https://t.me/PlayStoreAdblock"><img src="https://img.shields.io/badge/Updates-Telegram-26A5E4?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram 更新频道"></a>
</p>

## 演示

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/hxreborn/playstore-adblock/master/assets/demo_zh-CN_dark.gif">
    <img src="https://raw.githubusercontent.com/hxreborn/playstore-adblock/master/assets/demo_zh-CN_light.gif" width="800" alt="搜索结果中的赞助应用消失，结果按下载量排序，不用的标签页和多余的账号菜单条目被移除">
  </picture>
</p>

## 要求

- Android 11+，arm64-v8a 设备
- 支持 libxposed API 101+ 的 Xposed 管理器，例如 LSPosed

> [!WARNING]
> 在 Play Integrity 未正常工作的设备上，Hook Play 商店可能会触发 Google 的设备认证或结算检查。只要修改 Play 商店，就存在这一风险。

## 安装

1. 从 [Releases](https://github.com/hxreborn/playstore-adblock/releases) 下载其中一个 APK：
   - **Core**：仅拦截广告，没有应用图标和设置界面，即早期版本提供的模块
   - **Full**：广告拦截功能相同，另外提供可选过滤项和设置应用
2. 在 Xposed 管理器中启用模块，作用域选择 Google Play 商店（`com.android.vending`）
3. 强行停止 Play 商店，重新打开后模块即可生效

Core 版和 Full 版可以互相覆盖安装，切换回 Full 版后，原有设置会恢复。
如果你使用 Full 版，通过 Xposed 管理器更新时，请确认下载的是 Full APK。部分管理器会安装发布页中的第一个 APK，也就是 Core 版。

> [!NOTE]
> 如果仍能看到广告或空白的占位栏目，请清除 Play 商店的缓存，强行停止后重新打开。在缓存刷新之前，Play 商店会继续显示已缓存的广告内容。

## 可选过滤项（Full 版）

在设置应用中按需开启。不开启这些选项，广告拦截同样有效：

- **内容过滤**：编辑推广卡片，以及预注册游戏、搜索推广、Play 短视频、短剧、设备优惠、网络漫画预览、漫画预览、影视推荐、体育和应用内容汇总栏目
- **排序搜索结果**：在手机端 Play 商店的搜索结果中添加**排序**选项，可选**下载最多**和**评分最高**
- **账号菜单**：通知角标、帮助和反馈、个性化设置、Play Points 提醒、通知和优惠、付款和订阅、实验性功能、内容库、Play Pass、Google AI 方案
- **管理应用和设备**：Play 保护机制、设备同步、评分与评价、您的贡献，以及更新页面中的自动更新提醒
- **导航栏**：游戏、应用、图书和「我」标签页，极简搜索主页，以及 Play 商店启动时打开的标签页
- **Play 商店更新**：阻止 Play 商店自动更新自身，其他应用仍可正常更新

可以从应用抽屉打开设置，也可以在 Xposed 管理器中点击本模块打开。更改在点击**应用并重启 Play 商店**后生效。桌面图标可以在**外观与图标**中隐藏。

Google 经常改动 Play 商店的这些界面。如果某个过滤项在你的 Play 商店版本上找不到目标，它不会起作用，对应界面与未安装模块时相同。如果 Play 商店在两分钟内崩溃三次，模块会关闭可选过滤项并显示提示。广告拦截不受影响，下次点击**应用并重启 Play 商店**后，可选过滤项会重新开启。

## 兼容性

状态说明：`supported` 支持，`unsupported` 不支持，`untested` 未测试。

| Play 商店版本 | 版本代码 | 状态 |
| --- | ---: | --- |
| 41.9.18-XX | 841918XX | unsupported |
| 42.9.17-XX | 842917XX | unsupported |
| 43.9.18-XX | 843918XX | supported |
| 44.9.20-XX | 844920XX | supported |
| 45.9.19-XX | 845919XX | supported |
| 46.9.20-XX | 846920XX | supported |
| 47.0.13-XX | 847013XX | supported |
| 47.6.28-XX | 847628XX | supported |
| 48.5.23-XX | 848523XX | supported |
| 49.9.19-XX | 849919XX | supported |
| 49.9.21-XX | 849921XX | untested |
| 50.1.33-XX | 850133XX | supported |
| 50.7.37-XX | 850737XX | supported |
| 51.0.19-XX | 851019XX | supported |
| 51.9.18-XX | 851918XX | supported |
| 52.2.25-XX | 852225XX | supported |
| 52.3.32-XX | 852332XX | supported |
| 52.4.41-XX | 852441XX | supported |
| 52.5.22-XX | 852522XX | supported |
| 52.6.26-XX | 852626XX | supported |
| 52.7.34-XX | 852734XX | supported |
| 52.8.55-XX | 852855XX | supported |
| 53.0.27-XX | 853027XX | supported |
| 53.3.21-XX | 853321XX | supported |
| 53.4.23-XX | 853423XX | supported |
| 54.4.11-XX | 854411XX | supported |

可以在 Play 商店 → 设置 → 关于中查看版本，也可以运行：

```
adb shell dumpsys package com.android.vending | grep -E 'versionName|versionCode'
```

未列出的版本通常也能使用，因为模块会适应 Play 商店各版本之间的变化。如果出现赞助内容，请[提交 Issue](https://github.com/hxreborn/playstore-adblock/issues)，并附上版本名称和版本代码。

## 相关项目

也不喜欢 Google Discover、桌面负一屏或 Google 新闻中的广告？可以试试姊妹模块 <a href="https://github.com/hxreborn/discover-ads-filter"><img src="https://raw.githubusercontent.com/hxreborn/playstore-adblock/master/assets/discover-ads-filter.png" height="16" alt=""> discover-ads-filter</a>。

## 许可证

[![GPL-3.0-only](https://img.shields.io/badge/LICENSE-GPL--3.0--only-%23A42E2B?style=for-the-badge&logo=gnu&logoColor=white&logoPosition=right)](https://github.com/hxreborn/playstore-adblock/blob/master/LICENSE)
