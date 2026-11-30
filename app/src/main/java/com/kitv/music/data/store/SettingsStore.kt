package com.kitv.music.data.store

import android.content.Context
import com.kitv.music.data.model.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/** Lyric font-size preset for the full-screen player. [activeSp]/[inactiveSp]/[translationSp]
 *  are the rendered sizes for the current line / other lines / translation line. STANDARD matches
 *  the original hard-coded 22/15/12. */
@Serializable
enum class LyricSize(val label: String, val activeSp: Int, val inactiveSp: Int, val translationSp: Int) {
    STANDARD("标准", 22, 15, 12),
    LARGE("大", 30, 19, 15),
    MAX("最大", 40, 24, 18),
}

/** Color theme for the player's spinning vinyl disc. GREEN is the original look and the default;
 *  BLACK (a real record) was requested in #8. Palettes live in PlayerScreen. */
@Serializable
enum class VinylColor(val label: String) {
    GREEN("翠绿"),
    BLACK("经典黑"),
    RED("酒红"),
    BLUE("深蓝"),
    GOLD("琥珀金"),
}

/** 播放页右侧样式（1.0.17 写实黑胶机/方封面；1.0.18 加白底海报当默认）。
 *  白底海报是 1.0.14 之前那个播放页（白底、右边大方封面海报、左边歌词）；
 *  方封面是 1.0.17 那个（深色底 + 大方封面）；写实黑胶机是“晚潮”图那个。
 *  设置 → 显示 → 播放页样式切换。 */
@Serializable
enum class PlayerStyle(val label: String) {
    POSTER("白底海报"),
    SQUARE_COVER("方封面（旧版）"),
    TURNTABLE("写实黑胶机"),
}

@Serializable
data class Settings(
    val preferredQuality: Quality = Quality.FLAC24,
    val fallbackEnabled: Boolean = true,
    /** Audio offload (DSP direct path / HDMI passthrough). Bit-perfect Hi-Res on good HALs,
     *  but some vendor HALs (小米/鸿蒙/坚果 etc.) crash natively in the offload path — the
     *  settings toggle lets affected users turn it off. Default OFF: a native crash in the
     *  offload path kills the whole process with no callback, so the safe default is the
     *  normal PCM path (offload can still be switched on in settings). Only affects fresh
     *  installs — existing users keep whatever value they already stored. */
    val audioOffloadEnabled: Boolean = false,
    /** 强制软件解码（音频）。部分电视、盒子的硬件解码器会闪退或没声音，开启后只用系统软件解码器，
     *  同时关闭硬件直通。默认关闭。 */
    val forceSoftwareDecoding: Boolean = false,
    /** 内置音量增益（第四十轮，1.0.10）：+3dB（×1.4125），带防破音软限幅。默认开；
     *  关了就是纯直通、不加增益。硬件直通开着时增益被绕过、不生效。 */
    val gainEnabled: Boolean = true,
    val showLyricTranslation: Boolean = true,
    val lyricSize: LyricSize = LyricSize.LARGE,
    val vinylColor: VinylColor = VinylColor.GREEN,
    /** Player screen: hide progress bar + transport after a few idle seconds; any D-pad / OK key
     *  brings them back. On by default (1.0.15, Yang 2026-11-30). */
    val autoHidePlayerControls: Boolean = true,
    /** 播放页右侧样式：白底海报（默认）/ 方封面 / 写实黑胶机。 */
    val playerStyle: PlayerStyle = PlayerStyle.POSTER,
    /** 1.0.18 迁移标记：默认样式从写实黑胶机改成白底海报。1.0.17 的默认值是写实黑胶机，
     *  Yang 没在设置里选过（那个开关他一直找不到），还存着旧默认值的迁到白底海报；
     *  自己选过方封面的不动。只跑一次，跑完置标记存盘。 */
    val playerStyleMigrated1018: Boolean = false,
    /** 1.0.16 迁移标记：1.0.15 把 autoHidePlayerControls / lyricSize 的默认值改了
     *  （关→开、标准→大），但已装用户 settings.json 里还存着旧默认值，升上来还是
     *  旧值、看着像没改。loadAll() 里第一次加载时把这两项从旧默认值迁到新默认值，
     *  只跑一次；跑完置 true 存盘，之后用户自己再改就不再动了。 */
    val defaultsMigrated1016: Boolean = false,
    /** 显示调试信息: app-wide switch for diagnostic UI (off by default). Currently: the player's
     *  status line (正在获取播放地址 / 播放失败已跳过 / 已换音源 …). Gate future debug UI on it too. */
    val showDebugInfo: Boolean = false,
    /** Absolute path of the chosen download root (a writable storage volume). null ⇒ default
     *  app-scoped Music dir on primary storage. See DownloadStore.availableRoots(). */
    val customDownloadDir: String? = null,
    /** A user-picked SAF folder (content tree Uri) to download into. When non-null it takes
     *  precedence over [customDownloadDir] — files are exported into this folder so they live in
     *  a browsable location (e.g. a USB drive folder). null ⇒ use the File-based volume root. */
    val customDownloadTreeUri: String? = null,
    /** Max simultaneous download transfers (batch or otherwise). Clamped to 1..8 on apply. */
    val maxConcurrentDownloads: Int = 3,
    /** Batch "下载全部": when a track is already downloaded but at a different quality than the
     *  chosen target, re-download it to match (true) vs. always skip already-downloaded (false). */
    val redownloadOnQualityChange: Boolean = true,
    /** Sources that feed the discover (home) page. Spec docs/discover-page-spec-android-tv.md §2:
     *  fixed 4 in order kw → wy → kg → tx, default all enabled. */
    val homeSources: Set<com.kitv.music.data.model.SourceID> = setOf(
        com.kitv.music.data.model.SourceID.KW,
        com.kitv.music.data.model.SourceID.WY,
        com.kitv.music.data.model.SourceID.KG,
        com.kitv.music.data.model.SourceID.TX,
    ),
)

