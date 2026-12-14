@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.kitv.music.ui.mobile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitv.music.data.model.Quality
import com.kitv.music.data.model.UserScript
import com.kitv.music.data.store.LyricSize
import com.kitv.music.playback.update.UpdateState
import com.kitv.music.ui.appContainer
import com.kitv.music.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 手机设置：音质 / 内置增益 / 直通 / 强制软解 / 歌词 / 歌单备份 / 自定义音源 / 检查更新 / 关于。
 * 开关和电视版同一份 SettingsStore，改一处两边都生效。
 * 自定义音源（1.0.7 新加）：和电视版同一套 ScriptStore.import() 导入逻辑（先解密再加载，
 * 能导加密版 Ki.js），粘贴 URL 自动远程拉取、直接粘贴 JS 代码、上传 .js 文件、扫码导入。
 */
@Composable
fun MobileSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by appContainer.settingsStore.settings.collectAsState()
    val scripts by appContainer.scriptStore.scripts.collectAsState()
    var status by remember { mutableStateOf<String?>(null) }
    // 自定义音源区自己的状态文案，和歌单备份的 status 分开，互不串。
    var sourceInput by remember { mutableStateOf("") }
    var sourceStatus by remember { mutableStateOf<String?>(null) }
    var showScanner by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<UserScript?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(appContainer.libraryStore.exportBackupJson().toByteArray(Charsets.UTF_8))
                    } ?: error("打不开文件")
                }
            }
            status = ok.fold({ "备份已导出" }, { "导出失败：${it.message}" })
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (raw.isNullOrEmpty()) {
                status = "读取备份失败"
            } else {
                val r = appContainer.libraryStore.importBackupJson(raw)
                status = r.fold({ "已恢复 $it 个列表" }, { "恢复失败：${it.message}" })
            }
        }
    }
    // 自定义音源：上传 .js 文件（系统文件选择器，手机上有，电视上不一定有）。
    val scriptFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            sourceStatus = "正在读取文件…"
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (raw.isNullOrEmpty()) {
                sourceStatus = "读取文件失败"
            } else {
                sourceStatus = "正在导入文件…"
                val r = appContainer.scriptStore.import(raw)
                sourceStatus = r.fold({ it.message }, { "导入失败：${it.message}" })
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text("设置", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
            Spacer(Modifier.height(12.dp))

            SettingSection("播放音质") {
                FlowRow {
                    Quality.orderedHighToLow.reversed().forEach { q ->
                        FilterChip(
                            selected = settings.preferredQuality == q,
                            onClick = { scope.launch { appContainer.settingsStore.update { it.copy(preferredQuality = q) } } },
                            label = { Text(q.displayName, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AppColors.BrandPrimary,
                                selectedLabelColor = Color.White,
                            ),
                            modifier = Modifier.padding(end = 8.dp, bottom = 8.dp),
                        )
                    }
                }
                Text("默认最高音质（FLAC 24bit），播不了会自动往下降。", fontSize = 12.sp, color = AppColors.TextMuted)
            }

            SettingSection("音频") {
                // 第四十轮（1.0.10）：增益改成 +3dB 并加开关（Yang 2026-11-30）。
                SwitchRow("内置音量增益（+3dB）", settings.gainEnabled) {
                    scope.launch { appContainer.settingsStore.update { it.copy(gainEnabled = !it.gainEnabled) } }
                }
                SwitchRow("Hi-Res 硬件直通（播放无损闪退时请关闭）", settings.audioOffloadEnabled) {
                    scope.launch { appContainer.settingsStore.update { it.copy(audioOffloadEnabled = !it.audioOffloadEnabled) } }
                }
                SwitchRow("强制软件解码（播放闪退或没声音时请开启）", settings.forceSoftwareDecoding) {
                    scope.launch { appContainer.settingsStore.update { it.copy(forceSoftwareDecoding = !it.forceSoftwareDecoding) } }
                }
                Text("内置增益 +3dB；硬件直通默认关闭，直通开着时增益不生效。", fontSize = 12.sp, color = AppColors.TextMuted)
            }

            SettingSection("歌词") {
                SwitchRow("显示歌词翻译", settings.showLyricTranslation) {
                    scope.launch { appContainer.settingsStore.update { it.copy(showLyricTranslation = !it.showLyricTranslation) } }
                }
                FlowRow {
                    LyricSize.entries.forEach { size ->
                        FilterChip(
                            selected = settings.lyricSize == size,
                            onClick = { scope.launch { appContainer.settingsStore.update { it.copy(lyricSize = size) } } },
                            label = { Text(size.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AppColors.BrandPrimary,
                                selectedLabelColor = Color.White,
                            ),
                            modifier = Modifier.padding(end = 8.dp, bottom = 8.dp),
                        )
                    }
                }
            }

            SettingSection("歌单备份") {
                Row {
                    OutlinedButton(onClick = { exportLauncher.launch("kitv-music-backup.json") }) {
                        Text("备份歌单", fontSize = 14.sp, color = AppColors.BrandPrimary)
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Text("恢复歌单", fontSize = 14.sp, color = AppColors.BrandPrimary)
                    }
                }
                Text("把「我喜欢的」、播放历史和自建歌单导出成一个 JSON 文件；换手机、重装后用「恢复歌单」导回来。", fontSize = 12.sp, color = AppColors.TextMuted)
                status?.let {
                    Text(it, fontSize = 12.sp, color = AppColors.TextSecondary)
                }
            }

            SettingSection("自定义音源") {
                Text(
                    "粘贴 URL 自动远程拉取；直接粘贴脚本则按 JS 代码导入；或上传 .js 文件；也可以扫码导入脚本地址。",
                    fontSize = 12.sp,
                    color = AppColors.TextMuted,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = sourceInput,
                    onValueChange = { sourceInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("URL（http://...）或直接粘贴 JS 代码", color = AppColors.TextMuted) },
                    minLines = 1,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { importSourceInput(scope, sourceInput) { sourceStatus = it } }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AppColors.TextPrimary,
                        unfocusedTextColor = AppColors.TextPrimary,
                        focusedBorderColor = AppColors.BrandPrimary,
                        unfocusedBorderColor = AppColors.Card,
                        cursorColor = AppColors.BrandPrimary,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { importSourceInput(scope, sourceInput) { sourceStatus = it } },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.BrandPrimary),
                ) {
                    Text("导入", fontSize = 15.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                scriptFilePicker.launch(
                                    arrayOf(
                                        "application/javascript",
                                        "text/javascript",
                                        "application/x-javascript",
                                        "text/plain",
                                        "*/*",
                                    ),
                                )
                            }.onFailure { sourceStatus = "未找到可用的文件选择器" }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("上传 .js 文件", fontSize = 14.sp, color = AppColors.BrandPrimary)
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = { showScanner = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("扫码导入", fontSize = 14.sp, color = AppColors.BrandPrimary)
                    }
                }
                sourceStatus?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = AppColors.TextSecondary)
                }
                Spacer(Modifier.height(10.dp))
                if (scripts.isEmpty()) {
                    Text("尚未导入任何脚本", fontSize = 13.sp, color = AppColors.TextMuted)
                } else {
                    Column {
                        scripts.forEach { s ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { scope.launch { appContainer.scriptStore.setEnabled(s.id, !s.enabled) } }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text("v${s.version}  ${s.author}", color = AppColors.TextMuted, fontSize = 12.sp)
                                }
                                Text(
                                    if (s.enabled) "已启用" else "已停用",
                                    color = if (s.enabled) AppColors.BrandPrimary else AppColors.TextMuted,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.width(10.dp))
                                OutlinedButton(onClick = { pendingDelete = s }) {
                                    Text("删除", fontSize = 13.sp, color = AppColors.Danger)
                                }
                            }
                        }
                    }
                    Text("点一行可以启用/停用这个源。", fontSize = 12.sp, color = AppColors.TextMuted)
                }
            }


            SettingSection("缓存") {
                // 缓存清理（Yang 2026-12-08 记下、2026-12-09 一起修）：清封面图、
                // 歌词、播过的歌和 MV 缓存；账号、收藏、歌单、下载的歌、设置一个不动。
                var cacheSize by remember { mutableStateOf<Long?>(null) }
                var cacheResult by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    cacheSize = withContext(Dispatchers.IO) { appContainer.cacheCleaner.computeSize() }
                }
                Text(
                    cacheSize?.let { "当前缓存 " + com.kitv.music.data.store.formatCacheSize(it) + "（封面图、歌词、播过的歌和 MV 缓存）" }
                        ?: "正在计算…",
                    fontSize = 12.sp, color = AppColors.TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            cacheResult = "正在清理…"
                            val cleared = withContext(Dispatchers.IO) { appContainer.cacheCleaner.clearAll() }
                            cacheSize = withContext(Dispatchers.IO) { appContainer.cacheCleaner.computeSize() }
                            cacheResult = "已清理 " + com.kitv.music.data.store.formatCacheSize(cleared)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.BrandPrimary),
                ) {
                    Text("清理缓存", fontSize = 14.sp)
                }
                cacheResult?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = AppColors.TextSecondary)
                }
                Spacer(Modifier.height(8.dp))
                Text("多久清除一次", fontSize = 14.sp, color = AppColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.kitv.music.data.store.CacheAutoClearInterval.entries.forEach { interval ->
                        if (settings.cacheAutoClearInterval == interval) {
                            Button(
                                onClick = {},
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.BrandPrimary),
                            ) { Text(interval.label, fontSize = 13.sp) }
                        } else {
                            OutlinedButton(
                                onClick = { scope.launch { appContainer.settingsStore.update { it.copy(cacheAutoClearInterval = interval) } } },
                            ) { Text(interval.label, fontSize = 13.sp, color = AppColors.BrandPrimary) }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("到了时间打开 App 就自动清一次；清缓存不丢账号、收藏、歌单和设置。", fontSize = 12.sp, color = AppColors.TextMuted)
            }

            SettingSection("检查更新") {
                MobileUpdateSection()
            }

            SettingSection("关于") {
                Text("KITV音乐 v${appContainer.updateManager.currentVersion}", fontSize = 14.sp, color = AppColors.TextPrimary)
                Text("更新地址：github.com/florakiki/KITV-music", fontSize = 12.sp, color = AppColors.TextMuted)
                Text("音源：Ki.js 内置（测试版），正式版不带源、需手动导入。", fontSize = 12.sp, color = AppColors.TextMuted)
            }
            Spacer(Modifier.height(96.dp))
        }

        // 扫码导入：复用手机版现成的 QrScannerScreen（同步页扫码配对用的同一个），
        // 扫到脚本 URL 就按输入框的逻辑导入；扫到别的码会按导入失败显示原因。
        if (showScanner) {
            QrScannerScreen(
                onScanned = { payload ->
                    showScanner = false
                    importSourceInput(scope, payload) { sourceStatus = it }
                },
                onClose = { showScanner = false },
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
        }

        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除自定义音源", color = AppColors.TextPrimary) },
                text = { Text("确定删除「${target.name}」吗？删除后这个源就不能用了。", color = AppColors.TextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        // 走进程级 appScope，离开设置页也不会在卸载 + 删记录 + 落盘之间被打断。
                        pendingDelete = null
                        appContainer.appScope.launch {
                            appContainer.scriptStore.remove(target.id)
                            sourceStatus = "已删除：${target.name}"
                        }
                    }) { Text("删除", color = AppColors.Danger) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("取消", color = AppColors.TextSecondary) }
                },
            )
        }
    }
}

