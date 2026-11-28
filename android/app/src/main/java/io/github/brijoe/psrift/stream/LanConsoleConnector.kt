// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package io.github.brijoe.psrift.stream

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.metallic.chiaki.lib.DiscoveryHost
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import java.net.InetSocketAddress
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Unicast discovery of one already-paired console; waits for READY after wake. */
class LanConsoleConnector(private val listener: Listener) {
    interface Listener {
        fun onChecking()
        fun onWakeRequested()
        fun onReady(discoveryConfirmed: Boolean)
        fun onFailure()
    }
    private val main = Handler(Looper.getMainLooper())
    private val closed = AtomicBoolean(false)
    private val begun = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val worker = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    private var service: DiscoveryService? = null
    private var credential = 0L
    private var host = ""
    private var gate: ConsoleReadyGate? = null

    fun prepare(address: String, registrationKey: ByteArray) {
        if (closed.get() || !begun.compareAndSet(false, true)) return
        val key = registrationKey.copyOf()
        worker.execute {
            if (closed.get()) { key.fill(0); return@execute }
            try {
                credential = WakeCredential.parse(key)
                host = address
                gate = ConsoleReadyGate(SystemClock.elapsedRealtime())
                post { listener.onChecking() }
                service = DiscoveryService(DiscoveryServiceOptions(1uL, 4uL, 700uL, InetSocketAddress(address, 9302))) { hosts ->
                    if (!closed.get()) try { worker.execute {
                        hosts.firstOrNull { it.isPS5 && it.hostAddr == address }?.let {
                            gate?.observed(it.state == DiscoveryHost.State.READY, it.state == DiscoveryHost.State.STANDBY)
                            tick()
                        }
                    } } catch (_: java.util.concurrent.RejectedExecutionException) { }
                }
                worker.scheduleWithFixedDelay({ if (!closed.get()) tick() }, 0, 250, TimeUnit.MILLISECONDS)
            } catch (_: Throwable) { finish(false) }
            finally { key.fill(0) }
        }
    }
    private fun tick() {
        if (closed.get()) return
        when (gate?.tick(SystemClock.elapsedRealtime())) {
            ConsoleReadyGate.Action.WAKE -> {
                try {
                    DiscoveryService.wakeup(service, host, credential.toULong(), true)
                    post { listener.onWakeRequested() }
                } catch (_: Throwable) { finish(false) }
            }
            ConsoleReadyGate.Action.READY -> finish(true, true)
            ConsoleReadyGate.Action.DIRECT -> finish(true, false)
            ConsoleReadyGate.Action.TIMEOUT -> finish(false)
            else -> Unit
        }
    }
    private fun post(action: () -> Unit) { main.post { if (!closed.get()) action() } }
    private fun finish(success: Boolean, confirmed: Boolean = false) {
        if (!closed.compareAndSet(false, true)) return
        credential = 0L
        try { service?.dispose() } catch (_: Throwable) {} finally { service = null }
        worker.shutdownNow()
        main.post { if (!cancelled.get()) { if (success) listener.onReady(confirmed) else listener.onFailure() } }
    }
    fun close() {
        cancelled.set(true)
        main.removeCallbacksAndMessages(null)
        if (!closed.compareAndSet(false, true)) return
        main.removeCallbacksAndMessages(null)
        worker.execute {
            gate?.cancel(); credential = 0L
            try { service?.dispose() } catch (_: Throwable) {} finally { service = null }
        }
        worker.shutdown()
    }
}