/** App preferences persisted as JSON. */
class SettingsStore(context: Context) {
    private val store = JsonStore(
        File(context.filesDir, "settings.json"),
        Settings.serializer(),
        Settings(),
    )

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    suspend fun loadAll() {
        val loaded = withContext(Dispatchers.IO) { store.load() }
        var current = loaded
        if (!current.defaultsMigrated1016) {
            // 1.0.16：只把“还存着旧默认值”的两项迁到新默认值（关→开、标准→大）；
            // 用户自己改过的值（比如歌词已是最大、自动隐藏已经是开）原样不动。
            // 只跑一次，跑完置标记存盘——之后用户再把自动隐藏关掉也不会被翻回来。
            current = current.copy(
                autoHidePlayerControls = if (!current.autoHidePlayerControls) true else current.autoHidePlayerControls,
                lyricSize = if (current.lyricSize == LyricSize.STANDARD) LyricSize.LARGE else current.lyricSize,
                defaultsMigrated1016 = true,
            )
        }
        if (!current.playerStyleMigrated1018) {
            // 1.0.18：默认样式改成白底海报。还存着 1.0.17 旧默认值（写实黑胶机）的迁到
            // 白底海报；自己选过方封面的不动。只跑一次，跑完置标记存盘。
            current = current.copy(
                playerStyle = if (current.playerStyle == PlayerStyle.TURNTABLE) PlayerStyle.POSTER else current.playerStyle,
                playerStyleMigrated1018 = true,
            )
        }
        if (current != loaded) {
            withContext(Dispatchers.IO) { store.save(current) }
        }
        _settings.value = current
    }

    suspend fun update(transform: (Settings) -> Settings) {
        _settings.value = transform(_settings.value)
        withContext(Dispatchers.IO) { store.save(_settings.value) }
    }
}
