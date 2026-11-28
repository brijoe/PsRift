// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package io.github.brijoe.psrift.stream

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.metallic.chiaki.lib.DiscoveryHost
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import java.net.InetSocketAddress
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Broadcast discovery filtered to one paired address; wake packets are not READY acknowledgements. */
class LanConsoleConnector(private val listener: Listener) {
    interface Listener {
        fun onChecking()
        fun onWakeRequested()
        fun onReady(discoveryConfirmed: Boolean)
        fun onFailure()
    }
    private val main = Handler(Looper.getMainLooper())
    private val apiLock = Any()
    private val cancelled = AtomicBoolean(false)
    private val worker = ScheduledThreadPoolExecutor(1).apply {
        removeOnCancelPolicy = true
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        setContinueExistingPeriodicTasksAfterShutdownPolicy(false)
    }
    // Lifecycle admission is protected by apiLock; resource fields belong to worker.
    private var begun = false
    private var closed = false
    private var service: DiscoveryService? = null
    private var polling: ScheduledFuture<*>? = null
    private var credential = 0L
    private var host = ""
    private var gate: ConsoleReadyGate? = null

    fun prepare(address: String, registrationKey: ByteArray) = synchronized(apiLock) {
        if (closed || begun) return@synchronized
        begun = true
        val key = registrationKey.copyOf()
        worker.execute {
            if (cancelled.get()) { key.fill(0); return@execute }
            try {
                require(address.isNotBlank() && address.length <= 253 && address.none { it.isWhitespace() || it.isISOControl() })
                credential = WakeCredential.parse(key)
                host = address
                gate = ConsoleReadyGate(SystemClock.elapsedRealtime())
                post { listener.onChecking() }
                service = DiscoveryService(DiscoveryServiceOptions(8uL, 4uL, 700uL, InetSocketAddress("255.255.255.255", 9302))) { hosts ->
                    enqueueWhileOpen {
                        hosts.firstOrNull { it.isPS5 && it.hostAddr == address }?.let {
                            gate?.observed(it.state == DiscoveryHost.State.READY, it.state == DiscoveryHost.State.STANDBY)
                            tick()
                        }
                    }
                }
                if (!cancelled.get()) polling = worker.scheduleWithFixedDelay({ tick() }, 0, 250, TimeUnit.MILLISECONDS)
            } catch (_: Exception) { finish(false) }
            catch (_: LinkageError) { finish(false) }
            finally { key.fill(0) }
        }
    }
    private fun enqueueWhileOpen(action: () -> Unit) = synchronized(apiLock) {
        if (closed) return@synchronized
        worker.execute { if (!cancelled.get()) action() }
    }
    private fun tick() {
        if (cancelled.get()) return
        when (gate?.tick(SystemClock.elapsedRealtime())) {
            ConsoleReadyGate.Action.WAKE -> {
                try {
                    DiscoveryService.wakeup(service, host, credential.toULong(), true)
                    post { listener.onWakeRequested() }
                } catch (_: Exception) { finish(false) }
                catch (_: LinkageError) { finish(false) }
            }
            ConsoleReadyGate.Action.READY -> finish(true, true)
            ConsoleReadyGate.Action.DIRECT -> {
                // Discovery can be filtered while authenticated unicast wake still works.
                // Try the paired console once, then let the real session report connectivity.
                try {
                    DiscoveryService.wakeup(service, host, credential.toULong(), true)
                    post { listener.onWakeRequested() }
                    polling?.cancel(false); polling = null
                    worker.schedule({ if (!cancelled.get()) finish(true, false) }, 6000, TimeUnit.MILLISECONDS)
                } catch (_: Exception) { finish(false) }
                catch (_: LinkageError) { finish(false) }
            }
            ConsoleReadyGate.Action.TIMEOUT -> finish(false)
            else -> Unit
        }
    }
    private fun post(action: () -> Unit) { main.post { if (!cancelled.get()) action() } }
    private fun releaseService() {
        polling?.cancel(false); polling = null
        credential = 0L
        val old = service; service = null
        try { old?.dispose() } catch (_: Exception) {} catch (_: LinkageError) {}
    }
    private fun finish(success: Boolean, confirmed: Boolean = false) {
        // Never hold apiLock while native dispose joins a receiver callback acquiring apiLock.
        val accepted = synchronized(apiLock) {
            if (closed) false else { closed = true; true }
        }
        if (!accepted) return
        releaseService()
        worker.shutdown()
        post { if (success) listener.onReady(confirmed) else listener.onFailure() }
    }
    fun close() = synchronized(apiLock) {
        // This must revoke a result already queued by finish(), not just active discovery.
        cancelled.set(true)
        main.removeCallbacksAndMessages(null)
        if (closed) return@synchronized
        closed = true
        worker.execute { gate?.cancel(); releaseService() }
        worker.shutdown()
    }
}
