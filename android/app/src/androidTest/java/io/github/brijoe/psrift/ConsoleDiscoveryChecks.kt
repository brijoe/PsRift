package io.github.brijoe.psrift

import android.app.Instrumentation
import android.os.Bundle
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import io.github.brijoe.psrift.stream.ConsoleStore
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Targeted discovery only: no wake, registration, input or credential output. */
class ConsoleDiscoveryChecks : Instrumentation() {
    override fun onCreate(args: Bundle?) { super.onCreate(args); start() }
    override fun onStart() {
        val result=Bundle(); var service: DiscoveryService?=null
        try {
            val host=ConsoleStore(targetContext).host
            val observation=AtomicReference("none")
            val latch=CountDownLatch(1)
            service=DiscoveryService(DiscoveryServiceOptions(1uL,4uL,700uL,InetSocketAddress(host,9302))) { hosts ->
                hosts.firstOrNull()?.let {
                    observation.set("state=${it.state}, ps5=${it.isPS5}, addressMatches=${it.hostAddr==host}, hasAddress=${!it.hostAddr.isNullOrEmpty()}")
                    latch.countDown()
                }
            }
            latch.await(8,TimeUnit.SECONDS)
            result.putString("stream","Discovery observation: ${observation.get()}. No wake or stream attempted.\n")
        } catch(e: Throwable) { result.putString("stream","Discovery diagnostic incomplete: ${e.javaClass.simpleName}\n") }
        finally { service?.dispose() }
        finish(0,result)
    }
}
