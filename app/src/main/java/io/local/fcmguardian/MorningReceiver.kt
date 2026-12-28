package io.local.fcmguardian

import android.app.*
import android.content.*
import android.os.*
import java.time.ZonedDateTime
import java.time.LocalDate
import rikka.shizuku.Shizuku

internal fun Context.guardArgs()=Shizuku.UserServiceArgs(ComponentName(this,GuardService::class.java))
    .daemon(true).processNameSuffix("monitor").version(12)
internal fun SharedPreferences.morning():Morning {
    val times=getString("times",null)?.split(",")?.mapNotNull{it.toIntOrNull()} ?: Morning().times
    return Morning(getBoolean("morning",true),times,getInt("nightStart",30),getInt("offMinutes",30),getBoolean("checkWake",true)).takeIf{it.valid} ?: Morning(false)
}
internal fun IGuard.plan(m:Morning)=configureMorning(m.enabled,m.times.toIntArray(),m.start,m.delay,m.checkWake)
internal const val WAKE="io.local.fcmguardian.MORNING"

@Synchronized internal fun Context.scheduleMorning():String {
    val prefs=getSharedPreferences("switches",0)
    val m=prefs.morning()
    val on=m.enabled && prefs.getBoolean("watch",false)
    val am=getSystemService(AlarmManager::class.java)
    val now=ZonedDateTime.now()
    var exact=am.canScheduleExactAlarms()
    val done=prefs.getString("done","")==now.toLocalDate().toString()
    for(i in m.times.indices){
        val intent=Intent(this,MorningReceiver::class.java).setAction(WAKE)
        val token=PendingIntent.getBroadcast(this,i,intent,PendingIntent.FLAG_IMMUTABLE)
        if(!on){am.cancel(token);continue}
        var next=now.toLocalDate().atTime(m.time(i)).atZone(now.zone)
        if(done || !next.isAfter(now))next=next.plusDays(1)
        val ms=next.toInstant().toEpochMilli()
        if(exact)try{
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,token)
            continue
        }catch(_:SecurityException){exact=false}
        try{am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,token)}
        catch(_:RuntimeException){return "定时失败 · 仅轮询补查"}
    }
    return when{!on->"已暂停";exact->"精确定时";else->"普通定时 · 可能延迟"}
}

class MorningReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val app=context.applicationContext
        val prefs=app.getSharedPreferences("switches",0)
        if(intent.action==RECOVER){
            android.util.Log.i("GuardianRestore","non-wakeup check")
            app.scheduleRecovery()
            return
        }
        val m=prefs.morning()
        app.scheduleRecovery(true)
        app.scheduleMorning()
        if(intent.action!=WAKE || !prefs.getBoolean("watch",false) || !m.enabled)return
        val pending=goAsync()
        val handler=Handler(Looper.getMainLooper())
        val args=app.guardArgs()
        var finished=false
        lateinit var connection:ServiceConnection
        lateinit var ready:Shizuku.OnBinderReceivedListener
        fun finish(message:String){
            if(finished)return
            finished=true
            prefs.edit().putString("alarmEvent",java.time.LocalTime.now().withNano(0).toString()+" · "+message).apply()
            Shizuku.removeBinderReceivedListener(ready)
            runCatching{Shizuku.unbindUserService(args,connection,false)}
            pending.finish()
        }
        connection=object:ServiceConnection{
            override fun onServiceDisconnected(name:ComponentName){finish("守护服务断开")}
            override fun onServiceConnected(name:ComponentName,binder:IBinder){
                if(finished)return
                Thread {
                    val result=runCatching {
                        val svc=IGuard.Stub.asInterface(binder)
                        if(!prefs.getBoolean("watch",false) || prefs.morning()!=m)return@runCatching "计划已变更"
                        val state=app.restore(svc,true)
                        if(!state.optBoolean("monitor"))return@runCatching "守护未运行，请打开应用"
                        val online=svc.wakeMorning()
                        if(online && prefs.morning()==m){
                            prefs.edit().putString("done",LocalDate.now().toString()).apply()
                            app.scheduleMorning()
                        }
                        if(online)"已确认在线" else "已交守护判断，详见日志"
                    }.getOrDefault("守护调用失败")
                    handler.post{finish(result)}
                }.start()
            }
        }
        ready=Shizuku.OnBinderReceivedListener {
            handler.post {
                if(!finished)runCatching {
                    if(Shizuku.checkSelfPermission()==android.content.pm.PackageManager.PERMISSION_GRANTED)
                        Shizuku.bindUserService(args,connection)
                    else finish("Shizuku 未授权")
                }.onFailure{finish("无法接入 Shizuku")}
            }
        }
        handler.postDelayed({finish("等待守护超时，请查日志")},8500)
        Shizuku.addBinderReceivedListenerSticky(ready)
    }
}
