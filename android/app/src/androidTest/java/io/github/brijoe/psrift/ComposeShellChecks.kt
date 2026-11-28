package io.github.brijoe.psrift

import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.util.concurrent.atomic.AtomicReference

/** Compose semantics regression. Never activates connect, forget, Sony sign-in or console rest. */
class ComposeShellChecks : Instrumentation() {
    private var checks = 0
    private lateinit var activity: ComposeHomeActivity
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    private fun check(value: Boolean, label: String) { checks++; if (!value) throw AssertionError(label) }
    private fun ui(task: () -> Unit) {
        val failure = AtomicReference<Throwable?>()
        runOnMainSync { try { task() } catch (e: Throwable) { failure.set(e) } }
        waitForIdleSync()
        // Compose applies snapshot changes on a later frame than the Activity main queue.
        Thread.sleep(120)
        waitForIdleSync()
        failure.get()?.let { throw AssertionError(it) }
    }
    private fun composeView(view: View): View? {
        if (view.javaClass.name.endsWith("AndroidComposeView")) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) composeView(view.getChildAt(i))?.let { return it }
        return null
    }
    private fun nodes(): List<SemanticsNode> {
        val view = composeView(activity.window.decorView) ?: error("Compose tree missing")
        val method = view.javaClass.methods.first { it.name.startsWith("getSemanticsOwner") && it.parameterCount == 0 }
        val owner = method.invoke(view) as SemanticsOwner
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { walk(it) }
        return walk(owner.rootSemanticsNode)
    }
    private fun action(id: String) {
        ui {
            val node = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(id) == true }
            check(node != null, "action exists $id")
            check(node!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true, "click $id")
        }
    }
    private fun key(code: Int) { ui { activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) } }
    override fun onStart() {
        val prefs = targetContext.getSharedPreferences("psRiftPreferences",0)
        val original = mapOf("language" to prefs.getString("language","system"), "picture" to prefs.getString("picture","BALANCED"))
        val hud = prefs.getBoolean("streamStatsVisible",false)
        val result = Bundle(); var exit = 0
        var launched = false
        try {
            for (language in listOf("en","zh-CN")) {
                if (launched) ui { activity.finish() }
                prefs.edit().putString("language",language).commit()
                activity = startActivitySync(Intent().setClassName(targetContext.packageName,ComposeHomeActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as ComposeHomeActivity
                launched = true; waitForIdleSync(); Thread.sleep(500)
                ui { check(activity.page == "home", "home launched"); check(nodes().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("homeConnect") == true }, "real connect affordance exists") }
                key(KeyEvent.KEYCODE_DPAD_RIGHT); key(KeyEvent.KEYCODE_DPAD_DOWN); key(KeyEvent.KEYCODE_BUTTON_A)
                ui { check(activity.page == "settings", "D-pad and A enter settings") }
                key(KeyEvent.KEYCODE_BUTTON_B)
                action("homeSettings"); ui { check(activity.page == "settings", "settings page") }
                action("picture-SMOOTH"); check(prefs.getString("picture","") == "SMOOTH", "picture saved")
                action("picture-BALANCED"); action("statsDefault"); check(prefs.getBoolean("streamStatsVisible",false) != hud, "HUD preference toggled")
                action("statsDefault")
                action("settingsAbout"); ui { check(activity.page == "about", "about page") }
                key(KeyEvent.KEYCODE_BUTTON_B); ui { check(activity.page == "home", "B returns home") }
                action("homeControls"); key(KeyEvent.KEYCODE_BUTTON_X)
                ui { check(activity.inputText.contains("KEYCODE_BUTTON_X"), "input readout") }
                key(KeyEvent.KEYCODE_BUTTON_B); ui { check(activity.page == "home", "controls returns home") }
            }
            result.putString("stream", "PASS: $checks bilingual Compose semantics checks. No network, console commands or credential reads. Physical gamepad navigation remains manual.\n")
        } catch (e: Throwable) { exit=1; result.putString("stream", "FAIL after $checks Compose checks: ${e.javaClass.simpleName}: ${e.message?.take(160)}\n") }
        finally {
            prefs.edit().putString("language",original["language"]).putString("picture",original["picture"]).putBoolean("streamStatsVisible",hud).commit()
            if(launched) ui { activity.finish() }
        }
        finish(exit,result)
    }
}
