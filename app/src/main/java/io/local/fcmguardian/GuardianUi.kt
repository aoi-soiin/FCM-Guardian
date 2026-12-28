package io.local.fcmguardian

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import org.json.JSONObject

internal val VERSION=BuildConfig.VERSION_NAME
internal val muted:Color @Composable get()=MaterialTheme.colorScheme.onSurfaceVariant
internal val accent:Color @Composable get()=MaterialTheme.colorScheme.primary
internal val amber:Color @Composable get()=if(isSystemInDarkTheme()) Color(0xffffc982) else Color(0xff935000)

@Composable internal fun tone(g:Grade)=when(g){
    Grade.BAD->MaterialTheme.colorScheme.error
    Grade.CARE->amber
    Grade.OK->if(isSystemInDarkTheme()) Color(0xffc7b5ff) else Color(0xff5645a8)
    Grade.UNKNOWN->if(isSystemInDarkTheme()) Color(0xffafbdd3) else Color(0xff536580)
}

@Composable internal fun StatusRow(name:String,value:String,grade:Grade=finding(name,value).grade){
    DataRow(name,value,tone(grade))
}

@Composable internal fun NormalListRow(s:JSONObject){
    val grade=when(s.optString("lmLevel")){
        "verified"->Grade.OK
        "warning"->Grade.CARE
        "error"->Grade.BAD
        else->Grade.UNKNOWN
    }
    StatusRow("普通名单",s.optString("lm"),grade)
}

@Composable internal fun GuardianTheme(content:@Composable ()->Unit){
    val colors=if(isSystemInDarkTheme()) darkColorScheme(
        primary=Color(0xffc7b5ff),onPrimary=Color(0xff2b146e),background=Color(0xff101124),
        surface=Color(0xff1c1d34),onSurface=Color(0xfff3f1ff),onBackground=Color(0xfff3f1ff),
        onSurfaceVariant=Color(0xffbdbdd7),secondaryContainer=Color(0xff383263),
        onSecondaryContainer=Color(0xffe2d9ff),outlineVariant=Color(0xff393955),
        surfaceContainer=Color(0xff1c1d34),surfaceContainerHigh=Color(0xff292945))
    else lightColorScheme(
        primary=Color(0xff5932c5),onPrimary=Color.White,background=Color(0xfff6f5ff),
        surface=Color.White,onSurface=Color(0xff171b42),onBackground=Color(0xff171b42),
        onSurfaceVariant=Color(0xff5b5c77),secondaryContainer=Color(0xffedebff),
        onSecondaryContainer=Color(0xff382478),outlineVariant=Color(0xffe6e4f4),
        surfaceContainer=Color.White,surfaceContainerHigh=Color(0xffebe8fa))
    MaterialTheme(colorScheme=colors,content=content)
}

internal enum class Mark { Code, Message, Refresh, Shield, Pulse, Log, Scan, Layers, Copy, Moon, Grid, Link, Info, Stop, Back, Next, Settings }
@Composable internal fun Glyph(mark:Mark, tint:Color=accent, side:Dp=21.dp){
    Canvas(Modifier.size(side)){
        scale(size.width/24f,pivot=Offset.Zero){
            val pen=Stroke(1.85f,cap=StrokeCap.Round,join=StrokeJoin.Round)
            fun path(vararg points:Int){
                drawPath(Path().apply{
                    moveTo(points[0].toFloat(),points[1].toFloat())
                    for(i in 2 until points.size step 2)lineTo(points[i].toFloat(),points[i+1].toFloat())
                },tint,style=pen)
            }
            fun box(x:Float,y:Float,w:Float,h:Float)=drawRoundRect(tint,Offset(x,y),Size(w,h),CornerRadius(2f),style=pen)
            when(mark){
                Mark.Code->{path(7,6,1,12,7,18);path(17,6,23,12,17,18);path(14,4,10,20)}
                Mark.Message->{
                    path(4,17,3,17,3,4,21,4,21,17,10,17,5,21,5,17)
                    path(8,9,16,9);path(8,12,13,12)
                }
                Mark.Next->path(9,5,16,12,9,19)
                Mark.Back->{path(20,12,4,12);path(11,5,4,12,11,19)}
                Mark.Settings->{
                    val center=Offset(12f,12f)
                    drawCircle(tint,3f,center,style=pen)
                    drawCircle(tint,7.5f,center,style=pen)
                    repeat(8){i->rotate(i*45f,center){path(12,2,12,4)}}
                }
                Mark.Refresh->{
                    drawArc(tint,-46f,292f,false,Offset(4f,4f),Size(16f,16f),style=pen)
                    path(18,2,18,7,13,7)
                }
                Mark.Stop->{
                    drawCircle(tint,9.5f,Offset(12f,12f),style=pen)
                    drawRoundRect(tint,Offset(8.5f,8.5f),Size(7f,7f),CornerRadius(1.4f))
                }
                Mark.Shield->{
                    drawPath(Path().apply{moveTo(12f,2f);lineTo(21f,5.5f);lineTo(21f,11f);quadraticTo(21f,18f,12f,22f);quadraticTo(3f,18f,3f,11f);lineTo(3f,5.5f);close()},tint,style=pen)
                    path(8,12,11,15,16,9)
                }
                Mark.Pulse->path(2,12,7,12,10,4,14,20,17,12,22,12)
                Mark.Log->{box(4f,3f,16f,18f);path(8,8,16,8);path(8,12,16,12);path(8,16,12,16)}
                Mark.Scan->{path(3,8,3,4,8,4);path(16,4,21,4,21,8);path(3,16,3,20,8,20);path(16,20,21,20,21,16);path(3,12,21,12)}
                Mark.Layers->{path(2,7,12,2,22,7,12,12,2,7);path(2,12,12,17,22,12);path(2,17,12,22,22,17)}
                Mark.Copy->{box(8f,8f,13f,13f);path(4,16,3,16,3,3,16,3,16,4)}
                Mark.Moon->drawPath(Path().apply{moveTo(11f,3f);cubicTo(0f,4f,0f,21f,12f,21f);quadraticTo(19f,21f,21f,14f);cubicTo(14f,17f,7f,10f,11f,3f)},tint,style=pen)
                Mark.Grid->for(x in listOf(3f,14f)) for(y in listOf(3f,14f)) box(x,y,7f,7f)
                Mark.Info->{
                    drawCircle(tint,9f,Offset(12f,12f),style=pen)
                    drawCircle(tint,1.25f,Offset(12f,8f))
                    path(12,12,12,17)
                }
                Mark.Link->{drawCircle(tint,9f,Offset(12f,12f),style=pen);path(3,12,21,12);drawOval(tint,Offset(8f,3f),Size(8f,18f),style=pen)}
            }
        }
    }
}

