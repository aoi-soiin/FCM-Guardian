package io.local.fcmguardian

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class SettingsPage(val title:String){
    NOTIFICATIONS("通知权限"), BATTERY("电池管理"), APP("应用设置")
}

private fun Context.viewSettingsFor(pkg:String,page:SettingsPage){
    val uri=Uri.fromParts("package",pkg,null)
    val details=Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,uri)
    val destination=when(page){
        SettingsPage.NOTIFICATIONS->Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,pkg)
        SettingsPage.BATTERY->Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL",uri)
            .putExtra(Intent.EXTRA_PACKAGE_NAME,pkg)
        SettingsPage.APP->details
    }
    // Settings intents only. No permission or policy writes.
    fun launch(intent:Intent):Boolean=try{
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT))
        true
    }catch(_:android.content.ActivityNotFoundException){false}
     catch(_:SecurityException){false}
    if(!launch(destination)){
        val fallback=page!=SettingsPage.APP && launch(details)
        Toast.makeText(this,if(fallback)"已转到应用设置" else "无法打开该应用的设置",Toast.LENGTH_SHORT).show()
    }
}

@Composable internal fun AppSettingsLinks(pkg:String){
    val context=LocalContext.current
    HorizontalDivider()
    Column{
        SettingsPage.entries.forEach{page->
            Row(Modifier.fillMaxWidth().clickable{context.viewSettingsFor(pkg,page)}.heightIn(min=52.dp),
                verticalAlignment=Alignment.CenterVertically){
                Text(page.title,Modifier.weight(1f),fontSize=16.sp)
                Glyph(Mark.Next,muted,16.dp)
            }
        }
    }
}
