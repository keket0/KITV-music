package com.kitv.music.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitv.music.ui.components.TvPill
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.tv.material3.Text
import com.kitv.music.ui.components.TopNav
import com.kitv.music.ui.components.rememberOverlayFocusRestore
import com.kitv.music.di.CrashDiagnostics
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.kitv.music.ui.leaderboard.LeaderboardScreen
import com.kitv.music.ui.library.LibraryScreen
import com.kitv.music.ui.player.PlayerScreen
import com.kitv.music.ui.recommend.RecommendScreen
import com.kitv.music.ui.search.SearchScreen
import com.kitv.music.ui.settings.SettingsScreen
import com.kitv.music.ui.songlist.SonglistScreen
import com.kitv.music.ui.theme.AppColors
import com.kitv.music.playback.update.UpdateState

/**
 * 顶栏当前 tab 的焦点入口（歌手页 / 专辑详情 / 歌单详情等浮层里按上回顶栏用）：
 * RootScreen 按当前 section 提供。TopNav 只给“推荐”挂了 FocusRequester，
 * 所以只有 section == 推荐时才有值；其它 section 是 null，调用方退回空间焦点
 * 搜索（跟排行榜那条路一样）。返回 true 表示已请求（调用方把按键吃掉）。
 */
val LocalTopBarFocus = staticCompositionLocalOf<(() -> Boolean)?> { null }

