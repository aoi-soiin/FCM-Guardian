package io.local.fcmguardian

import android.app.Application
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.util.Log
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.Executors

internal val settingsLock=Any()
internal fun SharedPreferences.policy()=RestorePolicy(getBoolean("watch",false),getBoolean("protect",false))

// Activity, alarms and binder delivery may race on cold start. Re-read switches under
// the same lock as user changes and never re-run maintenance for an active service.
internal fun Context.restore(svc:IGuard,background:Boolean=false):JSONObject=synchronized(settingsLock){
    val prefs=getSharedPreferences("switches",0)
    val target=prefs.policy()
    val before=JSONObject(svc.status())
    if(background && !target.active)return@synchronized before
    if(!before.optBoolean("durable")){
        ParcelFileDescriptor.open(File(noBackupFilesDir,"events.txt"),
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE).use{svc.attach(it)}
    }
    svc.plan(prefs.morning())
    (applicationContext as? GuardianApp)?.rememberGuard(svc)
    val need=target.missing(before.getBoolean("monitor"),before.getBoolean("protect"))
    if(need.watch)svc.monitor(true)
    if(need.protect)svc.protect(true)
    if(background && need.active){
        scheduleMorning()
        svc.restored()
    }
    val after=JSONObject(svc.status())
    check(!target.missing(after.getBoolean("monitor"),after.getBoolean("protect")).active)
    after
}

// The Drop-In server only notifies running packages. Give a reclaimed client a
// chance to reconnect without waking the device or starting a foreground service.
internal const val RECOVER="io.local.fcmguardian.RECOVER"
@Synchronized internal fun Context.scheduleRecovery(soon:Boolean=false){
    val am=getSystemService(AlarmManager::class.java)
    val token=PendingIntent.getBroadcast(this,8,Intent(this,MorningReceiver::class.java)
        .setAction(RECOVER),PendingIntent.FLAG_IMMUTABLE)
    if(!getSharedPreferences("switches",0).policy().active){am.cancel(token);return}
    val at=SystemClock.elapsedRealtime()+if(soon)60000L else 900000L
    runCatching{
        if(am.canScheduleExactAlarms())am.setExact(AlarmManager.ELAPSED_REALTIME,at,token)
        else am.set(AlarmManager.ELAPSED_REALTIME,at,token)
    }.onFailure{Log.w("GuardianRestore","fallback scheduling unavailable")}
}

class GuardianApp:Application(){
    private val main by lazy {Handler(Looper.getMainLooper())}
    private val worker=Executors.newSingleThreadExecutor()
    private val args by lazy{guardArgs()}
    @Volatile private var active:ServiceConnection?=null
    private var epoch=0
    // The shell UserService is not an Android application process. Receive
    // protected screen broadcasts here and forward to its existing binder.
    @Volatile private var cachedGuard:IGuard?=null
    internal fun rememberGuard(service:IGuard){ cachedGuard=service }
    private val screenReceiver=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){
            if(intent.action!=Intent.ACTION_SCREEN_ON || !prefs.getBoolean("watch",false))return
            val plan=prefs.morning()
            if(!plan.enabled || !plan.checkWake)return
            val service=cachedGuard
            if(service!=null && runCatching { service.screenOn() }.isSuccess)return
            if(plan.night(java.time.LocalDateTime.now()) && active==null)attempt(++epoch,0,true)
        }
    }
    private val prefs by lazy{getSharedPreferences("switches",0)}
    private fun release(c:ServiceConnection){
        if(active!==c)return
        active=null
        runCatching{Shizuku.unbindUserService(args,c,false)}
    }
    private fun cancel(){
        epoch++
        active?.let{release(it)}
    }
    override fun onCreate(){
        super.onCreate()
        if(Process.myUid()!=applicationInfo.uid || getProcessName()!=packageName)return
        scheduleRecovery(true)
        runCatching {
            registerReceiver(screenReceiver,IntentFilter(Intent.ACTION_SCREEN_ON),Context.RECEIVER_NOT_EXPORTED)
        }.onFailure { Log.w("GuardianWake","SCREEN_ON unavailable") }
        Shizuku.addBinderDeadListener {main.post{cachedGuard=null;cancel();scheduleRecovery(true)}}
        Shizuku.addBinderReceivedListenerSticky {
            main.post{
                if(active==null){
                    val current=++epoch
                    attempt(current,0)
                }
            }
        }
    }
    private fun attempt(id:Int,n:Int,wake:Boolean=false){
        if(id!=epoch || active!=null || !prefs.policy().active)return
        val granted=runCatching{Shizuku.pingBinder() &&
            Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED}.getOrDefault(false)
        if(!prefs.policy().canBind(granted,active!=null)){
            if(n==0)main.postDelayed({attempt(id,1,wake)},2000)
            else Log.w("GuardianRestore","Shizuku unavailable or not authorized")
            return
        }
        val conn=object:ServiceConnection{
            fun finish(error:String?){
                if(active!==this)return
                release(this)
                if(error!=null){
                    Log.w("GuardianRestore",error)
                    if(n<2)main.postDelayed({attempt(id,n+1,wake)},if(n==0)3000L else 15000L)
                }
            }
            override fun onServiceDisconnected(name:ComponentName)=finish("service disconnected")
            override fun onServiceConnected(name:ComponentName,binder:IBinder){
                if(active!==this)return
                val c=this
                worker.execute{
                    val error=runCatching{
                        if(active!==c)return@runCatching
                        val service=IGuard.Stub.asInterface(binder)
                        val result=restore(service,true)
                        if(wake)service.screenOn()
                        Log.i("GuardianRestore","monitor="+result.optBoolean("monitor")+
                            " protect="+result.optBoolean("protect")+" durable="+result.optBoolean("durable"))
                    }.exceptionOrNull()
                    main.post{finish(error?.javaClass?.simpleName)}
                }
            }
        }
        active=conn
        Log.i("GuardianRestore","binder ready, binding "+(n+1))
        runCatching{Shizuku.bindUserService(args,conn)}.onFailure{conn.finish(it.javaClass.simpleName)}
        main.postDelayed({conn.finish("bind timeout")},18000)
    }
}