/**
 * 和电视版 SettingsScreen.kt 里的 importInput 同一套逻辑：输入看着像 http(s) URL 就先远程
 * 拉取再导入，否则按 JS 代码直接导入。核心是 ScriptStore.import()（先解密再加载，能导加密版
 * Ki.js），这里只是薄薄一层输入识别；导入按钮、键盘完成键、扫码结果都走这里。
 */
private fun importSourceInput(scope: kotlinx.coroutines.CoroutineScope, input: String, onStatus: (String) -> Unit) {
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

@Composable
private fun SettingSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppColors.BrandPrimary)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = AppColors.TextPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = on,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AppColors.BrandPrimary),
        )
    }
}

@Composable
private fun MobileUpdateSection() {
    val ctx = LocalContext.current
    val mgr = appContainer.updateManager
    val state by mgr.state.collectAsState()

    // 第四十轮（1.0.10）：改手动——进设置页不再自动查，只在用户点下面的按钮时才查。

    Text("当前版本 v${mgr.currentVersion}（${mgr.flavorLabel}）", color = AppColors.TextSecondary, fontSize = 13.sp)
    when (val s = state) {
        is UpdateState.Checking -> Text("正在检查更新…", color = AppColors.TextMuted, fontSize = 13.sp)
        is UpdateState.UpToDate -> Text("已是最新版本", color = AppColors.BrandPrimary, fontSize = 13.sp)
        is UpdateState.Failed -> Text("检查失败：${s.message}", color = AppColors.Danger, fontSize = 12.sp)
        is UpdateState.Available -> {
            Text("发现新版本 v${s.release.versionName}", color = AppColors.BrandPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (s.release.notes.isNotBlank()) Text(s.release.notes, color = AppColors.TextMuted, fontSize = 12.sp)
        }
        is UpdateState.Downloaded -> {
            Text("下载完成", color = AppColors.BrandPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        else -> {}
    }
    Spacer(Modifier.height(8.dp))
    val actionLabel = when (val s = state) {
        is UpdateState.Checking -> "检查中…"
        is UpdateState.UpToDate -> "重新检查"
        is UpdateState.Failed -> "重试"
        is UpdateState.Available -> "下载并安装"
        is UpdateState.Downloading -> "正在下载 ${(s.progress * 100).toInt()}%…"
        is UpdateState.Downloaded -> "立即安装"
        is UpdateState.Idle -> "检查更新"
    }
    Button(
        onClick = {
            when (val s = state) {
                is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed ->
                    appContainer.appScope.launch { mgr.check() }
                is UpdateState.Available ->
                    appContainer.appScope.launch { mgr.download(s.release) }
                is UpdateState.Downloaded ->
                    mgr.install(ctx, s.file)
                else -> {}
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = AppColors.BrandPrimary),
    ) {
        Text(actionLabel, fontSize = 14.sp)
    }
}
