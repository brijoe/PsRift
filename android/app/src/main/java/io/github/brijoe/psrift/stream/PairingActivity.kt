// SPDX-License-Identifier: AGPL-3.0-only
// PsRift pairing UI using Chiaki/Momiji v1.1.4 registration bindings.
package io.github.brijoe.psrift.stream

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.util.Patterns
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.metallic.chiaki.lib.ChiakiLog
import com.metallic.chiaki.lib.Regist
import com.metallic.chiaki.lib.RegistEvent
import com.metallic.chiaki.lib.RegistEventSuccess
import com.metallic.chiaki.lib.RegistInfo
import com.metallic.chiaki.lib.Target
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** Real LAN registration. Password entry belongs exclusively to Sony in the system browser. */
class PairingActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val lifecycleLock = Any()
    private var epoch = 0
    private var destroyed = false
    private var busy = false
    private var registering = false
    private var pendingState: String? = null
    private var stateCreatedAt = 0L
    // Only accessed by worker, including stop/dispose; never join/free from native callback.
    private var registration: Regist? = null
    private var registrationEpoch = -1
    private var registrationAccount: ByteArray? = null
    private lateinit var store: ConsoleStore
    private lateinit var hostInput: EditText
    private lateinit var accountInput: EditText
    private lateinit var pinInput: EditText
    private lateinit var redirectInput: EditText
    private lateinit var status: TextView
    private lateinit var accountStep: LinearLayout
    private lateinit var consoleStep: LinearLayout
    private lateinit var stepTitle: TextView
    private lateinit var loginButton: Button
    private lateinit var manualReturn: LinearLayout
    private var pairingStep = 0
    private lateinit var discovery: LanDiscovery
    private lateinit var hostChoices: LinearLayout
    private lateinit var discoveryStatus: TextView
    private lateinit var manualHost: LinearLayout
    private lateinit var searchButton: Button
    private var selectedAddress: String? = null
    private var lastDiscoverySignature = ""
    private val controls = mutableListOf<View>()
    private val zh get() = resources.configuration.locales[0].language == "zh"
    private fun t(chinese: String, english: String) = if (zh) chinese else english
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun attachBaseContext(base: Context) {
        val language = base.getSharedPreferences("psRiftPreferences", MODE_PRIVATE).getString("language", "system")
        val localized = if (language == "system") base else {
            val configuration = Configuration(base.resources.configuration)
            configuration.setLocale(java.util.Locale.forLanguageTag(language ?: "en"))
            base.createConfigurationContext(configuration)
        }
        super.attachBaseContext(localized)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        store = ConsoleStore(this)
        pendingState = savedInstanceState?.getString("pendingSonyState")
        stateCreatedAt = savedInstanceState?.getLong("sonyStateCreatedAt", 0L) ?: 0L
        if (!hasPendingSignIn()) pendingState = null
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
            setBackground(GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xff142e46.toInt(), 0xff151f37.toInt(), 0xff302342.toInt())))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand = TextView(this).apply { text = "PsRift"; textSize = 23f; setTextColor(Color.WHITE) }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(38), 1f))
        val close = Button(this).apply { text = t("返回", "Back"); isAllCaps = false; setOnClickListener { cancelAndFinish() } }
        header.addView(close, LinearLayout.LayoutParams(dp(100), dp(44)))
        root.addView(header)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(8)) }
        val navigation = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), dp(20), 0) }
        fun nav(label: String, step: Int) = Button(this).apply {
            text = label; isAllCaps = false; setTextColor(Color.WHITE)
            setOnClickListener { if (!busy) showStep(step) }
            navigation.addView(this, LinearLayout.LayoutParams(-1, dp(60)))
            controls.add(this)
        }
        nav(t("01  登录 Sony", "01  Sony sign-in"), 0)
        nav(t("02  配对主机", "02  Pair console"), 1)
        val privacy = TextView(this).apply {
            text = t("密码只在 Sony 浏览器页面输入。", "Enter your password only on Sony’s browser page.")
            textSize = 12f; setTextColor(0xffb5c6db.toInt()); setPadding(dp(6), dp(22), dp(10), 0)
        }
        navigation.addView(privacy)
        layout.addView(navigation, LinearLayout.LayoutParams(dp(195), -1))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(12), dp(22), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x604f729c, 0x70303b60)).apply {
                cornerRadius = dp(22).toFloat(); setStroke(dp(1), 0x609bc7e6)
            }
        }
        stepTitle = TextView(this).apply { textSize = 23f; setTextColor(Color.WHITE) }
        card.addView(stepTitle)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        accountStep = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        consoleStep = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pages.addView(accountStep); pages.addView(consoleStep); scroll.addView(pages)
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        layout.addView(card, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(layout, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply {
            textSize = 12f; setTextColor(0xffc4d8e9.toInt()); setPadding(0, dp(5), 0, 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        fun label(parent: LinearLayout, text: String) {
            parent.addView(TextView(this).apply { this.text = text; textSize = 12f; setTextColor(0xffbfd0e6.toInt()); setPadding(0, dp(8), 0, dp(4)) })
        }
        fun input(parent: LinearLayout, title: String, type: Int, max: Int): EditText {
            label(parent, title)
            return EditText(this).apply {
                inputType = type; setTextColor(Color.WHITE); setHintTextColor(0xff97b1c9.toInt())
                setSingleLine(true); filters = arrayOf(InputFilter.LengthFilter(max)); isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply { setColor(0x60212d49); cornerRadius = dp(12).toFloat(); setStroke(dp(1),0x609bc7e6) }
                parent.addView(this, LinearLayout.LayoutParams(-1, dp(45))); controls.add(this)
            }
        }
        fun button(parent: LinearLayout, text: String, action: () -> Unit): Button = Button(this).apply {
            this.text = text; isAllCaps = false; textSize = 14f; setOnClickListener { action() }
            parent.addView(this, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }); controls.add(this)
        }
        loginButton = button(accountStep, t("在浏览器登录 Sony  ↗", "Sign in with Sony  ↗")) { beginSignIn() }
        button(accountStep, t("选择或切换浏览器", "Choose or change browser")) { chooseBrowser(false) }
        label(accountStep, t("登录后点浏览器右上角 ✓ 或菜单中的“完成登录”，即可返回。", "After signing in, tap ✓ or “Finish sign-in” in the browser menu to return."))
        manualReturn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        button(accountStep, t("浏览器没有完成按钮？", "No finish button in your browser?")) {
            manualReturn.visibility = if (manualReturn.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        accountStep.addView(manualReturn)
        redirectInput = input(manualReturn, t("备用：粘贴登录成功网址", "Fallback: paste the success URL"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 8192)
        button(manualReturn, t("读取账号并继续", "Read account & continue")) { finishSignIn() }
        button(accountStep, t("已有 Account ID？手动输入", "Already have an Account ID?")) {
            val manual = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; isSaveEnabled = false; setSingleLine(true) }
            android.app.AlertDialog.Builder(this).setTitle("Account ID · Base64").setView(manual)
                .setPositiveButton(t("继续", "Continue")) { _, _ ->
                    try {
                        val value = manual.text.toString(); manual.setText("")
                        val bytes = decodeAccountId(value)
                        try { store.saveAccountId(bytes) } finally { bytes.fill(0) }
                        accountInput.setText(value); showStep(1)
                    } catch (_: Exception) { status.text = t("请输入有效的 Account ID。", "Enter a valid Account ID.") }
                }.setNegativeButton(t("取消", "Cancel"), null).show()
        }
        accountInput = EditText(this).apply { visibility = View.GONE; isSaveEnabled = false }
        discoveryStatus = TextView(this).apply { textSize = 12f; setTextColor(0xffbfd0e6.toInt()); setPadding(0, dp(6), 0, dp(4)) }
        consoleStep.addView(discoveryStatus)
        hostChoices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        consoleStep.addView(hostChoices)
        val searchActions = LinearLayout(this)
        consoleStep.addView(searchActions)
        searchButton = button(searchActions, t("重新搜索", "Search again")) { startDiscovery() }
        searchButton.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
        val manualButton = button(searchActions, t("手动添加", "Add manually")) {
            manualHost.visibility = if (manualHost.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (manualHost.visibility == View.VISIBLE) hostInput.requestFocus()
        }
        manualButton.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
        manualHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        consoleStep.addView(manualHost)
        hostInput = input(manualHost, t("PS5 的局域网 IP", "PS5 local IP address"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 253)
        hostInput.hint = "192.168.x.x"
        discovery = LanDiscovery({ hosts ->
            if (!busy && !destroyed) renderHosts(hosts)
        }, {
            if (!busy && !destroyed) discoveryStatus.text = t("搜索不可用，可重试或手动添加。", "Search unavailable. Retry or add manually.")
        })
        pinInput = input(consoleStep, t("PS5 显示的 8 位配对码", "8-digit pairing code shown on PS5"), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 8)
        pinInput.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789")
        pinInput.filters = arrayOf(InputFilter.LengthFilter(8))
        label(consoleStep, t("PS5：设置 → 系统 → 远程游玩 → 连接设备", "PS5: Settings → System → Remote Play → Link Device"))
        button(consoleStep, t("配对 PS5", "Pair PS5")) { pair() }
        hostInput.setText(store.host)
        selectedAddress = store.host.takeIf { it.isNotBlank() }
        val account = store.accountId
        val hasAccount = account.size == 8
        if (hasAccount) accountInput.setText(Base64.encodeToString(account, Base64.NO_WRAP))
        account.fill(0)
        setContentView(root)
        showStep(if (hasAccount) 1 else 0)
        val incoming = intent
        if (incoming?.action == BrowserSignIn.RETURN_ACTION) {
            val returnedUrl = incoming.dataString
            setIntent(Intent(this, PairingActivity::class.java))
            handleBrowserReturn(returnedUrl)
        }
    }

    override fun onNewIntent(incoming: Intent) {
        super.onNewIntent(incoming)
        val action = incoming.action
        val returnedUrl = incoming.dataString
        setIntent(Intent(this, PairingActivity::class.java)) // Never retain an authorization URL on the Activity.
        if (action == BrowserSignIn.RETURN_ACTION) handleBrowserReturn(returnedUrl)
    }

    override fun onSaveInstanceState(out: Bundle) {
        // State is an anti-CSRF nonce, not an authorization code or token.
        if (hasPendingSignIn()) {
            out.putString("pendingSonyState", pendingState)
            out.putLong("sonyStateCreatedAt", stateCreatedAt)
        }
        super.onSaveInstanceState(out)
    }

    private fun hasPendingSignIn(): Boolean {
        val age = android.os.SystemClock.elapsedRealtime() - stateCreatedAt
        return pendingState != null && age in 0..600000L
    }

    private fun showStep(step: Int) {
        if (busy) return
        pairingStep = step
        accountStep.visibility = if (step == 0) View.VISIBLE else View.GONE
        consoleStep.visibility = if (step == 1) View.VISIBLE else View.GONE
        stepTitle.text = if (step == 0) t("登录 Sony", "Sony sign-in") else t("配对你的 PS5", "Pair your PS5")
        status.text = if (step == 0) t("01 / 02 · 在 Sony 页面登录，然后回到这里。", "01 / 02 · Sign in on Sony, then return here.") else t("02 / 02 · 选择主机并输入新的配对码。", "02 / 02 · Choose your console and enter a fresh pairing code.")
        if (step == 0) { loginButton.requestFocus(); discovery.pause() }
        else { startDiscovery(); searchButton.requestFocus() }
    }

    private fun startDiscovery() {
        if (busy || destroyed) return
        lastDiscoverySignature = ""
        discoveryStatus.text = t("正在搜索同一网络的 PS5…", "Searching for PS5 on this network…")
        discovery.search()
    }
    private fun renderHosts(hosts: List<LanDiscovery.Host>) {
        val signature = hosts.joinToString(";") { it.address + it.name + it.standby } + selectedAddress
        if (signature == lastDiscoverySignature) return
        lastDiscoverySignature = signature
        hostChoices.removeAllViews()
        discoveryStatus.text = if (hosts.isEmpty()) t("未发现 PS5，确认同一网络后重试。", "No PS5 found. Check the network and retry.") else t("选择你的主机", "Choose your console")
        hosts.forEach { host ->
            val item = Button(this).apply {
                text = (if (selectedAddress == host.address) "✓  " else "") + host.name + if (host.standby) t(" · 待机", " · Rest mode") else t(" · 已开机", " · Ready")
                isAllCaps = false
                setOnClickListener {
                    if (!busy) {
                        selectedAddress = host.address; hostInput.setText(host.address)
                        discoveryStatus.text = t("已选择：", "Selected: ") + host.name
                        pinInput.requestFocus()
                        lastDiscoverySignature = ""; renderHosts(hosts)
                    }
                }
            }
            hostChoices.addView(item, LinearLayout.LayoutParams(-1, dp(46)))
        }
    }

    private fun current(token: Int) = synchronized(lifecycleLock) { !destroyed && epoch == token }
    private fun newEpoch(): Int = synchronized(lifecycleLock) { ++epoch }
    private fun setBusy(value: Boolean, message: String) {
        busy = value
        controls.forEach { it.isEnabled = !value }
        status.text = message
    }
    private fun submit(task: () -> Unit) {
        try { worker.execute(task) } catch (_: RejectedExecutionException) { /* Activity already closed. */ }
    }
    private fun safeError() = t("操作未完成，请检查网络和输入后重试。", "Could not complete. Check your network and input, then retry.")

    private fun beginSignIn() {
        if (busy) return
        val choice = getSharedPreferences("psRiftPreferences", MODE_PRIVATE).getString("signInBrowser", null)
        val browsers = BrowserSignIn.supportedBrowsers(this)
        if (choice == "system") { confirmManualBrowser(); return }
        if (choice != null && browsers.any { it.packageName == choice }) { launchSignIn(choice); return }
        chooseBrowser(true)
    }

    private fun chooseBrowser(launchAfterSelection: Boolean) {
        if (busy) return
        val browsers = BrowserSignIn.supportedBrowsers(this)
        val labels = browsers.map {
            it.label + if (it.systemDefault) t(" · 系统默认", " · System default") else ""
        } + t("普通系统浏览器 · 需手动回传", "Standard browser · Manual return")
        android.app.AlertDialog.Builder(this)
            .setTitle(t("选择登录浏览器", "Choose sign-in browser"))
            .setItems(labels.toTypedArray()) { _, index ->
                if (index == browsers.size) confirmManualBrowser(launchAfterSelection)
                else {
                    val selected = browsers[index].packageName
                    getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().putString("signInBrowser", selected).apply()
                    if (launchAfterSelection) launchSignIn(selected)
                    else status.text = t("已选择：", "Selected: ") + browsers[index].label
                }
            }.setNegativeButton(t("取消", "Cancel"), null).show()
    }

    private fun confirmManualBrowser(launchAfterSelection: Boolean = true) {
        android.app.AlertDialog.Builder(this)
            .setTitle(t("此方式不能一键回传", "Manual return required"))
            .setMessage(t("普通浏览器不提供完成按钮。登录后需要复制成功网址回到此处，或改选上方支持完成按钮的浏览器。", "A standard browser cannot provide the finish action. You will need to copy the success URL back here, or choose a browser supporting the finish action."))
            .setPositiveButton(t("使用备用方式", "Use fallback")) { _, _ ->
                getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().putString("signInBrowser", "system").apply()
                if (launchAfterSelection) launchSignIn(null)
                else status.text = t("已选择普通系统浏览器，需要手动回传。", "Standard browser selected. Manual return is required.")
            }.setNegativeButton(t("取消", "Cancel"), null).show()
    }

    private fun launchSignIn(browserPackage: String?) {
        if (busy) return
        val state = PsnAuth.newState()
        pendingState = state
        stateCreatedAt = android.os.SystemClock.elapsedRealtime()
        redirectInput.setText("")
        try {
            startActivity(BrowserSignIn.createIntent(this, PsnAuth.loginUrl(state), t("完成登录", "Finish sign-in"), browserPackage))
            manualReturn.visibility = if (browserPackage == null) View.VISIBLE else View.GONE
            status.text = if (browserPackage != null) t("登录成功后，点浏览器 ✓ 或菜单里的“完成登录”。没有按钮可切换浏览器。", "After signing in, tap ✓ or “Finish sign-in”. If missing, choose another browser.")
                else t("备用方式：完成登录后复制成功网址，回到此处粘贴。", "Fallback: after sign-in, copy the success URL and paste it here.")
        } catch (_: ActivityNotFoundException) {
            pendingState = null
            getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().remove("signInBrowser").apply()
            status.text = t("所选浏览器不可用，请重新选择。", "Selected browser unavailable. Choose again.")
        } catch (_: IllegalArgumentException) {
            pendingState = null
            getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().remove("signInBrowser").apply()
            status.text = t("所选浏览器已不可用，请切换浏览器。", "Selected browser is no longer available. Choose another.")
        } catch (_: SecurityException) { pendingState = null; status.text = safeError() }
    }
    private fun finishSignIn() {
        val pasted = redirectInput.text.toString()
        redirectInput.setText("")
        handleBrowserReturn(pasted)
    }

    private fun handleBrowserReturn(returnedUrl: String?) {
        if (busy) return // Duplicate callback while an accepted code is being exchanged.
        val state = pendingState
        if (!hasPendingSignIn() || state == null) {
            pendingState = null
            status.text = t("登录已过期，请重新点登录 Sony。", "Sign-in expired. Start Sony sign-in again.")
            return
        }
        val code = returnedUrl?.let { PsnAuth.codeFromRedirect(it, state) }
        if (code == null) {
            // A toolbar click before Sony's redirect must not destroy the valid pending attempt.
            status.text = t("尚未收到登录结果。完成 Sony 登录后再点“完成登录”。", "No sign-in result yet. Complete Sony sign-in, then tap “Finish sign-in”.")
            return
        }
        pendingState = null // Consume a validated authorization code only once.
        BrowserSignIn.cancelReturn(this)
        redirectInput.setText("")
        val token = newEpoch()
        setBusy(true, t("正在读取 Account ID…", "Reading Account ID…"))
        submit {
            var bytes: ByteArray? = null
            try {
                val id = PsnAuth.fetchAccountId(code)
                bytes = decodeAccountId(id)
                synchronized(lifecycleLock) { if (!destroyed && epoch == token) store.saveAccountId(bytes!!) }
                main.post {
                    if (current(token)) { accountInput.setText(id); setBusy(false, t("Account ID 已取得。", "Account ID ready.")); showStep(1) }
                }
            } catch (_: Exception) { main.post { if (current(token)) setBusy(false, safeError()) } }
            finally { bytes?.fill(0) }
        }
    }
    private fun decodeAccountId(value: String): ByteArray {
        val text = value.trim()
        require(text.matches(Regex("[A-Za-z0-9+/]{11}=")))
        return Base64.decode(text, Base64.NO_WRAP).also { require(it.size == 8); require(Base64.encodeToString(it, Base64.NO_WRAP) == text) }
    }
    private fun validHost(host: String): Boolean {
        if (!Patterns.IP_ADDRESS.matcher(host).matches() || host.contains('%')) return false
        if (host.contains(':')) return !host.startsWith("ff", true) && host != "::" && host != "::1"
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        return octets.size == 4 && octets.all { it in 0..255 } && octets[0] in 1..223 && octets[0] != 127 && octets[3] !in listOf(0, 255)
    }
    private fun pair() {
        if (busy) return
        val host = hostInput.text.toString().trim()
        val pinText = pinInput.text.toString()
        pinInput.setText("")
        if (!validHost(host) || !pinText.matches(Regex("[0-9]{8}"))) { status.text = t("请选择主机并输入 8 位配对码。", "Choose a console and enter its 8-digit pairing code."); return }
        discovery.pause()
        val account = try { decodeAccountId(accountInput.text.toString()) } catch (_: Exception) {
            status.text = t("Account ID 必须是 8 字节的 Base64。", "Account ID must be 8 bytes in Base64."); return
        }
        val pin = pinText.toInt()
        pendingState = null
        redirectInput.setText("")
        val token = newEpoch()
        registering = true
        setBusy(true, t("正在与 PS5 配对…", "Pairing with PS5…"))
        submit {
            try {
                if (!current(token)) { account.fill(0); return@submit }
                registrationEpoch = token
                registrationAccount = account
                // No native registration logs: verbose logs can expose decoded credentials.
                val log = ChiakiLog(0) { _, _ -> }
                registration = Regist(RegistInfo(Target.PS5_1, host, false, null, account, pin), log) { event ->
                    // Native callback must return immediately. Disposal can join its thread.
                    submit { handleRegistration(token, host, account, event) }
                }
            } catch (_: Throwable) {
                disposeRegistration()
                account.fill(0)
                main.post { if (current(token)) { registering = false; setBusy(false, safeError()) } }
            }
        }
    }
    private fun handleRegistration(token: Int, host: String, account: ByteArray, event: RegistEvent) {
        if (registrationEpoch != token) {
            account.fill(0)
            if (event is RegistEventSuccess) { event.host.rpRegistKey.fill(0); event.host.rpKey.fill(0) }
            return
        }
        var saved = false
        try {
            if (event is RegistEventSuccess) {
                synchronized(lifecycleLock) {
                    if (!destroyed && epoch == token) {
                        store.save(host, account, event.host.rpRegistKey, event.host.rpKey, event.host.serverNickname)
                        saved = true
                    }
                }
                event.host.rpRegistKey.fill(0)
                event.host.rpKey.fill(0)
            }
        } catch (_: Exception) { saved = false }
        finally { account.fill(0); if (registrationEpoch == token) disposeRegistration() }
        main.post {
            if (current(token)) {
                registering = false
                if (saved) { setResult(RESULT_OK); finish() }
                else setBusy(false, t("配对未完成，请重新获取 PS5 配对码再试。", "Pairing did not complete. Get a new PS5 code and retry."))
            }
        }
    }
    private fun disposeRegistration() {
        val active = registration
        registration = null
        registrationEpoch = -1
        if (active != null) {
            try { active.stop() } catch (_: Throwable) { }
            try { active.dispose() } catch (_: Throwable) { }
        }
        registrationAccount?.fill(0)
        registrationAccount = null
    }
    private fun cancelWork() {
        newEpoch()
        pendingState = null
        registering = false
        submit { disposeRegistration() }
        if (::pinInput.isInitialized) pinInput.setText("")
        if (::redirectInput.isInitialized) redirectInput.setText("")
    }
    private fun cancelAndFinish() { BrowserSignIn.cancelReturn(this); cancelWork(); setResult(RESULT_CANCELED); finish() }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.action == KeyEvent.ACTION_UP) cancelAndFinish()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A && currentFocus is Button) {
            if (event.action == KeyEvent.ACTION_UP) (currentFocus as? Button)?.performClick()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Activity back compatibility")
    override fun onBackPressed() { cancelAndFinish() }
    override fun onStop() {
        // Browser authentication has no registration running and keeps only an in-memory state.
        // Backgrounding an active LAN registration cancels it rather than silently pairing.
        if (registering) { cancelWork(); setBusy(false, t("配对已取消。", "Pairing cancelled.")) }
        else if (busy) { cancelWork(); setBusy(false, t("操作已取消，请重新登录。", "Operation cancelled. Sign in again.")) }
        if (::discovery.isInitialized) discovery.pause()
        super.onStop()
    }
    override fun onDestroy() {
        synchronized(lifecycleLock) { destroyed = true; epoch++ }
        pendingState = null
        if (::discovery.isInitialized) discovery.close()
        if (::accountInput.isInitialized) accountInput.setText("")
        if (::pinInput.isInitialized) pinInput.setText("")
        if (::redirectInput.isInitialized) redirectInput.setText("")
        submit { disposeRegistration() }
        worker.shutdown() // Queued cleanup runs; no join on UI/native callback threads.
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
