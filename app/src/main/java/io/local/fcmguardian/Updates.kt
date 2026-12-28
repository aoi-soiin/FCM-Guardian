package io.local.fcmguardian

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal data class GuardianVersion(val major:Int, val minor:Int, val patch:Int, val beta:Int?) : Comparable<GuardianVersion> {
    override fun compareTo(other:GuardianVersion) = compareValuesBy(this, other,
        { it.major }, { it.minor }, { it.patch }, { it.beta == null }, { it.beta })

    companion object {
        fun parse(text:String):GuardianVersion? {
            val m = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?""").matchEntire(text) ?: return null
            val (a,b,c,d) = m.destructured
            return GuardianVersion(a.toIntOrNull() ?: return null, b.toIntOrNull() ?: return null,
                c.toIntOrNull() ?: return null, if (d.isEmpty()) null else d.toIntOrNull() ?: return null)
        }
    }
}

private class UpdateError(message:String):Exception(message)
private data class Release(val tag:String, val version:GuardianVersion, val digest:String?) {
    val url get() = "$REPOSITORY_URL/releases/download/$tag/FCM-Guardian-$tag.apk"
}

private fun <T> fetch(address:String, read:(InputStream)->T):T {
    var url = URL(address)
    repeat(5) {
        if (url.protocol != "https" || url.host !in setOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"))
            throw UpdateError("下载地址异常，已停止")
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 12000
            conn.readTimeout = 25000
            conn.useCaches = false
            conn.setRequestProperty("User-Agent","FCM-Guardian")
            when (val code = conn.responseCode) {
                200 -> return conn.inputStream.use(read)
                301,302,303,307,308 -> url = URL(url,conn.getHeaderField("Location"))
                403,429 -> throw UpdateError("GitHub 请求受限，请稍后再试")
                else -> throw UpdateError("GitHub 返回 HTTP $code，请稍后重试")
            }
        } finally { conn.disconnect() }
    }
    throw UpdateError("下载跳转次数过多")
}

internal fun stableVersion(tag:String, draft:Boolean, preview:Boolean):GuardianVersion? {
    if (draft || preview || !tag.startsWith("v")) return null
    return GuardianVersion.parse(tag)?.takeIf { it.beta == null }
}

private fun checkReleases():Release? {
    val list = fetch("https://api.github.com/repos/aoi-soiin/FCM-Guardian/releases?per_page=30") {
        val bytes = it.readNBytes(2097153)
        if (bytes.size > 2097152) throw UpdateError("版本列表过大")
        JSONArray(bytes.toString(Charsets.UTF_8))
    }
    return (0 until list.length()).mapNotNull { i ->
        val item = list.getJSONObject(i)
        val tag = item.getString("tag_name")
        val version = stableVersion(tag,item.optBoolean("draft"),item.optBoolean("prerelease")) ?: return@mapNotNull null
        val assets = item.getJSONArray("assets")
        val digest = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == "FCM-Guardian-$tag.apk" }
            ?.optString("digest")?.takeIf { it.matches(Regex("sha256:[0-9a-f]{64}")) }?.substringAfter(':')
        Release(tag,version,digest)
    }.maxByOrNull { it.version }
}

internal fun matchesUpdate(current:String, incoming:String, code:Long, installed:Long,
                           signers:Set<String>, candidate:Set<String>) =
    current == incoming && code > installed && signers.isNotEmpty() && signers == candidate

private data class Verified(val apk:File, val name:String)

private suspend fun prepare(context:Context, release:Release):Verified {
    val dir = File(context.cacheDir,"updates").apply { mkdirs() }
    val file = File.createTempFile("guardian-", ".apk", dir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        val job = currentCoroutineContext()
        fun copy(input:InputStream) {
            file.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var size = 0
                while (true) {
                    job.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    size += count
                    if (size > 128*1024*1024) throw UpdateError("文件过大，已停止")
                    digest.update(buffer,0,count)
                    out.write(buffer,0,count)
                }
            }
        }
        if (release.digest == null) throw UpdateError("缺少校验信息，已停止")
        fetch(release.url, ::copy)
        if (digest.digest().joinToString("") { "%02x".format(it) } != release.digest)
            throw UpdateError("SHA-256 校验未通过，已丢弃文件")
        val pm = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val installed = pm.getPackageInfo(context.packageName, flags)
        val next = pm.getPackageArchiveInfo(file.path, flags) ?: throw UpdateError("无法解析或验证安装包")
        if (!matchesUpdate(installed.packageName,next.packageName,next.longVersionCode,installed.longVersionCode,
                installed.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet(),
                next.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()))
            throw UpdateError("只接受同包名、同签名且版本号更高的安装包")
        if ("v"+next.versionName != release.tag) throw UpdateError("安装包与发布版本不符")
        file.setReadOnly()
        dir.listFiles()?.filter { it != file && it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
        return Verified(file,next.versionName ?: next.longVersionCode.toString())
    } catch (e:Exception) {
        file.delete()
        throw e
    }
}

@Composable internal fun UpdateFlow(foreground:Int): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("update",Context.MODE_PRIVATE) }
    var visible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var release by remember { mutableStateOf<Release?>(null) }
    var verified by remember { mutableStateOf<Verified?>(null) }

    fun task(action:suspend () -> Unit) {
        busy = true
        scope.launch {
            try { action() }
            catch (e:CancellationException) { throw e }
            catch (e:UpdateError) { message = e.message.orEmpty() }
            catch (_:Exception) { message = "暂时无法访问 GitHub，请稍后重试。" }
            finally { busy = false }
        }
    }
    fun check(manual:Boolean) {
        if (manual) visible = true
        if (busy || verified != null) return
        release = null
        message = "正在查询正式版…"
        task {
            val found = withContext(Dispatchers.IO) { checkReleases() }
            prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
            val current = requireNotNull(GuardianVersion.parse(VERSION))
            message = when {
                found == null -> "尚未发布正式版。"
                found.version <= current -> "暂无更新的正式版。"
                BuildConfig.DEBUG -> "开发构建无法安装正式版。"
                found.digest == null -> "发现 "+found.tag+"，暂缺可验证的安装包。"
                else -> {
                    release = found
                    visible = true
                    "正式版 "+found.tag+" 已发布。下载后将校验文件和签名，安装前会再次确认。"
                }
            }
        }
    }
    LaunchedEffect(foreground) {
        val elapsed = System.currentTimeMillis()-prefs.getLong("checked",0L)
        if (foreground > 0 && !visible && !BuildConfig.DEBUG && elapsed !in 0L until 86400000L) {
            prefs.edit().putLong("checked",System.currentTimeMillis()).apply()
            check(false)
        }
    }
    val target = release
    val ready = verified
    if (visible) AlertDialog(
        onDismissRequest={ visible = false },
        title={ Text(if (ready != null) "准备安装" else if (target != null) "发现新版本" else "检查更新") },
        text={
            val color=when {
                "失败" in message || "无法" in message || "未通过" in message->tone(Grade.BAD)
                "请允许" in message || "暂缺" in message->amber
                "已通过校验" in message->accent
                else->MaterialTheme.colorScheme.onSurface
            }
            Text(message,color=color)
        },
        confirmButton={
            when {
                busy -> TextButton(onClick={ visible=false }) { Text("收起") }
                ready != null -> TextButton(onClick={
                    try {
                        if (!ready.apk.exists()) {
                            verified = null
                            message = "缓存已清理，请重新下载。"
                        } else if (!ctx.packageManager.canRequestPackageInstalls()) {
                            message = "请允许 Guardian 安装应用，返回后再次点安装。"
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+ctx.packageName)))
                        } else {
                            val uri = FileProvider.getUriForFile(ctx,ctx.packageName+".exports",ready.apk)
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            message = "请在系统中确认安装，取消后可重试。"
                        }
                    } catch (_:Exception) { message = "无法打开系统安装器，请检查安装权限。" }
                }) { Text("安装 v"+ready.name) }
                target != null -> TextButton(onClick={
                    message = "正在下载并校验安装包…"
                    task {
                        verified = withContext(Dispatchers.IO) { prepare(ctx.applicationContext,target) }
                        message = target.tag+" 已通过校验，请在系统安装器中确认升级。"
                        visible = true
                    }
                }) { Text("下载更新") }
                else -> TextButton(onClick={ visible=false }) { Text("知道了") }
            }
        },
        dismissButton={
            if (!busy && target != null) TextButton(onClick={
                ready?.apk?.delete()
                verified=null
                visible=false
            }) { Text(if (ready == null) "稍后再说" else "取消并移除") }
        })
    return { check(true) }
}
