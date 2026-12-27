<p align="center"><img src="docs/public/guardian-v2.png" width="92" alt="FCM Guardian"></p>

# FCM Guardian

面向小米 HyperOS 的 Android 推送连接监测与恢复工具。通过 Shizuku 检查 Google Play 服务（GMS）的 Firebase Cloud Messaging（FCM）长连接，无需 Root。

[下载 Beta 1 APK](https://github.com/aoi-soiin/FCM-Guardian/releases/download/v0.9.0-beta.1/FCM-Guardian-v0.9.0-beta.1.apk) · [版本与校验文件](https://github.com/aoi-soiin/FCM-Guardian/releases/tag/v0.9.0-beta.1) · [反馈问题](https://github.com/aoi-soiin/FCM-Guardian/issues/new/choose) · [权限与数据](docs/public/privacy.md) · [GPL-3.0-only](LICENSE)

> **Beta 测试中** · 主要验证环境为小米 17 国行、HyperOS 4 和 Android 17。其他机型的系统接口可能不同。FCM 在线不代表每条推送都会送达。

![连接状态和智能休息设置示意](https://github.com/aoi-soiin/FCM-Guardian/raw/refs/heads/main/docs/public/preview-v2.png)

<sub>界面示意 · 使用示例数据，实际布局随设备和字体大小变化。</sub>

[单独查看预览图](https://github.com/aoi-soiin/FCM-Guardian/blob/main/docs/public/preview-v2.png)

## 先检查，再决定是否开启守护

1. 准备 Android 13 或更高版本的手机，确认已安装 Google Play 服务。启动 [Shizuku](https://github.com/RikkaApps/Shizuku) 或兼容的服务。开发期间也测试过 [Shizuku+ Drop-In](https://github.com/thejaustin/ShizukuPlus)。
2. 在 Releases 中选择已发布的 APK，核对 SHA-256 后安装。公开包名为 `io.github.aoi_soiin.fcmguardian`。请勿同时开启公开版和开发版的守护。
3. 打开 Guardian 并授权 Shizuku，进入 **诊断 → 状态检查 → 开始检查**。首次安装默认不开启自动重连和系统防冻结。
4. 如需自动恢复，可在 **守护** 页单独打开 **自动重连**。建议先观察一晚。**系统防冻结** 会修改小米的 GMS 保护策略，开启前请阅读[写入范围](docs/public/privacy.md)。首页的“开启守护”会同时启用两项。
5. 如需协助排查，从 **记录** 页右上角导出诊断摘要或日志。提交 Issue 前请手动查验和脱敏。

## 应用更新（从 Beta 2 开始）

在 **关于 → 检查更新** 手动查询 GitHub Releases，包括测试版。公开版可下载新版本，核对 SHA-256、包名、签名及版本后交给系统安装。首次安装更新时可能需要允许 Guardian 安装应用，返回后再次点安装。开发版可从本地选择同签名的开发包。Beta 1 需先手动升级。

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
