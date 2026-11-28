package io.github.brijoe.psrift

import android.app.Instrumentation
import android.os.Bundle
import io.github.brijoe.psrift.stream.LanDiscovery
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

/** Real bounded discovery only. Does not pair, wake, log addresses or open a session. */
class LanDiscoveryChecks : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val latch = CountDownLatch(1)
        val count = AtomicInteger(0)
        val failed = AtomicBoolean(false)
        val scanner = LanDiscovery({ hosts ->
            count.set(hosts.size)
            if (hosts.isNotEmpty()) latch.countDown()
        }, { failed.set(true); latch.countDown() })
        scanner.search()
        latch.await(10, TimeUnit.SECONDS)
        scanner.close()
        val result = Bundle()
        val ok = !failed.get() && count.get() > 0
        result.putString("stream", if(ok) "PASS: actual handheld broadcast discovered ${count.get()} PS5 console(s). No pairing or stream performed.\n" else "NOT VERIFIED: no PS5 discovery result within timeout; no pairing or stream performed.\n")
        finish(if(ok) 0 else 1, result)
    }
}
