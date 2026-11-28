// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.brijoe.psrift.stream.ConsoleStore
import io.github.brijoe.psrift.stream.PairingActivity
import io.github.brijoe.psrift.stream.RealStreamActivity
import java.util.Locale

/** Compose application shell. Native Surface/session lifecycle remains outside recomposition. */
class ComposeHomeActivity : ComponentActivity() {
    var page by mutableStateOf("home")
        private set
    var inputText by mutableStateOf("")
        private set
    var axisText by mutableStateOf("")
        private set
    private var refreshToken by mutableIntStateOf(0)
    private var exitRequested by mutableStateOf(false)
    private var forgetRequested by mutableStateOf(false)
    private var moveFocus: ((FocusDirection) -> Unit)? = null
    private var lastAxisAt = 0L
    private val prefs get() = getSharedPreferences("psRiftPreferences", MODE_PRIVATE)
    private val zh get() = resources.configuration.locales[0].language == "zh"
    private fun t(chinese: String, english: String) = if (zh) chinese else english

    override fun attachBaseContext(base: Context) {
        val language = base.getSharedPreferences("psRiftPreferences", MODE_PRIVATE).getString("language", "system")
        val context = if (language == "system") base else base.createConfigurationContext(Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language ?: "en"))
        })
        super.attachBaseContext(context)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = savedInstanceState?.getString("page")?.takeIf { it in setOf("home", "settings", "controls", "about") } ?: "home"
        window.statusBarColor = android.graphics.Color.rgb(13, 22, 39)
        window.navigationBarColor = android.graphics.Color.rgb(13, 22, 39)
        window.decorView.systemUiVisibility = 5894
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (exitRequested) exitRequested = false
                else if (forgetRequested) forgetRequested = false
                else if (page != "home") navigate("home") else exitRequested = true
            }
        })
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xffbbdcff), surface = Color(0xff182942), onSurface = Color(0xffedf4ff))) {
                App()
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("page", page); super.onSaveInstanceState(outState) }
    override fun onResume() { super.onResume(); refreshToken++ }
    override fun onPause() { inputText = ""; axisText = ""; lastAxisAt = 0; super.onPause() }
    override fun onDestroy() { moveFocus = null; super.onDestroy() }
    private fun navigate(target: String) { page = target; inputText = ""; axisText = ""; lastAxisAt = 0 }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_POWER) return super.dispatchKeyEvent(event)
        if (page == "controls") inputText = "${KeyEvent.keyCodeToString(code)} · ${if(event.action == KeyEvent.ACTION_DOWN) t("按下", "DOWN") else t("松开", "UP")} · ${event.repeatCount}"
        if (code == KeyEvent.KEYCODE_BUTTON_B) { if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed(); return true }
        if (code == KeyEvent.KEYCODE_BUTTON_A) return super.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_DPAD_CENTER, event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
        return super.dispatchKeyEvent(event)
    }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (page == "controls") {
            axisText = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y)
                .joinToString("   ") { "${MotionEvent.axisToString(it).removePrefix("AXIS_")} ${String.format(Locale.ROOT, "%+.2f", event.getAxisValue(it))}" }
            return true
        }
        val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val x = if (kotlin.math.abs(hx) > .5f) hx else event.getAxisValue(MotionEvent.AXIS_X)
        val y = if (kotlin.math.abs(hy) > .5f) hy else event.getAxisValue(MotionEvent.AXIS_Y)
        if (kotlin.math.abs(x) < .55f && kotlin.math.abs(y) < .55f) { lastAxisAt = 0; return true }
        if (lastAxisAt != 0L && event.eventTime - lastAxisAt < 200) return true
        lastAxisAt = event.eventTime
        moveFocus?.invoke(if(kotlin.math.abs(x)>kotlin.math.abs(y)) if(x<0) FocusDirection.Left else FocusDirection.Right else if(y<0) FocusDirection.Up else FocusDirection.Down)
        return true
    }

    @Composable private fun App() {
        val focusManager = LocalFocusManager.current
        DisposableEffect(focusManager) { moveFocus = { focusManager.moveFocus(it) }; onDispose { moveFocus = null } }
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xff123148), Color(0xff111f37), Color(0xff302347))))) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(painterResource(R.drawable.psrift_mark), null, Modifier.size(40.dp))
                    Text("PsRift", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(t("局域网串流", "LAN streaming"), color = Color(0xffadc7de), fontSize = 12.sp)
                    if (page != "home") { Spacer(Modifier.width(18.dp)); TextButton(onClick = { navigate("home") }) { Text(t("返回", "Back")) } }
                }
                HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = .10f))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when(page) {
                        "settings" -> Settings()
                        "controls" -> Controls()
                        "about" -> About()
                        else -> Home()
                    }
                }
                Text(t("方向键 / 左摇杆 导航     A 确认     B 返回", "D-pad / left stick Navigate     A Select     B Back"), fontSize = 11.sp, color = Color(0xff9fb5cd))
            }
        }
        val exitCancel=remember { FocusRequester() }
        LaunchedEffect(exitRequested) { if(exitRequested) exitCancel.requestFocus() }
        if(exitRequested) AlertDialog(onDismissRequest={exitRequested=false}, title={Text(t("退出 PsRift？", "Close PsRift?"))}, text={Text(t("不会让 PS5 待机。", "Your PS5 will stay on."))}, confirmButton={TextButton(onClick={exitRequested=false;finish()}){Text(t("退出", "Close"))}}, dismissButton={TextButton(modifier=Modifier.focusRequester(exitCancel),onClick={exitRequested=false}){Text(t("取消", "Cancel"))}})
    }
    @Composable private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0x414c769c), Color(0x373c466c)))).border(1.dp, Color(0x55c8e3fc), RoundedCornerShape(24.dp)).padding(22.dp), content=content)
    }
    @Composable private fun Action(label: String, id: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
        var focused by remember { mutableStateOf(false) }
        Button(onClick=onClick, modifier=modifier.heightIn(min=52.dp).onFocusChanged { focused=it.isFocused }.semantics { contentDescription=id },
            shape=RoundedCornerShape(16.dp),
            border=BorderStroke(if(focused) 2.dp else 1.dp, if(focused) Color.White else Color.White.copy(alpha=.18f)),
            colors=ButtonDefaults.buttonColors(containerColor=if(primary) Color(0xffc3e4ff) else if(focused) Color(0xff41627c) else Color(0x553b526e), contentColor=if(primary) Color(0xff112239) else Color(0xffeef5ff))) {
            Text(label, fontSize=14.sp, fontWeight=if(primary) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
    @Composable private fun Home() {
        val revision=refreshToken
        val console=remember(revision) { ConsoleStore(this) }
        val paired=remember(revision) { console.isPaired }
        val consoleName=remember(revision) { if(paired) console.name else "PS5" }
        val primary=remember { FocusRequester() }
        LaunchedEffect(page,revision) { primary.requestFocus() }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=22.dp)) {
            Text(t("随时继续。", "Pick up where you left off."), fontSize=30.sp, fontWeight=FontWeight.Medium)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(18.dp)) {
                Glass(Modifier.weight(1.55f)) {
                    Text(if(paired) t("已配对 · 支持待机唤醒", "Paired · Wake from rest mode") else t("添加你的主机", "Add your console"), fontSize=12.sp,color=Color(0xffbbd5ef))
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text(consoleName,Modifier.weight(1f),fontSize=30.sp,fontWeight=FontWeight.SemiBold,maxLines=2)
                        androidx.compose.foundation.Image(painterResource(R.drawable.psrift_mark),null,Modifier.size(62.dp))
                    }
                    Action(if(paired)t("连接 PS5  ↗", "Connect to PS5  ↗") else t("配对 PS5  ↗", "Pair PS5  ↗"),"homeConnect",Modifier.fillMaxWidth().focusRequester(primary),true) {
                        startActivity(Intent(this@ComposeHomeActivity,if(paired)RealStreamActivity::class.java else PairingActivity::class.java))
                    }
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Action(t("按键与摇杆", "Controls"),"homeControls",Modifier.fillMaxWidth().height(82.dp)){navigate("controls")}
                    Action(t("设置", "Settings"),"homeSettings",Modifier.fillMaxWidth().height(82.dp)){navigate("settings")}
                }
            }
        }
    }
    @Composable private fun Settings() {
        var picture by remember { mutableStateOf(prefs.getString("picture","BALANCED") ?: "BALANCED") }
        var hud by remember { mutableStateOf(prefs.getBoolean("streamStatsVisible",false)) }
        val selectedLanguage=prefs.getString("language","system")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(t("设置", "Settings"),fontSize=27.sp,fontWeight=FontWeight.Medium)
            Text("语言 / Language",fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for((code,label) in listOf("system" to t("跟随系统", "System"),"zh-CN" to "简体中文","en" to "English")) {
                    Action(label+(if(code==selectedLanguage)" ✓" else ""),"language-$code",primary=code==selectedLanguage) {
                        if(code!=selectedLanguage){prefs.edit().putString("language",code).apply();recreate()}
                    }
                }
            }
            Text(t("画质 · 下次连接生效", "Picture · Applies next connection"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for((value,label) in listOf("SMOOTH" to t("流畅 720p", "Smooth 720p"),"BALANCED" to t("均衡 1080p", "Balanced 1080p"),"SHARP" to t("清晰 1080p", "Sharp 1080p"))) {
                    Action(label,"picture-$value",primary=picture==value){picture=value;prefs.edit().putString("picture",value).apply()}
                }
            }
            Action(t("实时状态面板：", "Stream stats: ")+if(hud)t("显示", "Shown") else t("隐藏", "Hidden"),"statsDefault") {
                hud=!hud;prefs.edit().putBoolean("streamStatsVisible",hud).apply()
            }
            Text(t("包含实际码率、渲染帧率、连接 RTT、丢包与解码耗时。", "Actual bitrate, rendered fps, connection RTT, loss and decoding time."),fontSize=12.sp,color=Color(0xffa9bed3))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Action(t("主机与配对", "Console & pairing"),"settingsPair"){startActivity(Intent(this@ComposeHomeActivity,PairingActivity::class.java))}
                Action(t("关于与许可", "About & licenses"),"settingsAbout"){navigate("about")}
                Action(t("忘记主机", "Forget console"),"settingsForget"){forgetRequested=true}
            }
        }
        val forgetCancel=remember { FocusRequester() }
        LaunchedEffect(forgetRequested) { if(forgetRequested) forgetCancel.requestFocus() }
        if(forgetRequested) AlertDialog(onDismissRequest={forgetRequested=false},title={Text(t("忘记这台主机？", "Forget this console?"))},text={Text(t("只删除本机保存的配对信息，不会更改 PS5；下次需重新配对。", "Removes pairing data on this handheld only. Your PS5 is unchanged. Pair again to reconnect."))},confirmButton={TextButton(onClick={ConsoleStore(this).clear();forgetRequested=false;refreshToken++}){Text(t("忘记", "Forget"))}},dismissButton={TextButton(modifier=Modifier.focusRequester(forgetCancel),onClick={forgetRequested=false}){Text(t("取消", "Cancel"))}})
    }
    @Composable private fun Controls() {
        val devices=remember(refreshToken) { InputDevice.getDeviceIds().asList().mapNotNull { InputDevice.getDevice(it) }.filter { it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || it.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }.joinToString("\n"){it.name} }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(t("按键与摇杆", "Controls"),fontSize=27.sp)
            Text(t("按下按键或移动摇杆。B 返回。", "Press a button or move a stick. B to return."),fontSize=13.sp,color=Color(0xffbbd5ef))
            Glass(Modifier.fillMaxWidth()) {
                Text(devices.ifBlank { t("暂未发现手柄", "No controller detected") },fontSize=13.sp)
                Spacer(Modifier.height(12.dp))
                Text(inputText.ifBlank{t("等待按键…", "Waiting for input…")},fontSize=15.sp,color=Color(0xffc3e4ff))
                Spacer(Modifier.height(10.dp))
                Text(axisText.ifBlank{t("移动摇杆或扳机查看数值", "Move sticks or triggers to see values")},fontSize=12.sp)
            }
        }
    }
    @Composable private fun About() {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("PsRift ${BuildConfig.VERSION_NAME}",fontSize=27.sp)
            Text(t("掌机优先的 PS5 局域网串流客户端。", "A handheld-first PS5 LAN streaming client."),fontSize=15.sp)
            Text(t("预发布版本。用户已确认真实出图与待机唤醒；音频体验、实体按键、不同网络仍需继续验证。", "Prerelease. Live video and LAN wake have user confirmation. Audio experience, physical controls and different networks still need validation."),color=Color(0xffa9bed3),fontSize=13.sp)
            Text(t("串流：Chiaki / Momiji 1.1.4 · GNU AGPLv3 + OpenSSL 附加许可。非 Sony 官方产品。", "Streaming: Chiaki / Momiji 1.1.4 · GNU AGPLv3 with OpenSSL additional permission. Not affiliated with Sony."),fontSize=13.sp)
            Text("github.com/brijoe/PsRift",fontSize=13.sp,color=Color(0xffbbd5ef))
            Text(t("配对信息由 Android Keystore 加密。无广告或分析上报；原生内核日志可能含设备信息，请勿分享原始 logcat 或认证网址。", "Pairing data is encrypted using Android Keystore. No advertising or analytics upload. Native logs may contain device details; do not share raw logcat or authorization URLs."),fontSize=12.sp,color=Color(0xffa9bed3))
            Text(t("本应用未实现公网 PSN 串流。网络 RTT 不是端到端输入延迟，统计平稳不保证所有游戏体验。", "Internet PSN streaming is not implemented. Network RTT is not end-to-end input latency; stable stats do not guarantee every game experience."),fontSize=12.sp,color=Color(0xffa9bed3))
        }
    }
}
