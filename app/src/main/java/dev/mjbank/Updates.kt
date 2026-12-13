package dev.mjbank

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val REPOSITORY="MJSasha/mj-bank"
private class HttpFailure(val status: Int) : IOException("HTTP $status")
private const val MAX_APK=150L*1024*1024
data class AppUpdate(val versionCode:Long,val versionName:String,val packageName:String,val apkUrl:String,val sha256:String,val size:Long,val releaseUrl:String,val manifest:String)

fun parseUpdate(raw:String,packageName:String,tag:String):AppUpdate {
    require(tag.startsWith("v") && validReleaseVersion(tag.drop(1)))
    val j=JSONObject(raw)
    require(j.getInt("schemaVersion")==1&&j.getString("channel")=="stable")
    require(packageName == "dev.mjbank")
    val platform = "mobile"
    val a=j.getJSONObject("packages").getJSONObject(platform)
    val release="https://github.com/$REPOSITORY/releases/tag/$tag"
    val apk="https://github.com/$REPOSITORY/releases/download/$tag/MJBank.apk"
    require(j.getString("releaseUrl")==release&&a.getString("url")==apk&&a.getString("packageName")==packageName)
    val size=a.getLong("size");val sha=a.getString("sha256")
    val code=j.getLong("versionCode");val name=j.getString("versionName")
    require(code in 1..Int.MAX_VALUE.toLong()&&name == tag.drop(1)&&size in 1..MAX_APK&&sha.matches(Regex("[0-9a-f]{64}")))
    return AppUpdate(code,name,packageName,apk,sha,size,release,raw)
}
private class UpdateValidationError(val messageResource: Int) : IllegalArgumentException()

private fun validateUpdate(valid: Boolean, messageResource: Int) {
    if (!valid) throw UpdateValidationError(messageResource)
}

fun verifyUpdateBytes(file:File,update:AppUpdate) {
    validateUpdate(file.length()==update.size, R.string.incomplete_update_file)
    val digest=MessageDigest.getInstance("SHA-256")
    file.inputStream().use {input->val buffer=ByteArray(32768);while(true) {val n=input.read(buffer);if(n<0) break;digest.update(buffer,0,n)}}
    val actual=digest.digest().joinToString("") {"%02x".format(it)}
    validateUpdate(MessageDigest.isEqual(actual.toByteArray(),update.sha256.toByteArray()), R.string.apk_checksum_mismatch)
}