@Composable
fun RootScreen(modifier: Modifier = Modifier) {
    var section by remember { mutableStateOf(NavSection.Recommend) }
    var showPlayer by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    val recommendFocus = remember { FocusRequester() }
    // 2026-11-30（1.0.13）：设置页顶栏往返专用。settingsTabFocus 是顶栏设置 tab
    // 的确定入口（设置页最上面一行按上落在这里）；settingsFocusRestore 记住设置页
    // 最上面一行上次落过焦点的那一项，顶栏按「下」直接送回去（空间搜索从顶栏下来
    // 落点不可靠：从“我的列表”按下来回不到设置页、卡在顶栏）。
    val settingsTabFocus = remember { FocusRequester() }
    val settingsFocusRestore = rememberOverlayFocusRestore()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 回到前台时清掉浮层状态、落回首页（2026-11-26，Yang 问“刚进 app 怎么先显示旧的
    // 页面、然后再显示歌手这页，是不是底层没有清理干净”）。查到的结论：导航 / 浮层
    // 状态只存在内存里（plain remember，没存盘、没有恢复逻辑），真冷启动一定是首页；
    // 歌手页能回来，只可能是按 Home 离开、进程还活着，系统把原任务顶回来——浮层
    // 还在内存里，不是什么没清理干净，是系统本来就会恢复到离开时的页面。
    // 按 Yang 的意思改：进 App 直接是首页，不留上次的浮层。只在“从后台回来”时清，
    // 第一次启动不触发；退出框点确定是杀进程，冷启动本来就是首页。播放不受影响
    // （播放器在 AppContainer 里，不跟着界面走）。
    // 2026-11-26 补：只在 ON_START 清不够——96b7cc5 那版的清理在 052aeef 里确实在
    // （RootScreen 后来没人动过，8d33ff7 只改了 ArtistCatalog），冷启动 / 按 Home
    // 回来 / 最近任务回来这三条路走代码也都盖住了，但 Yang 还是看到旧歌手页。
    // 漏就漏在清理只绑在 ON_START 上：回前台那条路只要某一步没走到 ON_START
    // （观察者注册时机、电视休眠唤醒的生命周期 quirks），旧页面就还留在那。
    // 改成去后台（ON_STOP）那一下就清：回来之前界面已经是首页，不管走哪条路回来，
    // 第一帧就是首页；ON_START 再清一次当兜底。
    val activity = LocalContext.current as? ComponentActivity
    var resetKey by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose {}
        var wentBackground = false
        fun resetToHome() {
            section = NavSection.Recommend
            showPlayer = false
            showExitDialog = false
            resetKey++
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wentBackground = true
                    resetToHome()
                }
                Lifecycle.Event.ON_START -> if (wentBackground) {
                    wentBackground = false
                    resetToHome()
                }
                else -> {}
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    // Subscribe only to the bits the TopNav cares about — without distinctUntilChanged the 1Hz
    // position ticker would recompose the whole root and TopNav once per second.
    data class NavPlaybackBits(val title: String?, val isPlaying: Boolean)
    val navBits by remember {
        appContainer.playbackController.state
            .map { NavPlaybackBits(it.currentTrack?.name, it.isPlaying) }
            .distinctUntilChanged()
    }.collectAsState(initial = NavPlaybackBits(null, false))

    LaunchedEffect(Unit) { runCatching { recommendFocus.requestFocus() } }

    // 诊断记录：记当前在哪个页面（崩溃时写进诊断文件）。
    LaunchedEffect(section, showPlayer, showExitDialog) {
        CrashDiagnostics.currentScreen = when {
            showExitDialog -> "退出确认框"
            showPlayer -> "播放页"
            else -> section.label
        }
    }

    // In-app update: the moment a background download finishes — on ANY tab — hand the APK to
    // the system installer. Lives at the root so it fires regardless of which screen shows.
    // Map to just the downloaded File + distinctUntilChanged so the per-tick Downloading progress
    // updates don't recompose the whole root (same guard as navBits above). Keyed install runs
    // once per file.
    val downloadedApk by remember {
        appContainer.updateManager.state
            .map { (it as? UpdateState.Downloaded)?.file }
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    LaunchedEffect(downloadedApk) {
        downloadedApk?.let { appContainer.updateManager.install(context, it) }
    }

    // Top-level back handler: non-Recommend sections jump back to Recommend; Recommend asks to exit.
    // Inner overlays (PlayerScreen / songlist-detail) register their own BackHandlers which take
    // precedence over this one.
    BackHandler(enabled = !showPlayer && !showExitDialog) {
        if (section != NavSection.Recommend) {
            section = NavSection.Recommend
        } else {
            showExitDialog = true
        }
    }

    Box(modifier = modifier) {
        Column(Modifier.fillMaxSize()) {
            // 顶栏按下：浮层开着时（歌手页等）落到这一页最上面那一行（歌手页第一张专辑卡片），
            // 不是 focusRestorer 记住的最底下那一行（2026-11-26：歌手页往上到顶栏、
            // 再按下来落在热门歌曲列表最底下一行——空间搜索从顶栏下来先挑到满宽的歌单行，
            // focusRestorer 再把它送回上次那行）。没浮层时走原来的空间搜索
            // （首页网格顶行就在顶栏下面，落点本来就是对的）。
            Box(
                Modifier.onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                    appContainer.events.topOverlayEntry?.let { entry ->
                        runCatching { entry.focuser.requestFocus() }
                        if (entry.isFocused()) return@onPreviewKeyEvent true
                        scope.launch { entry.retry?.invoke() }
                        return@onPreviewKeyEvent true
                    }
                    // 设置页按下（1.0.13）：没浮层时，顶栏按「下」回到设置页刚才离开的
                    // 那一行。同步送（tryFocusSync）成了就吃掉；没记过（刚进设置页还
                    // 没在里面落过焦点）或送失败就放行，走原来的空间搜索——宁可落点
                    // 不准，也不吃掉按键卡住。
                    if (section == NavSection.Settings) {
                        val key = settingsFocusRestore.lastFocusedKey
                        if (key != null && settingsFocusRestore.tryFocusSync(key)) return@onPreviewKeyEvent true
                    }
                    false
                },
            ) {
                TopNav(
                    active = section,
                    onSelect = {
                        if (it == section) {
                            // 点的是当前 tab：关掉这页的浮层、回到这页顶部。歌手页开着时
                            // 点推荐/搜索，section 没变、浮层不会自己关，看着就是
                            // “进首页还是显示歌手页”——这是 ON_START 清理之外的另一条漏路。
                            resetKey++
                        } else {
                            section = it
                        }
                    },
                    recommendFocusRequester = recommendFocus,
                    settingsFocusRequester = settingsTabFocus,
                    nowPlayingTitle = navBits.title,
                    nowPlayingIsPlaying = navBits.isPlaying,
                    onOpenPlayer = { showPlayer = true },
                )
            }
            // weight(1f) — NOT fillMaxSize. fillMaxSize on a Column child requests the column's
            // *total* height (ignoring siblings), so the bottom of this Box was being pushed
            // past the screen by ~TopNav height and content there was clipped. weight gives
            // exactly the remaining space after TopNav, which is what we actually want.
            // key(resetKey)：回到前台时整个内容区重建，浮层 / 滚动位置 / 各页内部状态
            // 全部回到初始值，落回首页（上面那个生命周期观察者会把 resetKey 加一）。
            // LocalTopBarFocus 在这里提供：浮层里的按上回顶栏走这个入口（只有推荐 tab
            // 挂了 FocusRequester，见上面 LocalTopBarFocus 的注释）。
            CompositionLocalProvider(
                LocalTopBarFocus provides if (section == NavSection.Recommend) {
                    { runCatching { recommendFocus.requestFocus() }; true }
                } else null,
            ) {
                key(resetKey) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp)) {
                    val openPlayer = { showPlayer = true }
                    when (section) {
                        NavSection.Recommend -> RecommendScreen(onNavigate = { section = it }, onOpenPlayer = openPlayer)
                        NavSection.Search -> SearchScreen(onOpenPlayer = openPlayer)
                        NavSection.Leaderboard -> LeaderboardScreen(onOpenPlayer = openPlayer)
                        NavSection.Songlist -> SonglistScreen(onOpenPlayer = openPlayer)
                        NavSection.Library -> LibraryScreen(onOpenPlayer = openPlayer)
                        NavSection.Settings -> SettingsScreen(focusRestore = settingsFocusRestore, topBarFocusRequester = settingsTabFocus)
                    }
                }
                }
            }
        }

        if (showPlayer) {
            PlayerScreen(
                onClose = { showPlayer = false },
                // 1.0.20：外层恢复 BgDeep 实底。1.0.19 去掉实底后，底下的排行榜页面
                // 透上来了（Yang 2026-11-30 17:08 发照片）。播放页是浮层，底下必须
                // 有实底挡住；透明只做在 CoverBackdrop 的遮罩上（50%），不在这层。
                modifier = Modifier.fillMaxSize().background(AppColors.BgDeep),
            )
        }
        // Broadcast 'player overlay closed' so the underlying TrackList can restore focus
        // on the row that opened it. DisposableEffect runs onDispose when PlayerScreen leaves
        // the composition (showPlayer flipping false), which is exactly the moment we want.
        if (showPlayer) {
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose { appContainer.events.postPlayerClosed() }
            }
        }

        if (showExitDialog) {
            ExitConfirmDialog(
                onDismiss = { showExitDialog = false },
                onBackground = {
                    // 1.0.15 后台播放：只把任务退到后台，不停音乐、不杀进程。播放器在
                    // :playback 独立进程的前台服务里（播的时候有媒体通知 + wake lock），
                    // 继续播；回来时界面按原来规矩回到首页（ON_STOP 清理）。
                    showExitDialog = false
                    (context as? Activity)?.moveTaskToBack(true)
                },
                onExit = {
                    // Cleanly shut down before the process dies, otherwise ExoPlayer keeps
                    // the audio focus / surfaces and we hear playback after Activity.finish.
                    // Snapshot the playback state to disk *before* killing the process so the
                    // next launch can pick up where we left off.
                    runCatching { appContainer.saveSnapshotNow() }
                    runCatching { appContainer.playbackController.stop() }
                    runCatching { appContainer.playbackController.release() }
                    (context as? Activity)?.finishAndRemoveTask()
                    android.os.Process.killProcess(android.os.Process.myPid())
                },
            )
        }
    }
}

