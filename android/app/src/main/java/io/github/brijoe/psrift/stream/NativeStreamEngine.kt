// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package io.github.brijoe.psrift.stream

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Surface
import com.metallic.chiaki.lib.Codec
import com.metallic.chiaki.lib.ConnectInfo
import com.metallic.chiaki.lib.ConnectVideoProfile
import com.metallic.chiaki.lib.ConnectedEvent
import com.metallic.chiaki.lib.ControllerState
import com.metallic.chiaki.lib.CreateError
import com.metallic.chiaki.lib.LoginPinRequestEvent
import com.metallic.chiaki.lib.QuitEvent
import com.metallic.chiaki.lib.Session
import com.metallic.chiaki.lib.StreamStats
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** LAN only. MediaCodec decoding and Opus/Oboe playback belong to the vendored JNI session. */
class NativeStreamEngine(private val listener: Listener) {
    interface Listener {
        /** Protocol handshake only. Wait for onFrameStats(frames > 0) before claiming video. */
        fun onConnected()
        /** Nonnegative codes are native quit reasons; negative codes are bridge failures. */
        fun onQuit(code: Int, isError: Boolean)
        fun onLoginPinRequested(incorrect: Boolean)
        /** Actual native decoder output count, not packets received or handshake progress. */
        fun onFrameStats(frames: Long)
        fun onUnavailable()
    }

    interface StatsListener {
        /** Native sampled counters. pingMs is handshake RTT, not continuous ping or input latency. */
        fun onStats(stats: StreamStats)
    }

    interface DiagnosticsListener { fun onDiagnostics(values: LongArray) }
    @Volatile private var diagnosticsListener: DiagnosticsListener? = null
    fun setDiagnosticsListener(value: DiagnosticsListener?) = synchronized(apiLock) {
        if (!disposed.get()) diagnosticsListener=value
    }
    @Volatile private var statsListener: StatsListener? = null
    fun setStatsListener(value: StatsListener?) = synchronized(apiLock) {
        if (!disposed.get()) statsListener = value
    }

