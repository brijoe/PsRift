# PsRift SteamOS launcher preview / 原生启动器预览

**This is a native Qt Quick / C++ launcher, not a second streaming engine.** It opens a separate, user-installed Chiaki-ng process. Video, audio, pairing, PSN sign-in, console wake, PS/touchpad controls and safe disconnect remain Chiaki-ng's responsibility. No SteamOS hardware or end-to-end streaming result has been recorded by this module.

这是原生 Qt6/C++ 界面，不是网页套壳。当前只实现中英文启动器：设置后端、读取已注册主机名称、确认昵称与地址后启动 Chiaki-ng。**它不等于 PsRift 全功能 SteamOS 客户端**，不显示假在线状态、假画面或虚构延迟。

## What was actually verified in upstream source

Source baseline: **Chiaki-ng v1.10.1**, not an unspecified moving latest.

- [`gui/src/main.cpp`](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/gui/src/main.cpp) declares positional `stream nickname host`, `list`, `--profile`, `--fullscreen` and `--exit-app-on-stream-exit`.
- That parser uses `ParseAsPositionalArguments` after the first positional. Therefore all options are deliberately **before** `stream` or `list`.
- `stream` resolves the exact registered nickname from Chiaki-ng settings and takes the supplied host. PsRift does not provide `--registkey`, `--morning` or `--passcode`; secrets never appear on its command line.
- `list` prints `Host: <nickname> `. It is not JSON, does not supply console addresses, and may be ambiguous when registrations have duplicate names. The launcher lets the user choose/verify the address; automatic discovery is **not implemented here**.
- [Installation docs](https://chiaki-ng.github.io/chiaki-ng/setup/installation/) identify the Flathub application `io.github.streetpea.Chiaki4deck`.
- [Controller documentation](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/docs/setup/controlling.md) documents `Ctrl+Q` as clean backend quit and `Ctrl+O` as its stream menu. **No external graceful-stop IPC/CLI was verified**, so this launcher does not kill a streaming process or claim a process signal safely puts the PS5 to rest.

Effective calls, with each field passed as one QProcess argv (never through `/bin/sh`):

```sh
flatpak run io.github.streetpea.Chiaki4deck --fullscreen --exit-app-on-stream-exit stream 'Living room PS5' 192.0.2.5
# Optional explicit Chiaki profile:
flatpak run io.github.streetpea.Chiaki4deck --profile Handheld list
```

`192.0.2.5` is a documentation-only TEST-NET address, not a device address. Native/AppImage mode accepts an explicit absolute executable path. The UI opens the backend without stream arguments for first-time registration/setup. It never edits Chiaki-ng settings or reads its pairing keys.

## Build

C++17, CMake >=3.16, Qt >=6.4 (`Core Gui Qml Quick QuickControls2`), SDL2 development files are required. Suggested Debian/Ubuntu build packages:

```sh
sudo apt install cmake g++ qt6-base-dev qt6-declarative-dev libsdl2-dev \
  qml6-module-qtquick qml6-module-qtquick-controls qml6-module-qtquick-layouts \
  qml6-module-qtquick-window qml6-module-qtqml-workerscript
cmake -S steamos -B steamos/build -DCMAKE_BUILD_TYPE=Release
cmake --build steamos/build --parallel 2
ctest --test-dir steamos/build --output-on-failure
./steamos/build/PsRiftSteamOS
```

No root access is required to run the launcher. SteamOS users should prefer building in a development container/another Linux machine rather than disabling the OS read-only filesystem just to install compilers. Runtime Qt/SDL and an independently installed Chiaki-ng are required; copying the executable alone is **not** a self-contained AppImage/Flatpak release.

Core command-policy tests can be compiled without Qt/SDL:

```sh
cmake -S steamos -B steamos/buildCore -DPSRIFT_BUILD_UI=OFF
cmake --build steamos/buildCore
ctest --test-dir steamos/buildCore --output-on-failure
# Or directly:
g++ -std=c++17 steamos/src/launchPolicy.cpp steamos/tests/launchPolicyTest.cpp \
  -Isteamos/src -o /tmp/PsRiftLaunchPolicyTest
/tmp/PsRiftLaunchPolicyTest
```

## Native interaction and gamepad limits

- English / Simplified Chinese can switch without re-launch; local non-secret preferences retain backend type/path, nickname, address, profile and language.
- Keyboard arrows/Tab navigate. Return activates, Escape/B returns focus. Text fields require a keyboard or Steam's on-screen keyboard; there is no claim that first-time text entry is fully gamepad-only.
- SDL2 standard controller D-pad/left stick navigates the focused launcher; A emits Return and B emits Escape. Input is not forwarded while a separate application owns focus. System Steam/QAM keys are not remapped.
- Steam Input should provide one standard gamepad or keyboard mapping, not both simultaneously; otherwise double navigation can occur. Native SDL input and Game Mode behavior remain **untested on Steam Deck/other SteamOS handhelds**.
- The handoff is a detached child process. Closing this launcher never disconnects Chiaki-ng. Its status says “handed to backend”, not “connected” or “streaming”. The “I have ended / returned” button is a user acknowledgment, not observed session state.
- Ending/resting occurs in Chiaki-ng's UI or documented clean quit control. There is intentionally no force-kill/remote-rest button in this shell.
- A bounded `list` subprocess may be terminated after a timeout; that process is registration enumeration only, never a stream.

## Validation status

The native Qt/C++ target was compiled successfully on ARM64 Ubuntu 24.04 (Android proot), using Qt 6.4.2/GCC 13.3. CTest launch-policy checks passed, and the QML application loaded with `--smoke-test` under the offscreen software backend and QML interpreter. Two QML syntax errors and missing runtime-module assumptions were found and corrected during that validation. **This is not an x86-64 binary, SteamOS hardware result or end-to-end stream test.**

For this restricted host's smoke test only:

```sh
QT_QPA_PLATFORM=offscreen QT_QUICK_BACKEND=software QV4_FORCE_INTERPRETER=1 QML_DISABLE_DISK_CACHE=1 ./steamos/build/PsRiftSteamOS --smoke-test
```

Runtime packages also include `qml6-module-qtquick-templates`, `qml6-module-qtqml` and `qml6-module-qtqml-models`. QML JIT executable memory was unavailable in proot, so interpreter mode was used rather than changing system permissions.

The no-Qt test suite checks exact verified argv order, explicit consent, option/control-character rejection, IPv6/hostname inputs, native path validation, shell-metacharacter-as-data safety and registered-name parsing.

The Qt-enabled `launcherProcess` integration test also passed on this ARM64 host: it uses an actual child executable as a fake registration backend and checks literal argv, name parsing/deduplication, clearing stale results, nonzero exit, output over64KiB, a5s timeout, recovery, and destructor cleanup. It never connects to a console or starts a real streaming backend. The CTest suite now has2passing targets. A listing failure remains failure even if a killed/oversized subprocess later exits0; closing the launcher only reaps its enumeration process, not a detached stream. Physical SDL navigation, real Chiaki-ng handoff and SteamOS hardware still require testing.

## Roadmap / not implemented

Native in-process video, cross-platform credential sync, automatic console discovery, backend version negotiation, safe session IPC, PSN authentication UI, OSK orchestration, HDR/gyro/haptics or battery tuning are not implemented by this launcher. To deliver a fully unified client later, introduce an explicit protocol/session adapter or a small maintained Chiaki-ng UI patch, with source/notice obligations reviewed. This preview deliberately does not pretend those parts exist.
