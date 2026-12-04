package com.kitv.music.playback.update

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A GitHub release resolved to the one APK asset that fits this device's ABI. */
data class AppRelease(
    val versionName: String,   // tag without the leading 'v', e.g. "1.3.2"
    val tag: String,           // raw tag, e.g. "v1.3.2"
    val notes: String,         // release body (markdown; shown as plain text)
    val apkUrl: String,        // browser_download_url of the chosen asset
    val apkName: String,
)

/** Drives the whole in-app update flow. Consumed by the settings 检查更新 section. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data class Downloaded(val file: File, val release: AppRelease) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * In-app updater: checks GitHub Releases for a newer version, downloads the ABI-matched APK to
 * the app cache, and hands it to the system package installer. No auto-install — the system
 * always shows its own confirm dialog (and on Android 8+ its own "install unknown apps" prompt
 * if needed); like KITV, we just fire the install intent and let the system handle it.
 */
class UpdateManager(
    private val appContext: Context,
    private val http: OkHttpClient,
) {
    /** Current installed version, read from the package — avoids a BuildConfig dependency. */
    val currentVersion: String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull() ?: "?"

    /** 本机是电视正式版还是手机-平板正式版：按包名区分（电视 com.kitv.music，
     *  手机/平板 com.kitv.music.mobile），与发版 flavor 一致。本项目没开
     *  BuildConfig 生成，所以不用 BuildConfig.FLAVOR。 */
    val flavorLabel: String
        get() = if (appContext.packageName == "com.kitv.music.mobile") "手机-平板正式版" else "电视正式版"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Query GitHub for the latest release and compare against the installed version.
     *  只走代理（Yang 2026-11-29 定）：官方 api.github.com 在国内慢不断，查更新会
     *  卡在官方线上慢慢等；2026-12-03 改成只走自家 Pages 代理（跟 KITV 1.2.5 一致，
     *  见 KITV utils/GithubProxy.java），不再走 githubproxy.cc / gh-proxy.com。 */
    suspend fun check() {
        _state.value = UpdateState.Checking
        val apiUrl = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
        // 代理前缀代 api.github.com JSON，不再试官方地址。
        val candidates = API_PROXIES.map { it + apiUrl }
        _state.value = withContext(Dispatchers.IO) {
            var lastError: String? = null
            for (url in candidates) {
                val result = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)             // GitHub 403s requests without a UA
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    val body = http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                        resp.body?.string() ?: throw IOException("空响应")
                    }
                    parseRelease(JSONObject(body))
                }
                result.onSuccess { release ->
                    return@withContext if (isNewer(release.versionName, currentVersion)) {
                        UpdateState.Available(release)
                    } else {
                        UpdateState.UpToDate
                    }
                }
                lastError = result.exceptionOrNull()?.message
                Log.w(TAG, "check via $url failed: $lastError")
            }
            UpdateState.Failed(lastError ?: "检查更新失败")
        }
    }

    /** Stream the chosen APK into the app cache, reporting progress.
     *  只走代理（Yang 2026-11-29 定）：不再试官方下载地址；2026-12-03 改成只走自家
     *  Pages 代理（跟 KITV 1.2.5 一致），不再走 githubproxy.cc / gh-proxy.com。 */
    suspend fun download(release: AppRelease) {
        _state.value = UpdateState.Downloading(0f)
        val dest = File(File(appContext.cacheDir, "update"), "kitv-music-${release.versionName}.apk")
        // 代理前缀代下载地址，不再试官方地址。
        val candidates = DOWNLOAD_PROXIES.map { it + release.apkUrl }
        _state.value = withContext(Dispatchers.IO) {
            var lastError: String? = null
            for ((idx, url) in candidates.withIndex()) {
                _state.value = UpdateState.Downloading(0f) // reset bar for each attempt
                val result = runCatching { downloadTo(url, dest) { p -> _state.value = UpdateState.Downloading(p) } }
                if (result.isSuccess) return@withContext UpdateState.Downloaded(dest, release)
                lastError = result.exceptionOrNull()?.message
                Log.w(TAG, "download attempt ${idx + 1}/${candidates.size} via $url failed: $lastError")
            }
            UpdateState.Failed(lastError ?: "下载失败")
        }
    }

    /**
     * Launch the system installer for [file]. Like KITV: fire the ACTION_VIEW install intent
     * directly and let the system show its own installer / permission prompt. Do NOT pre-check
     * canRequestPackageInstalls() or route to the settings screen first — the per-app
     * "install unknown apps" settings page does not pop up on this Xiaomi TV, so the old
     * pre-check path just swallowed the tap and never fired the install intent.
     * Returns true if the intent was fired, false only if startActivity itself threw.
     */
    fun install(context: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.onFailure { Log.w(TAG, "install intent failed", it) }.getOrDefault(false)
    }

    fun reset() { _state.value = UpdateState.Idle }

    // MARK: - internals

    private fun parseRelease(json: JSONObject): AppRelease {
        val tag = json.optString("tag_name").ifEmpty { throw IOException("无有效发布") }
        val version = tag.trimStart('v', 'V')
        val notes = json.optString("body").trim()
        val assets = json.optJSONArray("assets") ?: JSONArray()
        val apks = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) throw IOException("该版本没有可用的 APK")
        // Prefer an APK matching the device's ABI (highest-priority ABI first); the asset names
        // are like kitv-music-1.0.0-arm64-v8a-release.apk. Fall back to the universal build.
        val chosen = Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi ->
            apks.firstOrNull { it.optString("name").contains("-$abi-") }
        } ?: apks.firstOrNull { it.optString("name").contains("-universal-") }
            ?: apks.first()
        return AppRelease(
            versionName = version,
            tag = tag,
            notes = notes,
            apkUrl = chosen.optString("browser_download_url"),
            apkName = chosen.optString("name"),
        )
    }

    private fun downloadTo(url: String, dest: File, onProgress: (Float) -> Unit) {
        // Dedicated client: the shared one has a 25s callTimeout that would kill a big APK on
        // slow TV Wi-Fi. No call timeout here, generous read timeout instead.
        val client = http.newBuilder()
            .callTimeout(0, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("空响应")
            val total = body.contentLength()
            dest.parentFile?.mkdirs()
            val tmp = File(dest.parentFile, dest.name + ".part")
            tmp.delete()
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = (read * 100 / total).toInt()
                            if (pct != lastPct) { lastPct = pct; onProgress(pct / 100f) }
                        }
                    }
                }
            }
            onProgress(1f)
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
        }
    }

    companion object {
        private const val TAG = "UpdateManager"
        private const val OWNER = "florakiki"
        private const val REPO = "KITV-music"
        private const val UA = "kitv-music-updater"

        // GitHub proxy prefix for mainland China (official host is often blocked/slow).
        // Prefix form: "<proxy>?u=https://github.com/...". 只用自家 Pages 代理
        // （Yang 2026-12-03 定，跟 KITV 1.2.5 的 GithubProxy.java 一模一样）；
        // 只剩一个代理，candidates 里只有一个，轮询逻辑直接用它，不再切换。
        // 更新只走代理、不再试官方地址（Yang 2026-11-29 定：官方在国内慢不断，查更新/
        // 下载会卡在官方线上慢慢下）。Download proxies front release binaries;
        // API_PROXIES additionally proxy api.github.com JSON.
        private val DOWNLOAD_PROXIES = listOf(
            "https://kiki-4um.pages.dev/proxy?u=",
        )
        private val API_PROXIES = listOf(
            "https://kiki-4um.pages.dev/proxy?u=",
        )

        /** Dotted numeric compare: "1.3.10" > "1.3.2". Non-numeric parts count as 0. */
        fun isNewer(remote: String, current: String): Boolean {
            val r = remote.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val c = current.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(r.size, c.size)) {
                val rv = r.getOrElse(i) { 0 }
                val cv = c.getOrElse(i) { 0 }
                if (rv != cv) return rv > cv
            }
            return false
        }
    }
}
