// SPDX-License-Identifier: AGPL-3.0-only
// PsRift pairing UI using Chiaki/Momiji v1.1.4 registration bindings.
package io.github.brijoe.psrift.stream

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.util.Patterns
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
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

/** External Sony authentication and local registration; never asks for a PSN password. */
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
    // Native start/stop/free stay on worker, including cleanup after native callbacks.
    private var registration: Regist? = null
    private var registrationEpoch = -1
    private var registrationAccount: ByteArray? = null
    private var authCancellation: PsnAuth.RequestCancellation? = null
    private lateinit var store: ConsoleStore
    private lateinit var hostInput: EditText
    private lateinit var accountInput: EditText
    private lateinit var pinInput: EditText
    private lateinit var redirectInput: EditText
    private lateinit var status: TextView
    private lateinit var accountStatus: TextView
    private lateinit var accountStep: LinearLayout
    private lateinit var consoleStep: LinearLayout
    private lateinit var stepTitle: TextView
    private lateinit var loginButton: Button
    private lateinit var pairButton: Button
    private lateinit var manualReturn: LinearLayout
    private lateinit var advancedAccount: LinearLayout
    private lateinit var manualHost: LinearLayout
    private lateinit var searchButton: Button
    private lateinit var discovery: LanDiscovery
    private lateinit var hostChoices: LinearLayout
    private lateinit var discoveryStatus: TextView
    private lateinit var firstStepButton: Button
    private lateinit var secondStepButton: Button
    private var pairingStep = 0
    private var selectedAddress: String? = null
    private var selectedName: String? = null
    private var useManualHost = false
    private var accountTemporary = false
    private var replacementApproved = false
    private var lastDiscoverySignature = ""
    private var lastAxisAt = 0L
    private var lastAxisDirection = 0
    private var activeDialog: AlertDialog? = null
    private val controls = mutableListOf<View>()
    private val hostButtons = linkedMapOf<String, Button>()
    private var availableHosts = emptyMap<String, LanDiscovery.Host>()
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

    private fun surface(focused: Boolean, primary: Boolean = false) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (primary) intArrayOf(0xffd6f2ff.toInt(), 0xffa9c7f6.toInt())
        else if (focused) intArrayOf(0xc0587398.toInt(), 0xe034496a.toInt())
        else intArrayOf(0x80465977.toInt(), 0xa0273553.toInt())
    ).apply {
        cornerRadius = dp(14).toFloat()
        setStroke(dp(if (focused) 2 else 1), if (focused) 0xffe8f8ff.toInt() else 0x709cb8d5)
    }

    private fun action(parent: LinearLayout, title: String, primary: Boolean = false, run: () -> Unit): Button {
        return Button(this).apply {
            text = title; textSize = 14f; isAllCaps = false
            setTextColor(if (primary) 0xff17243b.toInt() else Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(15), dp(8), dp(15), dp(8))
            minWidth = 0; minimumWidth = 0; minHeight = dp(46)
            maxLines = 3
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), surface(true, primary))
                addState(intArrayOf(android.R.attr.state_pressed), surface(true, primary))
                addState(intArrayOf(), surface(false, primary))
            }
            isFocusable = true; isFocusableInTouchMode = true
            id = View.generateViewId()
            setOnTouchListener { view, event -> if (event.actionMasked == MotionEvent.ACTION_DOWN) view.requestFocus(); false }
            setOnClickListener { if (!busy) run() }
            setOnFocusChangeListener { view, focused ->
                if (focused) view.post { view.requestRectangleOnScreen(Rect(0, 0, view.width, view.height), false) }
            }
            parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
            controls.add(this)
        }
    }

    private fun label(parent: LinearLayout, title: String, size: Float = 12f): TextView = TextView(this).apply {
        text = title; textSize = size; setTextColor(0xffd3e2f4.toInt())
        setPadding(0, dp(7), 0, dp(5)); parent.addView(this)
    }

    private fun input(parent: LinearLayout, title: String, type: Int, limit: Int): EditText {
        label(parent, title)
        return EditText(this).apply {
            inputType = type; setTextColor(Color.WHITE); setHintTextColor(0xffb3c7df.toInt())
            textSize = 15f; setSingleLine(true); isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            filters = arrayOf(InputFilter.LengthFilter(limit))
            setPadding(dp(12), dp(9), dp(12), dp(9)); id = View.generateViewId()
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), surface(true))
                addState(intArrayOf(), surface(false))
            }
            parent.addView(this, LinearLayout.LayoutParams(-1, dp(48)))
            controls.add(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        store = ConsoleStore(this)
        pendingState = savedInstanceState?.getString("pendingSonyState")
        stateCreatedAt = savedInstanceState?.getLong("sonyStateCreatedAt", 0L) ?: 0L
        val expiredRestoredAttempt = pendingState != null && !hasPendingSignIn()
        if (!hasPendingSignIn()) pendingState = null
        selectedAddress = savedInstanceState?.getString("selectedConsoleAddress") ?: store.host.takeIf { it.isNotBlank() }
        selectedName = savedInstanceState?.getString("selectedConsoleName")
        useManualHost = savedInstanceState?.getBoolean("useManualHost", false) ?: false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(10), dp(24), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xff15334b.toInt(), 0xff172139.toInt(), 0xff302642.toInt()))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        label(header, "PsRift", 22f).layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val close = Button(this).apply {
            text = t("返回", "Back"); isAllCaps = false; textSize = 14f; setTextColor(Color.WHITE)
            background = surface(false); setOnClickListener { cancelAndFinish() }
        }
        header.addView(close, LinearLayout.LayoutParams(dp(100), dp(44)))
        root.addView(header)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        val navigation = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), dp(16), 0) }
        firstStepButton = action(navigation, t("01  Sony 账号", "01  Sony account")) { showStep(0) }
        secondStepButton = action(navigation, t("02  配对主机", "02  Pair console")) { showStep(1) }
        label(navigation, t("密码只在 Sony 页面输入。", "Password entry stays on Sony’s page."))
        layout.addView(navigation, LinearLayout.LayoutParams(dp(180), -1))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x805c789e.toInt(), 0xb0283453.toInt())).apply {
                cornerRadius = dp(22).toFloat(); setStroke(dp(1), 0x809fc7e8.toInt())
            }
        }
        stepTitle = label(card, "", 22f)
        accountStatus = label(card, "", 12f)
        val scroll = ScrollView(this).apply { isFillViewport = true; isFocusable = false }
        val pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        accountStep = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        consoleStep = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pages.addView(accountStep); pages.addView(consoleStep); scroll.addView(pages)
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        pairButton = action(card, t("配对 PS5", "Pair PS5"), true) { pair() }
        layout.addView(card, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(layout, LinearLayout.LayoutParams(-1, 0, 1f))
        status = TextView(this).apply {
            textSize = 12f; setTextColor(0xffe0edfa.toInt()); setPadding(0, dp(7), 0, 0)
            maxLines = 3; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2))

        accountInput = EditText(this).apply { visibility = View.GONE; isSaveEnabled = false }
        loginButton = action(accountStep, t("登录 Sony  ↗", "Sign in with Sony  ↗"), true) { beginSignIn() }
        action(accountStep, t("选择浏览器", "Choose browser")) { chooseBrowser(false) }
        label(accountStep, t("登录后点浏览器 ✓ 或“完成登录”。", "Then tap ✓ or “Finish sign-in” in the browser."))
        advancedAccount = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        action(accountStep, t("高级与备用方式", "Advanced & fallback")) {
            advancedAccount.visibility = if (advancedAccount.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        accountStep.addView(advancedAccount)
        manualReturn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        action(advancedAccount, t("手动回传网址", "Manual URL return")) {
            manualReturn.visibility = if (manualReturn.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        advancedAccount.addView(manualReturn)
        redirectInput = input(manualReturn, t("备用：登录成功网址", "Fallback: sign-in success URL"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 8192)
        action(manualReturn, t("读取账号并继续", "Read account & continue")) { finishSignIn() }
        action(advancedAccount, t("手动输入 Account ID", "Enter Account ID manually")) { enterAccountManually() }

        discoveryStatus = label(consoleStep, "")
        hostChoices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        consoleStep.addView(ScrollView(this).apply { isFocusable = false; addView(hostChoices) }, LinearLayout.LayoutParams(-1, dp(94)))
        val searchActions = LinearLayout(this)
        consoleStep.addView(searchActions)
        searchButton = action(searchActions, t("重新搜索", "Search again")) { startDiscovery() }
        searchButton.layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
        action(searchActions, t("手动添加", "Add manually")) {
            useManualHost = !useManualHost
            manualHost.visibility = if (useManualHost) View.VISIBLE else View.GONE
            if (useManualHost) hostInput.requestFocus()
        }.layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(8) }
        manualHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = if (useManualHost) View.VISIBLE else View.GONE }
        consoleStep.addView(manualHost)
        hostInput = input(manualHost, t("PS5 局域网 IP", "PS5 local IP address"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 253)
        hostInput.hint = "192.168.x.x"
        hostInput.setText(savedInstanceState?.getString("manualConsoleAddress") ?: store.host)
        pinInput = input(consoleStep, t("PS5 显示的 8 位码", "8-digit code shown on PS5"), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 8)
        pinInput.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789")
        pinInput.filters = arrayOf(InputFilter.LengthFilter(8))
        label(consoleStep, t("PS5：设置 → 系统 → 远程游玩 → 连接设备", "PS5: Settings → System → Remote Play → Link Device"))
        discovery = LanDiscovery({ hosts -> if (!busy && !destroyed) renderHosts(hosts) }, {
            if (!busy && !destroyed) discoveryStatus.text = t("搜索不可用，请重试或手动添加。", "Search unavailable. Retry or add manually.")
        })
        val account = store.accountId
        val hasAccount = account.size == 8
        if (hasAccount) accountInput.setText(Base64.encodeToString(account, Base64.NO_WRAP))
        account.fill(0)
        refreshAccountStatus()
        setContentView(root)
        val initialStep = savedInstanceState?.getInt("pairingStep", if (hasAccount) 1 else 0) ?: (if (hasAccount) 1 else 0)
        showStep(initialStep)
        if (expiredRestoredAttempt) status.text = t("登录已过期，请重新登录。", "Sign-in expired. Start again.")
        else if (savedInstanceState?.getBoolean("accountWasTemporary", false) == true) status.text = t("页面已恢复；原配对保留，请重新确认登录账号。", "Page restored. Existing pairing kept; confirm your sign-in again.")
        else if (hasPendingSignIn()) status.text = t("等待浏览器完成登录。", "Waiting for browser sign-in.")
        val incoming = intent
        if (incoming?.action == BrowserSignIn.RETURN_ACTION) {
            val returnedUrl = incoming.dataString
            setIntent(Intent(this, PairingActivity::class.java))
            handleBrowserReturn(returnedUrl)
        }
    }

    private fun refreshAccountStatus() {
        val hasAccount = ::accountInput.isInitialized && accountInput.text.isNotBlank()
        accountStatus.text = when {
            accountTemporary -> t("新账号待配对 · 原配对尚未修改", "New account ready · Existing pairing unchanged")
            store.isPaired() -> t("已有主机配对 · 取消不会移除", "Console already paired · Cancel keeps it")
            hasAccount -> t("Sony 账号已就绪", "Sony account ready")
            else -> t("尚未登录 Sony", "Sony sign-in required")
        }
        loginButton.text = if (hasAccount) t("重新登录 Sony  ↗", "Sign in again  ↗") else t("登录 Sony  ↗", "Sign in with Sony  ↗")
    }

    override fun onNewIntent(incoming: Intent) {
        super.onNewIntent(incoming)
        val action = incoming.action
        val returnedUrl = incoming.dataString
        setIntent(Intent(this, PairingActivity::class.java))
        if (action == BrowserSignIn.RETURN_ACTION) handleBrowserReturn(returnedUrl)
    }

    override fun onSaveInstanceState(out: Bundle) {
        if (hasPendingSignIn()) { out.putString("pendingSonyState", pendingState); out.putLong("sonyStateCreatedAt", stateCreatedAt) }
        out.putInt("pairingStep", pairingStep)
        out.putString("selectedConsoleAddress", selectedAddress)
        out.putString("selectedConsoleName", selectedName)
        out.putString("manualConsoleAddress", hostInput.text.toString())
        out.putBoolean("useManualHost", useManualHost)
        out.putBoolean("accountWasTemporary", accountTemporary)
        // No PIN, AccountID, authorization URL, code or token in view/instance state.
        super.onSaveInstanceState(out)
    }
    private fun hasPendingSignIn(): Boolean = pendingState != null && (SystemClock.elapsedRealtime() - stateCreatedAt) in 0..600000L

    private fun showStep(step: Int) {
        if (busy) return
        pairingStep = if (step == 1) 1 else 0
        accountStep.visibility = if (pairingStep == 0) View.VISIBLE else View.GONE
        consoleStep.visibility = if (pairingStep == 1) View.VISIBLE else View.GONE
        pairButton.visibility = if (pairingStep == 1) View.VISIBLE else View.GONE
        stepTitle.text = if (pairingStep == 0) t("Sony 账号", "Sony account") else t("配对你的 PS5", "Pair your PS5")
        firstStepButton.isSelected = pairingStep == 0; secondStepButton.isSelected = pairingStep == 1
        refreshAccountStatus()
        status.text = if (pairingStep == 0) t("01 / 02 · 登录后点浏览器“完成登录”。", "01 / 02 · Sign in, then tap the browser’s finish action.") else t("02 / 02 · 选择主机，输入新配对码。", "02 / 02 · Choose a console and enter its fresh code.")
        if (pairingStep == 0) { discovery.pause(); loginButton.post { loginButton.requestFocus() } }
        else { startDiscovery(); searchButton.post { searchButton.requestFocus() } }
    }

    private fun startDiscovery() {
        if (busy || destroyed) return
        lastDiscoverySignature = ""
        discoveryStatus.text = t("正在搜索同一网络的 PS5…", "Searching for PS5 on this network…")
        discovery.search()
    }
    private fun hostLabel(host: LanDiscovery.Host) = (if (selectedAddress == host.address) "✓  " else "") + host.name + if (host.standby) t(" · 待机", " · Rest mode") else if(host.ready) t(" · 已开机", " · Ready") else t(" · 状态未知", " · Status unknown")
    private fun renderHosts(hosts: List<LanDiscovery.Host>) {
        availableHosts = hosts.associateBy { it.address }
        val signature = hosts.joinToString(";") { it.address + it.name + it.standby + it.ready } + selectedAddress
        if (signature == lastDiscoverySignature) return
        lastDiscoverySignature = signature
        val missing = hostButtons.keys.filter { it !in availableHosts }
        missing.forEach { address ->
            val button = hostButtons[address] ?: return@forEach
            if (button.hasFocus()) button.text = t("主机暂时离线 · 重新搜索", "Console temporarily offline · Search again")
            else { hostChoices.removeView(button); hostButtons.remove(address) }
        }
        hosts.forEach { host ->
            val button = hostButtons[host.address] ?: action(hostChoices, hostLabel(host)) {
                val currentHost = availableHosts[host.address]
                if (currentHost == null) { status.text = t("主机暂不可用，请重新搜索。", "Console unavailable. Search again.") }
                else {
                    selectedAddress = currentHost.address; selectedName = currentHost.name
                    useManualHost = false; manualHost.visibility = View.GONE
                    discoveryStatus.text = t("已选择：", "Selected: ") + currentHost.name
                    hostButtons.forEach { (address, item) -> availableHosts[address]?.let { item.text = hostLabel(it) } }
                    pinInput.requestFocus()
                }
            }.also { hostButtons[host.address] = it }
            button.text = hostLabel(host)
            button.isEnabled = !busy
        }
        discoveryStatus.text = when {
            selectedAddress != null -> t("已选择：", "Selected: ") + (selectedName ?: t("已保存的主机", "Saved console"))
            hosts.isEmpty() -> t("尚未找到 PS5，请检查同一网络或手动添加。", "No PS5 found. Check the network or add manually.")
            else -> t("选择你的主机", "Choose your console")
        }
    }

    private fun current(token: Int) = synchronized(lifecycleLock) { !destroyed && epoch == token }
    private fun newEpoch(): Int = synchronized(lifecycleLock) { ++epoch }
    private fun setBusy(value: Boolean, message: String) {
        busy = value
        controls.forEach { it.isEnabled = !value; it.alpha = if (value) .55f else 1f }
        hostButtons.values.forEach { it.isEnabled = !value; it.alpha = if (value) .55f else 1f }
        status.text = message
    }
    private fun submit(task: () -> Unit) { try { worker.execute(task) } catch (_: RejectedExecutionException) {} }
    private fun safeError() = t("操作未完成，请检查网络后重试。", "Could not complete. Check the network and retry.")

    private fun dialog(title: String): AlertDialog = object : AlertDialog(this) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) { if (event.action == KeyEvent.ACTION_UP) cancel(); return true }
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (event.action == KeyEvent.ACTION_UP) {
                    val focused = currentFocus
                    if (focused is Button) focused.performClick()
                    else {
                        val options = window?.decorView?.findViewWithTag<ListView>("browserOptions")
                        if (options != null && options.selectedItemPosition >= 0) options.performItemClick(options.selectedView, options.selectedItemPosition, options.selectedItemId)
                    }
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            val direction = axisDirection(event)
            if (direction != 0) {
                val code = when (direction) { View.FOCUS_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT; View.FOCUS_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT; View.FOCUS_UP -> KeyEvent.KEYCODE_DPAD_UP; else -> KeyEvent.KEYCODE_DPAD_DOWN }
                super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); return true
            }
            return super.dispatchGenericMotionEvent(event)
        }
    }.apply { setTitle(title) }

    private fun present(dialog: AlertDialog) {
        activeDialog?.dismiss(); activeDialog = dialog
        dialog.setOnDismissListener { if (activeDialog === dialog) activeDialog = null; lastAxisAt = 0; lastAxisDirection = 0 }
        dialog.show()
        dialog.window?.setBackgroundDrawable(surface(false))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
    }
    private fun confirmReplacement(title: String, onAccept: () -> Unit) {
        if (!store.isPaired()) { onAccept(); return }
        val confirm = dialog(title)
        confirm.setMessage(t("原配对会保留，只有新主机配对成功才替换。取消不会删除现有主机。", "Existing pairing stays until a new pairing succeeds. Cancel does not remove your console."))
        confirm.setButton(AlertDialog.BUTTON_POSITIVE, t("继续", "Continue")) { _, _ -> onAccept() }
        confirm.setButton(AlertDialog.BUTTON_NEGATIVE, t("取消", "Cancel")) { _, _ -> }
        present(confirm)
    }
    private fun enterAccountManually() {
        confirmReplacement(t("更换登录账号？", "Change signed-in account?")) {
            val manual = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                setSingleLine(true); filters = arrayOf(InputFilter.LengthFilter(16))
            }
            val prompt = dialog("Account ID · Base64")
            prompt.setView(manual)
            prompt.setButton(AlertDialog.BUTTON_POSITIVE, t("继续", "Continue")) { _, _ ->
                val value = manual.text.toString(); manual.setText("")
                try { acceptAccountId(value); showStep(1) }
                catch (_: Exception) { status.text = t("Account ID 格式不正确。", "Invalid Account ID format.") }
            }
            prompt.setButton(AlertDialog.BUTTON_NEGATIVE, t("取消", "Cancel")) { _, _ -> manual.setText("") }
            present(prompt)
            prompt.setOnDismissListener {
                manual.setText("")
                if (activeDialog === prompt) activeDialog = null
                lastAxisAt = 0; lastAxisDirection = 0
            }
        }
    }
    private fun acceptAccountId(value: String) {
        val bytes = decodeAccountId(value)
        try {
            if (!store.isPaired()) store.saveAccountId(bytes)
            else accountTemporary = true // Do not invalidate an existing registration while exploring sign-in.
            accountInput.setText(value); refreshAccountStatus()
        } finally { bytes.fill(0) }
    }

    private fun beginSignIn() {
        if (busy) return
        confirmReplacement(t("重新登录 Sony？", "Sign in to Sony again?")) { beginApprovedSignIn() }
    }
    private fun beginApprovedSignIn() {
        val choice = getSharedPreferences("psRiftPreferences", MODE_PRIVATE).getString("signInBrowser", null)
        val browsers = BrowserSignIn.supportedBrowsers(this)
        if (choice == "system") { confirmManualBrowser(); return }
        if (choice != null && browsers.any { it.packageName == choice }) { launchSignIn(choice); return }
        if (choice != null) status.text = t("所选浏览器不可用，请重新选择。", "Your selected browser is unavailable. Choose again.")
        chooseBrowser(true)
    }
    private fun chooseBrowser(launchAfterSelection: Boolean) {
        if (busy) return
        val browsers = BrowserSignIn.supportedBrowsers(this)
        val labels = browsers.map { it.label + if (it.systemDefault) t(" · 系统默认", " · System default") else "" } + t("普通浏览器 · 手动回传", "Standard browser · Manual return")
        val chooser = dialog(t("选择登录浏览器", "Choose sign-in browser"))
        val options = ListView(this).apply {
            tag = "browserOptions"
            adapter = object : ArrayAdapter<String>(this@PairingActivity, android.R.layout.simple_list_item_1, labels) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    return (super.getView(position, convertView, parent) as TextView).apply {
                        setTextColor(Color.WHITE); textSize = 14f; maxLines = 3; setPadding(dp(18), dp(14), dp(18), dp(14))
                        background = StateListDrawable().apply {
                            addState(intArrayOf(android.R.attr.state_activated), surface(true))
                            addState(intArrayOf(android.R.attr.state_selected), surface(true))
                            addState(intArrayOf(), surface(false))
                        }
                    }
                }
            }
            setOnItemClickListener { _, _, index, _ ->
                chooser.dismiss()
                if (index == browsers.size) confirmManualBrowser(launchAfterSelection)
                else {
                    val selected = browsers[index].packageName
                    getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().putString("signInBrowser", selected).apply()
                    if (launchAfterSelection) launchSignIn(selected) else status.text = t("已选择：", "Selected: ") + browsers[index].label
                }
            }
        }
        chooser.setView(options)
        chooser.setButton(AlertDialog.BUTTON_NEGATIVE, t("取消", "Cancel")) { _, _ -> }
        present(chooser)
    }
    private fun confirmManualBrowser(launchAfterSelection: Boolean = true) {
        val confirm = dialog(t("需要手动回传", "Manual return required"))
        confirm.setMessage(t("普通浏览器没有完成按钮，登录后需复制成功网址。也可选择支持完成按钮的浏览器。", "A standard browser has no finish action. Copy the success URL after sign-in, or select a browser supporting the finish action."))
        confirm.setButton(AlertDialog.BUTTON_POSITIVE, t("使用备用方式", "Use fallback")) { _, _ ->
            getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().putString("signInBrowser", "system").apply()
            if (launchAfterSelection) launchSignIn(null) else status.text = t("已选择普通浏览器。", "Standard browser selected.")
        }
        confirm.setButton(AlertDialog.BUTTON_NEGATIVE, t("取消", "Cancel")) { _, _ -> }
        present(confirm)
    }
    private fun launchSignIn(browserPackage: String?) {
        if (busy) return
        val state = PsnAuth.newState(); pendingState = state; stateCreatedAt = SystemClock.elapsedRealtime()
        redirectInput.setText("")
        try {
            startActivity(BrowserSignIn.createIntent(this, PsnAuth.loginUrl(state), t("完成登录", "Finish sign-in"), browserPackage))
            advancedAccount.visibility = if (browserPackage == null) View.VISIBLE else View.GONE
            manualReturn.visibility = if (browserPackage == null) View.VISIBLE else View.GONE
            status.text = if (browserPackage != null) t("登录后点浏览器 ✓ 或“完成登录”。", "After signing in, tap ✓ or “Finish sign-in”.") else t("备用方式：复制成功网址，返回此处粘贴。", "Fallback: copy the success URL and paste it here.")
        } catch (_: ActivityNotFoundException) { unavailableBrowser() }
        catch (_: IllegalArgumentException) { unavailableBrowser() }
        catch (_: SecurityException) { pendingState = null; status.text = safeError() }
    }
    private fun unavailableBrowser() {
        pendingState = null; BrowserSignIn.cancelReturn(this)
        getSharedPreferences("psRiftPreferences", MODE_PRIVATE).edit().remove("signInBrowser").apply()
        status.text = t("浏览器不可用，请重新选择。", "Browser unavailable. Choose again.")
    }
    private fun finishSignIn() { val pasted = redirectInput.text.toString(); redirectInput.setText(""); handleBrowserReturn(pasted) }
    private fun handleBrowserReturn(returnedUrl: String?) {
        if (busy) return
        val state = pendingState
        if (!hasPendingSignIn() || state == null) {
            pendingState = null; BrowserSignIn.cancelReturn(this)
            status.text = t("登录已过期，请重新登录。", "Sign-in expired. Start again."); return
        }
        val code = returnedUrl?.let { PsnAuth.codeFromRedirect(it, state) }
        if (code == null) { status.text = t("尚未收到登录结果，完成登录后再点 ✓。", "No sign-in result yet. Finish Sony sign-in, then tap ✓."); return }
        pendingState = null; BrowserSignIn.cancelReturn(this); redirectInput.setText("")
        authCancellation?.cancel()
        val cancellation = PsnAuth.RequestCancellation().also { authCancellation = it }
        val token = newEpoch(); setBusy(true, t("正在读取账号…", "Reading account…"))
        submit {
            var bytes: ByteArray? = null
            try {
                val id = PsnAuth.fetchAccountId(code, cancellation); bytes = decodeAccountId(id)
                synchronized(lifecycleLock) {
                    if (!destroyed && epoch == token && !store.isPaired()) store.saveAccountId(bytes!!)
                }
                main.post {
                    if (current(token)) {
                        accountTemporary = store.isPaired(); accountInput.setText(id)
                        setBusy(false, t("账号已就绪。", "Account ready.")); refreshAccountStatus(); showStep(1)
                    }
                }
            } catch (_: Exception) { main.post { if (current(token)) setBusy(false, safeError()) } }
            finally { bytes?.fill(0) }
        }
    }
    private fun decodeAccountId(value: String): ByteArray {
        val text = value.trim(); require(text.matches(Regex("[A-Za-z0-9+/]{11}=")))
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
        if (accountInput.text.isNullOrBlank()) { showStep(0); status.text = t("请先登录 Sony。", "Sign in to Sony first."); return }
        val host = if (useManualHost) hostInput.text.toString().trim() else selectedAddress
        if (host.isNullOrBlank() || (useManualHost && !validHost(host))) { status.text = t("请选择主机或检查手动地址。", "Choose a console or check the manual address."); return }
        if (!pinInput.text.toString().matches(Regex("[0-9]{8}"))) { status.text = t("请输入 PS5 显示的 8 位码。", "Enter the 8-digit code shown on PS5."); return }
        if (store.isPaired() && !replacementApproved) {
            confirmReplacement(t("替换现有主机配对？", "Replace existing pairing?")) { replacementApproved = true; pair() }
            return
        }
        replacementApproved = false
        val pinText = pinInput.text.toString(); pinInput.setText("")
        val account = try { decodeAccountId(accountInput.text.toString()) } catch (_: Exception) {
            status.text = t("账号未就绪，请重新登录。", "Account unavailable. Sign in again."); return
        }
        discovery.pause(); pendingState = null; BrowserSignIn.cancelReturn(this); redirectInput.setText("")
        val token = newEpoch(); registering = true; setBusy(true, t("正在与 PS5 配对…", "Pairing with PS5…"))
        submit {
            try {
                if (!current(token)) { account.fill(0); return@submit }
                registrationEpoch = token; registrationAccount = account
                val log = ChiakiLog(0) { _, _ -> }
                registration = Regist(RegistInfo(Target.PS5_1, host, false, null, account, pinText.toInt()), log) { event ->
                    submit { handleRegistration(token, host, account, event) }
                }
            } catch (_: Throwable) {
                disposeRegistration(); account.fill(0)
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
                    if (!destroyed && epoch == token) { store.save(host, account, event.host.rpRegistKey, event.host.rpKey, event.host.serverNickname); saved = true }
                }
                event.host.rpRegistKey.fill(0); event.host.rpKey.fill(0)
            }
        } catch (_: Exception) { saved = false }
        finally { account.fill(0); if (registrationEpoch == token) disposeRegistration() }
        main.post { if (current(token)) {
            registering = false
            if (saved) { setResult(RESULT_OK); finish() }
            else setBusy(false, t("配对未完成，请获取新配对码再试。", "Pairing failed. Get a fresh console code and retry."))
        } }
    }
    private fun disposeRegistration() {
        val active = registration; registration = null; registrationEpoch = -1
        if (active != null) { try { active.stop() } catch (_: Throwable) {}; try { active.dispose() } catch (_: Throwable) {} }
        registrationAccount?.fill(0); registrationAccount = null
    }
    private fun cancelWork() {
        authCancellation?.cancel(); authCancellation = null
        newEpoch(); pendingState = null; registering = false; replacementApproved = false
        submit { disposeRegistration() }
        if (::pinInput.isInitialized) pinInput.setText("")
        if (::redirectInput.isInitialized) redirectInput.setText("")
    }
    private fun cancelAndFinish() {
        BrowserSignIn.cancelReturn(this); cancelWork(); setResult(RESULT_CANCELED); finish()
    }

    private fun focusDirection(direction: Int): Boolean {
        val current = currentFocus ?: return false
        val next = current.focusSearch(direction) ?: return false
        return next.requestFocus()
    }
    private fun axisDirection(event: MotionEvent): Int {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || event.actionMasked != MotionEvent.ACTION_MOVE) return 0
        var x = event.getAxisValue(MotionEvent.AXIS_HAT_X); var y = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (kotlin.math.abs(x) < .5f && kotlin.math.abs(y) < .5f) { x = event.getAxisValue(MotionEvent.AXIS_X); y = event.getAxisValue(MotionEvent.AXIS_Y) }
        if (kotlin.math.abs(x) < .55f && kotlin.math.abs(y) < .55f) { lastAxisAt = 0; lastAxisDirection = 0; return 0 }
        val direction = if (kotlin.math.abs(x) > kotlin.math.abs(y)) { if (x < 0) View.FOCUS_LEFT else View.FOCUS_RIGHT } else if (y < 0) View.FOCUS_UP else View.FOCUS_DOWN
        val now = event.eventTime
        if (direction == lastAxisDirection && now - lastAxisAt < 220) return 0
        lastAxisAt = now; lastAxisDirection = direction
        return direction
    }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            val direction = axisDirection(event)
            if (direction != 0) focusDirection(direction)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) { if (event.action == KeyEvent.ACTION_UP) onBackPressed(); return true }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A && currentFocus is Button) {
            if (event.action == KeyEvent.ACTION_UP) (currentFocus as? Button)?.performClick()
            return true
        }
        // EditText keeps cursor/IME key handling; navigation intercepts only non-editable controls.
        if (currentFocus !is EditText) {
            val direction = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
                KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP; KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN; else -> 0
            }
            if (direction != 0) { if (event.action == KeyEvent.ACTION_DOWN) focusDirection(direction); return true }
        }
        return super.dispatchKeyEvent(event)
    }
    @Deprecated("Activity back compatibility")
    override fun onBackPressed() {
        if (busy) { cancelAndFinish(); return }
        if (pairingStep == 1) showStep(0) else cancelAndFinish()
    }
    override fun onStop() {
        if (registering || busy) { cancelWork(); setBusy(false, t("操作已取消；原配对保留。", "Operation cancelled. Existing pairing kept.")) }
        if (::discovery.isInitialized) discovery.pause()
        lastAxisAt = 0; lastAxisDirection = 0
        super.onStop()
    }
    override fun onDestroy() {
        authCancellation?.cancel(); authCancellation = null
        synchronized(lifecycleLock) { destroyed = true; epoch++ }
        // The old instance is cleared; a saved nonce remains available to its replacement.
        // Do not revoke the PendingIntent on configuration change or browser backgrounding.
        pendingState = null
        if (isFinishing) BrowserSignIn.cancelReturn(this)
        activeDialog?.dismiss(); activeDialog = null
        if (::discovery.isInitialized) discovery.close()
        if (::accountInput.isInitialized) accountInput.setText("")
        if (::pinInput.isInitialized) pinInput.setText("")
        if (::redirectInput.isInitialized) redirectInput.setText("")
        submit { disposeRegistration() }; worker.shutdown(); main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
