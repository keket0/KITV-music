package com.kitv.music.data.store

import android.content.Context
import com.kitv.music.playback.LyricsFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 缓存清理（Yang 2026-12-08 记下、2026-12-09 一起修）。
 *
 * 清掉的是可重建的缓存：
 *  - cacheDir 全部：封面缓存（EmbeddedCovers）、Coil 图片缓存、下载好的更新包；
 *  - filesDir 里两个首页缓存 json（home-cache.json、hot-singers-cache.json），下次打开重拉。
 * 一个不动：账号、收藏、歌单、下载的歌（外部音乐目录 + downloadRecords.json）、设置。
 * 歌词缓存只在内存里（LyricsFetcher），清的时候一起清掉。
 */
class CacheCleaner(
    private val context: Context,
    private val coverCache: CoverCache,
    private val lyricsFetcher: LyricsFetcher,
) {
    /** 首页缓存（filesDir 里两个小 json，可重拉）。 */
    private val homeCacheFiles: List<File>
        get() = listOf(
            File(context.filesDir, "home-cache.json"),
            File(context.filesDir, "hot-singers-cache.json"),
        )

    /** 当前缓存一共多大（字节）。 */
    suspend fun computeSize(): Long = withContext(Dispatchers.IO) { cacheBytes() }

    /** 清掉缓存，返回清掉的字节数。 */
    suspend fun clearAll(): Long = withContext(Dispatchers.IO) {
        val before = cacheBytes()
        context.cacheDir.listFiles()?.forEach { deleteRecursively(it) }
        homeCacheFiles.forEach { runCatching { it.delete() } }
        lyricsFetcher.clear()
        coverCache.loadAll()
        before - cacheBytes()
    }

    private fun cacheBytes(): Long =
        dirSize(context.cacheDir) + homeCacheFiles.sumOf { if (it.isFile) it.length() else 0L }

    private fun dirSize(dir: File): Long {
        var total = 0L
        dir.listFiles()?.forEach { f ->
            total += if (f.isDirectory) dirSize(f) else f.length()
        }
        return total
    }

    private fun deleteRecursively(f: File) {
        if (f.isDirectory) f.listFiles()?.forEach { deleteRecursively(it) }
        runCatching { f.delete() }
    }
}

/** 字节数显示成 "472MB" / "1.2GB" / "320KB" 这种人能看懂的。 */
fun formatCacheSize(bytes: Long): String {
    val gb = bytes.toDouble() / (1024 * 1024 * 1024)
    val mb = bytes.toDouble() / (1024 * 1024)
    val kb = bytes.toDouble() / 1024
    return when {
        gb >= 1 -> "%.1fGB".format(gb)
        mb >= 1 -> "%.0fMB".format(mb)
        kb >= 1 -> "%.0fKB".format(kb)
        else -> "${bytes}B"
    }
}
