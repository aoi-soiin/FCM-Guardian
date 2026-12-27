package io.local.fcmguardian

import android.net.Network
import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.*

// No default-network fallback. Only a TCP handshake, never write application data.
class VpnProbe {
    private val resolver=Executors.newSingleThreadExecutor()
    private fun reason(e:Exception):String {
        val causes=generateSequence<Throwable>(e){it.cause}.take(5).toList()
        val code=causes.firstNotNullOfOrNull { cause ->
            Regex("""\b(EAI_\w+|ENETUNREACH|ECONNREFUSED|ETIMEDOUT|EACCES|EPERM|EHOSTUNREACH|ENONET)\b""")
                .find(cause.message.orEmpty())?.value
        }
        return code ?: (e.cause ?: e).javaClass.simpleName
    }
    fun run(route:Night.Route):String {
        val start=SystemClock.elapsedRealtime()
        var stage="VPN 绑定"
        return try {
            val net=Network.fromNetworkHandle(route.handle)
            Socket().use { socket ->
                net.bindSocket(socket)
                stage="DNS"
                val job=resolver.submit(Callable { net.getAllByName("mtalk.google.com") })
                val addresses=try { job.get(4,TimeUnit.SECONDS) } finally { job.cancel(true) }
                val address=addresses.first()
                val family=if(address.address.size==4) "IPv4" else "IPv6"
                val dnsEnd=SystemClock.elapsedRealtime()
                stage="DNS ${addresses.size} 条 ${dnsEnd-start}ms · 首选 $family TCP 5228"
                socket.connect(InetSocketAddress(address,5228),3000)
                "$stage 已接通 ${SystemClock.elapsedRealtime()-dnsEnd}ms"
            }
        } catch(e:Exception){
            "$stage 失败 ${reason(e)} · 总计 ${SystemClock.elapsedRealtime()-start}ms"
        }
    }
}
