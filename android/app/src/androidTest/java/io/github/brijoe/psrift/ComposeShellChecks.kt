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
    private fun dialogFlag(name: String): Boolean {
        val field=ComposeHomeActivity::class.java.getDeclaredField(name+"\$delegate");field.isAccessible=true
        return (field.get(activity) as androidx.compose.runtime.State<*>).value as Boolean
    }
    private fun hardwareKey(code: Int) { sendKeyDownUpSync(code); waitForIdleSync(); Thread.sleep(180) }
    private fun touchAction(id: String) {
        var x=0f;var y=0f
        ui {
            val node=nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(id)==true }
            val offset=IntArray(2);composeView(activity.window.decorView)!!.getLocationOnScreen(offset)
            x=node.boundsInRoot.center.x+offset[0];y=node.boundsInRoot.center.y+offset[1]
        }
        val at=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(at,android.os.SystemClock.uptimeMillis(),action,x,y,0)
            event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { sendPointerSync(event) } finally {event.recycle()}
        }
        waitForIdleSync();Thread.sleep(200)
    }
    private fun snapshot(name: String) { ui {
        val view=activity.window.decorView
        val image=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
        try { view.draw(android.graphics.Canvas(image)); java.io.FileOutputStream(java.io.File(activity.filesDir,name+".png")).use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }
        finally { image.recycle() }
    } }
    override fun onStart() {
        val prefs = targetContext.getSharedPreferences("psRiftPreferences",0)
        val original = mapOf("language" to prefs.getString("language","system"), "picture" to prefs.getString("picture","BALANCED"))
        val hud = prefs.getBoolean("streamStatsVisible",false)
        val testedKeys=setOf("picture","language","streamStatsVisible","customHeight","customFps","customBitrateAuto","customBitrateKbps","videoCodec","displayMode","statsMode")
        val originalValues=prefs.all.filterKeys { it in testedKeys }
        val result = Bundle(); var exit = 0
        var launched = false
        try {
            for (language in listOf("en","zh-CN")) {
                if (launched) ui { activity.finish() }
                prefs.edit().putString("language",language).commit()
                activity = startActivitySync(Intent().setClassName(targetContext.packageName,ComposeHomeActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as ComposeHomeActivity
                launched = true; waitForIdleSync(); Thread.sleep(500)
                ui {
                    check(activity.page == "home", "home launched")
                    val primary=nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("homeConnect") == true }
                    check(primary!=null,"real connect affordance exists")
                    val request=primary!!.config.getOrNull(SemanticsActions.RequestFocus)?.action
                    check(request?.invoke()==true,"primary focus request available")
                }
                ui { check(activity.focusedActionId.isNotEmpty(),"initial actual focus; window=${activity.hasWindowFocus()}, decor=${activity.window.decorView.hasFocus()}") }
                ui { callActivityOnPause(activity) }
                ui {
                    check(!dialogFlag("foreground"),"pause revokes foreground state")
                    val scanner=ComposeHomeActivity::class.java.getDeclaredField("activeDiscovery");scanner.isAccessible=true
                    check(scanner.get(activity)==null,"pause releases passive discovery owner")
                    check(activity.focusedActionId.isEmpty(),"pause drops old action target")
                }
                ui { callActivityOnResume(activity) }
                ui { check(dialogFlag("foreground"),"resume restores foreground state");check(activity.focusedActionId=="homeConnect","resume focuses current home action") }
                snapshot(if(language=="en") "ComposeHomeEn" else "ComposeHomeZh")
                key(KeyEvent.KEYCODE_DPAD_RIGHT); key(KeyEvent.KEYCODE_BUTTON_A)
                ui { check(activity.page == "settings", "D-pad and A enter settings; actual=${activity.page}, focus=${activity.focusedActionId}") }
                key(KeyEvent.KEYCODE_BUTTON_B)
                action("homeSettings"); ui { check(activity.page == "settings", "settings page") }
                snapshot(if(language=="en") "ComposeSettingsEn" else "ComposeSettingsZh")
                action("picture-SMOOTH"); check(prefs.getString("picture","") == "SMOOTH", "picture saved")
                action("picture-BALANCED")
                action("resolution-540");action("fps-30");action("bitrate-5")
                val custom=io.github.brijoe.psrift.stream.StreamSettingsStore.load(targetContext)
                check(custom.preset=="CUSTOM"&&custom.width==960&&custom.height==540&&custom.fps==30&&custom.bitrateKbps==5000,"custom values reach resolved request")
                action("bitrate-auto");check(io.github.brijoe.psrift.stream.StreamSettingsStore.load(targetContext).bitrateKbps==6000,"native recommended bitrate")
                action("display-FILL");check(prefs.getString("displayMode","")=="FILL","display mode stored")
                action("display-FIT");action("stats-DETAIL");check(prefs.getString("statsMode","")=="DETAIL","detailed HUD stored")
                action("stats-SIMPLE");action("picture-BALANCED")
                action("statsDefault"); check(prefs.getBoolean("streamStatsVisible",false) != hud, "HUD preference toggled")
                action("statsDefault")
                action("settingsForget")
                ui { check(dialogFlag("forgetRequested"),"forget dialog open"); check(activity.focusedActionId=="forgetCancel","forget defaults to cancel") }
                hardwareKey(KeyEvent.KEYCODE_BUTTON_A)
                ui { check(!dialogFlag("forgetRequested"),"A cancels without removing pairing") }
                action("settingsAbout"); ui { check(activity.page == "about", "about page") }
                key(KeyEvent.KEYCODE_BUTTON_B); ui { check(activity.page == "home", "B returns home") }
                action("homeSettings"); action("settingsControls"); key(KeyEvent.KEYCODE_BUTTON_X)
                ui { check(activity.inputText.contains("KEYCODE_BUTTON_X"), "input readout") }
                key(KeyEvent.KEYCODE_BUTTON_B); ui { check(activity.page == "home", "controls returns home") }
                touchAction("homeSettings")
                ui { check(activity.page=="settings","touch opens settings") }
                key(KeyEvent.KEYCODE_BUTTON_B)
                key(KeyEvent.KEYCODE_DPAD_RIGHT); key(KeyEvent.KEYCODE_BUTTON_A)
                ui { check(activity.page=="settings","gamepad navigation resumes after touch") }
                key(KeyEvent.KEYCODE_BUTTON_B)
                key(KeyEvent.KEYCODE_BUTTON_B)
                ui { check(dialogFlag("exitRequested"),"exit dialog open"); check(activity.focusedActionId=="exitCancel","exit defaults to cancel") }
                hardwareKey(KeyEvent.KEYCODE_BUTTON_B)
                ui { check(!dialogFlag("exitRequested")&&!activity.isFinishing,"B cancels exit") }
            }
            result.putString("stream", "PASS: $checks bilingual Compose semantics checks. No stream, wake, login or credential output. Home may perform bounded passive LAN discovery. Physical gamepad navigation remains manual.\n")
        } catch (e: Throwable) { exit=1; result.putString("stream", "FAIL after $checks Compose checks: ${e.javaClass.simpleName}: ${e.message?.take(160)}\n") }
        finally {
            val restore=prefs.edit();for(key in testedKeys)restore.remove(key)
            for((key,value) in originalValues)when(value){is String->restore.putString(key,value);is Boolean->restore.putBoolean(key,value);is Int->restore.putInt(key,value)}
            restore.commit()
            if(launched) ui { activity.finish() }
        }
        finish(exit,result)
    }
}
