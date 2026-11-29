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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.brijoe.psrift.stream.VideoCodecSupport
import io.github.brijoe.psrift.stream.StreamSettingsStore
import io.github.brijoe.psrift.stream.StreamSettings
import io.github.brijoe.psrift.stream.StreamProfile
import io.github.brijoe.psrift.stream.LanDiscovery
import io.github.brijoe.psrift.stream.ConsoleStore
import io.github.brijoe.psrift.stream.PairingActivity
import io.github.brijoe.psrift.stream.RealStreamActivity
import java.util.Locale
import kotlinx.coroutines.delay

/** Compose application shell. Native Surface/session lifecycle remains outside recomposition. */
class ComposeHomeActivity : ComponentActivity() {
    var page by mutableStateOf("home")
        private set
    var inputText by mutableStateOf("")
        private set
    var axisText by mutableStateOf("")
        private set
    private var refreshToken by mutableIntStateOf(0)
    private var foreground by mutableStateOf(false)
    private var activeDiscovery: LanDiscovery? = null
    private var exitRequested by mutableStateOf(false)
    private var forgetRequested by mutableStateOf(false)
    private var moveFocus: ((FocusDirection) -> Unit)? = null
    private var clearUiFocus: (() -> Unit)? = null
    private var focusedAction: (() -> Unit)? = null
    var focusedActionId by mutableStateOf("")
        private set
    private val homeSettingsFocus = FocusRequester()
    private val homeConnectFocus = FocusRequester()
    private var hintInput by mutableStateOf("gamepad")
    private var homePaired by mutableStateOf(false)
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
    override fun onResume() { super.onResume(); foreground=true; refreshToken++ }
    override fun onPause() {
        foreground=false;activeDiscovery?.close();activeDiscovery=null;clearUiFocus?.invoke()
        focusedAction=null; focusedActionId=""; inputText = ""; axisText = ""; lastAxisAt = 0
        super.onPause()
    }
    override fun onDestroy() { activeDiscovery?.close();activeDiscovery=null;moveFocus = null; super.onDestroy() }
    private fun navigate(target: String) { focusedAction=null; focusedActionId=""; page = target; inputText = ""; axisText = ""; lastAxisAt = 0 }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_HOME && code != KeyEvent.KEYCODE_POWER && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
            hintInput = if (code in KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_MODE || event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK || event.source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD) "gamepad" else "keyboard"
        }
        if (code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_POWER) return super.dispatchKeyEvent(event)
        if (page == "controls") inputText = "${KeyEvent.keyCodeToString(code)} · ${if(event.action == KeyEvent.ACTION_DOWN) t("按下", "DOWN") else t("松开", "UP")} · ${event.repeatCount}"
        if (code == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_UP) { onBackPressedDispatcher.onBackPressed(); return true }
        if (code == KeyEvent.KEYCODE_BUTTON_B) { if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed(); return true }
        if (code == KeyEvent.KEYCODE_BUTTON_A && !exitRequested && !forgetRequested) {
            if (event.action == KeyEvent.ACTION_UP) focusedAction?.invoke()
            return true
        }
        val direction = when(code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
            KeyEvent.KEYCODE_DPAD_RIGHT -> FocusDirection.Right
            KeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
            KeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
            else -> null
        }
        if(direction != null && !exitRequested && !forgetRequested) {
            if(event.action == KeyEvent.ACTION_DOWN) moveFocus?.invoke(direction)
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        hintInput="gamepad"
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

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN)hintInput="touch"
        return super.dispatchTouchEvent(event)
    }

    @Composable private fun App() {
        val focusManager = LocalFocusManager.current
        val inputModeManager = LocalInputModeManager.current
        DisposableEffect(focusManager,inputModeManager) {
            moveFocus = { inputModeManager.requestInputMode(InputMode.Keyboard); focusManager.moveFocus(it) }
            clearUiFocus = { focusManager.clearFocus(force=true) }
            onDispose { moveFocus = null;clearUiFocus=null }
        }
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xff123148), Color(0xff111f37), Color(0xff302347))))) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(painterResource(R.drawable.psrift_mark), null, Modifier.size(40.dp))
                    Text("PsRift", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(t("局域网串流", "LAN streaming"), color = Color(0xffadc7de), fontSize = 12.sp)
                    Spacer(Modifier.width(18.dp))
                    if (page == "home") Action(t("设置", "Settings"),"homeSettings",Modifier.focusRequester(homeSettingsFocus).focusProperties { left=homeConnectFocus; down=homeConnectFocus }) { navigate("settings") }
                    else Action(t("返回", "Back"),"headerBack") { navigate("home") }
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
                val confirming=exitRequested||forgetRequested
                val currentConfirm=if(confirming)t("确认", "Confirm") else if(focusedActionId=="homeSettings")t("设置", "Settings") else if(page=="home")if(homePaired)t("连接", "Connect") else t("添加", "Add") else t("选择", "Select")
                ControllerHints(currentConfirm,if(confirming)t("取消", "Cancel") else if(page=="home")t("退出", "Exit") else t("返回", "Back"),hintInput=="keyboard",hintInput!="touch",zh)
            }
        }
        val exitCancel=remember { FocusRequester() }
        LaunchedEffect(exitRequested) { if(exitRequested) { inputModeManager.requestInputMode(InputMode.Keyboard); exitCancel.requestFocus() } }
        if(exitRequested) AlertDialog(onDismissRequest={exitRequested=false}, title={Text(t("退出 PsRift？", "Close PsRift?"))}, text={Text(t("不会让 PS5 待机。", "Your PS5 will stay on."))}, confirmButton={Action(t("退出", "Close"),"exitConfirm"){exitRequested=false;finish()}}, dismissButton={Action(t("取消", "Cancel"),"exitCancel",Modifier.focusRequester(exitCancel).focusProperties { canFocus=true }){exitRequested=false}})
    }
    @Composable private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0x414c769c), Color(0x373c466c)))).border(1.dp, Color(0x55c8e3fc), RoundedCornerShape(24.dp)).padding(22.dp), content=content)
    }
    @Composable private fun Action(label: String, id: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
        var focused by remember { mutableStateOf(false) }
        val latestClick by rememberUpdatedState(onClick)
        DisposableEffect(id) { onDispose { if(focusedActionId==id) { focusedAction=null; focusedActionId="" } } }
        Button(onClick=onClick, modifier=modifier.heightIn(min=48.dp).onFocusChanged {
            focused=it.isFocused
            if(it.isFocused) { focusedAction={ latestClick() }; focusedActionId=id }
            else if(focusedActionId==id) { focusedAction=null; focusedActionId="" }
        }.onPreviewKeyEvent { event ->
            val key=event.nativeKeyEvent
            when(key.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> { if(key.action==KeyEvent.ACTION_UP)latestClick(); true }
                KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_ESCAPE -> {
                    if(key.action==KeyEvent.ACTION_UP)onBackPressedDispatcher.onBackPressed()
                    true
                }
                else -> false
            }
        }.semantics { contentDescription=id },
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
        LaunchedEffect(paired) { homePaired=paired }
        val consoleName=remember(revision) { if(paired) console.name else "PS5" }
        val address=remember(revision) { if(paired) console.host else "" }
        var availability by remember(revision) { mutableStateOf("checking") }
        var observedAt by remember(revision) { mutableLongStateOf(0L) }
        LaunchedEffect(observedAt,foreground) {
            if(observedAt>0&&foreground) {
                delay(30000)
                availability="unknown"
            }
        }
        DisposableEffect(address,revision,foreground) {
            availability=if(foreground)"checking" else "unknown"
            val scanner=if(foreground&&address.isNotBlank()) LanDiscovery({ hosts ->
                availability=hosts.firstOrNull { it.address==address }?.let { if(it.standby) "standby" else if(it.ready) "ready" else "unknown" } ?: "unknown"
                observedAt=SystemClock.elapsedRealtime()
            }, { availability="unknown" }).also { it.search() } else null
            activeDiscovery=scanner
            onDispose { scanner?.close();if(activeDiscovery===scanner)activeDiscovery=null }
        }
        val inputModeManager=LocalInputModeManager.current
        LaunchedEffect(page,revision) { inputModeManager.requestInputMode(InputMode.Keyboard); homeConnectFocus.requestFocus() }
        val hint=when {
            !paired -> t("自动搜索并添加 PS5", "Find and add your PS5")
            availability=="ready" -> t("已开机 · 局域网", "Ready · Local network")
            availability=="standby" -> t("待机 · 可尝试唤醒", "Rest mode · Wake available")
            availability=="checking" -> t("正在检查主机…", "Checking console…")
            else -> t("状态未知 · 可尝试连接", "Status unknown · Try connecting")
        }
        val picture=prefs.getString("picture","BALANCED")
        val profile=StreamSettingsStore.load(this).detail(zh)
        Row(Modifier.fillMaxSize().padding(start=34.dp,end=10.dp,top=16.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1.15f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(t("你的 PLAYSTATION", "YOUR PLAYSTATION"),fontSize=11.sp,letterSpacing=2.sp,color=Color(0xff91b8d7))
                Text(consoleName,fontSize=40.sp,fontWeight=FontWeight.SemiBold,maxLines=2,color=Color(0xffedf6ff))
                Text(hint,fontSize=13.sp,color=Color(0xffafcbe0))
                Spacer(Modifier.height(12.dp))
                Action(if(!paired)t("添加 PS5  ↗", "Add PS5  ↗") else if(availability=="standby")t("唤醒并连接  ↗", "Wake & connect  ↗") else t("连接 PS5  ↗", "Connect to PS5  ↗"),"homeConnect",
                    Modifier.widthIn(min=220.dp,max=340.dp).fillMaxWidth().focusRequester(homeConnectFocus).focusProperties { right=homeSettingsFocus; up=homeSettingsFocus },true) {
                    startActivity(Intent(this@ComposeHomeActivity,if(paired)RealStreamActivity::class.java else PairingActivity::class.java))
                }
                if(paired) Text(profile,fontSize=12.sp,color=Color(0xff89a8c2))
            }
            ConsoleStage(Modifier.weight(1f).fillMaxHeight().padding(start=18.dp))
        }
    }
    @Composable private fun Settings() {
        var picture by remember { mutableStateOf(prefs.getString("picture","BALANCED") ?: "BALANCED") }
        var hud by remember { mutableStateOf(prefs.getBoolean("streamStatsVisible",false)) }
        var codec by remember { mutableStateOf(prefs.getString("videoCodec","H264") ?: "H264") }
        var codecNotice by remember { mutableStateOf("") }
        var settingRevision by remember { mutableIntStateOf(0) }
        val selectedProfile=remember(picture,settingRevision) { StreamSettingsStore.load(this) }
        fun customize(height:Int=selectedProfile.height,fps:Int=selectedProfile.fps,auto:Boolean=selectedProfile.bitrateAuto,bitrate:Int=selectedProfile.bitrateKbps) {
            StreamSettingsStore.customize(this,height,fps,auto,bitrate);picture="CUSTOM";settingRevision++
        }
        val hevcSupported=remember(selectedProfile.width,selectedProfile.height,selectedProfile.fps) { VideoCodecSupport.supportsHevc(selectedProfile.width,selectedProfile.height,selectedProfile.fps) }
        var displayMode by remember { mutableStateOf(prefs.getString("displayMode","FIT") ?: "FIT") }
        var statsMode by remember { mutableStateOf(prefs.getString("statsMode","SIMPLE") ?: "SIMPLE") }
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
            Text(t("画质 · 下次连接生效", "Video · Applies next connection"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for((value,label) in listOf("SMOOTH" to t("流畅", "Smooth"),"BALANCED" to t("均衡", "Balanced"),"SHARP" to t("清晰", "Sharp"))) {
                    Action(label,"picture-$value",primary=picture==value){picture=value;prefs.edit().putString("picture",value).apply();settingRevision++}
                }
                Action(t("自定义", "Custom"),"picture-CUSTOM",primary=picture=="CUSTOM"){customize()}
            }
            Text(selectedProfile.detail(zh),fontSize=13.sp,color=Color(0xffc3e4ff))
            Text(t("分辨率", "Resolution"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(height in listOf(360,540,720,1080)) Action("${height}p","resolution-$height",primary=selectedProfile.height==height){customize(height=height)}
            }
            Text(t("帧率", "Frame rate"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(fps in listOf(30,60)) Action("$fps fps","fps-$fps",primary=selectedProfile.fps==fps){customize(fps=fps)}
            }
            Text(t("码率 · 目标值，不是实测", "Bitrate · Requested, not measured"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Action(t("推荐", "Recommended"),"bitrate-auto",primary=selectedProfile.bitrateAuto){customize(auto=true)}
                for(mbps in listOf(5,10,15,20,25)) Action("$mbps Mbps","bitrate-$mbps",primary=!selectedProfile.bitrateAuto&&selectedProfile.bitrateKbps==mbps*1000){customize(auto=false,bitrate=mbps*1000)}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Action("− 1 Mbps","bitrate-minus"){customize(auto=false,bitrate=selectedProfile.bitrateKbps-1000)}
                Text(String.format(Locale.ROOT,"%.1f Mbps",selectedProfile.bitrateKbps/1000.0),fontSize=14.sp)
                Action("+ 1 Mbps","bitrate-plus"){customize(auto=false,bitrate=selectedProfile.bitrateKbps+1000)}
            }
            Text(t("自定义范围 2–100 Mbps。推荐值按分辨率选取，不会动态测网调优；手动调整会切到自定义。", "Custom range 2–100 Mbps. Recommended values follow resolution, not live network adaptation. Manual changes select Custom."),fontSize=12.sp,color=Color(0xffa9bed3))
            Text(t("编码 · 下次连接生效", "Codec · Applies next connection"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Action("H.264","codec-H264",primary=codec=="H264"){codec="H264";codecNotice="";prefs.edit().putString("videoCodec",codec).apply();settingRevision++}
                Action("H.265 / HEVC"+(if(!hevcSupported)t(" · 未报告支持", " · Not reported") else ""),"codec-H265",primary=codec=="H265") {
                    if(hevcSupported){codec="H265";codecNotice="";prefs.edit().putString("videoCodec",codec).apply();settingRevision++}
                    else codecNotice=t("设备未报告此画质的 H.265 解码能力，未更改设置。", "Required HEVC capability was not reported. Selection unchanged.")
                }
            }
            Text(codecNotice.ifBlank{t("H.264 默认兼容；H.265 可作对照，不保证更低延迟。能力报告不代表实际串流已验证。", "H.264 is the compatibility default. H.265 is an optional comparison, not a latency guarantee. Reported capability is not a tested stream.")},fontSize=12.sp,color=Color(0xffa9bed3))
            Text(t("画面比例", "Display mode"),fontSize=13.sp,color=Color(0xffbbd5ef))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for((mode,label) in listOf("FIT" to t("适应", "Fit"),"FILL" to t("填满裁切", "Fill / crop"),"STRETCH" to t("拉伸", "Stretch")))
                    Action(label,"display-$mode",primary=displayMode==mode){displayMode=mode;prefs.edit().putString("displayMode",mode).apply()}
            }
            Text(t("适应保留完整画面；填满裁掉边缘；拉伸可能变形。也可在串流菜单即时切换。", "Fit preserves the image; Fill crops edges; Stretch may distort. Also switch in the stream menu."),fontSize=12.sp,color=Color(0xffa9bed3))
            Action(t("实时状态面板：", "Stream stats: ")+if(hud)t("显示", "Shown") else t("隐藏", "Hidden"),"statsDefault") {
                hud=!hud;prefs.edit().putBoolean("streamStatsVisible",hud).apply()
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for((mode,label) in listOf("SIMPLE" to t("简洁", "Simple"),"DETAIL" to t("详细", "Detailed")))
                    Action(label,"stats-$mode",primary=statsMode==mode){statsMode=mode;prefs.edit().putString("statsMode",mode).apply()}
            }
            Text(t("包含实际码率、渲染帧率、连接 RTT、丢包与解码耗时。", "Actual bitrate, rendered fps, connection RTT, loss and decoding time."),fontSize=12.sp,color=Color(0xffa9bed3))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Action(t("控制器", "Controller"),"settingsControls"){navigate("controls")}
                Action(t("主机与配对", "Console & pairing"),"settingsPair"){startActivity(Intent(this@ComposeHomeActivity,PairingActivity::class.java))}
                Action(t("关于与许可", "About & licenses"),"settingsAbout"){navigate("about")}
                Action(t("忘记主机", "Forget console"),"settingsForget"){forgetRequested=true}
            }
        }
        val forgetCancel=remember { FocusRequester() }
        val dialogInputMode=LocalInputModeManager.current
        LaunchedEffect(forgetRequested) { if(forgetRequested) { dialogInputMode.requestInputMode(InputMode.Keyboard); forgetCancel.requestFocus() } }
        if(forgetRequested) AlertDialog(onDismissRequest={forgetRequested=false},title={Text(t("忘记这台主机？", "Forget this console?"))},text={Text(t("只删除本机保存的配对信息，不会更改 PS5；下次需重新配对。", "Removes pairing data on this handheld only. Your PS5 is unchanged. Pair again to reconnect."))},confirmButton={Action(t("忘记", "Forget"),"forgetConfirm"){ConsoleStore(this).clear();forgetRequested=false;refreshToken++}},dismissButton={Action(t("取消", "Cancel"),"forgetCancel",Modifier.focusRequester(forgetCancel).focusProperties { canFocus=true }){forgetRequested=false}})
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
