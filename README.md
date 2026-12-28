<p align="center"><img src="docs/public/guardian-v2.png" width="92" alt="FCM Guardian"></p>

# FCM Guardian

面向小米 HyperOS 的 Android 推送连接监测与恢复工具。通过 Shizuku 检查 Google Play 服务（GMS）的 Firebase Cloud Messaging（FCM）长连接，无需 Root。

[下载 v0.9.0 正式版 APK](https://github.com/aoi-soiin/FCM-Guardian/releases/download/v0.9.0/FCM-Guardian-v0.9.0.apk) · [版本与校验文件](https://github.com/aoi-soiin/FCM-Guardian/releases/tag/v0.9.0) · [反馈问题](https://github.com/aoi-soiin/FCM-Guardian/issues/new/choose) · [权限与数据](docs/public/privacy.md) · [GPL-3.0-only](LICENSE)

> **v0.9.0 正式版** · 主要验证环境为小米 17 国行、HyperOS 4 和 Android 17。其他机型的系统接口可能不同。FCM 在线不代表每条推送都会送达。

## 界面预览

[![v0.9.0 正式版的守护、诊断、记录和关于页面](https://raw.githubusercontent.com/aoi-soiin/FCM-Guardian/main/docs/public/overview-090.png)](docs/public/overview-090.png)

<sub>v0.9.0 正式版 · 小米 17 实机界面，检查时间与日志使用示例数据。点击图片可查看大图。</sub>

<details>
<summary>预览新版诊断页（开发中）</summary>

<p align="center"><img src="https://raw.githubusercontent.com/aoi-soiin/FCM-Guardian/main/docs/public/diagnostics-091.png" width="750" alt="新版诊断页概览、状态检查结果和网络检测"></p>

新版将断开、自动请求和恢复分开统计。状态检查优先显示最需要处理的项目，展开后可查看其他结果。网络检测可对比应用与 VPN 路径的 DNS 解析和 TCP 握手耗时。

<sub>开发中界面，时间使用示例数据。当前公开下载仍为 v0.9.0。</sub>

</details>

## 先检查，再决定是否开启守护

1. 准备 Android 13 或更高版本的手机，确认已安装 Google Play 服务。启动 [Shizuku](https://github.com/RikkaApps/Shizuku) 或兼容的服务。开发期间也测试过 [Shizuku+ Drop-In](https://github.com/thejaustin/ShizukuPlus)。
2. 在 Releases 中选择已发布的 APK，核对 SHA-256 后安装。公开包名为 `io.github.aoi_soiin.fcmguardian`。请勿同时开启公开版和开发版的守护。
3. 打开 Guardian 并授权 Shizuku，进入 **诊断 → 状态检查 → 开始检查**。首次安装默认不开启自动重连和系统防冻结。
4. 如需自动恢复，可在 **守护** 页单独打开 **自动重连**。建议先观察一晚。**系统防冻结** 会修改小米的 GMS 保护策略，开启前请阅读[写入范围](docs/public/privacy.md)。首页的“开启守护”会同时启用两项。
5. 如需协助排查，从 **记录** 页右上角导出诊断摘要或日志。提交 Issue 前请手动查验和脱敏。

## 使用说明

进入 **关于 → 使用说明**，点选主题查看操作步骤。无需连接 Shizuku 即可阅读。

- **守护** 查看实时连接和保护状态，设置夜间休息条件、亮屏检查与晨间检查时间。
- **诊断** 在「状态检查」查看本次结果，在「守护分析 → 查看分析详情」查看心跳和定时记录。网络检测和应用体检按需运行。
- **记录** 可按时间筛选、导出 TXT 或打包诊断信息。分享前请检查内容。

## 应用更新

进入前台时，Guardian 每 24 小时最多自动检查一次 GitHub 正式版。也可通过 **关于 → 检查更新** 随时查询。发现新版后由你决定是否下载，应用核对 SHA-256、包名、签名和版本后交给系统安装。首次更新可能需要允许 Guardian 安装应用，返回后再次点安装。

更新只接受已公开的正式版，不会下载草稿或预发布版。旧版没有此入口时，请手动下载正式版覆盖安装。

## 如何看懂结果

| 看到的现象 | 可以确认的事 | 建议 |
|---|---|---|
| GMS 已连接，TCP 已匹配 | 采样时存在连接 | 若个别应用不推送，继续查应用通知权限、后台限制及 FCM 注册 |
| 心跳请求已提交 | 广播命令已返回 | 查看后续复查，区分新登录、心跳应答和仍然离线 |
| 网络检测通过，GMS 仍断开 | 探测路径能连接端口 | 比较应用、Shell 与 GMS 路径，检查 VPN 分流或代理上游 |
| 轮询超过 120 秒 | 调度可能跨过深睡 | 在守护分析中对照清醒和深睡时长 |
| 名单请求已返回 | 系统接受了调用 | 以成员回读为准，配置记录和实时生效状态分开显示 |

## 守护策略

- **自动重连** 每 120 秒清醒时间检查连接。正常轮询连续两次未匹配且 GMS 离线时尝试心跳，失败后逐步延长重试间隔。手动重连单击执行，有两分钟冷却。
- **智能休息** 默认从 00:30 起，连续息屏达到 30 分钟才暂停自动心跳。仍在用手机时继续守护。不会主动断开在线连接。
- **晨间恢复** 默认在 07:15、07:30、07:45 检查，时间可改。已在线则跳过补救。系统允许精确定时时优先使用，否则可能延迟。
- **后台恢复** Shizuku 就绪且授权有效时，尝试恢复上次启用的任务。进程被回收后依赖系统投递，非唤醒补查可能延迟。手机重启后仍需启动 Shizuku。HyperOS 可按需允许 Guardian 自启动。
- **退出守护** 可关闭单项或点击“停止守护”。已写入的系统保护条目会保留。请避免同时运行多个 FCM 守护工具。

## 从源码构建

准备 JDK 17、Android SDK 37 和 Build Tools 37，配置 `ANDROID_HOME` 或 `local.properties`。首次构建需要下载依赖。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lint
./gradlew :app:assembleRelease
```

Windows 使用 `gradlew.bat`。调试包为 `io.local.fcmguardian.debug`。Release 任务生成未签名 APK，需要使用自己的密钥签名。不同签名无法覆盖官方发布包。

## 致谢

感谢 [HyperOS FCM Fix](https://github.com/dingwen07/hyperos-fcm-fix)（GPLv3）和 [Vigil](https://github.com/qhsailing/vigil)（MIT）提供的排查思路。Guardian 独立实现，未捆绑这两款应用。第三方依赖见 [NOTICE](NOTICE.md)。本项目与 Google、小米、Shizuku 官方均无隶属关系。
