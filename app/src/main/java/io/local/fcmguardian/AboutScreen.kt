package io.local.fcmguardian

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal const val REPOSITORY_URL="https://github.com/aoi-soiin/FCM-Guardian"

@Composable internal fun AboutContent(){
    val uri=LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(bottom=12.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Spacer(Modifier.height(4.dp))
        Image(painterResource(R.drawable.guardian),null,Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)))
        Text("FCM Guardian",fontSize=25.sp,fontWeight=FontWeight.Bold)
        Text("v$VERSION",Modifier.background(MaterialTheme.colorScheme.secondaryContainer,RoundedCornerShape(24.dp))
            .padding(horizontal=14.dp,vertical=5.dp),color=accent,fontSize=14.sp,fontWeight=FontWeight.Medium)
        Hint("推送连接监测与自动恢复")
        Spacer(Modifier.height(4.dp))
        UpdatePanel()
        Panel("项目信息",Mark.Link){
            val ctx=androidx.compose.ui.platform.LocalContext.current
            listOf("GitHub 仓库" to "", "历史版本" to "/releases", "反馈问题" to "/issues/new/choose").forEach { (title,suffix) ->
                TextButton(onClick={
                    runCatching { uri.openUri(REPOSITORY_URL+suffix) }.onFailure {
                        android.widget.Toast.makeText(ctx,"无法打开链接，请检查浏览器",android.widget.Toast.LENGTH_SHORT).show()
                    }
                },modifier=Modifier.fillMaxWidth()){
                    Text(title,modifier=Modifier.weight(1f))
                    Text("↗")
                }
            }
            HorizontalDivider()
            DataRow("项目作者","aoi-soiin")
            DataRow("开源许可","GPL-3.0-only")
            DataRow("运行方式","Shizuku · 无需 Root")
            DataRow("系统要求","Android 13 及以上")
            Hint("Beta 版主要在小米 HyperOS 4 上验证。其他系统的诊断结果可能不完整。")
        }
        Panel("功能与数据",Mark.Shield){
            Text("连接守护与诊断",fontWeight=FontWeight.Medium)
            Hint("监测 Google Play 服务的推送连接，断线时尝试恢复。系统防冻结功能仅维护 GMS。")
            HorizontalDivider()
            Text("日志与分享",fontWeight=FontWeight.Medium)
            Hint("诊断记录保存在本机。可在「记录」页导出日志，分享前请检查应用名称与时间信息。")
        }
    }
}
