// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package io.github.brijoe.psrift.stream

import android.os.Handler
import android.os.Looper
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import java.net.InetSocketAddress
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Bounded broadcast discovery; native construction and teardown share one owner thread. */
class LanDiscovery(private val onHosts: (List<Host>) -> Unit, private val onError: () -> Unit) {
    class Host(val name: String, val address: String, val standby: Boolean, val ready: Boolean = false)
    private val main = Handler(Looper.getMainLooper())
    private val apiLock = Any()
    private val worker = ScheduledThreadPoolExecutor(1).apply {
        removeOnCancelPolicy = true
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        setContinueExistingPeriodicTasksAfterShutdownPolicy(false)
    }
    private val generation = AtomicLong()
    private var service: DiscoveryService? = null
    private var timeout: ScheduledFuture<*>? = null
    @Volatile private var closed = false
    // Owner-thread fields; the last snapshot is retained at timeout instead of dropping every host.
    private var accepting = false
    private var lastHosts: List<Host> = emptyList()

    fun search() = synchronized(apiLock) {
        if (closed) return@synchronized
        val id = generation.incrementAndGet()
        worker.execute {
            releaseService()
            if (!current(id)) return@execute
            lastHosts = emptyList()
            accepting = true
            try {
                service = DiscoveryService(DiscoveryServiceOptions(8uL, 3uL, 700uL, InetSocketAddress("255.255.255.255", 9302))) { hosts ->
                    val safe = hosts.filter { it.isPS5 && !it.hostAddr.isNullOrBlank() }.map {
                        Host((it.hostName ?: "PS5").take(80), it.hostAddr!!, it.state == com.metallic.chiaki.lib.DiscoveryHost.State.STANDBY, it.state == com.metallic.chiaki.lib.DiscoveryHost.State.READY)
                    }.distinctBy { it.address }
                    // Never join native discovery from its receiver callback.
                    enqueueIfCurrent(id) {
                        if (accepting) {
                            lastHosts = safe
                            post(id) { onHosts(safe) }
                        }
                    }
                }
                timeout = worker.schedule({
                    if (current(id)) {
                        accepting = false
                        val finalHosts = lastHosts
                        releaseService()
                        // Also delivers an empty result when native emitted no callbacks at all.
                        post(id) { onHosts(finalHosts) }
                    }
                }, 8000, TimeUnit.MILLISECONDS)
            } catch (_: Exception) { fail(id) }
            catch (_: LinkageError) { fail(id) }
        }
    }
    private fun fail(id: Long) {
        accepting = false
        releaseService()
        post(id) { onError() }
    }
    private fun current(id: Long) = !closed && generation.get() == id
    private fun post(id: Long, action: () -> Unit) { main.post { if (current(id)) action() } }
    private fun enqueueIfCurrent(id: Long, action: () -> Unit) = synchronized(apiLock) {
        if (!current(id)) return@synchronized
        worker.execute { if (current(id)) action() }
    }
    private fun releaseService() {
        timeout?.cancel(false); timeout = null
        accepting = false
        val old = service; service = null
        try { old?.dispose() } catch (_: Exception) {} catch (_: LinkageError) {}
    }
    fun pause() = synchronized(apiLock) {
        if (closed) return@synchronized
        generation.incrementAndGet()
        main.removeCallbacksAndMessages(null)
        worker.execute { releaseService() }
    }
    fun close() = synchronized(apiLock) {
        if (closed) return@synchronized
        closed = true
        generation.incrementAndGet()
        main.removeCallbacksAndMessages(null)
        worker.execute { releaseService() }
        // No interruption while native receiver join/free is in progress.
        worker.shutdown()
    }
}
