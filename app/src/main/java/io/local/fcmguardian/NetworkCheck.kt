package io.local.fcmguardian

import android.net.Network
import android.os.SystemClock
import java.net.InetSocketAddress
import java.util.concurrent.*

object NetworkCheck {
    // A single user-requested probe. No credentials, application data or stored IP addresses.
    fun test(net:Network?):String {
        if(net==null) return "未发现活动网络"
        val executor=Executors.newSingleThreadExecutor()
        val start=SystemClock.elapsedRealtime()
        try {
            val addresses=executor.submit(Callable { net.getAllByName("mtalk.google.com") }).get(4500,TimeUnit.MILLISECONDS)
            val dns="解析 "+(SystemClock.elapsedRealtime()-start)+" ms"
            if(addresses.isEmpty())return "解析未返回地址"
            val began=SystemClock.elapsedRealtime()
            return runCatching {
                net.socketFactory.createSocket().use{it.connect(InetSocketAddress(addresses.first(),5228),4000)}
                dns+"  ·  TCP "+(SystemClock.elapsedRealtime()-began)+" ms"
            }.getOrElse { dns+"  ·  首地址 TCP 失败" }
        } catch(e:TimeoutException) {return "解析超时"}
        catch(e:Exception){return "无法完成解析"}
        finally{executor.shutdownNow()}
    }
}
