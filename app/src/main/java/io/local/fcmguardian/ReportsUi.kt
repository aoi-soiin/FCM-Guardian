package io.local.fcmguardian

import android.content.*
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.time.*

@Composable internal fun RangeControls(gms:Boolean,choose:(Boolean)->Unit,range:Window,setRange:(Window)->Unit,filter:LogView,setFilter:(LogView)->Unit,today:LocalDate){
    var dialog by rememberSaveable{mutableStateOf(false)}
    val midnight=today.atStartOfDay()
    val options=listOf(Window("全部日期"),Window("今天",midnight,midnight.plusDays(1)),Window("昨天",midnight.minusDays(1),midnight),Window("昨夜",midnight.minusHours(4),midnight.plusHours(9)))
    Column {
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            listOf("守护日志","GMS 事件").forEachIndexed { i,name->
                FilterChip(gms==(i==1),{choose(i==1)},{Text(name)},modifier=Modifier.weight(1f))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            options.forEach { w-> FilterChip(range==w,{setRange(w)},{Text(w.label)}) }
            FilterChip(range !in options,{dialog=true},{Text("自定义")})
        }
        if(range !in options)Hint(range.label)
        if(range.label=="昨夜")Hint("昨日 20:00 至今日 09:00")
        if(!gms) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            LogView.entries.forEach { f-> FilterChip(filter==f,{setFilter(f)},{Text(f.label)}) }
        }
    }
    if(dialog){
        var from by rememberSaveable{mutableStateOf(Window.format.format(range.start?:midnight))}
        var to by rememberSaveable{mutableStateOf(Window.format.format(range.end?.minusMinutes(1)?:LocalDateTime.now()))}
        val value=Window.custom(from,to)
        AlertDialog(onDismissRequest={dialog=false},title={Text("选择时间范围")},text={
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Hint("本地时间，格式为 2026-06-16 08:00，含结束分钟。")
                OutlinedTextField(from,{from=it},label={Text("开始")},singleLine=true)
                OutlinedTextField(to,{to=it},label={Text("结束")},singleLine=true)
                if(value==null)Hint("请检查日期格式和起止顺序。",amber)
            }
        },confirmButton={TextButton(enabled=value!=null,onClick={value?.let(setRange);dialog=false}){Text("应用")}},
        dismissButton={TextButton(onClick={dialog=false}){Text("取消")}})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ExportMenu(open:Boolean,close:()->Unit,range:Window,summary:String,events:List<Record>,gms:List<Record>,visible:List<String>){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    fun toast(msg:String)=Toast.makeText(ctx,msg,Toast.LENGTH_SHORT).show()
    val dir=File(ctx.cacheDir,"exports")
    var pending by rememberSaveable{mutableStateOf("")}
    fun save(uri:android.net.Uri?){
        val file=File(dir,pending)
        if(uri!=null)scope.launch {
            val ok=withContext(Dispatchers.IO){runCatching {
                file.inputStream().use { src->requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use {src.copyTo(it)} }
            }.isSuccess}
            toast(if(ok)"已保存到所选位置" else "保存失败，请重新导出")
        }
    }
    val txt=rememberLauncherForActivityResult(CreateDocument("text/plain"),::save)
    val zip=rememberLauncherForActivityResult(CreateDocument("application/zip"),::save)
    var writing by remember{mutableStateOf(false)}
    fun export(pack:Boolean,share:Boolean=false,all:Boolean=false){
        writing=true
        val name="FCM-Guardian-"+System.currentTimeMillis()+if(pack)".zip" else ".txt"
        scope.launch {
            val result=withContext(Dispatchers.IO){runCatching {
                dir.mkdirs()
                dir.listFiles()?.filter{it.lastModified()<System.currentTimeMillis()-86400000}?.forEach{it.delete()}
                val file=File(dir,name)
                fun dump(rows:List<Record>)=rows.filter{all || range.includes(it.at)}.asReversed().joinToString("\n"){it.line}
                if(pack) ExportData.zip(file.outputStream(),summary,dump(events),dump(gms))
                else file.writeText(ExportData.safe(if(all)dump(events) else visible.asReversed().joinToString("\n")))
                file
            }}
            writing=false
            result.onSuccess { file->
                pending=name
                runCatching {
                    if(share){
                        val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".exports",file)
                        val intent=Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM,uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(intent,"分享诊断包"))
                    } else if(pack)zip.launch(name) else txt.launch(name)
                    close()
                }.onFailure{toast("未能打开系统文件选择器")}
            }.onFailure{toast("生成报告失败")}
        }
    }
    if(open) ModalBottomSheet(onDismissRequest=close){
        Column(Modifier.padding(horizontal=22.dp).navigationBarsPadding().verticalScroll(rememberScrollState())){
            Text("导出与分享",style=MaterialTheme.typography.titleLarge)
            Hint("诊断包包含当前快照和所选时段的两类记录，不限事件分类。已过滤地址等信息，仍含应用名与时间。")
            Hint("时段 · "+range.label,accent)
            TextButton(enabled=!writing,onClick={
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("FCM",ExportData.safe(summary)))
                close()
            }){Text("复制诊断摘要")}
            TextButton(enabled=!writing && events.isNotEmpty(),onClick={export(false,all=true)}){Text("导出全部守护日志 TXT · ${events.size} 条")}
            TextButton(enabled=!writing && visible.isNotEmpty(),onClick={export(false)}){Text("导出当前筛选 TXT · ${visible.size} 条")}
            TextButton(enabled=!writing,onClick={export(true)}){Text("导出诊断包 ZIP")}
            TextButton(enabled=!writing,onClick={export(true,share=true)}){Text("通过系统分享诊断包")}
            if(writing)LinearProgressIndicator()
            Spacer(Modifier.height(18.dp))
        }
    }
}