/** Independent client: never uses Jackett/TorrServer credentials, cookies or their HTTP policy. */
class GitHubUpdates(client:OkHttpClient=OkHttpClient()) {
    private val http=client.newBuilder().followRedirects(false).followSslRedirects(false).connectTimeout(10,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).callTimeout(0,TimeUnit.SECONDS).build()
    private fun safeUrl(raw:String):HttpUrl=raw.toHttpUrl().also {
        validateUpdate(it.scheme=="https"&&it.port==443&&it.username.isEmpty()&&it.password.isEmpty()&&it.fragment==null&&it.host in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"), R.string.unsafe_update_url)
    }
    private suspend fun fetch(raw:String,limit:Long,file:File?=null,progress:(Long)->Unit={}):ByteArray {
        var url=safeUrl(raw)
        repeat(5) {
            val result=suspendCancellableCoroutine<Pair<String?,ByteArray>> {c->
                val call=http.newCall(Request.Builder().url(url).header("User-Agent","MJBank-Updater/1").header("Accept","application/vnd.github+json, application/octet-stream").build())
                c.invokeOnCancellation {call.cancel()}
                call.enqueue(object:Callback {
                    override fun onFailure(call:Call,e:IOException) {if(c.isActive) c.resumeWithException(e)}
                    override fun onResponse(call:Call,response:Response) {
                        try {response.use {r->
                            if(r.code in 300..399) {
                                val location=r.header("Location") ?: throw UpdateValidationError(R.string.update_missing_redirect)
                                val next=r.request.url.resolve(location) ?: throw UpdateValidationError(R.string.update_invalid_redirect)
                                safeUrl(next.toString())
                                if(c.isActive) c.resume(next.toString() to ByteArray(0));return
                            }
                            if(!r.isSuccessful) throw HttpFailure(r.code)
                            val body=r.body ?: throw UpdateValidationError(R.string.update_empty_response)
                            validateUpdate(body.contentLength()<=limit, R.string.update_too_large)
                            val bytes=if(file==null) java.io.ByteArrayOutputStream() else null
                            (file?.outputStream() ?: bytes!!).use {out->body.byteStream().use {input->
                                val buffer=ByteArray(32768);var total=0L
                                while(c.isActive) {val n=input.read(buffer);if(n<0) break;total+=n;require(total<=limit);out.write(buffer,0,n);progress(total)}
                            }}
                            if(c.isActive) c.resume(null to (bytes?.toByteArray() ?: ByteArray(0)))
                        }} catch(e:Exception) {if(c.isActive) c.resumeWithException(e)}
                    }
                })
            }
            if(result.first==null) return result.second
            url=safeUrl(result.first!!)
        }
        throw UpdateValidationError(R.string.update_too_many_redirects)
    }
    suspend fun latest(packageName:String):AppUpdate?=withTimeout(60_000) {
        val raw = try {
            String(fetch("https://github.com/$REPOSITORY/releases/latest/download/update.json", 65536))
        } catch (failure: HttpFailure) {
            if (failure.status == 404) return@withTimeout null
            throw failure
        }
        val tag=JSONObject(raw).getString("releaseUrl").substringAfterLast('/')
        parseUpdate(raw,packageName,tag)
    }
    suspend fun download(update:AppUpdate,file:File,progress:(Long)->Unit) = withTimeout(300_000) {
        fetch(update.apkUrl,update.size,file,progress)
        withContext(Dispatchers.IO) {verifyUpdateBytes(file,update)}
    }
}

@Suppress("DEPRECATION")
fun verifyUpdatePackage(context:Context,file:File,update:AppUpdate) {
    val pm=context.packageManager
    val flags=if(Build.VERSION.SDK_INT>=28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed=pm.getPackageInfo(context.packageName,flags)
    val candidate=pm.getPackageArchiveInfo(file.absolutePath,flags) ?: throw UpdateValidationError(R.string.apk_unreadable)
    fun version(p:android.content.pm.PackageInfo)=if(Build.VERSION.SDK_INT>=28) p.longVersionCode else p.versionCode.toLong()
    fun signatures(p:android.content.pm.PackageInfo):Set<String> {
        val certs=if(Build.VERSION.SDK_INT>=28) p.signingInfo?.apkContentsSigners else p.signatures
        return certs.orEmpty().map {MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") {b->"%02x".format(b)}}.toSet()
    }
    validateUpdate(candidate.packageName==context.packageName&&candidate.packageName==update.packageName, R.string.apk_wrong_app)
    validateUpdate(version(candidate)==update.versionCode&&version(candidate)>version(installed)&&candidate.versionName==update.versionName&&newerRelease(update.versionName, installed.versionName.orEmpty()), R.string.apk_version_mismatch)
    val certs=signatures(installed)
    validateUpdate(certs.isNotEmpty()&&certs==signatures(candidate), R.string.apk_signature_mismatch)
}
internal const val UPDATE_PREFS = "updates"
internal val updateWork = Mutex()

@Suppress("DEPRECATION")
internal fun android.content.pm.PackageInfo.appVersionCode(): Long =
    if(Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

private fun updateDirectory(context: Context) = File(context.cacheDir, "updates")

internal fun updateFile(context: Context, update: AppUpdate): File =
    File(updateDirectory(context), "update-${update.versionCode}-${update.sha256}.apk")

internal fun cachedUpdateFile(context: Context, update: AppUpdate): File? =
    updateFile(context, update).takeIf { it.isFile && it.length() == update.size }

// Call with updateWork held. Only publish a file after checksum and APK signature verification.
internal suspend fun downloadUpdate(
    context: Context, source: GitHubUpdates, update: AppUpdate, progress: (Long) -> Unit = {}
): File = withContext(Dispatchers.IO) {
    val apk = updateFile(context, update)
    val directory = requireNotNull(apk.parentFile)
    directory.mkdirs()
    directory.listFiles { file -> file.name.startsWith("download-") && file.extension == "part" }
        ?.forEach { it.delete() }
    val part = File.createTempFile("download-", ".part", directory)
    try {
        source.download(update, part, progress)
        verifyUpdatePackage(context, part, update)
        ensureActive()
        validateUpdate(part.renameTo(apk), R.string.apk_save_failed)
        directory.listFiles { file -> file != apk && file.name.startsWith("update") && file.extension == "apk" }
            ?.forEach { it.delete() }
        apk
    } finally {
        part.delete()
    }
}

data class UpdateState(val automatic:Boolean=true,val checking:Boolean=false,val available:AppUpdate?=null,val downloading:Boolean=false,val downloaded:Long=0,val ready:File?=null,val message:String="",val promptInstall:Boolean=false)
class UpdateManager(private val context:Context,private val scope:CoroutineScope) {
    private val prefs=context.getSharedPreferences(UPDATE_PREFS,Context.MODE_PRIVATE)
    private val source=GitHubUpdates()
    private var job:Job?=null
    private val mutable=MutableStateFlow(UpdateState(automatic=prefs.getBoolean("automatic",true)))
    val state=mutable.asStateFlow()
    @Suppress("DEPRECATION") val installed=context.packageManager.getPackageInfo(context.packageName,0)
    val versionCode=installed.appVersionCode()
    val versionName=installed.versionName ?: versionCode.toString()
    init {
        refreshCached()
    }
    private fun readCachedUpdate(): AppUpdate? = runCatching {
        prefs.getString("manifest", null)?.let { raw ->
            val tag = JSONObject(raw).getString("releaseUrl").substringAfterLast('/')
            parseUpdate(raw, context.packageName, tag).takeIf { it.versionCode > versionCode && newerRelease(it.versionName, versionName) }
        }
    }.getOrNull()

    fun refreshCached() {
        if(state.value.downloading || state.value.checking) return
        val update = readCachedUpdate()
        val file = update?.let { cachedUpdateFile(context, it) }
        mutable.update {
            val sameFile = file != null && it.ready == file
            it.copy(available=update, ready=file, promptInstall=sameFile && it.promptInstall,
                message=if(it.available == update && it.ready == file) it.message else "")
        }
    }
    fun automatic(enabled:Boolean) {
        prefs.edit().putBoolean("automatic",enabled).apply()
        mutable.update {it.copy(automatic=enabled)}
        BackgroundUpdateJob.schedule(context, enabled)
    }
    fun onResume() {
        refreshCached()
        BackgroundUpdateJob.schedule(context, state.value.automatic)
        check(automatic=true)
    }
    fun check(automatic:Boolean=false) {
        if(state.value.checking||state.value.downloading) return
        if(automatic&&(!state.value.automatic||updateWork.isLocked||System.currentTimeMillis()-prefs.getLong("lastAttempt",0)<900_000)) return
        prefs.edit().putLong("lastAttempt",System.currentTimeMillis()).apply()
        mutable.update {it.copy(checking=true,message="")}
        job=scope.launch {try {
            updateWork.withLock {
                val found=source.latest(context.packageName)?.takeIf {it.versionCode > versionCode && newerRelease(it.versionName, versionName)}
                prefs.edit().putString("manifest",found?.manifest).apply()
                val file = found?.let { cachedUpdateFile(context, it) }
                mutable.update {it.copy(checking=false,available=found,ready=file,
                    promptInstall=file != null && file == it.ready && it.promptInstall,
                    message=if(found==null) context.getString(R.string.no_updates) else context.getString(R.string.update_check_complete))}
            }
        } catch(e:TimeoutCancellationException) {
            mutable.update {it.copy(checking=false,message=context.getString(R.string.update_check_timeout))}
        }
        catch(e:CancellationException) {mutable.update {it.copy(checking=false)};throw e}
        catch(e:Exception) {
            mutable.update {it.copy(checking=false,message=if(e is HttpFailure) context.getString(R.string.update_check_http_failed, e.status) else context.getString(R.string.update_check_failed))}
        }}
    }
    fun cancel() {
        job?.cancel()
        mutable.update { it.copy(message = context.getString(R.string.download_cancelled)) }
    }
    fun download() {
        val requested=state.value.available ?: return
        if(state.value.downloading||state.value.checking) return
        mutable.update {it.copy(downloading=true,downloaded=0,ready=null,promptInstall=false,message="")}
        job=scope.launch {
            try {
                val (update, apk) = updateWork.withLock {
                    val newer = readCachedUpdate()?.takeIf { it.versionCode > requested.versionCode }
                    val update = newer ?: requested
                    mutable.update {it.copy(available=update)}
                    val file = newer?.let { cachedUpdateFile(context, it) }
                        ?: downloadUpdate(context, source, update) {bytes->mutable.update {it.copy(downloaded=bytes)}}
                    prefs.edit().putString("manifest",update.manifest).apply()
                    update to file
                }
                mutable.update {it.copy(downloading=false,available=update,ready=apk,promptInstall=true,message=context.getString(R.string.apk_verified))}
            } catch(e:TimeoutCancellationException) {
                mutable.update {it.copy(message=context.getString(R.string.download_timeout))}
            } catch(e:CancellationException) {throw e}
            catch(e:Exception) {
                mutable.update {it.copy(downloading=false,message=context.getString(when (e) {
                    is UpdateValidationError -> e.messageResource
                    is IllegalArgumentException, is IllegalStateException -> R.string.apk_verification_failed
                    else -> R.string.download_failed
                }))}
            }
            finally {mutable.update {it.copy(downloading=false)}}
        }
    }
    fun readyFile():File? {
        val update=state.value.available ?: return null
        val file=state.value.ready ?: return null
        return runCatching {verifyUpdateBytes(file,update);verifyUpdatePackage(context,file,update);file}.getOrNull()
    }
}

private val releaseVersionPattern = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
internal fun validReleaseVersion(value: String) = releaseVersionPattern.matches(value)
internal fun newerRelease(candidate: String, installed: String): Boolean {
    if (!validReleaseVersion(candidate) || !validReleaseVersion(installed)) return false
    val parts = candidate.split('.').map(String::toInt).zip(installed.split('.').map(String::toInt))
    return (parts.firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) } ?: 0) > 0
}
