package io.local.fcmguardian

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun appLabel(pm:PackageManager,pkg:String)=runCatching {
    pm.getApplicationInfo(pkg,PackageManager.ApplicationInfoFlags.of(0)).loadLabel(pm)
        .toString().lineSequence().first().trim().ifEmpty{pkg}
}.getOrDefault(pkg)

@Composable internal fun AppIcon(pkg:String){
    val pm=LocalContext.current.packageManager
    val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,pkg){
        value=withContext(Dispatchers.IO){
            runCatching{pm.getApplicationIcon(pkg).toBitmap(96,96).asImageBitmap()}.getOrNull()
        }
    }
    Box(Modifier.size(32.dp)){icon?.let{Image(it,null,Modifier.fillMaxSize())}}
}

private data class Choice(val pkg:String,val name:String)
@Composable internal fun AppPicker(saved:Set<String>?,enabled:Boolean,close:()->Unit,apply:(Set<String>)->Unit){
    val ctx=LocalContext.current
    val pm=ctx.packageManager
    val initial=saved ?: Health.defaults.toSet()
    var checked by remember{mutableStateOf(initial)}
    var search by remember{mutableStateOf("")}
    var onlySelected by remember{mutableStateOf(false)}
    val catalog by produceState<List<Choice>?>(null){
        value=withContext(Dispatchers.IO){
            runCatching{
                val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val launchable=pm.queryIntentActivities(intent,PackageManager.ResolveInfoFlags.of(0))
                    .map{it.activityInfo.packageName}
                val extra=(Health.defaults+initial).filter{
                    runCatching{pm.getApplicationInfo(it,PackageManager.ApplicationInfoFlags.of(0))}.isSuccess
                }
                (launchable+extra).distinct().map{Choice(it,appLabel(pm,it))}
                    .sortedWith(compareBy<Choice>{it.pkg !in initial}.thenBy{it.name.lowercase()}.thenBy{it.pkg})
            }.getOrDefault(emptyList())
        }
    }
    val available=remember(catalog){catalog.orEmpty().map{it.pkg}.toSet()}
    val active=checked.intersect(available)
    val results=remember(catalog,search,onlySelected,checked){
        val q=search.trim()
        catalog.orEmpty().filter{(!onlySelected || it.pkg in checked) &&
            (it.name.contains(q,true)||it.pkg.contains(q,true))}
    }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(color=MaterialTheme.colorScheme.surface,modifier=Modifier.fillMaxSize()){
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=18.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick=close){Text("取消")}
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                        Text("选择体检应用",fontWeight=FontWeight.Bold,fontSize=18.sp)
                    }
                    TextButton(enabled=enabled && active.isNotEmpty(),onClick={
                        apply(catalog.orEmpty().map{it.pkg}.filter{it in active}.toSet())
                    }){Text("保存")}
                }
                OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,
                    placeholder={Text("搜索应用名或包名")},trailingIcon={
                        if(search.isNotEmpty())TextButton(onClick={search=""}){Text("清空")}
                    })
                Row(verticalAlignment=Alignment.CenterVertically){
                    FilterChip(onlySelected,{onlySelected=!onlySelected},{Text("已选 "+active.size)})
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick={checked=Health.defaults.toSet();onlySelected=false;search=""}){Text("恢复默认")}
                }
                when{
                    catalog==null->LinearProgressIndicator(Modifier.fillMaxWidth())
                    available.isEmpty()->Text("无法读取应用，请关闭后重试")
                    results.isEmpty()->Text(if(onlySelected)"没有匹配的已选应用" else "没有匹配的应用")
                    else->LazyColumn(Modifier.weight(1f)){
                        items(results,key={it.pkg}){item->
                            val selected=item.pkg in active
                            Row(Modifier.fillMaxWidth().toggleable(selected,role=Role.Checkbox){
                                checked=if(it)checked+item.pkg else checked-item.pkg
                            }.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                                AppIcon(item.pkg)
                                Column(Modifier.weight(1f).padding(horizontal=12.dp)){
                                    Text(item.name,fontSize=16.sp,fontWeight=FontWeight.Medium)
                                    Hint(item.pkg)
                                }
                                Checkbox(checked=selected,onCheckedChange=null)
                            }
                        }
                    }
                }
            }
        }
    }
}
