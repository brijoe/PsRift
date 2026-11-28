// SPDX-License-Identifier: AGPL-3.0-only
// PsRift pairing UI using Chiaki/Momiji v1.1.4 registration bindings.
package io.github.brijoe.psrift.stream

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.util.Patterns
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
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundColor(Color.rgb(14, 23, 42))
        }
        fun label(text: String, size: Float = 14f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(Color.rgb(224, 236, 249)); setPadding(0, dp(8), 0, dp(6))
            body.addView(this)
        }
        label("PsRift · " + t("连接 PS5", "Pair PS5"), 25f)
        label(t("同一局域网内，在 PS5：设置 → 系统 → 远程游玩 → 配对设备。", "On the same LAN, open PS5 Settings → System → Remote Play → Link Device."))
        fun input(title: String, type: Int, max: Int): EditText {
            label(title)
            return EditText(this).apply {
                inputType = type; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
                setSingleLine(true); filters = arrayOf(InputFilter.LengthFilter(max)); isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(Color.rgb(30, 43, 64))
                body.addView(this, LinearLayout.LayoutParams(-1, -2)); controls.add(this)
            }
        }
        hostInput = input(t("PS5 IP 地址", "PS5 IP address"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 253)
        accountInput = input("PSN Account ID · Base64", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 16)
        pinInput = input(t("PS5 上显示的 8 位配对码", "8-digit code shown on PS5"), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 8)
        pinInput.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789")
        pinInput.filters = arrayOf(InputFilter.LengthFilter(8))
        hostInput.setText(store.host)
        val account = store.accountId
        if (account.size == 8) accountInput.setText(Base64.encodeToString(account, Base64.NO_WRAP))
        account.fill(0)
        fun button(text: String, action: () -> Unit): Button = Button(this).apply {
            this.text = text; isAllCaps = false; setOnClickListener { action() }
            body.addView(this, LinearLayout.LayoutParams(-1, -2)); controls.add(this)
        }
        button(t("浏览器登录 Sony，获取 Account ID", "Sign in with Sony in browser")) { beginSignIn() }
        redirectInput = input(t("登录后粘贴成功页面的完整网址", "Paste the complete Sony redirect URL"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 8192)
        button(t("读取 Account ID", "Read Account ID")) { finishSignIn() }
        button(t("配对", "Pair console")) { pair() }
        status = label(t("不收集 PSN 密码；配对码只在本次使用。", "No PSN passwords. The pairing code is used only for this attempt."))
        // Cancellation stays enabled even while the executor is awaiting native/network work.
        Button(this).apply {
            text = t("取消", "Cancel"); isAllCaps = false
            setOnClickListener { cancelAndFinish() }; body.addView(this)
        }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(body) })
        hostInput.requestFocus()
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
        val state = PsnAuth.newState()
        pendingState = state
        stateCreatedAt = android.os.SystemClock.elapsedRealtime()
        redirectInput.setText("")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PsnAuth.loginUrl(state))).addCategory(Intent.CATEGORY_BROWSABLE))
            status.text = t("在 Sony 页面登录，随后返回并粘贴成功网址。", "Sign in on Sony, then return and paste the success URL.")
        } catch (_: ActivityNotFoundException) {
            pendingState = null
            status.text = t("未找到浏览器。", "No browser available.")
        } catch (_: SecurityException) { pendingState = null; status.text = safeError() }
    }
    private fun finishSignIn() {
        if (busy) return
        val state = pendingState
        val pasted = redirectInput.text.toString()
        redirectInput.setText("")
        val code = if (state != null && android.os.SystemClock.elapsedRealtime() - stateCreatedAt <= 600000L) PsnAuth.codeFromRedirect(pasted, state) else null
        pendingState = null // Single use, including validation failure.
        if (code == null) { status.text = t("网址或登录状态不匹配，请重新登录。", "URL or sign-in state mismatch. Start sign-in again."); return }
        val token = newEpoch()
        setBusy(true, t("正在读取 Account ID…", "Reading Account ID…"))
        submit {
            var bytes: ByteArray? = null
            try {
                val id = PsnAuth.fetchAccountId(code)
                bytes = decodeAccountId(id)
                synchronized(lifecycleLock) { if (!destroyed && epoch == token) store.saveAccountId(bytes!!) }
                main.post {
                    if (current(token)) { accountInput.setText(id); setBusy(false, t("Account ID 已取得。", "Account ID ready.")) }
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
        if (!validHost(host) || !pinText.matches(Regex("[0-9]{8}"))) { status.text = t("请输入有效 PS5 IP 和 8 位配对码。", "Enter a valid PS5 IP and 8-digit pairing code."); return }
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
    private fun cancelAndFinish() { cancelWork(); setResult(RESULT_CANCELED); finish() }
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
        super.onStop()
    }
    override fun onDestroy() {
        synchronized(lifecycleLock) { destroyed = true; epoch++ }
        pendingState = null
        if (::accountInput.isInitialized) accountInput.setText("")
        if (::pinInput.isInitialized) pinInput.setText("")
        if (::redirectInput.isInitialized) redirectInput.setText("")
        submit { disposeRegistration() }
        worker.shutdown() // Queued cleanup runs; no join on UI/native callback threads.
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
