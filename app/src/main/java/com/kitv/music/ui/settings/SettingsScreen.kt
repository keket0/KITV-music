package com.kitv.music.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.kitv.music.ui.components.FolderBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.kitv.music.data.sync.LanSyncController
import com.kitv.music.data.sync.NsdSyncDiscovery
import com.kitv.music.data.sync.SyncDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.kitv.music.data.model.Quality
import com.kitv.music.di.CrashDiagnostics
import com.kitv.music.di.getLanIp
import com.kitv.music.ui.appContainer
import com.kitv.music.ui.components.QrDialog
import com.kitv.music.ui.components.OverlayFocusRestore
import com.kitv.music.ui.components.rememberOverlayFocusRestore
import com.kitv.music.ui.components.TvFocusable
import com.kitv.music.ui.components.TvPill
import com.kitv.music.ui.components.TvTextFieldHost
import com.kitv.music.ui.theme.AppColors
import com.kitv.music.playback.update.UpdateState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    // 1.0.13：顶栏往返专用。focusRestore 记住设置页最上面一行上次落过焦点的项，
    // 顶栏按「下」直接送回去；topBarFocusRequester 是顶栏设置 tab 的确定入口，
    // 最上面一行按上落在这里（不走空间搜索、不落到别的 tab 上）。
    focusRestore: OverlayFocusRestore = rememberOverlayFocusRestore(),
    topBarFocusRequester: FocusRequester? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 1.0.16 第 2 件：顶行获焦后把页面滚到最顶（ScrollState 提到这里，顶行直接 scrollTo(0)）。
    // 1.0.15 为什么没起作用：bringIntoViewOnFocusModifier 只把胶囊行本身带进视野——行
    // 已经贴着上沿可见时它就是个空操作，永远滚不到卡片头（“播放 / 播放音质”标题）露出
    // 来的位置；再加上 80ms 后 hasFocus 门，用户连按上跳顶栏那一下就把请求整个跳过了。
    // 所以向下拉到底、再向上拉回顶部时，顶行一直贴在上沿被切掉、顶栏焦点也不显示。
    val settingsScroll = rememberScrollState()
    val topLeftBring = scrollToTopOnFocusModifier(settingsScroll)
    val topRightBring = scrollToTopOnFocusModifier(settingsScroll)
    val settings by appContainer.settingsStore.settings.collectAsState()
    val scripts by appContainer.scriptStore.scripts.collectAsState()
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showSonglistImport by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<com.kitv.music.data.model.UserScript?>(null) }

    // System file picker (SAF) for .js scripts.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                status = "正在读取文件…"
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use {
                            it.readBytes().toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (raw.isNullOrEmpty()) {
                    status = "读取文件失败"
                } else {
                    status = "正在导入文件…"
                    val r = appContainer.scriptStore.import(raw)
                    status = r.fold({ it.message }, { "导入失败：${it.message}" })
                }
            }
        }
    }

    // In-app File browser for the download folder (TVs often lack a SAF picker). Writing needs
    // WRITE_EXTERNAL_STORAGE on API ≤ 29, or All-files access on 30+.
    var showDownloadBrowser by remember { mutableStateOf(false) }
    var dlPermHint by remember { mutableStateOf(false) }

    // System file picker (SAF) for a playlist-backup JSON produced by 「备份歌单」.
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                status = "正在读取备份…"
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use {
                            it.readBytes().toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (raw.isNullOrEmpty()) {
                    status = "读取备份失败"
                } else {
                    status = "正在恢复歌单…"
                    val r = appContainer.libraryStore.importBackupJson(raw)
                    status = r.fold(
                        { "已恢复 $it 个歌单（我喜欢的、播放历史、自建列表）" },
                        { "恢复失败：${it.message}" },
                    )
                }
            }
        }
    }
    val dlPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) showDownloadBrowser = true else dlPermHint = true }

    fun openDownloadPicker() {
        if (hasStorageWriteAccess(context)) {
            showDownloadBrowser = true
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            dlPermHint = true
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                runCatching {
                    context.startActivity(
                        android.content.Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        } else {
            dlPermLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    // Receive script payloads from the phone-to-TV QR flow.
    LaunchedEffect(Unit) {
        appContainer.events.qrScriptUrl.collect { u ->
            showQr = false
            importFromUrl(scope, u) { status = it }
        }
    }
    LaunchedEffect(Unit) {
        appContainer.events.qrScriptText.collect { raw ->
            showQr = false
            status = "正在导入上传的脚本…"
            val r = appContainer.scriptStore.import(raw)
            status = r.fold({ it.message }, { "导入失败：${it.message}" })
        }
    }

    // 设置页两栏排版（1.0.12）：16 个设置按同类分 6 张卡片，左右两栏一屏看完；
    // 左栏播放/显示/下载，右栏歌单/音源/关于。每栏一个 focusGroup：上下键在栏里走、
    // 左右键换栏。只改排版，功能和设置项一个不动；说明文字只留显示当前状态的那几行。
    // 高度预算：1080p 电视内容区约 650dp，两栏各约 640dp；超出的动态内容（多脚本、
    // 发现的同步设备）靠 verticalScroll 兜底。
    Column(
        modifier = modifier.fillMaxSize().padding(top = 8.dp).verticalScroll(settingsScroll),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 左栏：播放 / 显示 / 下载
            Column(
                modifier = Modifier.weight(1f).focusGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GroupCard("播放") {
        Section("播放音质") {
            // 8 tiers including extended (hires/atmos/master) — wrap so they fit on any TV width.
            // Each pill carries a small icon to make the tier intent scannable in one glance.
            androidx.compose.foundation.layout.FlowRow(
                modifier = topLeftBring,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 1.0.13：最上面一行按上进顶栏（focusProperties.up → 设置 tab），下面
                // 的行走栏内空间搜索。FlowRow 在这栏宽约 616dp 时第一行放 5 个胶囊
                // （标准 128k / 高品 320k / 无损 FLAC / Hi-Res 24bit / Hi-Res 高解析），
                // 所以 index < 5 的挂 up；多挂/少挂一个只影响落点是设置 tab 还是
                // 别的 tab，按「下」回来都走 focusRestore，不会卡住。
                // focusRestore.modifierFor 记下这一行，顶栏按「下」送回同一项。
                Quality.orderedHighToLow.reversed().forEachIndexed { index, q ->
                    TvPill(
                        onClick = { scope.launch { appContainer.settingsStore.update { it.copy(preferredQuality = q) } } },
                        selected = settings.preferredQuality == q,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = focusRestore.modifierFor("quality:${q.name}")
                            .let { m ->
                                if (index < 5) m.focusProperties { topBarFocusRequester?.let { up = it } } else m
                            },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.tv.material3.Icon(
                                imageVector = qualityIcon(q),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(q.displayName, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        Section("发现页音源") {
            // Toggle each source in/out. The discover (home) page subtitle and section
            // contents track this list in real time — see HomeStore.loadIfNeeded.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.kitv.music.data.model.SourceID.homePageOrder.forEach { src ->
                    val active = src in settings.homeSources
                    TvPill(
                        onClick = {
                            scope.launch {
                                appContainer.settingsStore.update { s ->
                                    val next = if (active) s.homeSources - src else s.homeSources + src
                                    // Spec §8: never let the set collapse to empty — keep at least
                                    // one source so the discover page stays usable.
                                    s.copy(homeSources = if (next.isEmpty()) s.homeSources else next)
                                }
                            }
                        },
                        selected = active,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(src.displayName, fontSize = 13.sp)
                    }
                }
            }
        }

        // 开关两两并排（1.0.12 两栏压高度）：直连兜底/硬件直通、强制软件解码/音量增益。
        // 上下顺序保持 1.0.11（直连兜底、硬件直通、强制软件解码、音量增益），只改排版。
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HalfToggle("直连兜底", settings.fallbackEnabled, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(fallbackEnabled = !it.fallbackEnabled) } }
            }
            HalfToggle("硬件直通", settings.audioOffloadEnabled, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(audioOffloadEnabled = !it.audioOffloadEnabled) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HalfToggle("强制软件解码", settings.forceSoftwareDecoding, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(forceSoftwareDecoding = !it.forceSoftwareDecoding) } }
            }
            HalfToggle("音量增益 +3dB", settings.gainEnabled, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(gainEnabled = !it.gainEnabled) } }
            }
        }
            Text(
                "内置增益 +3dB，不改电视系统音量；硬件直通开启时不生效。",
                color = AppColors.TextMuted,
                fontSize = 11.sp,
            )
            if (settings.audioOffloadEnabled) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "硬件直通已开启：音频走硬件直通，内置增益不生效。关闭直通后增益自动生效。",
                    color = AppColors.Warning,
                    fontSize = 11.sp,
                )
            }
        }

                GroupCard("显示") {
        // 歌词翻译和控件自动隐藏并排（1.0.12 压高度；原来 1.0.11 的播放界面说明收掉，
        // 标签本身已经说清楚了）。
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HalfToggle("歌词翻译", settings.showLyricTranslation, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(showLyricTranslation = !it.showLyricTranslation) } }
            }
            HalfToggle("控件自动隐藏", settings.autoHidePlayerControls, Modifier.weight(1f)) {
                scope.launch { appContainer.settingsStore.update { it.copy(autoHidePlayerControls = !it.autoHidePlayerControls) } }
            }
        }

        Section("歌词大小") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.kitv.music.data.store.LyricSize.entries.forEach { size ->
                    TvPill(
                        onClick = { scope.launch { appContainer.settingsStore.update { it.copy(lyricSize = size) } } },
                        selected = settings.lyricSize == size,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(size.label, fontSize = 13.sp)
                    }
                }
            }
        }

                }
                GroupCard("下载") {
        Section("下载目录") {
            val roots = remember { appContainer.downloadStore.availableRoots() }
            val treeUriStr = settings.customDownloadTreeUri
            val usingTree = treeUriStr != null
            // A folder picked via the in-app browser is a customDownloadDir that isn't one of the
            // app-scoped volume roots.
            val usingCustomFolder = settings.customDownloadDir != null &&
                roots.none { it.dir.absolutePath == settings.customDownloadDir }
            // Current volume = configured path, or the first volume (default) when unset. Only
            // highlighted when a SAF folder is NOT in use.
            val currentPath = settings.customDownloadDir
                ?: roots.firstOrNull()?.dir?.absolutePath
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                roots.forEachIndexed { index, opt ->
                    val path = opt.dir.absolutePath
                    TvPill(
                        onClick = {
                            scope.launch {
                                appContainer.settingsStore.update {
                                    // Picking a volume clears any SAF folder. Store null for the
                                    // default (first) volume so it keeps following the system default.
                                    it.copy(
                                        customDownloadDir = if (index == 0) null else path,
                                        customDownloadTreeUri = null,
                                    )
                                }
                            }
                        },
                        selected = !usingTree && path == currentPath,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(opt.label, fontSize = 13.sp)
                    }
                }
                // Pick any folder via the in-app browser (incl. USB/SD) — no SAF needed.
                TvPill(
                    onClick = { openDownloadPicker() },
                    selected = usingTree || usingCustomFolder,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("选择其他文件夹…", fontSize = 13.sp)
                }
            }
            if (dlPermHint) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "需要存储写入权限：请在系统设置里为「KITV音乐」开启文件访问（或允许存储权限），返回后再点选择。",
                    color = AppColors.Warning,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    usingTree -> "已选文件夹：" + (
                        treeUriStr?.let { runCatching { appContainer.downloadStore.treeDisplayName(Uri.parse(it)) }.getOrNull() }
                            ?: "自定义文件夹"
                        )
                    usingCustomFolder -> "已选文件夹：" + (settings.customDownloadDir ?: "")
                    else -> currentPath ?: "（应用默认音乐目录）"
                },
                color = AppColors.TextMuted,
                fontSize = 11.sp,
            )
        }

        // 并发数胶囊和批量下载开关并一行（1.0.12）。注意：这行以前是左栏最底下一行、
        // 挂了 down = Cancel；2026-12-09 缓存卡加在它下面之后，Cancel 必须挪到缓存卡
        // 最底下一行（多久清除一次），不然焦点到不了缓存卡。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("并发数", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            (1..6).forEach { n ->
                TvPill(
                    onClick = { scope.launch { appContainer.settingsStore.update { it.copy(maxConcurrentDownloads = n) } } },
                    selected = settings.maxConcurrentDownloads == n,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("$n", fontSize = 13.sp)
                }
            }
            HalfToggle(
                "已下载也按新音质重下",
                settings.redownloadOnQualityChange,
                Modifier.weight(1f),
            ) {
                scope.launch { appContainer.settingsStore.update { it.copy(redownloadOnQualityChange = !it.redownloadOnQualityChange) } }
            }
        }

                }

                GroupCard("缓存") {
                    // 缓存清理（Yang 2026-12-08 记下、2026-12-09 一起修）：清封面图、
                    // 歌词、播过的歌和 MV 缓存；账号、收藏、歌单、下载的歌、设置一个不动。
                    var cacheSize by remember { mutableStateOf<Long?>(null) }
                    var cacheResult by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) {
                        cacheSize = withContext(Dispatchers.IO) { appContainer.cacheCleaner.computeSize() }
                    }
                    Section("缓存大小") {
                        Text(
                            cacheSize?.let { "当前缓存 " + com.kitv.music.data.store.formatCacheSize(it) + "（封面图、歌词、播过的歌和 MV 缓存）" }
                                ?: "正在计算…",
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    TvPill(
                        modifier = focusRestore.modifierFor("cache:clear"),
                        onClick = {
                            scope.launch {
                                cacheResult = "正在清理…"
                                val cleared = withContext(Dispatchers.IO) { appContainer.cacheCleaner.clearAll() }
                                cacheSize = withContext(Dispatchers.IO) { appContainer.cacheCleaner.computeSize() }
                                cacheResult = "已清理 " + com.kitv.music.data.store.formatCacheSize(cleared)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("清理缓存", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    cacheResult?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = AppColors.TextSecondary, fontSize = 12.sp)
                    }
                    Section("多久清除一次") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.kitv.music.data.store.CacheAutoClearInterval.entries.forEach { interval ->
                                TvPill(
                                    modifier = focusRestore.modifierFor("cache:interval:${interval.name}")
                                        .focusProperties { down = FocusRequester.Cancel },
                                    onClick = { scope.launch { appContainer.settingsStore.update { it.copy(cacheAutoClearInterval = interval) } } },
                                    selected = settings.cacheAutoClearInterval == interval,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(interval.label, fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "到了时间打开 App 就自动清一次；清缓存不丢账号、收藏、歌单和设置。",
                            color = AppColors.TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
            // 右栏：音源 / 歌单 / 关于（1.0.16：两张卡整个对调，Yang 2026-11-30 点选；音源卡在上、歌单卡在下，每张卡里的东西全跟着走）
            Column(
                modifier = Modifier.weight(1f).focusGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GroupCard("音源") {
        Section("自定义音源") {
            // 1.0.16：这行是右栏顶行（音源卡搬到上面之后）。挂 topRightBring（获焦滚到最顶），
            // 这一行的四个可获焦项都挂 up → 顶栏设置 tab（跟左栏音质胶囊同一套 1.0.13 规矩），
            // 顶栏按「下」回来走 focusRestore（modifierFor 记下这三项）。
            Row(modifier = topRightBring, verticalAlignment = Alignment.CenterVertically) {
                TvTextFieldHost(modifier = Modifier.weight(1f), shape = RoundedCornerShape(4.dp)) { fieldModifier ->
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(fieldModifier)
                            .focusProperties { topBarFocusRequester?.let { up = it } },
                        placeholder = { Text("URL（http://...）或直接粘贴 JS 代码", color = AppColors.TextMuted) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { importInput(scope, url) { status = it } }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = AppColors.TextPrimary,
                            unfocusedTextColor = AppColors.TextPrimary,
                            focusedBorderColor = AppColors.AccentGreen,
                            unfocusedBorderColor = AppColors.Card,
                            cursorColor = AppColors.AccentGreen,
                        ),
                    )
                }
                Spacer(Modifier.width(8.dp))
                TvPill(
                    onClick = { importInput(scope, url) { status = it } },
                    selected = true,
                    // 1.0.16：右栏顶行，up → 顶栏设置 tab；modifierFor 记下，顶栏按「下」送回同一项。
                    modifier = focusRestore.modifierFor("source:import")
                        .focusProperties { topBarFocusRequester?.let { up = it } },
                ) {
                    Text("导入", fontSize = 14.sp)
                }
                Spacer(Modifier.width(8.dp))
                TvPill(
                    onClick = {
                        runCatching {
                            filePicker.launch(arrayOf("application/javascript", "text/javascript", "application/x-javascript", "text/plain", "*/*"))
                        }.onFailure { status = "未找到可用的文件选择器" }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    // 1.0.16：右栏顶行（同上）。
                    modifier = focusRestore.modifierFor("source:upload")
                        .focusProperties { topBarFocusRequester?.let { up = it } },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("上传文件", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.width(8.dp))
                TvPill(
                    onClick = { showQr = true },
                    shape = CircleShape,
                    contentPadding = PaddingValues(10.dp),
                    // 1.0.16：右栏顶行（同上）。
                    modifier = focusRestore.modifierFor("source:scan")
                        .focusProperties { topBarFocusRequester?.let { up = it } },
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = "扫码导入", modifier = Modifier.size(22.dp))
                }
            }

            Spacer(Modifier.padding(top = 6.dp))
            if (scripts.isEmpty()) {
                Text("尚未导入任何脚本", color = AppColors.TextMuted, fontSize = 13.sp)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    scripts.forEach { s ->
                        // Two side-by-side focusables (toggle area + delete pill). The delete
                        // path used to live on the UI's rememberCoroutineScope, which gets
                        // cancelled when the user navigates away mid-click; route through
                        // appContainer.appScope so the unload + filter + persist sequence
                        // can't be interrupted between steps.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvFocusable(
                                onClick = { scope.launch { appContainer.scriptStore.setEnabled(s.id, !s.enabled) } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Text("v${s.version}  ${s.author}", color = AppColors.TextMuted, fontSize = 12.sp)
                                    }
                                    Text(
                                        if (s.enabled) "已启用" else "已停用",
                                        color = if (s.enabled) AppColors.AccentGreen else AppColors.TextMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            TvPill(
                                onClick = { pendingDelete = s },
                                accent = AppColors.Danger,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            ) { Text("删除", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }

                }
                GroupCard("歌单") {
        Section("歌单备份") {
            // 1.0.16：这排不再是右栏顶行（音源卡搬到上面了），按上走空间搜索回到上面
            // 音源卡里，不再直跳顶栏；topRightBring 也挪到上面自定义音源那行去了。
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvPill(
                    onClick = {
                        scope.launch {
                            status = "正在导出…"
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val json = appContainer.libraryStore.exportBackupJson()
                                    val stamp = java.text.SimpleDateFormat(
                                        "yyyyMMdd-HHmmss", java.util.Locale.US,
                                    ).format(java.util.Date())
                                    val file = java.io.File(
                                        appContainer.downloadStore.downloadRoot,
                                        "kitv-music-backup-$stamp.json",
                                    )
                                    file.writeText(json)
                                    file.absolutePath
                                }
                            }
                            status = result.fold(
                                { "备份已导出：$it" },
                                { "导出失败：${it.message}" },
                            )
                        }
                    },
                    selected = true,
                    // modifierFor 留着：顶栏按「下」回来、浮层回来都可能落回这一项。
                    modifier = focusRestore.modifierFor("playlist:backup"),
                ) { Text("备份歌单", fontSize = 14.sp) }
                TvPill(
                    onClick = {
                        runCatching {
                            backupPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }.onFailure { status = "未找到可用的文件选择器" }
                    },
                    selected = true,
                    modifier = focusRestore.modifierFor("playlist:restore"),
                ) { Text("恢复歌单", fontSize = 14.sp) }
                // 导入其他平台的歌单（1.0.12 新增入口）：点开就是现成的 SonglistImportDialog，
                // 和“我的列表”页“+ 导入歌单”是同一个对话框，上面已经写着说明。
                TvPill(
                    onClick = { showSonglistImport = true },
                    selected = true,
                    modifier = focusRestore.modifierFor("playlist:import"),
                ) { Text("导入其他平台的歌单", fontSize = 14.sp) }
            }
            status?.let { Text(it, color = AppColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        }

        SyncSection()
                }
                GroupCard("关于") {
        Section("调试") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HalfToggle("显示调试信息", settings.showDebugInfo, Modifier.weight(1f)) {
                    scope.launch { appContainer.settingsStore.update { it.copy(showDebugInfo = !it.showDebugInfo) } }
                }
                TvPill(
                    onClick = { showDiagnostics = true },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text("查看诊断记录", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        UpdateSection()
                }
            }
        }
    }

    pendingDelete?.let { target ->
        DeleteScriptConfirmDialog(
            scriptName = target.name,
            onCancel = { pendingDelete = null },
            onConfirm = {
                // Use the appScope (process-lived) so the unload + filter + persist sequence
                // can't be cancelled by leaving Settings mid-delete.
                pendingDelete = null
                appContainer.appScope.launch {
                    appContainer.scriptStore.remove(target.id)
                    status = "已删除：${target.name}"
                }
            },
        )
    }

    if (showQr) {
        val ip = remember { getLanIp() }
        val port = appContainer.localServer?.boundPort
        if (ip != null && port != null) {
            QrDialog(
                url = "http://$ip:$port/script",
                title = "扫码导入音源",
                subtitle = "手机扫码、电脑打开地址都可以，可粘贴脚本 URL 或上传 .js 文件",
                onDismiss = { showQr = false },
            )
        } else {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showQr = false },
                title = { Text("无法启动扫码") },
                text = { Text("请确认电视已连接 Wi-Fi 且本地服务已启动后再试。") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showQr = false }) {
                        Text("好", color = AppColors.AccentGreen)
                    }
                },
                containerColor = AppColors.BgPanel,
                titleContentColor = AppColors.TextPrimary,
                textContentColor = AppColors.TextSecondary,
            )
        }
    }

    if (showDiagnostics) {
        DiagnosticsDialog(onDismiss = { showDiagnostics = false })
    }

    if (showSonglistImport) {
        com.kitv.music.ui.components.SonglistImportDialog(onDismiss = { showSonglistImport = false })
    }

    if (showDownloadBrowser) {
        FolderBrowser(
            onPick = { dir ->
                dlPermHint = false
                showDownloadBrowser = false
                scope.launch {
                    appContainer.settingsStore.update {
                        it.copy(customDownloadDir = dir.absolutePath, customDownloadTreeUri = null)
                    }
                }
            },
            onCancel = { showDownloadBrowser = false },
        )
    }
}

/**
 * 诊断记录弹窗：显示最近一次崩溃的记录（时间、页面、浮层、焦点、按键、正在播的歌、
 * 报错堆栈），没有记录就说没有。记录只存在本机文件里，清除按钮删掉它。
 */
@Composable
private fun DiagnosticsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashDiagnostics.readLastReport(context)) }
    // 2026-11-27（Yang 报“只显示一部分、下面的看不到”）：日志区之前虽然挂了
    // verticalScroll，但遥控器上下键走不到它上面——焦点直接落在下面两个按钮上，滚不动，
    // 下面的记录看不到。改成日志区自己可获焦、开弹窗就先落到它上面，上下键按一下滚一段；
    // 滚到底 / 顶时放行，焦点才能走到清除记录 / 关闭按钮上。只修展示，不动写入逻辑。
    val scrollState = rememberScrollState()
    val scrollFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    LaunchedEffect(Unit) { runCatching { scrollFocus.requestFocus() } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("诊断记录", color = AppColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(scrollState)
                    .focusRequester(scrollFocus)
                    .focusable()
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val stepPx = with(density) { 200.dp.toPx() }
                        when (e.key) {
                            Key.DirectionDown -> {
                                // 到底了就放行，焦点走到下面的按钮上。
                                if (!scrollState.canScrollForward) return@onPreviewKeyEvent false
                                scope.launch { scrollState.scrollTo(scrollState.value + stepPx.toInt()) }
                                true
                            }
                            Key.DirectionUp -> {
                                // 到顶了就放行。
                                if (!scrollState.canScrollBackward) return@onPreviewKeyEvent false
                                scope.launch { scrollState.scrollTo((scrollState.value - stepPx).toInt().coerceAtLeast(0)) }
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                val current = report
                if (current == null) {
                    Text(
                        "暂无诊断记录（没有抓到过崩溃）。",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                } else {
                    // 堆栈放最前面、不用滚动就能看到：上次 Yang 只拍到对话框顶部，堆栈藏在
                    // 下面翻不到。只露前 15 行（文件 + 行号都在里面），完整堆栈还在下面。
                    val stackLines = current.substringAfter("堆栈：\n", "")
                        .lineSequence().take(15).joinToString("\n")
                    Text(
                        "堆栈（前 15 行）",
                        color = AppColors.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stackLines.ifEmpty { "（无堆栈）" },
                        color = AppColors.TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "完整记录",
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        current,
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("关闭", color = AppColors.AccentGreen)
            }
        },
        dismissButton = {
            if (report != null) {
                androidx.compose.material3.TextButton(onClick = {
                    CrashDiagnostics.clearReport(context)
                    report = null
                }) {
                    Text("清除记录", color = AppColors.Danger)
                }
            }
        },
        containerColor = AppColors.BgPanel,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextSecondary,
    )
}

/** Whether we can write to arbitrary folders with java.io.File right now. */
private fun hasStorageWriteAccess(ctx: android.content.Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            ctx,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

/**
 * Auto-detects the input: if it looks like an http(s) URL, fetches the URL and imports the
 * body; otherwise treats the input as raw JS code and imports it directly. Used by both the
 * "导入" button and the IME "完成" action.
 */
private fun importInput(scope: kotlinx.coroutines.CoroutineScope, input: String, onStatus: (String) -> Unit) {
    if (input.isBlank()) return
    val trimmed = input.trim()
    val isUrl = trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    scope.launch {
        onStatus(if (isUrl) "正在下载脚本…" else "正在导入脚本…")
        val result = runCatching {
            val raw = if (isUrl) appContainer.fetchText(trimmed) else trimmed
            appContainer.scriptStore.import(raw).getOrThrow()
        }
        onStatus(result.fold({ it.message }, { "导入失败：${it.message}" }))
    }
}

// Kept for backwards-compat callers that already exist; just delegates.
private fun importFromUrl(scope: kotlinx.coroutines.CoroutineScope, url: String, onStatus: (String) -> Unit) {
    if (url.isBlank()) return
    scope.launch {
        onStatus("正在导入…")
        val result = runCatching {
            val raw = appContainer.fetchText(url.trim())
            appContainer.scriptStore.import(raw).getOrThrow()
        }
        onStatus(result.fold({ it.message }, { "导入失败：${it.message}" }))
    }
}

/**
 * 检查更新: 只在用户点按钮时查（第四十轮改手动，2026-11-30：进设置页不再自动查），
 * then drives the whole download → install flow inline. State lives in
 * [com.kitv.music.playback.update.UpdateManager] so leaving and re-entering Settings
 * resumes wherever it was (e.g. keeps a "有新版本" result).
 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun UpdateSection() {
    val ctx = LocalContext.current
    val mgr = appContainer.updateManager
    val state by mgr.state.collectAsState()

    // Check + download run on the process-lived appScope (not a composable scope) so leaving
    // Settings mid-flight doesn't cancel them — the StateFlow keeps progressing and the UI
    // re-attaches to wherever it got to when the user comes back.
    // Note: auto-launching the installer on download-complete is handled globally in RootScreen.

    Section("检查更新", modifier = bringIntoViewOnFocusModifier()) {
        Text("当前版本 v${mgr.currentVersion}（${mgr.flavorLabel}）", color = AppColors.TextSecondary, fontSize = 13.sp)

        // Status line — plain text, no focusable, so it can freely swap per state.
        when (val s = state) {
            is UpdateState.Checking ->
                Text("正在检查更新…", color = AppColors.TextMuted, fontSize = 13.sp)
            is UpdateState.UpToDate ->
                Text("已是最新版本", color = AppColors.AccentGreen, fontSize = 13.sp)
            is UpdateState.Failed ->
                Text("检查失败：${s.message}", color = AppColors.Danger, fontSize = 12.sp)
            is UpdateState.Available -> {
                Text("发现新版本 v${s.release.versionName}", color = AppColors.AccentGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (s.release.notes.isNotBlank()) {
                    Text(s.release.notes, color = AppColors.TextMuted, fontSize = 12.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
            }
            is UpdateState.Downloaded -> {
                Text("下载完成", color = AppColors.AccentGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            else -> {} // Idle / Downloading — the button label carries the state
        }

        // ONE stable button: its label + action follow the state, but the composable node never
        // leaves the tree — so remote focus stays put across 检查→检查中→有更新 transitions
        // instead of drifting to some other control on the page.
        val actionLabel = when (val s = state) {
            is UpdateState.Checking -> "检查中…"
            is UpdateState.UpToDate -> "重新检查"
            is UpdateState.Failed -> "重试"
            is UpdateState.Available -> "下载并安装"
            is UpdateState.Downloading -> "正在下载 ${(s.progress * 100).toInt()}%…"
            is UpdateState.Downloaded -> "立即安装"
            is UpdateState.Idle -> "检查更新"
        }
        TvPill(
            onClick = {
                when (val s = state) {
                    is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed ->
                        appContainer.appScope.launch { mgr.check() }
                    is UpdateState.Available ->
                        appContainer.appScope.launch { mgr.download(s.release) }
                    is UpdateState.Downloaded ->
                        mgr.install(ctx, s.file)
                    else -> {} // Checking / Downloading — busy, no-op
                }
            },
            selected = true,
            // 右栏最底下一行：按到底就停住，不会串到左栏（见左栏并发数那行的同款处理）。
            modifier = Modifier.focusProperties { down = FocusRequester.Cancel },
        ) { Text(actionLabel, fontSize = 14.sp) }
    }
}

/**
 * 局域网同步歌单（电视版入口；手机版在 MobileSyncScreen 里用同一套 LanSyncController）。
 * 电视亮二维码，手机扫码配对；同一 WiFi 下的手机也会自动出现在列表里，点一下填 6 位同步码
 * 就能配对、勾选，再点「开始同步」。只同步歌单，不同步已下载的音频文件。
 */
@Composable
private fun SyncSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { LanSyncController(appContainer, context) }
    val discovered by controller.discovered.collectAsState()
    val saved by controller.savedPeers.collectAsState()
    val selected by controller.selectedIds.collectAsState()
    var showQr by remember { mutableStateOf(false) }
    var pairingTarget by remember { mutableStateOf<NsdSyncDiscovery.DiscoveredPeer?>(null) }
    var pairingCode by remember { mutableStateOf("") }
    var pairingError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { controller.start() }
    DisposableEffect(Unit) { onDispose { controller.stop() } }

    Section("局域网同步歌单") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 1.0.13：按钮锁一行（maxLines=1 + 不换行 + 最小宽 120dp），两栏布局后
            // 右栏变窄也不能把“显示二维码”折成两行。
            TvPill(
                onClick = { showQr = true },
                selected = true,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp),
                modifier = Modifier.widthIn(min = 120.dp),
            ) { Text("显示二维码", fontSize = 14.sp, maxLines = 1, softWrap = false) }
        }
        // 1.0.13：同步码不分段（“78 19 46”看着像 IP 地址“78.19.46.x”），本机地址
        // 另起一行只出现一次；两行各贴各的标签，一眼分清哪个是码、哪个是地址。
        Text(
            "本机同步码：${controller.myCode}",
            color = AppColors.TextSecondary,
            fontSize = 13.sp,
        )
        controller.myAddress()?.let {
            Text("本机地址：$it", color = AppColors.TextSecondary, fontSize = 13.sp)
        }
        // 1.0.13：电视自己也会被 mDNS 发现（注册完成前名字过滤拦不住），按本机
        // IP:端口把自己从发现列表里去掉，别让同一个 IP 出现两次。
        val myAddr = controller.myAddress()
        val others = discovered.filterNot { d ->
            myAddr != null && d.host != null && "${d.host}:${d.port}" == myAddr
        }
        if (others.isEmpty() && saved.isEmpty()) {
            Text("还没发现设备：确认手机也在同步页、连着同一个 WiFi；或让手机扫上面的二维码。", color = AppColors.TextMuted, fontSize = 12.sp)
        }
        others.forEach { d ->
            val savedPeer = controller.savedPeerFor(d.host ?: "", d.port)
            // 1.0.13：标签缩短——“点一下填同步码”去掉，配对框里已经写了怎么填；
            // 原标签太长会在卡里折行，“码”字单独掉到第二行。
            ToggleRow(
                "${d.displayName}（${d.host}:${d.port}）" + if (savedPeer == null) " — 未配对" else "",
                savedPeer?.let { it.id in selected } ?: false,
            ) {
                if (savedPeer != null) {
                    controller.toggleSelect(savedPeer.id)
                } else {
                    pairingTarget = d
                    pairingCode = ""
                    pairingError = null
                }
            }
        }
        saved.forEach { peer ->
            ToggleRow("${peer.name}（${peer.host}:${peer.port}）", peer.id in selected) {
                controller.toggleSelect(peer.id)
            }
        }
        // 方向胶囊和开始同步并一行（1.0.12 压高度）。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SyncDirection.entries.forEach { dir ->
                TvPill(
                    onClick = { controller.direction = dir },
                    selected = controller.direction == dir,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(dir.label, fontSize = 13.sp)
                }
            }
            TvPill(
                onClick = { scope.launch { controller.syncSelected() } },
                selected = true,
            ) {
                Text(if (controller.busy) "同步中…" else "开始同步", fontSize = 14.sp)
            }
        }
        controller.status?.let {
            Text(it, color = AppColors.TextSecondary, fontSize = 12.sp)
        }
    }

    if (showQr) {
        val payload = remember { controller.myQrPayload() }
        if (payload != null) {
            QrDialog(
                url = payload,
                title = "扫码同步歌单",
                subtitle = "在手机 KITV音乐 的同步页点「扫码添加设备」扫这个码",
                onDismiss = { showQr = false },
            )
        } else {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showQr = false },
                title = { Text("无法启动扫码") },
                text = { Text("请确认电视已连接 Wi-Fi 且本地服务已启动后再试。") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showQr = false }) {
                        Text("好", color = AppColors.AccentGreen)
                    }
                },
                containerColor = AppColors.BgPanel,
                titleContentColor = AppColors.TextPrimary,
                textContentColor = AppColors.TextSecondary,
            )
        }
    }

    pairingTarget?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pairingTarget = null },
            title = { Text("配对 ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("在手机的同步页看 6 位同步码，填进来：", color = AppColors.TextSecondary, fontSize = 13.sp)
                    TvTextFieldHost(shape = RoundedCornerShape(4.dp)) { fieldModifier ->
                        OutlinedTextField(
                            value = pairingCode,
                            onValueChange = { if (it.length <= 6) pairingCode = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().then(fieldModifier),
                            placeholder = { Text("6 位同步码", color = AppColors.TextMuted) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = AppColors.TextPrimary,
                                unfocusedTextColor = AppColors.TextPrimary,
                                focusedBorderColor = AppColors.AccentGreen,
                                unfocusedBorderColor = AppColors.Card,
                                cursorColor = AppColors.AccentGreen,
                            ),
                        )
                    }
                    pairingError?.let {
                        Text(it, color = AppColors.Danger, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    scope.launch {
                        val r = controller.addManual("${target.host}:${target.port}", pairingCode)
                        r.fold(
                            { pairingTarget = null },
                            { pairingError = "配对失败：${it.message}" },
                        )
                    }
                }) { Text("配对", color = AppColors.AccentGreen) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pairingTarget = null }) { Text("取消") }
            },
            containerColor = AppColors.BgPanel,
            titleContentColor = AppColors.TextPrimary,
            textContentColor = AppColors.TextSecondary,
        )
    }
}

