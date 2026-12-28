package io.local.fcmguardian

import org.junit.Assert.*
import org.junit.Test

class NightAllowlistTest {
    private val g=Evidence.GMS
    private class Fake(var raw:String?) {
        val writes=mutableListOf<String>()
        val events=mutableListOf<String>()
        var reads=0
        var writable=true
        var overrideRead:((Int)->String?)?=null
        fun service()=NightAllowlist({
            reads++
            val hook=overrideRead
            if(hook==null)raw else hook(reads)
        }, { value ->
            writes.add(value)
            if(writable)raw=value+"\n"
            writable
        }, {events.add(it)})
    }
    @Test fun reloadOnceAndKeepMembers() {
        for(initial in listOf(g,"com.one_"+g+"_com.two_",g+"__",g+"_com.a_b")){
            val f=Fake(initial+"\n")
            val service=f.service()
            assertEquals("配置在列",service.inspect(false))
            assertTrue(f.writes.isEmpty())
            repeat(5){assertEquals("配置在列",service.inspect(true))}
            val changed=f.writes.single()
            assertNotEquals(initial,changed)
            val split=java.util.regex.Pattern.compile("_")
            assertArrayEquals(split.split(initial),split.split(changed))
            assertTrue(f.events.single().contains("缓存未核验"))
            f.service().inspect(true)
            assertEquals(initial,f.writes.last())
        }
    }
    @Test fun absentAndEmpty() {
        for(raw in listOf("null\n","\n","\r\n","null\r\n")){
            val f=Fake(raw)
            val service=f.service()
            assertEquals("未列入",service.inspect(false))
            assertTrue(f.writes.isEmpty())
            service.inspect(true)
            service.inspect(true)
            assertEquals(listOf(g),f.writes)
        }
    }
    @Test fun repairAfterSystemClear() {
        val f=Fake(g+"\n")
        val service=f.service()
        service.inspect(true)
        f.raw="null\n"
        service.inspect(true)
        service.inspect(true)
        assertEquals(listOf(g+"_",g),f.writes)
    }
    @Test fun exactMatchAndPreservation(){
        val f=Fake(g+".suffix_com.example_\n")
        f.service().inspect(true)
        assertEquals(g+".suffix_com.example_"+g,f.writes.single())
    }
    @Test fun failedReadsDoNotWrite() {
        for(raw in listOf(null,"","null"," \n","Error: not found\n","java.lang.SecurityException: denied\n","com.a\ncom.b\n","com.a,"+g+"\n","com."+"a".repeat(8190)+"\n")){
            val f=Fake(raw)
            f.service().inspect(true)
            assertTrue(f.writes.isEmpty())
        }
    }
    @Test fun concurrentEditOrFailedConfirmation(){
        for(second in listOf("com.other\n",null,"null\n")){
            val f=Fake("\n")
            f.overrideRead={if(it==1)"\n" else second}
            val service=f.service()
            service.inspect(true)
            assertTrue(f.writes.isEmpty())
            f.overrideRead=null
            service.inspect(true)
            assertEquals(g,f.writes.single())
        }
    }
    @Test fun failedWriteRetriedNextPass(){
        val f=Fake(g+"\n")
        f.writable=false
        val service=f.service()
        assertTrue(service.inspect(true).contains("写入失败"))
        f.writable=true
        service.inspect(true)
        assertEquals(g+"_\n",f.raw)
    }
    @Test fun failedVerificationCanRecoverWithoutSecondWrite(){
        val f=Fake(g+"\n")
        f.overrideRead={if(it==3)null else f.raw}
        val service=f.service()
        assertTrue(service.inspect(true).contains("回读异常"))
        assertEquals("配置在列",service.inspect(true))
        assertEquals(1,f.writes.size)
    }
    @Test fun differentReadbackNeverClaimsSuccess(){
        val f=Fake("null\n")
        f.overrideRead={if(it==3)"com.other\n" else f.raw}
        assertTrue(f.service().inspect(true).contains("回读不一致"))
        assertEquals(1,f.writes.size)
    }
}