@Composable
private fun ExitConfirmDialog(
    onDismiss: () -> Unit,
    onBackground: () -> Unit,
    onExit: () -> Unit,
) {
    // 1.0.15（Yang 2026-11-30）：退出时二选一——“后台播放” / “退出”，不再是取消 / 确定。
    // 初始焦点落在“后台播放”——安全的默认项，误按确认也不会把 App 关了。
    // 按返回键关框 = 取消（Dialog 的 onDismissRequest），什么都不做。
    val backgroundFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { backgroundFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 28.dp, vertical = 24.dp),
        ) {
            Text(
                text = "退出应用",
                color = AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "选“后台播放”，音乐继续播，应用退到后台；选“退出”，音乐停止并关闭应用。",
                color = AppColors.TextSecondary,
                fontSize = 16.sp,
            )
            Spacer(Modifier.height(24.dp))
            // 两个大按钮并排，方向键左右选、确认键定。后台播放是绿（继续播），退出是红（破坏性动作）。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                TvPill(
                    onClick = onBackground,
                    focusRequester = backgroundFocus,
                    selected = true,
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 14.dp),
                ) {
                    Text("后台播放", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                TvPill(
                    onClick = onExit,
                    selected = true,
                    accent = AppColors.Danger,
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 14.dp),
                ) {
                    Text("退出", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