/**
 * 大栏卡片（1.0.12 两栏排版）：6 大栏各一张白卡片，绿标题，内容排紧凑。
 * 卡片本身不是可获焦控件，只起分组作用；栏内还是原来的小节和开关/胶囊/按钮。
 */
@Composable
private fun GroupCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.Card)
            .border(1.dp, AppColors.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            color = AppColors.AccentGreen,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        content()
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = AppColors.AccentGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

/**
 * 1.0.16（第 2 件）：顶行获焦后把页面滚到最顶。
 * 1.0.15 为什么没起作用：bringIntoViewOnFocusModifier 只把胶囊行本身带进视野——行
 * 已经贴着上沿可见时它就是个空操作，永远滚不到卡片头（“播放 / 播放音质”标题）露出
 * 来的位置；再加上 80ms 后 hasFocus 门，用户连按上跳顶栏那一下就把请求整个跳过了。
 * 所以向下拉到底、再向上拉回顶部时，顶行一直贴在上沿被切掉、顶栏焦点也不显示。
 * 这次改成：顶行一获焦就直接 scrollTo(0)，目标是页面最顶不是胶囊行；80ms 延时留
 * 着（等 Surface 自身那一下先落定，别跟它抢），但不设 hasFocus 门——即使用户
 * 80ms 内又按上跳到了顶栏，页面也要滚到顶，顶栏获焦时下面那排必须完整显示出来。
 * scrollTo(0) 是幂等的，重复触发无害；顶行是页面最上面一行，从下面按上来或从顶
 * 栏按下来都会经过它，滚到顶永远是对的。只用在左右两栏的顶行；底部更新行还用
 * bringIntoViewOnFocusModifier（那行的目标就是它自己，带进视野就够了）。
 */
@Composable
private fun scrollToTopOnFocusModifier(scrollState: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    return Modifier.onFocusChanged { state ->
        if (state.hasFocus) {
            scope.launch {
                delay(80)
                runCatching { scrollState.scrollTo(0) }
            }
        }
    }
}

/**
 * 1.0.15（第 5 件）：显式把获焦的行带进视野。
 * 根因：设置页只靠 tv-material Surface 自带的 bringIntoView，页面边缘靠不住——
 * 顶行从顶栏按「下」回来（程序化 requestFocus）和底部更新行按到时，经常不滚，
 * 顶行/更新行就留在视野外面。做法跟 1.0.8 首页最后一排一样：获焦后晚 80ms 再显
 * 式请求一次，等 Surface 自身那一下先落定；80ms 后还落着焦点才滚，免得用户已
 * 经移走了还把页面拽回来。只加滚动，不动 1.0.13 的焦点逻辑（up/down/focusRestore）。
 * 1.0.16：顶行改用 scrollToTopOnFocusModifier（上面那个）；这个只留给底部更新行用。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun bringIntoViewOnFocusModifier(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var hasFocus by remember { mutableStateOf(false) }
    return Modifier
        .bringIntoViewRequester(requester)
        .onFocusChanged { state ->
            hasFocus = state.hasFocus
            if (state.hasFocus) {
                scope.launch {
                    delay(80)
                    if (hasFocus) runCatching { requester.bringIntoView() }
                }
            }
        }
}

@Composable
private fun ToggleRow(label: String, on: Boolean, onToggle: () -> Unit) {
    TvFocusable(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = AppColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(if (on) "开" else "关", color = if (on) AppColors.AccentGreen else AppColors.TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * 半宽开关（1.0.12 两栏压高度）：两个并排摆一行的开关，标签要短；左右键在行里换、
 * 上下键走行。modifier 用来传 weight(1f)，底行再挂 focusProperties 防串栏。
 */
@Composable
private fun HalfToggle(
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    TvFocusable(onClick = onToggle, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = AppColors.TextPrimary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (on) "开" else "关",
                color = if (on) AppColors.AccentGreen else AppColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Per-tier Material icon — small visual cue alongside the displayName in the picker.
 *  Matches iOS's per-tier symbol convention (spec §4) using Material's closest analogues. */
private fun qualityIcon(q: Quality): androidx.compose.ui.graphics.vector.ImageVector = when (q) {
    Quality.K128 -> Icons.Filled.MusicNote
    Quality.K320 -> Icons.Filled.GraphicEq
    Quality.FLAC -> Icons.Filled.HighQuality
    Quality.FLAC24, Quality.HIRES -> Icons.Filled.AutoAwesome
    Quality.ATMOS, Quality.ATMOS_PLUS -> Icons.Filled.SurroundSound
    Quality.MASTER -> Icons.Filled.Diamond
}

@Composable
private fun DeleteScriptConfirmDialog(
    scriptName: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onCancel,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 24.dp, vertical = 22.dp),
        ) {
            Text("删除自定义音源", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(
                "确定要删除「$scriptName」吗？删除后需要重新导入才能使用。",
                color = AppColors.TextSecondary,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TvPill(
                    onClick = onCancel,
                    focusRequester = cancelFocus,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                ) {
                    Text("取消", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                TvPill(
                    onClick = onConfirm,
                    selected = true,
                    accent = AppColors.Danger,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                ) {
                    Text("确定", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
