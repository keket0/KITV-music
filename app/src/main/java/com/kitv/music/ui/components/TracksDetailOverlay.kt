package com.kitv.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.kitv.music.data.model.Track
import com.kitv.music.di.OverlayEntry
import com.kitv.music.ui.LocalTopBarFocus
import com.kitv.music.ui.appContainer
import com.kitv.music.ui.playList
import com.kitv.music.ui.theme.AppColors
import kotlinx.coroutines.delay

/**
 * Generic "songlist / leaderboard / playlist detail" overlay: title + subtitle + TrackList.
 *
 * Used by SonglistScreen (cards in the grid) and RecommendScreen (cards in the discover-page
 * carousels). Both consumers render their picker UI underneath; this overlay paints over it
 * so the picker keeps its scroll/focus state and back-navigation is instantaneous.
 *
 * - Back-key dismisses (via BackHandler).
 * - TrackList grabs initial focus on first composition (initialFocus = true) — the user comes
 *   here to play, focus belongs in the tracklist, not somewhere uncertain.
 * - Tapping a row plays from that index and triggers [onOpenPlayer] so the full-screen player
 *   takes over.
 */
@Composable
fun TracksDetailOverlay(
    title: String,
    tracks: List<Track>,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    subtitle: String? = null,
) {
    // 浮层入口：左边面板按右 / 顶栏按下时进浮层里的顶上内容（曲目单第 0 行）。
    val entryFocuser = remember { FocusRequester() }
    var focusedRow by remember { mutableStateOf(-1) }
    val songListState = rememberLazyListState()
    // 按上回顶栏的入口（RootScreen 提供，当前是推荐 tab 时才有值）：
    // 第四十轮（1.0.10）：“全部播放”按钮删了（Yang 说多余，点一首歌播放页
    // 里就有全部歌曲了），歌单第 0 行按上直接走这个入口回顶栏；歌单 tab 没
    // 有入口时就停在第 0 行吃键，绝不做空间焦点搜索（空间搜索会越过浮层、落
    // 到浮层后面的歌单网格页去，Yang 2026-11-29 报的漏焦点）。
    val topBarFocus = LocalTopBarFocus.current
    DisposableEffect(title) {
        val entry = OverlayEntry(
            key = "tracksDetail",
            focuser = entryFocuser,
            isFocused = { focusedRow == 0 },
            retry = {
                var landed = false
                for (attempt in 0 until 12) {
                    if (focusedRow == 0) { landed = true; break }
                    // 第 0 行可能还没组合好（列表滚下去了）：先把列表滚回顶部再试。
                    runCatching { songListState.scrollToItem(0) }
                    runCatching { entryFocuser.requestFocus() }
                    delay(70)
                    if (focusedRow == 0) { landed = true; break }
                }
                landed
            },
        )
        appContainer.events.registerOverlayEntry(entry)
        onDispose { appContainer.events.unregisterOverlayEntry("tracksDetail") }
    }
    BackHandler { onBack() }
    Column(
        // Own focus group: while the detail list is open, focus restoration stays inside
        // it instead of dropping back to the grid card underneath (which is painted over
        // and invisible — the old behaviour that left focus wandering).
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.BgDeep)
            .padding(top = 8.dp)
            .focusGroup(),
    ) {
        // 第四十轮（1.0.10）：标题行，“全部播放”按钮删了——Yang 说多余，点列表
        // 里一首歌、播放页就已经有全部歌曲了。焦点链：歌单第 0 行按上 → 回顶栏
        // （推荐 tab 才有入口）、没有入口就停在第 0 行吃键。焦点不出详情页。
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                color = AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = AppColors.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(6.dp))
        val nowId = appContainer.playbackController.state.collectAsState().value.currentTrack?.id
        TrackList(
            tracks,
            modifier = Modifier.fillMaxWidth().padding(top = 0.dp),
            nowPlayingId = nowId,
            initialFocus = true,
            trapFocus = true,
            onFocusedIndexChange = { focusedRow = it },
            onExitUp = {
                // 第四十轮（1.0.10）：“全部播放”按钮删了，歌单第 0 行按上直接回
                // 顶栏（推荐 tab 才有入口）；没有入口就什么都不做——TrackList 的
                // trapFocus 会把按键吃掉、停在第 0 行，绝不做空间焦点搜索（歌单
                // tab 没有顶栏入口，moveFocus(Up) 会越过浮层落到后面的歌单网格页）。
                topBarFocus?.invoke()
            },
            listState = songListState,
            entryFocuser = entryFocuser,
        ) { idx ->
            playList(tracks, idx); onOpenPlayer()
        }
    }
}
