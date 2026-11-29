import QtQuick
import QtQuick.Controls
import QtQuick.Layouts

ApplicationWindow {
    id: window
    visible: true
    width: 1280; height: 800
    minimumWidth: 760; minimumHeight: 560
    title: "PsRift · SteamOS launcher preview"
    color: "#0c1429"
    property string language: "en"
    function t(zh, en) { return language === "zh" ? zh : en }
    function save() { launcher.savePreferences(flatpak.checked, executable.text, nickname.text, host.text, profile.text, language) }
    function navigate(event) {
        if (event.key === Qt.Key_Down || event.key === Qt.Key_Up) {
            let items = [connectButton, setupButton, refreshButton, returnedButton, names, nickname, host, profile, flatpak, executable, languageButton, closeButton]
            let current = window.activeFocusItem
            let index = -1
            for (let i=0; i<items.length; ++i) if (items[i] === current || items[i].activeFocus) { index=i; break }
            let step = event.key === Qt.Key_Down ? 1 : -1
            for (let j=1; j<=items.length; ++j) {
                let n=(index+step*j+items.length*2)%items.length
                if (items[n].enabled && items[n].visible) { items[n].forceActiveFocus(); break }
            }
            event.accepted=true
        }
    }
    Component.onCompleted: {
        let p=launcher.preferences()
        language=p.language;flatpak.checked=p.flatpak;executable.text=p.executable;nickname.text=p.nickname;host.text=p.host;profile.text=p.profile
        connectButton.forceActiveFocus()
    }
    onClosing: {
        if (launcher.running) {
            close.accepted=false
            exitDialog.open()
        }
    }
    Rectangle {
        anchors.fill: parent
        gradient: Gradient { GradientStop { position: 0; color: "#19354b" } GradientStop { position: 0.6; color: "#17233d" } GradientStop { position: 1; color: "#302344" } }
    }
    ColumnLayout {
        anchors.fill: parent; anchors.margins: 32; spacing: 16
        RowLayout {
            Label { text: "PsRift"; color: "#eff7ff"; font.pixelSize: 30; font.bold: true; Layout.fillWidth: true }
            Button { id: languageButton; text: language === "zh" ? "English" : "简体中文"; onClicked: { language=language === "zh"?"en":"zh";save() } Keys.onPressed: e => window.navigate(e) }
            Button { id: closeButton; text: window.t("退出", "Exit"); onClicked: window.close(); Keys.onPressed: e => window.navigate(e) }
        }
        Label { text: window.t("SteamOS 启动器预览 · 串流由独立 Chiaki-ng 窗口完成", "SteamOS launcher preview · Streaming runs in a separate Chiaki-ng window"); color: "#c1d4e6"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
        RowLayout {
            spacing: 24; Layout.fillHeight: true
            ColumnLayout {
                Layout.preferredWidth: 330; Layout.maximumWidth: 400; Layout.alignment: Qt.AlignTop
                Label { text: window.t("准备好，连接主机。", "Ready for your console."); font.pixelSize: 28; color: "#f0f6ff"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
                Label { text: window.t("首次请在 Chiaki-ng 内登录、配对并验证。这里不读取密钥，也不会模拟画面。", "First sign in, register and validate in Chiaki-ng. This launcher does not read keys or simulate video."); color: "#b9cce0"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
                Button { id: connectButton; text: window.t("连接 · 打开后端", "Connect · Open backend"); Layout.fillWidth: true; enabled: !launcher.running; onClicked: confirmDialog.open(); Keys.onPressed: e => window.navigate(e) }
                Button { id: setupButton; text: window.t("在 Chiaki-ng 配对 / 设置", "Pair / configure in Chiaki-ng"); Layout.fillWidth: true; enabled: !launcher.running; onClicked: { save();launcher.setup(flatpak.checked,executable.text,profile.text) } Keys.onPressed: e => window.navigate(e) }
                Button { id: refreshButton; text: window.t("读取已注册主机名称", "Read registered console names"); Layout.fillWidth: true; enabled: !launcher.running; onClicked: launcher.refreshNames(flatpak.checked,executable.text,profile.text); Keys.onPressed: e => window.navigate(e) }
                Button { id: returnedButton; visible: launcher.running; text: window.t("我已在后端结束 / 返回", "I have ended / returned from backend"); Layout.fillWidth: true; onClicked: launcher.backendReturned(); Keys.onPressed: e => window.navigate(e) }
                Label { text: window.t("串流中请在 Chiaki-ng 的菜单内断开或待机。此壳没有优雅停止接口，不提供强杀按钮。", "Disconnect or rest your console using Chiaki-ng's own menu. This shell has no graceful-stop interface and does not offer process killing."); color: "#b9cce0"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
            }
            ScrollView {
                Layout.fillWidth: true; Layout.fillHeight: true; contentWidth: availableWidth
                ColumnLayout {
                    width: parent.width; spacing: 8
                    Label { text: window.t("Chiaki-ng 已注册名称（必须精确一致）", "Registered Chiaki-ng nickname (exact match)"); color: "white"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
                    ComboBox { id: names; model: launcher.registeredNames; Layout.fillWidth: true; onActivated: nickname.text=currentText; Keys.onPressed: e => window.navigate(e) }
                    TextField { id: nickname; placeholderText: window.t("主机昵称", "Console nickname"); Layout.fillWidth: true; selectByMouse: true; Keys.onPressed: e => window.navigate(e) }
                    Label { text: window.t("主机地址 / 主机名", "Console address / hostname"); color: "white" }
                    TextField { id: host; placeholderText: "192.0.2.5"; Layout.fillWidth: true; selectByMouse: true; Keys.onPressed: e => window.navigate(e) }
                    Label { text: window.t("后端配置档（可留空）", "Backend profile (optional)"); color: "white" }
                    TextField { id: profile; Layout.fillWidth: true; selectByMouse: true; Keys.onPressed: e => window.navigate(e) }
                    CheckBox { id: flatpak; text: window.t("使用已安装的 Flathub Chiaki-ng", "Use installed Flathub Chiaki-ng"); checked: true; Layout.fillWidth: true; Keys.onPressed: e => window.navigate(e) }
                    TextField { id: executable; visible: !flatpak.checked; placeholderText: window.t("本机 / AppImage 绝对路径", "Native / AppImage absolute path"); Layout.fillWidth: true; Keys.onPressed: e => window.navigate(e) }
                    Label { text: window.t("地址输入仅为启动器MVP；尚未接入自动发现。不要填写密码、Token或配对密钥。", "Address entry is a launcher-MVP limitation; discovery is not integrated. Do not enter passwords, tokens or pairing keys."); color: "#b9cce0"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
                }
            }
        }
        Label {
            Layout.fillWidth: true; wrapMode: Text.WordWrap; color: "#d5edff"
            text: {
                let codes={
                    "idle": window.t("就绪 · 尚未建立串流", "Ready · No stream established"),
                    "backend-open": window.t("已交给后端 · 未确认连接 / 视频状态", "Handed to backend · Connection / video not verified"),
                    "missing-backend": window.t("未找到 Chiaki-ng。请先从 Flathub 安装或选择可执行文件。", "Chiaki-ng not found. Install from Flathub or select its executable."),
                    "launch-failed": window.t("无法启动后端，请检查路径与权限。", "Cannot start backend. Check its path and permissions."),
                    "already-running": window.t("后端已交接，请先在后端结束再确认返回。", "Backend was handed off. End there before confirming return."),
                    "listing": window.t("正在读取后端注册名称…", "Reading backend registrations…"),
                    "list-failed": window.t("读取失败，请先在后端完成注册并核对版本。", "Cannot read names. Register in the backend and check its version."),
                    "names-ready": window.t("已读取名称；请核对主机地址。", "Names loaded. Verify the console address."),
                    "no-registrations": window.t("未找到注册记录，请先打开后端配对。", "No registrations found. Open the backend to pair first.")
                }
                return codes[launcher.status] || window.t("输入无效，请核对名称、地址与路径。", "Invalid input. Check nickname, address and executable path.")
            }
        }
        Label { text: window.t("方向键 / 左摇杆 导航 · A 确认 · B 返回 · 文字输入需键盘 / Steam屏幕键盘", "D-pad / left stick Navigate · A Select · B Back · Text entry needs keyboard / Steam OSK"); color: "#94adc4"; wrapMode: Text.WordWrap; Layout.fillWidth: true }
    }
    Dialog {
        id: confirmDialog; anchors.centerIn: parent; width: Math.min(540,window.width-60); modal: true
        title: window.t("启动独立 Chiaki-ng 会话？", "Start a separate Chiaki-ng session?")
        standardButtons: Dialog.Ok | Dialog.Cancel
        Label { width: parent.width; text: window.t("仅启动已注册主机；本页面不证明主机已连接。退出和待机由后端处理。", "Launch a registered console only. This page cannot confirm connectivity. Ending/rest is handled by the backend."); wrapMode: Text.WordWrap }
        onAccepted: { save();launcher.launch(flatpak.checked,executable.text,nickname.text,host.text,profile.text,true) }
    }
    Dialog {
        id: exitDialog; anchors.centerIn: parent; width: Math.min(540,window.width-60); modal: true
        title: window.t("关闭启动器？", "Close launcher?")
        standardButtons: Dialog.Ok | Dialog.Cancel
        Label { width: parent.width; text: window.t("Chiaki-ng 会继续运行。关闭此壳不会断开串流或让PS5待机。", "Chiaki-ng will keep running. Closing this shell does not disconnect the stream or rest your PS5."); wrapMode: Text.WordWrap }
        onAccepted: { launcher.backendReturned();window.close() }
    }
    Shortcut { sequence: "Escape"; enabled: !confirmDialog.visible && !exitDialog.visible; onActivated: { connectButton.forceActiveFocus() } }
}
