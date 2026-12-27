package io.local.fcmguardian

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

@Composable internal fun MorningPanel(plan:Morning,interactive:Boolean,mode:String,result:String,event:String,save:(Morning)->Unit){
    val context=LocalContext.current
    var editing by remember{mutableStateOf(false)}
    var draft by remember{mutableStateOf(plan)}
    Panel("智能休息与晨间恢复",Mark.Moon,action={
        TextButton(enabled=interactive,onClick={draft=plan;editing=true}){Text("设置时间")}
    }){
        Setting("智能夜间休息",plan.label,plan.enabled,interactive){save(plan.copy(enabled=it))}
        if(plan.enabled){
            Hint("${plan.nightLabel} 至 ${plan.time(0)}，连续息屏 ${plan.delay} 分钟才暂停自动心跳。亮屏后恢复守护。")
            Setting("亮屏时检查连接","休息后亮屏，断线时尝试重连",plan.checkWake,interactive){save(plan.copy(checkWake=it))}
            DataRow("定时方式",mode)
            if(mode.startsWith("普通定时")){
                TextButton(onClick={
                    runCatching {context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:"+context.packageName)))}
                        .onFailure{android.widget.Toast.makeText(context,"请在设置中查找闹钟和提醒",android.widget.Toast.LENGTH_SHORT).show()}
                }){Text("允许精确定时")}
            }
            if(event.isNotBlank())Hint("上次定时 · "+event)
            if(result.isNotBlank())Hint(result)
            if(mode=="已暂停")Hint("开启自动重连后生效。")
        }
    }
    if(editing)AlertDialog(onDismissRequest={editing=false},title={Text("夜间与晨间时间")},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            Text("每天按手机本地时间执行，点击时间修改。",fontSize=14.sp)
            TextButton(onClick={
                TimePickerDialog(context,{_,h,min->draft=draft.copy(start=h*60+min)},
                    draft.start/60,draft.start%60,true).show()
            }){Text("最早休息     "+draft.nightLabel)}
            TextButton(onClick={
                val picker=android.widget.NumberPicker(context).apply{
                    minValue=1;maxValue=360;value=draft.delay;wrapSelectorWheel=false
                }
                android.app.AlertDialog.Builder(context).setTitle("连续息屏时长（分钟）").setView(picker)
                    .setPositiveButton("确定"){_,_->picker.clearFocus();draft=draft.copy(delay=picker.value)}
                    .setNegativeButton("取消",null).show()
            }){Text("连续息屏     "+draft.delay+" 分钟")}
            draft.times.forEachIndexed{i,value->
                TextButton(onClick={
                    TimePickerDialog(context,{_,h,min->
                        draft=draft.copy(times=draft.times.toMutableList().apply{set(i,h*60+min)})
                    },value/60,value%60,true).show()
                }){Text(listOf("首次检查","第二次检查","最后检查")[i]+"     "+draft.time(i))}
            }
            if(!draft.valid)Hint("休息起点须在三次检查时段外。检查从 00:01 起，依次间隔至少 10 分钟。",amber)
            TextButton(onClick={draft=Morning(draft.enabled,checkWake=draft.checkWake)}){Text("恢复默认时间")}
        }},
        confirmButton={TextButton(enabled=draft.valid && interactive,onClick={editing=false;save(draft)}){Text("保存")}},
        dismissButton={TextButton(onClick={editing=false}){Text("取消")}})
}