@Composable internal fun StatusCard(s:JSONObject,network:String,linked:Boolean,pending:Boolean,label:String,message:String){
    val live=linked && !pending
    val online=live && s.optString("state")=="ONLINE"
    val offline=live && s.optString("state")=="OFFLINE"
    val light=when{online->Color(0xffd2c2ff);offline->Color(0xffffad98);else->Color(0xffffda92)}
    val end=when{online->Color(0xff5131a6);offline->Color(0xff783f42);else->Color(0xff444766)}
    val pale=Color(0xffe1dfff)
    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xff111956),end)),RoundedCornerShape(26.dp))){
        Canvas(Modifier.align(Alignment.TopEnd).padding(top=6.dp,end=6.dp).size(132.dp)){
            val u=size.width/132f
            scale(u,pivot=Offset.Zero){
                val center=Offset(66f,66f)
                drawCircle(Brush.radialGradient(listOf(light.copy(.25f),Color.Transparent),center,65f),65f,center)
                for(r in listOf(41f,51f,61f))drawCircle(light.copy(.19f),r,center,style=Stroke(.8f))
                drawArc(light.copy(.7f),215f,68f,false,Offset(15f,15f),Size(102f,102f),style=Stroke(1.4f))
                drawCircle(light,2.6f,Offset(27f,33f))
                drawCircle(light,2f,Offset(107f,96f))
            }
        }
        Image(androidx.compose.ui.res.painterResource(R.drawable.guardian_hero),null,
            Modifier.align(Alignment.TopEnd).padding(top=24.dp,end=24.dp).size(96.dp))
        Column(Modifier.padding(horizontal=20.dp,vertical=18.dp)){
            Column(Modifier.padding(end=113.dp).heightIn(min=105.dp),verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    Canvas(Modifier.size(8.dp)){drawCircle(light)}
                    Text(if(pending && linked)"上次采样" else "FCM 推送连接",color=pale,fontSize=13.sp)
                }
                Text(label,color=Color.White,fontSize=32.sp,lineHeight=39.sp,fontWeight=FontWeight.Bold)
                if(!live) Text(message,color=pale,fontSize=13.sp,lineHeight=19.sp)
            }
            if(live){
                HorizontalDivider(Modifier.padding(top=11.dp,bottom=13.dp),color=Color.White.copy(.19f))
                Row(Modifier.fillMaxWidth()){
                    listOf("当前网络" to network,"TCP" to s.optString("probe"),"连接时长" to s.optString("duration")).forEach { (name,value)->
                        Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(3.dp)){
                            Text(name,fontSize=12.sp,color=pale,textAlign=TextAlign.Center)
                            val emphasis=when {
                                name=="TCP" && value!="已匹配" -> Color(0xffffda92)
                                name=="当前网络" && value=="无活动网络" -> Color(0xffffc1b6)
                                else->Color.White
                            }
                            Text(value,fontSize=16.sp,color=emphasis,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun Panel(title:String,icon:Mark=Mark.Log,action:@Composable ()->Unit={},open:(()->Unit)?=null,content:@Composable ColumnScope.()->Unit){
    Surface(shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth()){
        val click=if(open==null) Modifier else Modifier.clickable(onClickLabel="查看"+title+"详情",onClick=open)
        Column(click.padding(horizontal=18.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(11.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                Glyph(icon)
                Text(title,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=17.sp)
                action()
            }
            content()
        }
    }
}

@Composable internal fun Hint(text:String,color:Color=muted){
    if(text.isNotBlank()) Text(text,fontSize=13.sp,lineHeight=20.sp,color=color)
}

@Composable internal fun Setting(name:String,checked:Boolean,interactive:Boolean,change:(Boolean)->Unit){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Text(name,Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.Medium)
        Switch(checked,onCheckedChange=change,enabled=interactive)
    }
}

@Composable internal fun DataRow(name:String,value:String,tint:Color=MaterialTheme.colorScheme.onSurface){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text(name,Modifier.weight(1f),color=muted,fontSize=14.sp)
        Text(value,Modifier.weight(1.7f),color=tint,fontSize=14.sp,
            fontWeight=if(tint==tone(Grade.OK) || tint==amber || tint==MaterialTheme.colorScheme.error)FontWeight.Medium else FontWeight.Normal,textAlign=androidx.compose.ui.text.style.TextAlign.End)
    }
}
