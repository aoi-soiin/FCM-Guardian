package io.local.fcmguardian

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal const val REPOSITORY_URL="https://github.com/aoi-soiin/FCM-Guardian"

@Composable internal fun AboutContent(checkUpdate:()->Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom=24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(162.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Brush.radialGradient(listOf(colors.primary.copy(.15f),Color.Transparent),
                    center,136.dp.toPx()),136.dp.toPx())
            }
            Image(painterResource(R.drawable.guardian),null,
                Modifier.size(100.dp).clip(RoundedCornerShape(28.dp)))
        }
        Text("FCM Guardian",fontSize=28.sp,fontWeight=FontWeight.Bold,letterSpacing=(-0.6).sp)
        Spacer(Modifier.height(6.dp))
        Text("v"+VERSION.replace("-beta.","  ·  Beta "),color=muted,fontSize=15.sp)
        Spacer(Modifier.height(22.dp))
        Button(onClick=checkUpdate,modifier=Modifier.heightIn(min=48.dp).widthIn(min=174.dp)) {
            Glyph(Mark.Refresh,colors.onPrimary,18.dp)
            Spacer(Modifier.width(9.dp))
            Text("检查更新",fontSize=16.sp)
        }
        Spacer(Modifier.height(36.dp))
        Surface(shape=RoundedCornerShape(24.dp),color=colors.surface,modifier=Modifier.fillMaxWidth()) {
            Column {
                var guide by rememberSaveable { mutableStateOf(false) }
                ProjectLink("使用说明",Mark.Info,""){guide=true}
                if(guide) UsageGuide { guide=false }
                HorizontalDivider(Modifier.padding(start=76.dp,end=20.dp),color=colors.outlineVariant)
                ProjectLink("GitHub 仓库",Mark.Code,"")
                HorizontalDivider(Modifier.padding(start=76.dp,end=20.dp),color=colors.outlineVariant)
                ProjectLink("反馈问题",Mark.Message,"/issues/new/choose")
            }
        }
    }
}

@Composable private fun ProjectLink(title:String,icon:Mark,suffix:String,action:(()->Unit)?=null) {
    val uri = LocalUriHandler.current
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clickable {
        if(action!=null) action() else runCatching { uri.openUri(REPOSITORY_URL+suffix) }.onFailure {
            android.widget.Toast.makeText(ctx,"无法打开链接，请检查浏览器",android.widget.Toast.LENGTH_SHORT).show()
        }
    }.padding(horizontal=18.dp,vertical=17.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.secondaryContainer,
            RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center) { Glyph(icon,accent,21.dp) }
        Spacer(Modifier.width(16.dp))
        Text(title,modifier=Modifier.weight(1f),fontWeight=FontWeight.Medium,fontSize=17.sp)
    }
}

private val topics = listOf(
    "首次使用与重启" to "启动 Shizuku，打开 Guardian 并授权。先到「诊断」检查连接，按需开启守护。\n\n手机重启后请先启动 Shizuku。服务就绪后，Guardian 会尝试恢复之前开启的守护。后台进程被回收时可能延迟，打开首页即可核对状态。",
    "自动重连与手动重连" to "「开启守护」会同时开启自动重连和系统防冻结，也可以分别打开。\n\n自动重连每 120 秒检查一次，深度休眠时可能延迟。检测到持续断线时会尝试发送心跳。手动重连可立即请求心跳，两分钟内不重复发送。请看后续连接状态确认是否恢复。",
    "系统防冻结与 GMS 名单" to "开启后会定期检查并按需修改 Google Play 服务（GMS）的 Millet、夜间名单和 Greezer 策略。关闭后保留已写入的条目。\n\n普通名单看成员核验结果。夜间名单的「配置在列」只能确认已写入配置，实际保护效果还需观察。睡眠网络名单只读。",
    "智能休息与晨间恢复" to "开启自动重连和智能夜间休息后，在设定时段内连续息屏达到指定时长才暂停自动心跳。正在使用手机时继续守护，在线连接不会被主动断开。\n\n开启亮屏检查后，从休息中亮屏时会检查连接。点「设置时间」调整休息条件和三次晨间检查时间。已在线时跳过补救，普通定时可能延迟。",
    "断线时如何诊断" to "进入诊断页会检查连接、冻结和网络限制，60 秒内返回会沿用上次结果。点击卡片看详情，右上角刷新可立即复查。再看「守护分析」里的断开、请求和恢复记录。最长断线只统计已配对的断开和恢复，按恢复日期计入。恢复时间接近请求时间也无法证明因果。\n\n「网络检测」对比应用和 VPN 路径，两条路径可能使用同一条线路。TCP 接通只能说明端口可达。若仅个别应用收不到通知，在「应用体检 → 齿轮」中按名称或包名搜索，保存后自动体检。点开应用查看包名、权限和后台限制。选择只影响体检。体检无法验证应用是否注册 FCM 或收到消息。",
    "查看与导出日志" to "在「记录」中切换守护日志和 GMS 事件。排查夜间断线可先选择「昨夜」，再点右上角「导出日志」。\n\n当前筛选可导出 TXT，诊断包包含快照和所选时段的两类记录。分享前请检查应用名、时间等个人信息。"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun UsageGuide(close:()->Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.padding(horizontal=20.dp).navigationBarsPadding()) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("使用说明",Modifier.weight(1f),fontSize=23.sp,fontWeight=FontWeight.Bold)
                TextButton(onClick=close){ Text("完成") }
            }
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()).padding(bottom=24.dp)) {
                topics.forEachIndexed { index,(title,body) ->
                    val expanded=selected==index
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel=if(expanded)"收起" else "展开"){
                        selected=if(expanded)-1 else index
                    }.padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(title,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,
                            color=if(expanded)accent else MaterialTheme.colorScheme.onSurface)
                        Text(if(expanded)"−" else "+",fontSize=22.sp,color=accent)
                    }
                    if(expanded) Text(body,Modifier.padding(bottom=18.dp),fontSize=15.sp,lineHeight=24.sp,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
