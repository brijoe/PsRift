// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package io.github.brijoe.psrift.stream

import android.os.Handler
import android.os.Looper
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Bounded broadcast discovery; no IP sweep, pairing or wake request. */
class LanDiscovery(private val onHosts: (List<Host>) -> Unit, private val onError: () -> Unit) {
    class Host(val name: String, val address: String, val standby: Boolean)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val generation = AtomicLong()
    private var service: DiscoveryService? = null
    @Volatile private var closed = false
    fun search() {
        if (closed) return
        val id = generation.incrementAndGet()
        worker.execute {
            service?.dispose(); service = null
            if (closed || generation.get() != id) return@execute
            try {
                service = DiscoveryService(DiscoveryServiceOptions(8uL, 3uL, 700uL, InetSocketAddress("255.255.255.255", 9302))) { hosts ->
                    val safe = hosts.filter { it.isPS5 && !it.hostAddr.isNullOrBlank() }.map {
                        Host((it.hostName ?: "PS5").take(80), it.hostAddr!!, it.state == com.metallic.chiaki.lib.DiscoveryHost.State.STANDBY)
                    }.distinctBy { it.address }
                    main.post { if (!closed && generation.get() == id) onHosts(safe) }
                }
                main.postDelayed({
                    if (!closed && generation.get() == id) {
                        generation.incrementAndGet()
                        worker.execute { service?.dispose(); service = null }
                    }
                }, 8000)
            } catch (_: Throwable) { main.post { if (!closed && generation.get() == id) onError() } }
        }
    }
    fun pause() {
        if (closed) return
        generation.incrementAndGet()
        worker.execute { service?.dispose(); service = null }
    }
    fun close() {
        if (closed) return
        closed = true; generation.incrementAndGet(); main.removeCallbacksAndMessages(null)
        worker.execute { service?.dispose(); service = null }
        worker.shutdown()
    }
}
