package io.github.brijoe.psrift

import android.app.Instrumentation
import android.os.Bundle
import com.metallic.chiaki.lib.DiscoveryHost
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import io.github.brijoe.psrift.stream.ConsoleStore
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Discovery only. Reports protocol states, not host names/addresses/registration keys. */
class NetworkReachabilityChecks : Instrumentation() {
    private var expectedHost: String? = null
    override fun onCreate(args: Bundle?) { super.onCreate(args); expectedHost=args?.getString("expectedHost"); start() }
    override fun onStart() {
        val result=Bundle()
        val host=ConsoleStore(targetContext).host
        val parts=mutableListOf<String>()
        expectedHost?.let { parts+="Stored paired address matches user-supplied target: ${host==it}" }
        parts+="Stored address format valid: ${android.util.Patterns.IP_ADDRESS.matcher(host).matches()}"
        try {
            DatagramSocket().use { socket ->
                socket.soTimeout=3000
                val request="SRCH * HTTP/1.1\ndevice-discovery-protocol-version:00030010\n".toByteArray(Charsets.US_ASCII)
                socket.send(DatagramPacket(request,request.size,InetAddress.getByName(host),9302))
                val buffer=ByteArray(4096);val packet=DatagramPacket(buffer,buffer.size);socket.receive(packet)
                val text=String(buffer,0,packet.length,Charsets.US_ASCII)
                parts+="Java UDP response: "+text.lineSequence().first().take(40)
                parts+="Host ID header present: "+text.contains("host-id:",true)
            }
        } catch(e: Exception) { parts+="Java UDP: "+e.javaClass.simpleName }
        for(target in listOf(host,"255.255.255.255")) {
            val observation=AtomicReference("no result");val latch=CountDownLatch(1);var service:DiscoveryService?=null
            try {
                service=DiscoveryService(DiscoveryServiceOptions(8uL,4uL,700uL,InetSocketAddress(target,9302))) { hosts ->
                    if(hosts.isNotEmpty()) { val h=hosts.first();observation.set("count=${hosts.size}, state=${h.state}, isPS5=${h.isPS5}, addressMatches=${h.hostAddr==host}");latch.countDown() }
                }
                latch.await(5,TimeUnit.SECONDS)
            } catch(e: Throwable){observation.set(e.javaClass.simpleName)}
            finally {service?.dispose()}
            parts+=(if(target==host)"Native unicast: " else "Native broadcast: ")+observation.get()
        }
        result.putString("stream",parts.joinToString("\n")+"\nNo wake or stream sent.\n")
        finish(0,result)
    }
}
