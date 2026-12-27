package io.local.fcmguardian

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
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

// The latest endpoint excludes prereleases. Compare tags instead of trusting publication order.
private fun checkReleases():Release {
    val list = fetch("https://api.github.com/repos/aoi-soiin/FCM-Guardian/releases?per_page=30") {
        val bytes = it.readNBytes(2097153)
        if (bytes.size > 2097152) throw UpdateError("版本列表过大")
        JSONArray(bytes.toString(Charsets.UTF_8))
    }
    return (0 until list.length()).mapNotNull { i ->
        val item = list.getJSONObject(i)
        if (item.optBoolean("draft")) return@mapNotNull null
        val tag = item.getString("tag_name")
        val version = GuardianVersion.parse(tag) ?: return@mapNotNull null
        val assets = item.getJSONArray("assets")
        val digest = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == "FCM-Guardian-$tag.apk" }
            ?.optString("digest")?.takeIf { it.matches(Regex("sha256:[0-9a-f]{64}")) }?.substringAfter(':')
        Release(tag,version,digest)
    }.maxByOrNull { it.version } ?: throw UpdateError("暂未找到公开版本")
}

internal fun matchesUpdate(current:String, incoming:String, code:Long, installed:Long,
                           signers:Set<String>, candidate:Set<String>) =
    current == incoming && code > installed && signers.isNotEmpty() && signers == candidate

private data class Verified(val apk:File, val name:String)

private suspend fun prepare(context:Context, release:Release?, local:Uri?):Verified {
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
        if (local != null) {
            context.contentResolver.openInputStream(local)?.use(::copy) ?: throw UpdateError("无法读取文件")
        } else {
            if (release?.digest == null) throw UpdateError("缺少校验信息，已停止")
            fetch(release.url, ::copy)
            if (digest.digest().joinToString("") { "%02x".format(it) } != release.digest)
                throw UpdateError("SHA-256 校验未通过，已丢弃文件")
        }
        val pm = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val installed = pm.getPackageInfo(context.packageName, flags)
        val next = pm.getPackageArchiveInfo(file.path, flags) ?: throw UpdateError("无法解析或验证安装包")
        if (!matchesUpdate(installed.packageName,next.packageName,next.longVersionCode,installed.longVersionCode,
                installed.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet(),
                next.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()))
            throw UpdateError("只接受同包名、同签名且版本号更高的安装包")
        if (release != null && "v"+next.versionName != release.tag) throw UpdateError("安装包与发布版本不符")
        file.setReadOnly()
        dir.listFiles()?.filter { it != file && it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
        return Verified(file,next.versionName ?: next.longVersionCode.toString())
    } catch (e:Exception) {
        file.delete()
        throw e
    }
}

@Composable internal fun UpdatePanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("手动检查 GitHub 发布版本，包含 Beta。") }
    var available by remember { mutableStateOf<Release?>(null) }
    var ready by remember { mutableStateOf<Verified?>(null) }
    fun runTask(label:String, task:suspend ()->Unit) {
        busy = true
        status = label
        scope.launch {
            try { task() }
            catch (e:CancellationException) { throw e }
            catch (e:UpdateError) { status = e.message.orEmpty() }
            catch (_:Exception) { status = "操作失败，请检查网络或文件后重试" }
            finally { busy = false }
        }
    }
    fun loadApk(release:Release?, uri:Uri?) {
        runTask(if (uri == null) "正在下载并校验安装包…" else "正在校验本地安装包…") {
            val result = withContext(Dispatchers.IO) { prepare(ctx.applicationContext,release,uri) }
            ready = result
            status = "v"+result.name+" 已校验，请在系统安装器中确认升级。"
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) loadApk(null,it)
    }
    Panel("应用更新",Mark.Layers) {
        if (BuildConfig.DEBUG) Hint("开发版 · 公开版包名不同，请选择同签名的开发版 APK 更新。")
        Hint(status)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        val target = available
        val verified = ready
        if (verified != null) {
            Button(onClick={
                try {
                    if (!verified.apk.exists()) {
                        ready = null
                        status = "缓存已清理，请重新获取安装包"
                    } else if (!ctx.packageManager.canRequestPackageInstalls()) {
                        status = "请允许 Guardian 安装应用，返回后再次点安装。"
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+ctx.packageName)))
                    } else {
                        val uri = FileProvider.getUriForFile(ctx,ctx.packageName+".exports",verified.apk)
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        status = "请在系统中确认安装，取消后可重试"
                    }
                } catch (_:Exception) { status = "无法打开系统安装器，请检查安装权限" }
            }, modifier=Modifier.fillMaxWidth()) { Text("安装 v"+verified.name) }
            TextButton(onClick={ verified.apk.delete(); ready = null; status = "已移除安装包" }) { Text("移除安装包") }
        } else {
            if (target != null && !BuildConfig.DEBUG) {
                Button(onClick={ loadApk(target,null) },enabled=!busy,modifier=Modifier.fillMaxWidth()) {
                    Text("下载更新 "+target.tag)
                }
            }
            OutlinedButton(onClick={
                available = null
                runTask("正在检查更新…") {
                    val found = withContext(Dispatchers.IO) { checkReleases() }
                    val current = requireNotNull(GuardianVersion.parse(VERSION))
                    status = when {
                        found.version < current -> "当前构建高于公开版 "+found.tag
                        found.version == current -> "已是最新版本 "+found.tag
                        BuildConfig.DEBUG -> "公开版已发布 "+found.tag+"，无法覆盖开发版"
                        found.digest == null -> "已发布 "+found.tag+"，暂缺可验证的安装包"
                        else -> { available = found; "发现新版本 "+found.tag }
                    }
                }
            },enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("检查更新") }
            if (BuildConfig.DEBUG) TextButton(onClick={
                runCatching { picker.launch(arrayOf("application/vnd.android.package-archive")) }
                    .onFailure { status = "未找到文件选择器" }
            },enabled=!busy) { Text("选择本地 APK 更新") }
        }
    }
}
