# PsRift · PS游隙

A handheld-first PS5 streaming client for Android and SteamOS, focused on intuitive UI, gamepad navigation, and Chinese/English support. **Android LAN development build: real Chiaki/Momiji backend integrated; live PS5 pairing, video/audio and controller validation are pending. SteamOS remains planned.**

面向 **Android 掌机与 SteamOS 掌机**的 PS5 Remote Play 项目。Android `0.2.1-login-dev` 已接入真实 Chiaki/Momiji 内核，包含 Sony 浏览器登录取得 Account ID、局域网配对、原生音视频与手柄回传接口；**主机真实配对/出图/音频/输入尚待验证，不能将内核加载测试视作串流成功。**

[真实串流接入与测试边界](docs/真实串流接入.md) · [浏览器登录兼容性](docs/浏览器登录兼容性.md) · [AGPLv3 与附加许可](COPYING)

登录不依赖Chrome品牌：可选择本机声明支持Custom Tabs的HTTPS浏览器，登录后点工具栏✓或“完成登录”返回PsRift。普通浏览器使用前会明确提示手动备用回传限制。19项掌机合成回传检查与12项浏览器能力策略检查通过；真实Sony授权交换仍待用户验证。

## Android 原生测试版

优先适配 Retroid Pocket 6（Android 13、1920×1080 横屏）。原生 Activity / Views，包含真实配对入口、H.264/60fps 视频 Surface、原生音频、标准手柄回传、触屏触摸板、PS 键与退出确认。已加入网络权限；浏览器认证、Account ID 与配对信息处理说明见 [真实串流接入](docs/真实串流接入.md)。

构建与测试说明见 [Android 模块](android/README.md)。开发版已安装，12项JNI/授权回调检查通过；配对页面可启动。**尚未完成 Sony 登录及 PS5 真实会话验证，不承诺已有出图、音频或手柄实测结果。**

玻璃风格原生版已完成 94 项真机 instrumentation 检查（程序注入按键，不等于实体手柄实测）。[中文原生首页](docs/images/PsRiftGlassChinese.png) · [English native home](docs/images/PsRiftGlassEnglish.png) · [图标](design/PsRiftIcon.png)

![PsRift native Android preview](docs/images/PsRiftGlassChinese.png)


## Source & validation

- `android/`: native Java/Kotlin Android client, real LAN pairing/session bridge, encrypted console storage, language preferences and input handling. Streaming validation is pending.
- `core/`: JavaScript session controller, generation-safe events, bilingual messages and input handling; now used by the HTML prototype.
- `adapters/`: validated native streaming bridge contracts only; no working Remote Play bridge is supplied.
- `ui/src/`: editable HTML template and UI source, bundled into the self-contained prototype.
- `docs/`: research, UX specification and implementation boundaries.

Run `npm ci`, `npm test`, and `npm run build` for the shared core and offline prototype. `npm run check:build` verifies that the committed generated HTML matches its source. To check the UI, run `npm --prefix ui ci`, `npx --prefix ui playwright install chromium --only-shell`, then `npm run test:ui`. Browser system dependencies may be required. Physical sticks/triggers and real PS5 streaming remain unverified.

Not affiliated with or endorsed by Sony Interactive Entertainment.


## 先看交互稿

- [可点击双语原型](ui/PsRift-交互稿-v1.html)：浏览器打开，支持中英切换、键盘和标准 Gamepad API 导航（手柄未真机验证）。
- [四屏总览](ui/previews/PsRift-UI-overview.png)：首页、连接、快捷面板、退出。
- [英文首页](ui/previews/home-en.png)。
- [使用与评审说明](ui/交互稿说明.md)。

原型无联网、无真实配对 / 唤醒 / 输入；风景为 CSS 占位。网页自动测试通过双语主流程及 24 组布局检查，不能替代原生和掌机硬件验证。

## 决策摘要

- 不从零逆向串流协议；优先复用 Chiaki 系列及其上游改进。
- SteamOS：以 Chiaki-ng 为基线，优先小补丁 / 上游贡献，而非另起完整引擎。
- Android：对 Momiji、Chiaki-ng Android 相关分支做安全、构建和真机验证后选型；PXPlay 作商业体验基准。
- **产品核心是重做 UI 与交互体验，而非仅补齐按键支持。**现有软件即使串流正常、手柄可用，也不能视为体验验收通过。
- **首版支持简体中文（zh-CN）与英文（en），两端一致。**首次跟随系统，可在设置中切换并保存；完整覆盖界面、状态、向导、按键提示和错误说明。
- 设计先行：先验证首页、连接反馈、串流快捷面板、触摸板替代、退出与恢复的完整手柄路径，再投入内核整合。
- 两个平台共享信息架构、视觉规范、状态机和配置语义，不强求一套视频渲染 / UI 代码跑所有平台。
- 第一阶段只承诺明确机型上的局域网 720p/1080p、30/60fps SDR 验证。外网、HDR、高级触觉均单独验收。
- 若现有软件加配置已满足需求，则停止重造客户端，交付配置与适配成果。

## 文档

- [完整中文方案](docs/方案.md)：研究结论、交互、架构、范围、成本与风险。
- [资料与证据](docs/调研来源.md)：截至 2026-11-28 的一手来源、版本与不确定性。
- [验证清单](docs/验证计划.md)：可以逐项执行的 Go / No-Go 检查。

## 当前明确与待确认

已明确：支持 Android 掌机和 SteamOS 掌机；掌机自身按键可操作；目标为串流用户自己的 PS5，而不是实现 PS Plus 云游戏。

已明确：Android 优先，当前真机为 Retroid Pocket 6、Android 13。待确认：PS5 固件、局域网还是外网优先、SteamOS 样机、个人自用还是公开发行、是否接受 AGPL 开源派生路线。

已开展：GitHub 源码推送、Android 原生 UI 测试版构建与安装。未开展：索尼账号登录、PS5 主机配对、真实串流性能测试、外网端口调整、付费软件购买。

## 开发组织建议

本仓库先保存产品决策和验收资料。选型通过后再接入上游仓库，冻结准确 commit、保留全部版权及许可证，并建立补丁集和可复现构建。

不要将一个 UI 原型称为串流客户端，不要把研究中的“有源码 / 有 API”称为“已验证兼容”。项目名待查重；不使用索尼官方 Logo，不暗示官方授权。
