# FlSurfing v1.0.0

> First release: a root-based Clash control panel for Android, with the shell-injection, timing, and UI-stability defects fixed before shipping.

## What's in this line

- Dashboard, proxies, connections, rules, and logs against a local Clash core over root.
- Subscription pull with `clash -t` validation before anything is written; a failed pull keeps the old URL.
- App filter (per-app routing), config overrides, quick-settings tile.

## What's New

### IPv6 and REJECT QUIC toggles

The config page now exposes both overrides and actually applies them: YAML transforms run as pure Kotlin functions (idempotent, indentation-preserving), the result is validated with `clash -t` before it lands, then hot-reloaded.

### Subscription URL hardening

Reading the stored subscription URL checks the root exit code and requires an http/https prefix — an `su` error message no longer shows up inside the subscription input box on non-rooted devices.

## Fixes

- Root shell commands pass arguments safely quoted: subscription tokens containing `$`, backticks, quotes, or semicolons are no longer expanded or truncated by the shell.
- Quick-settings tile no longer crashes on Android 8.x (API 26–28): `Tile.subtitle` calls are guarded behind API 29.
- Single-node speed test shows "timeout" instead of "-1ms"; error response bodies are read correctly and the client timeout no longer cuts off slow nodes before the server answers.
- Group speed test counts only reachable nodes.
- App-filter list no longer reorders under your finger when toggling a switch; rules/logs lists have stable keys so refreshes don't reset scroll.
- Config-override reads are no longer truncated at 120 lines, so the settings page reflects the real config.
- Byte formatting is locale-independent (no more `1,5KB`) and supports TB.

## Verification

- Tests: ./gradlew testDebugUnitTest 53 pass, 0 fail, 0 errors (each fix landed red-first).
- Emulator acceptance (API 34, x86_64): install, launch, tile add/click, filter-list order stability, IPv6/QUIC toggles, non-root error paths — all exercised with zero FATAL in logcat. API 26–28 negative path is guarded in code but not runtime-tested (no image available); root-dependent core flows are untested on this emulator (no root).
- APK below is a debug-signed universal build (all four ABIs), versionName 1.0.0 / versionCode 1.
- APK SHA-256: `c0a6244cf649d3fba74e14b1b099765e9908732ec30d278a0d5a59a48ba46b6f`

---

# FlSurfing v1.0.0

> 首个发布:基于 root 的安卓 Clash 控制面板,发布前修完 shell 注入、时序与 UI 稳定性缺陷。

## 本线能力

- 经 root 对接本地 Clash 核心:仪表盘、节点、连接、规则、日志。
- 订阅拉取先过 `clash -t` 校验再落盘;拉取失败保留旧 URL。
- 应用分流、配置覆写、快捷设置磁贴。

## 新增

### IPv6 与 REJECT QUIC 开关

配置页现在真的提供并应用这两个覆写:YAML 变换以纯 Kotlin 函数执行(幂等、保缩进),结果经 `clash -t` 校验后落盘并热重载。

### 订阅 URL 读取加固

读取已存订阅 URL 时校验 root 退出码并要求 http/https 前缀——无 root 设备上 `su` 错误文本不再回显进订阅输入框。

## 修复

- root shell 命令参数安全引号传参:含 `$`、反引号、引号、分号的订阅 token 不再被 shell 展开或截断。
- 快捷设置磁贴在 Android 8.x(API 26–28)不再崩溃:`Tile.subtitle` 调用加 API 29 门槛。
- 单节点测速超时显示"超时"而非"-1ms";错误响应体正确读取,客户端超时不再先于服务端掐断慢节点。
- 组测速只统计可用节点。
- 应用分流列表拨开关不再在手指下重排;规则/日志列表加稳定 key,刷新不再丢滚动位置。
- 配置覆写读取不再被 120 行截断,配置页与真实配置一致。
- 流量格式化与地区无关(不再出现 `1,5KB`)并支持 TB 档。

## 验证

- 测试:./gradlew testDebugUnitTest 53 通过 0 失败 0 错误(每项修复先红后绿)。
- 模拟器验收(API 34,x86_64):安装、启动、磁贴添加/点击、分流列表顺序稳定、IPv6/QUIC 开关、无 root 错误路径全部实证,logcat 零 FATAL。API 26–28 负路径有代码门槛但未做运行时实测(无镜像);依赖 root 的核心链路在本模拟器未测(无 root)。
- 下方 APK 为 debug 签名通用包(四 ABI),versionName 1.0.0 / versionCode 1。
- APK SHA-256:`c0a6244cf649d3fba74e14b1b099765e9908732ec30d278a0d5a59a48ba46b6f`