    private class Running(val generation: Long, val session: Session) {
        val quitting = AtomicBoolean(false)
        @Volatile var quit: Pair<Int, Boolean>? = null
        var connected = false
        var lastFrames = -1L
        var poll: ScheduledFuture<*>? = null
        var connectTimeout: ScheduledFuture<*>? = null
        var input = ControllerState()
        val dpad = DpadState()
        var finger: UByte? = null
        var digitalLeftTrigger = false
        var digitalRightTrigger = false
        var analogLeftTrigger = 0
        var analogRightTrigger = 0
        val deviceButtons = mutableMapOf<Int, UInt>()
        val leftTriggerDevices = mutableSetOf<Int>()
        val rightTriggerDevices = mutableSetOf<Int>()
    }

    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicLong()
    private val disposed = AtomicBoolean(false)
    private val apiLock = Any()
    private val worker = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "PsRiftNativeStream").apply { isDaemon = true }
    }.apply {
        removeOnCancelPolicy = true
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        setContinueExistingPeriodicTasksAfterShutdownPolicy(false)
    }
    // Accessed only by worker. JNI event callbacks only set atomic/volatile event fields.
    private var running: Running? = null

    fun start(host: String, registKey: ByteArray, rpKey: ByteArray, width: Int,
              height: Int, bitrateKbps: Int, surface: Surface) = start(host,registKey,rpKey,width,height,bitrateKbps,surface,Codec.CODEC_H264)

    fun start(host: String, registKey: ByteArray, rpKey: ByteArray, width: Int,
              height: Int, bitrateKbps: Int, surface: Surface, codec: Codec) =
        start(host,registKey,rpKey,width,height,bitrateKbps,surface,codec,60)

    fun start(host: String, registKey: ByteArray, rpKey: ByteArray, width: Int,
              height: Int, bitrateKbps: Int, surface: Surface, codec: Codec, fps: Int) {
        synchronized(apiLock) {
            if (disposed.get()) return
            val id = generation.incrementAndGet()
            // Never retain caller-owned key arrays or log credential material.
            val registration = registKey.copyOf()
            val secret = rpKey.copyOf()
            if (!submit {
                closeRunning(rest = false)
                if (!isCurrent(id)) { registration.fill(0); secret.fill(0); return@submit }
                if (host.isBlank() || host.length > 253 || host.any { it.isWhitespace() || it.isISOControl() }
                    || registration.size != 16 || secret.size != 16
                    || width !in 320..1920 || height !in 180..1080
                    || bitrateKbps !in 1000..100000 || (fps!=30&&fps!=60) || !surface.isValid || codec==Codec.CODEC_H265_HDR) {
                    registration.fill(0); secret.fill(0)
                    post(id) { listener.onQuit(ERROR_INVALID_ARGUMENT, true) }
                    return@submit
                }
                var context: Running? = null
                try {
                    val profile = ConnectVideoProfile(width, height, fps, bitrateKbps, codec)
                    // JNI copies the credential arrays into its connection structure synchronously.
                    val info = ConnectInfo(true, host, registration, secret, profile, false)
                    val session = Session(info, null, false)
                    val current = Running(id, session)
                    context = current
                    running = current
                    session.eventCallback = { event ->
                        when (event) {
                            is ConnectedEvent -> submit {
                                if (isRunning(current)) {
                                    current.connected = true
                                    current.connectTimeout?.cancel(false)
                                    current.connectTimeout = null
                                    post(id) { if (!current.quitting.get()) listener.onConnected() }
                                }
                            }
                            is LoginPinRequestEvent -> submit {
                                if (isRunning(current)) {
                                    // Human PIN entry must not expire under the transport handshake watchdog.
                                    current.connectTimeout?.cancel(false)
                                    current.connectTimeout = null
                                    post(id) { if (!current.quitting.get()) listener.onLoginPinRequested(event.pinIncorrect) }
                                }
                            }
                            is QuitEvent -> {
                                current.quit = event.reason.value to event.reason.isError
                                if (current.quitting.compareAndSet(false, true)) submit {
                                    if (running === current) {
                                        val reason = current.quit!!
                                        closeRunning(rest = false)
                                        post(id) { listener.onQuit(reason.first, reason.second) }
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                    session.setAudioDevice(0)
                    session.setHapticsDevice(0)
                    session.setSurface(surface)
                    if (!isCurrent(id)) { closeRunning(false); return@submit }
                    val error = session.start()
                    if (!error.isSuccess) {
                        closeRunning(false)
                        post(id) { listener.onQuit(-error.value.coerceAtLeast(1), true) }
                    } else if (isRunning(current)) {
                        current.connectTimeout = worker.schedule({
                            if (isRunning(current) && !current.connected) {
                                closeRunning(false)
                                post(id) { listener.onQuit(ERROR_CONNECTION_TIMEOUT, true) }
                            }
                        }, 40, TimeUnit.SECONDS)
                        current.poll = worker.scheduleWithFixedDelay({ pollStats(current) }, 0, 500, TimeUnit.MILLISECONDS)
                    } else {
                        closeRunning(false)
                    }
                } catch (_: LinkageError) {
                    if (context != null && running === context) closeRunning(false)
                    post(id) { listener.onUnavailable() }
                } catch (error: CreateError) {
                    if (context != null && running === context) closeRunning(false)
                    post(id) { listener.onQuit(-error.errorCode.value.coerceAtLeast(1), true) }
                } catch (_: Exception) {
                    if (context != null && running === context) closeRunning(false)
                    post(id) { listener.onQuit(ERROR_BACKEND, true) }
                } finally {
                    registration.fill(0)
                    secret.fill(0)
                }
            }) { registration.fill(0); secret.fill(0) }
        }
    }

    /** Serialized native stop + join/free; never blocks the Android main or JNI callback thread. */
    fun stop(rest: Boolean) {
        synchronized(apiLock) {
            if (disposed.get()) return
            val id = generation.incrementAndGet()
            submit {
                val outcome = closeRunning(rest) ?: (LOCAL_STOP_COMPLETED to false)
                post(id) { listener.onQuit(outcome.first, outcome.second) }
            }
        }
    }

    fun dispose() {
        synchronized(apiLock) {
            if (!disposed.compareAndSet(false, true)) return
            generation.incrementAndGet()
            statsListener = null
            diagnosticsListener = null
            main.removeCallbacksAndMessages(null)
            submit { closeRunning(false) }
            // Already queued teardown runs; later public submissions and UI callbacks are rejected.
            worker.shutdown()
        }
    }

    /** Surface lifetime belongs to the caller. Detach before releasing its Surface. */
    fun setSurface(surface: Surface?) = operate { context ->
        context.session.setSurface(surface?.takeIf { it.isValid })
    }

    fun key(keyCode: Int, down: Boolean) = keyFromDevice(keyCode, down, -1)

    fun keyFromDevice(keyCode: Int, down: Boolean, deviceId: Int) = operate { context ->
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                if (down) context.leftTriggerDevices.add(deviceId) else context.leftTriggerDevices.remove(deviceId)
                context.digitalLeftTrigger = context.leftTriggerDevices.isNotEmpty()
            }
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                if (down) context.rightTriggerDevices.add(deviceId) else context.rightTriggerDevices.remove(deviceId)
                context.digitalRightTrigger = context.rightTriggerDevices.isNotEmpty()
            }
            else -> {
                val mask = buttonMask(keyCode)
                if (mask == 0U) return@operate
                if ((mask and DpadState.MASK.toUInt()) != 0U) {
                    context.dpad.key(deviceId, mask.toInt(), down)
                    mergeDpad(context)
                } else {
                    val previous = context.deviceButtons[deviceId] ?: 0U
                    val next = if (down) previous or mask else previous and mask.inv()
                    if (next == 0U) context.deviceButtons.remove(deviceId) else context.deviceButtons[deviceId] = next
                    mergeDeviceButtons(context)
                }
            }
        }
        updateTriggers(context)
        sendInput(context)
    }

    fun axes(lx: Float, ly: Float, rx: Float, ry: Float, lt: Float, rt: Float) = operate { context ->
        context.input.leftX = axis(lx)
        context.input.leftY = axis(ly)
        context.input.rightX = axis(rx)
        context.input.rightY = axis(ry)
        context.analogLeftTrigger = trigger(lt)
        context.analogRightTrigger = trigger(rt)
        updateTriggers(context)
        sendInput(context)
    }

    fun hatAxes(deviceId: Int, x: Float, y: Float) = operate { context ->
        context.dpad.hat(deviceId, x, y)
        mergeDpad(context)
        sendInput(context)
    }

    fun removeInputDevice(deviceId: Int) = operate { context ->
        context.dpad.removeDevice(deviceId)
        context.deviceButtons.remove(deviceId)
        context.leftTriggerDevices.remove(deviceId)
        context.rightTriggerDevices.remove(deviceId)
        context.digitalLeftTrigger = context.leftTriggerDevices.isNotEmpty()
        context.digitalRightTrigger = context.rightTriggerDevices.isNotEmpty()
        // The legacy axes API has no device ID. Neutralize its snapshot on detach rather than
        // leave a removed device's stick/trigger latched. Other live devices re-report on move.
        context.input.leftX = 0; context.input.leftY = 0
        context.input.rightX = 0; context.input.rightY = 0
        context.analogLeftTrigger = 0; context.analogRightTrigger = 0
        mergeDeviceButtons(context)
        mergeDpad(context)
        updateTriggers(context)
        sendInput(context)
    }

    private fun mergeDeviceButtons(context: Running) {
        val physicalMask = (0xffffU and DpadState.MASK.toUInt().inv()) and
            (ControllerState.BUTTON_PS or ControllerState.BUTTON_TOUCHPAD).inv()
        var pressed = 0U
        context.deviceButtons.values.forEach { pressed = pressed or it }
        context.input.buttons = (context.input.buttons and physicalMask.inv()) or (pressed and physicalMask)
    }

    private fun mergeDpad(context: Running) {
        context.input.buttons = (context.input.buttons and DpadState.MASK.toUInt().inv()) or context.dpad.buttons().toUInt()
    }

    fun neutralize() = operate { context ->
        clearInput(context)
        sendInput(context)
    }

    fun psButton(down: Boolean) = operate { context ->
        context.input.buttons = if (down) context.input.buttons or ControllerState.BUTTON_PS
            else context.input.buttons and ControllerState.BUTTON_PS.inv()
        sendInput(context)
    }

    /** One touch contact; x/y are normalized to [0,1]. Click is separate from contact. */
    fun touch(x: Float, y: Float, down: Boolean) = operate { context ->
        if (!down) {
            context.finger?.let { context.input.stopTouch(it) }
            context.finger = null
        } else {
            val tx = (finiteUnit(x) * 1919).roundToInt().toUShort()
            val ty = (finiteUnit(y) * 941).roundToInt().toUShort()
            val finger = context.finger
            if (finger == null) context.finger = context.input.startTouch(tx, ty)
            else context.input.setTouchPos(finger, tx, ty)
        }
        sendInput(context)
    }

    fun touchClick(down: Boolean) = operate { context ->
        context.input.buttons = if (down) context.input.buttons or ControllerState.BUTTON_TOUCHPAD
            else context.input.buttons and ControllerState.BUTTON_TOUCHPAD.inv()
        sendInput(context)
    }

    fun setLoginPin(pin: String) {
        // Do not retain, persist, interpolate or log the PIN. Native API expects ASCII digits.
        if (pin.length != 4 || pin.any { it !in '0'..'9' }) return
        operate { context ->
            context.session.setLoginPin(pin)
            if (!context.connected) {
                context.connectTimeout?.cancel(false)
                context.connectTimeout = worker.schedule({
                    if (isRunning(context) && !context.connected) {
                        closeRunning(false)
                        post(context.generation) { listener.onQuit(ERROR_CONNECTION_TIMEOUT, true) }
                    }
                }, 40, TimeUnit.SECONDS)
            }
        }
    }

    private fun pollStats(context: Running) {
        if (!isRunning(context)) return
        try {
            val stats = context.session.getStats() ?: return
            val subscriber = statsListener
            if (subscriber != null) post(context.generation) {
                if (!context.quitting.get() && statsListener === subscriber) subscriber.onStats(stats)
            }
            val diagnosticsSubscriber=diagnosticsListener
            if(diagnosticsSubscriber!=null) {
                val diagnostics=context.session.getDiagnostics()
                if(diagnostics!=null)post(context.generation) {
                    if(!context.quitting.get()&&diagnosticsListener===diagnosticsSubscriber)diagnosticsSubscriber.onDiagnostics(diagnostics)
                }
            }
            val frames = stats.framesRendered
            if (frames >= 0 && frames != context.lastFrames) {
                context.lastFrames = frames
                post(context.generation) { if (!context.quitting.get()) listener.onFrameStats(frames) }
            }
        } catch (_: LinkageError) {
            fail(context, unavailable = true)
        } catch (_: Exception) {
            fail(context, unavailable = false)
        }
    }

    private fun operate(action: (Running) -> Unit) {
        val id = generation.get()
        if (disposed.get()) return
        submit {
            val context = running
            if (context != null && context.generation == id && isRunning(context)) {
                try { action(context) }
                catch (_: LinkageError) { fail(context, true) }
                catch (_: Exception) { fail(context, false) }
            }
        }
    }

    private fun fail(context: Running, unavailable: Boolean) {
        if (running !== context) return
        context.quitting.set(true)
        closeRunning(false)
        post(context.generation) {
            if (unavailable) listener.onUnavailable() else listener.onQuit(ERROR_BACKEND, true)
        }
    }

    /** Returns only after the old decoder, native session and audio output have been freed. */
    private fun closeRunning(rest: Boolean): Pair<Int, Boolean>? {
        val context = running ?: return null
        running = null
        context.quitting.set(true)
        context.poll?.cancel(false)
        context.poll = null
        context.connectTimeout?.cancel(false)
        context.connectTimeout = null
        // Detach callbacks before stop/join. The native receiver must never wait for UI cleanup.
        context.session.eventCallback = null
        var failed = rest && !context.connected
        try { clearInput(context); context.session.setControllerState(context.input) } catch (_: Exception) { failed = true } catch (_: LinkageError) { failed = true }
        if (rest && context.connected) {
            try { if (!context.session.gotoBed().isSuccess) failed = true } catch (_: Exception) { failed = true } catch (_: LinkageError) { failed = true }
        }
        // Stop producer/socket work before killing the decoder Surface and joining output.
        try { if (!context.session.stop().isSuccess) failed = true } catch (_: Exception) { failed = true } catch (_: LinkageError) { failed = true }
        try { context.session.setSurface(null) } catch (_: Exception) { failed = true } catch (_: LinkageError) { failed = true }
        // dispose() performs native join/free. Do not invoke it from eventCallback.
        try { context.session.dispose() } catch (_: Exception) { failed = true } catch (_: LinkageError) { failed = true }
        context.session.eventCallback = null
        val quit = context.quit
        return if (failed) ERROR_BACKEND to true else quit ?: (LOCAL_STOP_COMPLETED to false)
    }

    private fun clearInput(context: Running) {
        context.input = ControllerState()
        context.dpad.clear()
        context.deviceButtons.clear()
        context.leftTriggerDevices.clear()
        context.rightTriggerDevices.clear()
        context.finger = null
        context.digitalLeftTrigger = false
        context.digitalRightTrigger = false
        context.analogLeftTrigger = 0
        context.analogRightTrigger = 0
    }
    private fun sendInput(context: Running) { context.session.setControllerState(context.input) }
    private fun updateTriggers(context: Running) {
        context.input.l2State = (if (context.digitalLeftTrigger) 255 else context.analogLeftTrigger).toUByte()
        context.input.r2State = (if (context.digitalRightTrigger) 255 else context.analogRightTrigger).toUByte()
    }
    private fun isCurrent(id: Long) = !disposed.get() && generation.get() == id
    private fun isRunning(context: Running) = running === context && isCurrent(context.generation) && !context.quitting.get()
    private fun post(id: Long, action: () -> Unit) {
        main.post { if (isCurrent(id)) action() }
    }
    private fun submit(action: () -> Unit): Boolean = try {
        worker.execute(action)
        true
    } catch (_: RejectedExecutionException) { false }

    companion object {
        /** JNI may not emit a quit event before a successful explicit stop/join. This is lifecycle completion, not console rest confirmation. */
        const val LOCAL_STOP_COMPLETED = -1000
        const val ERROR_INVALID_ARGUMENT = -1001
        const val ERROR_BACKEND = -1002
        const val ERROR_CONNECTION_TIMEOUT = -1003
        private fun finiteUnit(value: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
        private fun trigger(value: Float) = (finiteUnit(value) * 255f).roundToInt()
        private fun axis(value: Float): Short {
            val safe = if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
            return (safe * if (safe < 0) 32768f else 32767f).roundToInt().toShort()
        }
        private fun buttonMask(keyCode: Int): UInt = when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> ControllerState.BUTTON_CROSS
            KeyEvent.KEYCODE_BUTTON_B -> ControllerState.BUTTON_MOON
            KeyEvent.KEYCODE_BUTTON_X -> ControllerState.BUTTON_BOX
            KeyEvent.KEYCODE_BUTTON_Y -> ControllerState.BUTTON_PYRAMID
            KeyEvent.KEYCODE_DPAD_LEFT -> ControllerState.BUTTON_DPAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> ControllerState.BUTTON_DPAD_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> ControllerState.BUTTON_DPAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> ControllerState.BUTTON_DPAD_DOWN
            KeyEvent.KEYCODE_BUTTON_L1 -> ControllerState.BUTTON_L1
            KeyEvent.KEYCODE_BUTTON_R1 -> ControllerState.BUTTON_R1
            KeyEvent.KEYCODE_BUTTON_THUMBL -> ControllerState.BUTTON_L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> ControllerState.BUTTON_R3
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> ControllerState.BUTTON_OPTIONS
            KeyEvent.KEYCODE_BUTTON_SELECT -> ControllerState.BUTTON_SHARE
            else -> 0U
        }
    }
}
