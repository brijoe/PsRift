# PsRift · PS游隙

**掌机优先的 PS5 串流客户端。**简洁的原生界面、实体手柄操作，支持简体中文和 English。

**A handheld-first PS5 streaming client.** Native interfaces, gamepad-first interaction, and Simplified Chinese / English support.

> **Development preview — `0.3.0-preview.1` candidate**
> Android 局域网串流已接入真实内核，用户已确认 PS5 出图及局域网待机唤醒。音频、实体按键修复效果、性能与长期稳定性尚未完整验收。SteamOS 当前是调用 Chiaki-ng 的原生启动器，不是独立协议客户端，也没有 SteamOS 真机验证。此说明不是稳定版或兼容认证承诺。

[Architecture](docs/Architecture.md) · [Build](docs/Building.md) · [Testing & evidence](docs/Testing.md) · [Release process](docs/ReleaseProcess.md) · [Changelog](CHANGELOG.md)

## 核心迁移方向 / Core migration

用户已选择以 [PeaSyo-rs](https://github.com/Geocld/PeaSyo-rs) 为下一代核心。当前公开仓库仅含说明和图片，没有 Rust 核心源码、构建清单或许可证，也未找到公开 crate/SDK。**迁移尚未实现**；需要作者提供可集成源码或有授权的 SDK。现有实现仅作为可回退基线保留，不冒称已换核心，不自动覆盖掌机。详见[核验结果与接入前置条件](docs/PeaSyoRsMigration.md)。Release 继续暂停。

## 现有可回退平台状态 / Existing rollback platform status

| Platform | Implementation | Evidence and limits |
|---|---|---|
| **Android · ARM64** | 原生 Kotlin/Compose 启动界面；独立原生 Surface 会话页；Chiaki/Momiji JNI 音视频与输入内核 | Retroid Pocket 6、Android 13：用户确认真实出图与 LAN 待机唤醒。音频、完整实体键覆盖、被动视频性能已采样但有丢包/帧间隔尖峰，详见性能报告；高动态游戏仍待验收。 |
| **SteamOS / Linux** | Qt 6 / QML 原生手柄前端，通过已核实的 Chiaki-ng CLI 启动外部串流进程 | 集成预览；配对、解码和串流输入由 Chiaki-ng 持有。没有 SteamOS/x86-64 掌机实测，不能把 ARM64 主机编译等同于 Steam Deck 兼容。 |
| **HTML interaction study** | 可离线打开的双语交互稿与 JavaScript 会话模型 | 设计与回归工具，不连接 PS5，不是第三种串流后端。 |

## Android：现在能做什么

- 自动搜索同一网络的 PS5；“手动添加”仅作备用。
- 在用户选择的外部浏览器登录 Sony；支持 Custom Tabs 的浏览器提供 **✓ / 完成登录**动作，回传后读取 Account ID。它仍需最后点一次，不宣称 Sony 自动唤回第三方 App。
- 使用 PS5 显示的当次 **8 位码**配对；凭据保存在 Android Keystore 支持的加密存储中。
- 连接已开机主机，或在主机允许网络开机时从待机状态唤醒；完全关机不支持。
- 原生 H.264 视频 Surface、原生音频、标准按键 / 摇杆 / 扳机 / HAT 十字键输入路径，PS 键及触摸板入口。
- 串流页的状态、菜单和统计 HUD 与视频层分离。统计来自内核，未知或过期数据显示为不可用；连接 RTT **不是端到端输入延迟**。

真实音频、每个实体控制器功能和 HUD 测量有效性需要独立确认。设置中的旧“界面演示”不代表真实连接成功。

### 第一次使用 / First connection

1. PS5 开启 **Remote Play**，掌机与主机连接同一局域网。
2. 在 PsRift 进入配对，选择浏览器并在 Sony 页面自行登录。不要把密码、验证码或成功网址发到 Issue。
3. 登录成功后点浏览器工具栏 **✓** 或菜单 **完成登录**。不支持此动作的浏览器可切换；手动网址回传仅为明确提示后的备用方式。
4. 选择搜索到的 PS5，输入主机 **设置 → 系统 → 远程游玩 → 连接设备**显示的 8 位码。
5. 配对后连接，分别检查画面、声音和实体按键。待机唤醒还需主机开启“与互联网保持连接”和“允许通过网络启动 PS5”。

无需 Root、全局按键劫持或修改官方 App。PSN 外网连接、HDR、麦克风上行、高级触觉与全游戏触摸板兼容性目前不作承诺。

## Get started with the source

```sh
git clone --recurse-submodules https://github.com/brijoe/PsRift.git
cd PsRift
```

- [Building](docs/Building.md)：Android、Qt 前端及交互稿构建条件。
- [Testing](docs/Testing.md)：本地测试、真机验证、性能口径和已知证据。
- [Release process](docs/ReleaseProcess.md)：签名预发布、校验和、源码与许可证交付。

当前 Android 构建正在迁移到 Compose 启动界面，使用预发布 Compose / Material 依赖；升级与渲染行为需要额外回归。不要把构建成功、测试计数或用户一次出图当作所有机型、所有游戏或性能认证。

## Architecture at a glance

```text
Android Compose launcher → pairing / preferences
                         → native Surface session UI → JNI → Chiaki/Momiji
SteamOS Qt/QML frontend  → validated argv / QProcess  → external Chiaki-ng
HTML study              → JavaScript model          → simulation only
```

两端共享产品语义和验收规则，不声称运行同一个跨平台协议 SDK。详见 [Architecture](docs/Architecture.md)。

## License, provenance & privacy

PsRift follows the [GNU AGPLv3 with the upstream OpenSSL additional permission](COPYING). At the user's request Android is now aligned to **unmodified official Momiji v1.1.5 ARM64 JNI** (`932bf0dc…`), with corresponding source pinned to `126bb0da0851a6260237cc8fc0b39ebb40a66a62`. The [backend manifest](android/native/BackendManifest.json) is authoritative for current artifact identity. The earlier v1.1.4 reference rollback and rebuilt audio-unlock/diagnostic experiments remain history; no local native patches are applied to v1.1.5. Official artifact verification and historical build limits are recorded in [Building](docs/Building.md#native-backend-provenance) and [Native rebuild](docs/NativeRebuild.md).

A historical rebuilt-library run on RP6 recorded481 audio underflow callbacks and81792 missing audio sample frames. The official v1.1.5 backend does not expose those experimental diagnostics. Its upstream change targets freezing/non-response when leaving a stream, not a demonstrated cure for playback stutter. **Audio/video stutter remains unresolved.** The v1.1.5 package built and installed on RP6; its actual installed APK was pulled and the native-entry hash matched, and14backend checks passed. No automatic reconnect, console rest or data clearing was performed. These checks do not verify playback improvement; see [Testing](docs/Testing.md). GitHub version publication remains paused.

No Sony passwords are collected by PsRift. Native development logs may still include device/network metadata; do not publish raw logcat, credentials, console keys or OAuth success URLs. AGPL permits some commercial uses subject to its terms; it is not an unrestricted closed-source/OEM license. Distribution, trademarks and dependency notices require their own review.

**Not affiliated with, endorsed by, or certified by Sony Interactive Entertainment.** PlayStation and related names belong to their respective owners.

## Design history

The [original proposal](docs/方案.md), [research sources](docs/调研来源.md), [early implementation notes](docs/实现状态.md), [LAN integration notes](docs/真实串流接入.md), [browser compatibility study](docs/浏览器登录兼容性.md), [D-pad fix](docs/十字键修复.md) and [wake notes](docs/待机唤醒.md) are retained as **historical / milestone records**. Some describe earlier pending features; use [Testing](docs/Testing.md) for current evidence.

[Earlier native screenshots](docs/images/PsRiftGlassChinese.png) and the [HTML study](ui/PsRift-交互稿-v1.html) are historical designs, **not screenshots of the current Compose preview**. Current release screenshots should only be added after the exact release build is captured.
