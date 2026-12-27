package io.local.fcmguardian

import java.time.LocalDateTime
import java.time.LocalTime

internal enum class Recovery { READY, SEND, WAIT }
internal fun recovery(socket:Boolean?,link:Link)=when {
    socket==true && link==Link.ONLINE -> Recovery.READY
    socket==false && link==Link.OFFLINE -> Recovery.SEND
    else -> Recovery.WAIT
}

internal data class Morning(val enabled:Boolean=true,val times:List<Int> = listOf(435,450,465),
    val start:Int=30,val delay:Int=30,val checkWake:Boolean=true){
    val nightLabel get()=LocalTime.ofSecondOfDay(start*60L).toString()
    val valid get()=times.size==3 && times.all{it in 1..1439} &&
        start in 0..1439 && (start<times.first() || start>times.last()) && delay in 1..360 && times.zipWithNext().all{(a,b)->b-a>=10}
    fun time(i:Int):LocalTime=LocalTime.ofSecondOfDay(times[i]*60L)
    val label get()=times.indices.joinToString(" · "){time(it).toString()}
    private fun minute(now:LocalDateTime)=now.hour*60+now.minute
    fun night(now:LocalDateTime):Boolean {
        val m=minute(now)
        return enabled && if(start<times.first()) m in start until times.first() else m>=start || m<times.first()
    }
    fun quiet(now:LocalDateTime,offMs:Long?)=night(now) && offMs!=null && offMs>=delay*60000L
    fun key(now:LocalDateTime,i:Int)="${now.toLocalDate()}/${times[i]}"
    fun due(now:LocalDateTime,last:String?):Int {
        if(!enabled)return -1
        val m=minute(now)
        val i=times.indexOfLast{it<=m}
        return if(i<0 || m-times[i]>=15 || key(now,i)==last) -1 else i
    }
}
