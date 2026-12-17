package com.kitv.music.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.kitv.music.data.model.Quality
import com.kitv.music.data.model.Track
import com.kitv.music.playback.LyricParser
import com.kitv.music.playback.RepeatMode
import com.kitv.music.ui.appContainer
import com.kitv.music.ui.components.Artwork
import com.kitv.music.ui.components.TvFocusable
import com.kitv.music.ui.components.TvPill
import com.kitv.music.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.kitv.music.R

// 1.0.15：播放页改深色（按 player-live.jpg）。AppColors 是浅色主题，只给播放页另设
// 一套深色字色，别的界面不动。歌词当前行用亮绿（BrandPrimary），深底上才看得清。
private val PlayerBg = Color(0xFF101210)
private val PlayerText = Color(0xFFF2F5F2)
private val PlayerTextSecondary = Color(0xFFB9C0BB)
private val PlayerTextMuted = Color(0xFF8F978F)
private val PlayerLyricActive = AppColors.BrandPrimary
private val PlayerTrack = Color.White.copy(alpha = 0.22f)

/** 播放页配色：只有深色这一套（咖啡屋黑胶机）。白底海报 / 方封面已删
 *  （Yang 2026-12-04：其它两个清除掉，只用咖啡屋这个），浅色那套也一起删了。 */
private class PlayerColors(
  val bg: Color,
  val text: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val lyricActive: Color,
  val track: Color,
  val trackFocused: Color,
  val pillBg: Color,
  val pillContent: Color,
  // 填充态（播放键）：琥珀底 + 深色字（1.0.21 琥珀金，跟波形线一个色）。
  val filledPillBg: Color,
  val filledPillContent: Color,
  // 底部栏强调色：琥珀金（1.0.21，Yang 定：进度条填充、SQ 角标、随机/收藏激活态、
  // 获焦/按中底色都跟波形线一个色）。
  val accent: Color,
)

private val DarkPlayerColors = PlayerColors(
  bg = PlayerBg,
  text = PlayerText,
  textSecondary = PlayerTextSecondary,
  textMuted = PlayerTextMuted,
  lyricActive = PlayerLyricActive,
  track = PlayerTrack,
  trackFocused = Color.White.copy(alpha = 0.45f),
  pillBg = Color.White.copy(alpha = 0.12f),
  // 1.0.21-fix (Yang 2026-12-04): bottom-bar buttons amber gold, same as the waveform.
  // Play button green fill -> amber fill (dark icon stays, reads fine on amber).
  // Focus/pressed states untouched.
  pillContent = AppColors.WaveformAmber,
  filledPillBg = AppColors.WaveformAmber,
  filledPillContent = Color(0xFF101210),
  accent = AppColors.WaveformAmber,
)

@Composable
fun PlayerScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
  val controller = appContainer.playbackController
  val state by controller.state.collectAsState()
  val lyrics by controller.lyrics.collectAsState()
  // 远程播放器（:playback 进程里）：连上才有，死了/重建时是 null，PlayerView 跟着换。
  val remotePlayer by controller.playerFlow.collectAsState()
  val love by appContainer.libraryStore.love.collectAsState()
  val settings by appContainer.settingsStore.settings.collectAsState()
  val lyricSize = settings.lyricSize
  val scope = rememberCoroutineScope()
  val context = androidx.compose.ui.platform.LocalContext.current
  var showMvQueue by remember { mutableStateOf(false) }
  val playFocus = remember { FocusRequester() }
  val progressFocus = remember { FocusRequester() }

  val track = state.currentTrack

  var showEqDialog by remember { mutableStateOf(false) }
  var showPicker by remember { mutableStateOf(false) }
  var showQualityDialog by remember { mutableStateOf(false) }
  var mvLoading by remember { mutableStateOf(false) }
  val qualityFocus = remember { FocusRequester() }
  // 进度条和控制栏共用同一份拉进度状态：焦点在按钮上长按左/右时，进度条预览跟着走。
  val scrub = remember { ScrubState() }

  // 核心自适应算法：获取屏幕物理总高度（DP），彻底摆脱内部组件相互挤压的局限
  val configuration = androidx.compose.ui.platform.LocalConfiguration.current
  val screenHeight = configuration.screenHeightDp.dp
  // 写实黑胶机（1.0.21 测试版，Yang 批的咖啡屋设计）：唱机改小一圈，边长锚定为全屏
  // 高度的 58%，放右边；左边是歌名、歌手、歌词。黑胶直径、纹路圈数（36 圈）、
  // 转速（45 秒一圈）沿用现有的，不动。
  val turntableSize = screenHeight * 0.58f

  val wantsFocus = !state.isMv && !showMvQueue && !showEqDialog && !showPicker && !showQualityDialog
  LaunchedEffect(wantsFocus) {
    if (wantsFocus) tryRequestFocus(playFocus)
  }

  // 播放控件自动隐藏（1.0.19 恢复，1.0.17 原样）：空闲 5 秒隐藏进度条 + 控制栏。
  // 1.0.18 把这套逻辑删了、底部一直显示藏不掉，Yang 问为什么不能隐藏。恢复回来：
  // 开关开着就自动藏（设置 → 显示 → 控件自动隐藏），关了就不藏。隐藏后 Compose 内
  // 没有焦点，按键只会落到 Activity，所以在 Activity.dispatchKeyEvent 层拦截：
  // 方向键 / 确认键只负责唤出控件（吞掉该次按键，避免确认键误触暂停）；返回、菜单、
  // 媒体键照常放行。
  var controlsVisible by remember { mutableStateOf(true) }
  // 手动隐藏（遥控器在控制栏上按一下方向键下）：和 5 秒自动隐藏分开记，免得自动隐藏逻辑一启动
  // 就把手动隐藏顶掉（autoHide 关着时旧逻辑会无条件把 controlsVisible 顶回 true）。
  var manualHidden by remember { mutableStateOf(false) }
  var idleTick by remember { mutableStateOf(0) }
  val autoHideActive = settings.autoHidePlayerControls && wantsFocus
  LaunchedEffect(autoHideActive, controlsVisible, idleTick) {
    if (!autoHideActive) {
      if (!manualHidden) controlsVisible = true
      return@LaunchedEffect
    }
    if (controlsVisible) {
      delay(AUTO_HIDE_MS)
      controlsVisible = false
    }
  }
  androidx.compose.runtime.DisposableEffect(autoHideActive || manualHidden) {
    val events = appContainer.events
    // 唤出控件那一次按键的后续（长按重复 + 抬起）也吞掉，否则抬起时焦点已在播放键上会触发暂停。
    var wakeKey: Int? = null
    val interceptor: (android.view.KeyEvent) -> Boolean = interceptor@{ e ->
      idleTick++
      if (e.keyCode == wakeKey) {
        if (e.action == android.view.KeyEvent.ACTION_UP) wakeKey = null
        return@interceptor true
      }
      if (controlsVisible || e.keyCode !in WAKE_KEYS) return@interceptor false
      if (e.action == android.view.KeyEvent.ACTION_DOWN) {
        wakeKey = e.keyCode
        controlsVisible = true
        manualHidden = false
        scope.launch { tryRequestFocus(playFocus) }
      }
      true
    }
    // 手动隐藏后也要装拦截器，否则方向键/确认键唤不回来（旧逻辑只在自动隐藏开着时装）。
    if (autoHideActive || manualHidden) events.keyInterceptor = interceptor
    onDispose { if (events.keyInterceptor === interceptor) events.keyInterceptor = null }
  }

  BackHandler(enabled = true) {
    when {
      showMvQueue -> showMvQueue = false
      state.isMv -> controller.exitMv()
      else -> onClose()
    }
  }

  LaunchedEffect(Unit) {
    appContainer.events.menuKey.collect { showMvQueue = !showMvQueue }
  }

  if (state.isMv) {
    Box(modifier = modifier.fillMaxSize().background(AppColors.BgDeep)) {
      AndroidView(
        factory = { ctx ->
          // 播放器在 :playback 进程，PlayerView 绑的是远程 MediaController。
          // 默认 SurfaceView 在这台电视上走硬件 overlay，截屏全黑且首帧遮罩
          // 可能不撤；layout 里 surface_type=texture_view 让画面进正常合成层，
          // 遮罩透明兜底（Media3 1.10 没有代码设 surface_type 的公开方法）。
          android.view.LayoutInflater.from(ctx)
            .inflate(R.layout.player_view_texture, null, false) as PlayerView
        },
        update = { view -> view.player = remotePlayer },
        modifier = Modifier.fillMaxSize(),
      )
      MvQueueDrawer(
        visible = showMvQueue,
        queue = state.queue,
        currentIndex = state.index,
        onSelect = { idx ->
          showMvQueue = false
          controller.playAt(idx)
        },
        modifier = Modifier.align(Alignment.CenterEnd),
      )
    }
    return
  }

  // 播放页只有咖啡屋黑胶机一个样式（Yang 2026-12-04：其它两个清除掉，只用咖啡屋这个）。
  val colors = DarkPlayerColors

  // 播放页根背景：全屏咖啡屋场景，不透明，底下的排行榜页面透不上来。
  Box(modifier = modifier.fillMaxSize()) {
    // 播放页背景：全屏咖啡屋场景（res/drawable/player_cafe_bg.webp，1920x1080 居中裁切，
    // 不拉伸），整屏铺满。左侧歌名/歌手/歌词、右侧小一圈唱机、底部进度条+控制栏照常。
    Image(
      painter = painterResource(R.drawable.player_cafe_bg),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.Crop,
    )
    // 左侧文字区轻微暗角 + 底部控制区轻微压暗：底图左半边是木架杂物、偏亮偏杂，
    // 白字直接压上去可读性差；暗角只压左侧和底部，右边唱机区和中间的景深不动。
    // 底部栏本身一动不动：仍是 1.0.20 那套控件自动隐藏（空闲 5 秒藏进度条+控制栏、
    // 只剩 40dp 波形线，方向键/确认键唤回，设置开关管用），这里只压暗背景，
    // 不碰隐藏逻辑。
    Box(
      modifier = Modifier.fillMaxSize().background(
        Brush.horizontalGradient(
          0f to Color.Black.copy(alpha = 0.45f),
          0.55f to Color.Black.copy(alpha = 0.12f),
          1f to Color.Transparent,
        ),
      ),
    )
    Box(
      modifier = Modifier.fillMaxSize().background(
        Brush.verticalGradient(
          0.72f to Color.Transparent,
          1f to Color.Black.copy(alpha = 0.35f),
        ),
      ),
    )

    if (track == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("暂无播放", color = colors.textSecondary)
      }
      return@Box
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
      // 主展示内容区 Row
      Row(modifier = Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
        // 左侧歌词自适应收缩区：吃掉除去右侧唱片尺寸后剩下的全部横向空间
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
          Text(
            track.name,
            color = colors.text,
            // 歌名放大，跟咖啡屋设计稿里左上大标题一致。
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            track.singer,
            color = colors.textSecondary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          // 播放状态行（1.0.15，Yang 2026-11-30 更正）：整行都不显示——黄色的换线
          // 信息（正在获取播放地址… / 正在换源…）和红色的播失败错误都不画出来，看着烦。
          // state.error / state.warning 还在 state 里留着（诊断 / 别的界面还用），
          // 播失败的兜底还在 PlaybackController 里（换源 / 跳下一首照常跑），只是
          // 播放页歌名下面这行字整个不渲染。

          Spacer(Modifier.height(18.dp))
          LyricPane(
            lyrics,
            state.positionMs,
            lyricSize = lyricSize,
            showTranslation = settings.showLyricTranslation,
            colors = colors,
            // 歌词左对齐，跟咖啡屋设计稿里左排的歌词行一致。
            alignLeft = true,
            modifier = Modifier.fillMaxWidth().weight(1f),
          )
        }

        Spacer(Modifier.width(36.dp))

        // 右侧占位：真唱机在根 Box 里绝对定位（见下面），这里只留一个同尺寸占位，
        // 保证左边歌词列宽度不变。
        Box(
          modifier = Modifier.size(turntableSize),
          contentAlignment = Alignment.Center,
        ) {
          Spacer(Modifier.fillMaxSize())
        }
      }

      Spacer(Modifier.height(10.dp))
      val audioLevel by controller.audioLevel.collectAsState()
      com.kitv.music.ui.components.Waveform(
        isPlaying = state.isPlaying,
        level = audioLevel,
        // 1.0.21（Yang 定）：波形线琥珀金，跟咖啡屋暖灯、木桌一个色；底部栏其它部分
        // （进度条、控制键、时间）颜色不动，隐藏行为（5 秒藏、按一下唤回）也不动。
        color = AppColors.WaveformAmber,
        modifier = Modifier.fillMaxWidth().height(40.dp),
      )
      // 底部（1.0.19 恢复自动隐藏）：进度条 + 控制栏包在 AnimatedVisibility 里，空闲 5 秒
      // 整栏藏掉（只剩上面那条 40dp 波形线，一直显示），按一下方向键/确认键唤回完整一排。
      // 高度跟 1.0.17 一模一样（Waveform 40dp、Spacer 6/14dp、进度条、控制栏，各处
      // 尺寸都没动过；1.0.18 看着高了很多，只是因为整栏不再藏了）。
      AnimatedVisibility(visible = controlsVisible) {
        Column {
          Spacer(Modifier.height(6.dp))
          ProgressBar(
            state.positionMs,
            state.durationMs,
            onSeek = { controller.seekTo(it) },
            scrub = scrub,
            focusRequester = progressFocus,
            downFocusRequester = playFocus,
            colors = colors,
          )
          Spacer(Modifier.height(14.dp))
          val audioSpec by controller.audioSpec.collectAsState()
          TransportBar(
            state = state,
            love = love,
            audioSpec = audioSpec,
            onTogglePlay = { controller.togglePlay() },
            onPrev = { controller.prev() },
            onNext = { controller.next() },
            onCycleRepeat = {
              val mode = state.repeatMode
              val shuffle = state.shuffle
              when {
                mode == RepeatMode.ALL && !shuffle -> {
                  controller.setRepeatMode(RepeatMode.ONE)
                }
                mode == RepeatMode.ONE && !shuffle -> {
                  controller.setRepeatMode(RepeatMode.ALL)
                  if (!state.shuffle) controller.toggleShuffle()
                }
                else -> {
                  controller.setRepeatMode(RepeatMode.ALL)
                  if (state.shuffle) controller.toggleShuffle()
                }
              }
            },
            onToggleFav = { showPicker = true },
            onMv = {
              // 跨源找 MV 要几秒，防连点重复查；提示用长一点的，免得还没查完就消失看着像没反应。
              if (!mvLoading) {
                mvLoading = true
                android.widget.Toast.makeText(context, "正在获取 MV…", android.widget.Toast.LENGTH_LONG).show()
                scope.launch {
                  try {
                    val info = runCatching { appContainer.mvResolver.getMvUrl(track) }.getOrNull()
                    val url = info?.bestUrl()
                    if (url != null) {
                      controller.playMvUrl(url)
                    } else {
                      android.widget.Toast.makeText(context, "暂无可用 MV", android.widget.Toast.LENGTH_SHORT).show()
                    }
                  } finally {
                    mvLoading = false
                  }
                }
              }
            },
            onShowQueue = { showMvQueue = true },
            onTuneClick = { showEqDialog = true },
            onQualityClick = { showQualityDialog = true },
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onSeek = { controller.seekTo(it) },
            scrub = scrub,
            scrubEnabled = !showMvQueue && !showEqDialog && !showPicker && !showQualityDialog,
            qualityFocusRequester = qualityFocus,
            // 控制栏上按一下方向键下：隐藏整栏，再按任意方向键/确认键唤回。
            onHideControls = { controlsVisible = false; manualHidden = true },
            playFocusRequester = playFocus,
            progressFocusRequester = progressFocus,
            colors = colors,
          )
        }
      }
    }

    // 唱机锚定（Yang 2026-12-04：黑胶机固定、不跟底栏浮动）。
    // Row 是 weight(1f)，控制栏显隐会改变 Row 的高度、唱机以前跟着上下挪；
    // 现在唱机绝对定位在根 Box 里：右缘对齐内容区右缘（48dp），上缘按屏幕高度
    // 0.211 处锚定，底座正好落在咖啡屋底图的木桌桌面上（~750px/1080），控制栏
    // 显隐都不动它。
    Box(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .offset(x = -48.dp, y = screenHeight * 0.211f)
        .size(turntableSize),
    ) {
      Turntable(
        picURL = track.picURL,
        isPlaying = state.isPlaying,
        modifier = Modifier.fillMaxSize(),
      )
    }

    MvQueueDrawer(
      visible = showMvQueue,
      queue = state.queue,
      currentIndex = state.index,
      onSelect = { idx -> controller.playAt(idx) },
      modifier = Modifier.align(Alignment.CenterEnd),
    )

    if (showEqDialog) {
      EqualizerDialog(onDismiss = { showEqDialog = false })
    }
    if (showPicker) {
      com.kitv.music.ui.components.PlaylistPickerDialog(
        track = track,
        onDismiss = { showPicker = false },
        showDownloadButton = true,
      )
    }
    if (showQualityDialog) {
      QualityDialog(
        selected = settings.preferredQuality,
        onSelect = { q ->
          showQualityDialog = false
          scope.launch {
            appContainer.settingsStore.update { it.copy(preferredQuality = q) }
            // 立刻按新音质重取当前歌（恢复进度和播放/暂停状态），角标随实际音质更新。
            controller.applyQuality(q)
            tryRequestFocus(qualityFocus)
          }
        },
        onDismiss = {
          showQualityDialog = false
          scope.launch { tryRequestFocus(qualityFocus) }
        },
      )
    }
  }
}

// ============== 下方其余交互逻辑组件保持完全不变 =================================================================

@Composable
private fun EqualizerDialog(onDismiss: () -> Unit) {
  val eq = appContainer.equalizerManager
  val presets = remember { eq.presets }
  var selected by remember { mutableStateOf(eq.currentPresetIndex) }
  val activeRowFocus = remember { FocusRequester() }
  LaunchedEffect(Unit) {
    tryRequestFocus(activeRowFocus)
  }

  androidx.compose.ui.window.Dialog(
    onDismissRequest = onDismiss,
    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Column(
      modifier = Modifier
        .width(360.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(AppColors.BgPanel)
        .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
      Text("均衡器", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
      Spacer(Modifier.height(4.dp))
      Text(
        if (presets.isEmpty()) "本机不支持系统均衡器" else "选择一个预设，立即生效",
        color = AppColors.TextSecondary,
        fontSize = 12.sp,
      )
      Spacer(Modifier.height(14.dp))
      if (presets.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          presets.forEachIndexed { idx, label ->
            val active = idx == selected
            val rowModifier = Modifier
              .fillMaxWidth()
              .let { if (active) it.focusRequester(activeRowFocus) else it }
            TvFocusable(
              onClick = {
                selected = idx
                eq.applyPreset(idx)
              },
              modifier = rowModifier,
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  label,
                  color = if (active) AppColors.AccentGreen else AppColors.TextPrimary,
                  fontSize = 14.sp,
                  fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                  modifier = Modifier.weight(1f),
                )
                if (active) {
                  Text("✓", color = AppColors.AccentGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QualityDialog(
  selected: Quality,
  onSelect: (Quality) -> Unit,
  onDismiss: () -> Unit,
) {
  val activeRowFocus = remember { FocusRequester() }
  LaunchedEffect(Unit) { tryRequestFocus(activeRowFocus) }
  androidx.compose.ui.window.Dialog(
    onDismissRequest = onDismiss,
    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Column(
      modifier = Modifier
        .width(360.dp)
        .clip(RoundedCornerShape(16.dp))
        .background(AppColors.BgPanel)
        .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
      Text("播放音质", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
      Spacer(Modifier.height(4.dp))
      Text("选择后立即生效，当前歌曲按新音质继续播放", color = AppColors.TextSecondary, fontSize = 12.sp)
      Spacer(Modifier.height(14.dp))
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 与设置页同一套选项、同一顺序（低到高）。
        Quality.orderedHighToLow.reversed().forEach { q ->
          val active = q == selected
          val rowModifier = Modifier
            .fillMaxWidth()
            .let { if (active) it.focusRequester(activeRowFocus) else it }
          TvFocusable(onClick = { onSelect(q) }, modifier = rowModifier) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                q.displayName,
                color = if (active) AppColors.AccentGreen else AppColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f),
              )
              if (active) {
                Text("✓", color = AppColors.AccentGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TransportBar(
  state: com.kitv.music.playback.PlaybackState,
  love: com.kitv.music.data.model.Playlist,
  audioSpec: com.kitv.music.playback.AudioSpec?,
  onTogglePlay: () -> Unit,
  onPrev: () -> Unit,
  onNext: () -> Unit,
  onCycleRepeat: () -> Unit,
  onToggleFav: () -> Unit,
  onMv: () -> Unit,
  onShowQueue: () -> Unit,
  onTuneClick: () -> Unit,
  onQualityClick: () -> Unit,
  positionMs: Long,
  durationMs: Long,
  onSeek: (Long) -> Unit,
  scrub: ScrubState,
  scrubEnabled: Boolean,
  // 遥控器在控制栏上按一下方向键下，隐藏整栏（进度条 + 控制键），再按任意方向键/确认键唤回。
  onHideControls: () -> Unit = {},
  playFocusRequester: FocusRequester? = null,
  progressFocusRequester: FocusRequester? = null,
  qualityFocusRequester: FocusRequester? = null,
  colors: PlayerColors = DarkPlayerColors,
) {
  val track = state.currentTrack
  val faved = track?.let { t -> love.tracks.any { it.id == t.id } } ?: false
  val tuneFocus = remember { FocusRequester() }
  val qualityFocus = qualityFocusRequester ?: remember { FocusRequester() }
  val repeatFocus = remember { FocusRequester() }
  val prevFocus = remember { FocusRequester() }
  val playFocus = playFocusRequester ?: remember { FocusRequester() }
  val nextFocus = remember { FocusRequester() }
  val faveFocus = remember { FocusRequester() }
  val mvFocus = remember { FocusRequester() }
  val queueFocus = remember { FocusRequester() }
  // 播放页盖在主界面上，主界面的控件仍在下面参与焦点查找。交给系统按位置找的话，会找到被盖住的
  // 控件（比如推荐页迷你播放条的上一曲，#24），所以控制栏每个方向都写死。
  // 音质标签只在成功播放过后才有（第一首就失败时没有），两侧的跳转按有无标签切换。
  val hasQuality = state.quality != null
  val focusManager = LocalFocusManager.current
  // 控制栏长按左/右拉进度：先记下按下方向和时间，短按松开时照常移焦点；
  // 按住出现重复事件且超过阈值后转入拉进度（复用进度条同一份 ScrubState）。
  var pendingScrubDir by remember { mutableStateOf(0) }
  var pendingScrubAt by remember { mutableStateOf(0L) }
  val latestPositionMs by rememberUpdatedState(positionMs)
  // 有些遥控器长按不发重复事件：按下超过阈值还没松开，定时转入拉进度。
  LaunchedEffect(pendingScrubDir, pendingScrubAt, scrubEnabled) {
    val dir = pendingScrubDir
    if (dir != 0 && scrubEnabled && durationMs > 0) {
      delay(SCRUB_LONG_PRESS_MS)
      if (pendingScrubDir == dir && scrub.dir == 0) {
        scrub.begin(dir, latestPositionMs, pendingScrubAt)
        pendingScrubDir = 0
      }
    }
  }

  // 向下拦住（控制栏在最底部），向上统一回进度条。
  // 在控制栏上按一下方向键下：隐藏整栏（进度条 + 控制键），再按任意方向键/确认键唤回。
  Box(
    modifier = Modifier.fillMaxWidth().focusProperties {
      down = FocusRequester.Cancel
      if (progressFocusRequester != null) up = progressFocusRequester
    }.onPreviewKeyEvent { e ->
      if (e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown) {
        onHideControls()
        return@onPreviewKeyEvent true
      }
      val dir = when (e.key) {
        Key.DirectionLeft -> -1
        Key.DirectionRight -> 1
        else -> return@onPreviewKeyEvent false
      }
      // 队列抽屉 / EQ / 收藏 / 音质弹窗打开时不抢左/右键；已经在拉的先落点。
      if (!scrubEnabled || durationMs <= 0) {
        if (e.type == KeyEventType.KeyUp && scrub.dir != 0) {
          scrub.commit(durationMs, onSeek)
          pendingScrubDir = 0
          return@onPreviewKeyEvent true
        }
        return@onPreviewKeyEvent false
      }
      val now = android.os.SystemClock.uptimeMillis()
      when (e.type) {
        KeyEventType.KeyDown -> {
          when {
            scrub.dir != 0 -> {
              scrub.lastKeyAt = now
              scrub.dir = dir
            }
            e.nativeKeyEvent.repeatCount == 0 -> {
              pendingScrubDir = dir
              pendingScrubAt = now
            }
            pendingScrubDir == dir && now - pendingScrubAt >= SCRUB_LONG_PRESS_MS -> {
              scrub.begin(dir, positionMs, pendingScrubAt)
              pendingScrubDir = 0
            }
          }
          // 左/右键在控制栏全吞：短按松开时手动移焦点，长按转拉进度，
          // 避免系统焦点先一路跑到最左/最右。
          true
        }
        KeyEventType.KeyUp -> {
          when {
            scrub.dir != 0 -> {
              scrub.commit(durationMs, onSeek)
              pendingScrubDir = 0
              true
            }
            pendingScrubDir == dir && now - pendingScrubAt >= SCRUB_LONG_PRESS_MS -> {
              // 长按没等到重复事件/定时触发就松开了：按住时长直接算落点。
              val heldSec = (now - pendingScrubAt) / 1000f
              val distance = SCRUB_BASE_PER_SEC * heldSec +
                0.5f * SCRUB_ACCEL_PER_SEC2 * heldSec * heldSec
              scrub.begin(dir, positionMs, pendingScrubAt)
              scrub.previewMs = (positionMs + dir * distance.toLong())
                .coerceIn(0L, durationMs)
              scrub.commit(durationMs, onSeek)
              pendingScrubDir = 0
              true
            }
            pendingScrubDir == dir -> {
              pendingScrubDir = 0
              focusManager.moveFocus(
                if (dir < 0) FocusDirection.Left else FocusDirection.Right,
              )
              true
            }
            else -> false
          }
        }
        else -> false
      }
    },
  ) {
    Row(
      modifier = Modifier.align(Alignment.CenterStart),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      IconPill(
        Icons.Filled.Tune,
        onClick = onTuneClick,
        focusRequester = tuneFocus,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = FocusRequester.Cancel
          right = if (hasQuality) qualityFocus else repeatFocus
        },
      )
      val displayed = com.kitv.music.playback.displayQuality(state.quality, audioSpec)
      displayed?.let { q ->
        TvPill(
          onClick = onQualityClick,
          selected = true,
          accent = colors.accent,
          focusRequester = qualityFocus,
          modifier = Modifier.focusProperties {
            left = tuneFocus
            right = repeatFocus
          },
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
          Text(q.badgeLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        audioSpec?.let { spec ->
          Text(
            spec.displayText,
            color = colors.textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
    Row(
      modifier = Modifier.align(Alignment.Center),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      val repeatIcon = when {
        state.shuffle -> Icons.Filled.Shuffle
        state.repeatMode == RepeatMode.ONE -> Icons.Filled.RepeatOne
        else -> Icons.Filled.Repeat
      }
      IconPill(
        repeatIcon,
        active = true,
        focusRequester = repeatFocus,
        onClick = onCycleRepeat,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = if (hasQuality) qualityFocus else tuneFocus
          right = prevFocus
        },
      )
      IconPill(
        Icons.Filled.SkipPrevious,
        focusRequester = prevFocus,
        onClick = onPrev,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = repeatFocus
          right = playFocus
        },
      )
      IconPill(
        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        large = true,
        focusRequester = playFocus,
        filled = true,
        onClick = onTogglePlay,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = prevFocus
          right = nextFocus
        },
      )
      IconPill(
        Icons.Filled.SkipNext,
        focusRequester = nextFocus,
        onClick = onNext,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = playFocus
          right = faveFocus
        },
      )
      IconPill(
        if (faved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        active = faved,
        focusRequester = faveFocus,
        onClick = onToggleFav,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = nextFocus
          right = mvFocus
        },
      )
    }
    Row(
      modifier = Modifier.align(Alignment.CenterEnd),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      TvPill(
        onClick = onMv,
        containerColor = colors.pillBg,
        contentColor = colors.pillContent,
        accent = colors.accent,
        focusRequester = mvFocus,
        modifier = Modifier.focusProperties {
          left = faveFocus
          right = queueFocus
        },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
      ) {
        Text("MV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
      }
      IconPill(
        Icons.AutoMirrored.Filled.QueueMusic,
        focusRequester = queueFocus,
        onClick = onShowQueue,
        colors = colors,
        modifier = Modifier.focusProperties {
          left = mvFocus
          right = FocusRequester.Cancel
        },
      )
    }
  }
}

private const val AUTO_HIDE_MS = 5_000L
/** 控件隐藏时用来唤出控件的键：方向键 + 确认键。 */
private val WAKE_KEYS = setOf(
  android.view.KeyEvent.KEYCODE_DPAD_UP,
  android.view.KeyEvent.KEYCODE_DPAD_DOWN,
  android.view.KeyEvent.KEYCODE_DPAD_LEFT,
  android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
  android.view.KeyEvent.KEYCODE_DPAD_CENTER,
  android.view.KeyEvent.KEYCODE_ENTER,
  android.view.KeyEvent.KEYCODE_NUMPAD_ENTER,
)
private const val SCRUB_TAP_MS = 220L
private const val SCRUB_TAP_STEP_MS = 5_000L
private const val SCRUB_BASE_PER_SEC = 6_000f
private const val SCRUB_MAX_PER_SEC = 60_000f
private const val SCRUB_ACCEL_PER_SEC2 = 40_000f
private const val SCRUB_RELEASE_TIMEOUT_MS = 1_000L
/** 控制栏长按左/右超过这个时长转入拉进度；短于它松开就是移焦点。 */
private const val SCRUB_LONG_PRESS_MS = 250L

/**
 * 拉进度状态，进度条获焦和控制栏长按共用一份。
 * 短按（进度条上）5 秒一步；长按预览加速移动，松开才真正 seek。
 */
private class ScrubState {
  var dir by mutableStateOf(0)
  var previewMs by mutableStateOf(0L)
  var startPos by mutableStateOf(0L)
  var startAt by mutableStateOf(0L)
  var lastKeyAt by mutableStateOf(0L)

  fun begin(dir: Int, positionMs: Long, startedAt: Long = android.os.SystemClock.uptimeMillis()) {
    startPos = positionMs
    previewMs = positionMs
    startAt = startedAt
    lastKeyAt = android.os.SystemClock.uptimeMillis()
    this.dir = dir
  }

  fun commit(durationMs: Long, onSeek: (Long) -> Unit) {
    if (dir == 0) return
    val held = android.os.SystemClock.uptimeMillis() - startAt
    val target = if (held <= SCRUB_TAP_MS) {
      (startPos + dir * SCRUB_TAP_STEP_MS).coerceIn(0L, durationMs)
    } else {
      previewMs.coerceIn(0L, durationMs)
    }
    onSeek(target)
    dir = 0
  }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun ProgressBar(
  positionMs: Long,
  durationMs: Long,
  onSeek: (Long) -> Unit,
  scrub: ScrubState,
  focusRequester: FocusRequester,
  downFocusRequester: FocusRequester,
  colors: PlayerColors = DarkPlayerColors,
) {
  var focused by remember { mutableStateOf(false) }

  fun commit() = scrub.commit(durationMs, onSeek)

  LaunchedEffect(scrub.dir) {
    if (scrub.dir == 0) return@LaunchedEffect
    var lastT = android.os.SystemClock.uptimeMillis()
    while (scrub.dir != 0) {
      withFrameNanos { }
      val now = android.os.SystemClock.uptimeMillis()
      val dt = (now - lastT).coerceAtLeast(0L)
      lastT = now
      val heldSec = (now - scrub.startAt) / 1000f
      val speed = (SCRUB_BASE_PER_SEC + SCRUB_ACCEL_PER_SEC2 * heldSec).coerceAtMost(SCRUB_MAX_PER_SEC)
      scrub.previewMs = (scrub.previewMs + scrub.dir * speed * (dt / 1000f)).toLong().coerceIn(0L, durationMs)
      if (now - scrub.lastKeyAt > SCRUB_RELEASE_TIMEOUT_MS) commit()
    }
  }

  val shownMs = if (scrub.dir != 0) scrub.previewMs else positionMs
  // 控制栏长按拉进度时进度条也变粗、时间变绿，看得出正在拉。
  val highlighted = focused || scrub.dir != 0
  val fraction = if (durationMs > 0) (shownMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
  Column(
    modifier = Modifier
      .fillMaxWidth()
      // 播放页是盖在主界面上的浮层，进度条上方没有可聚焦控件；不拦住的话再按上键焦点会
      // 穿到被盖住的顶部导航，之后怎么按都回不来。
      .focusRequester(focusRequester)
      .focusProperties {
        up = FocusRequester.Cancel
        down = downFocusRequester
      }
      .onFocusChanged { fs ->
        focused = fs.isFocused
        if (!fs.isFocused && scrub.dir != 0) commit()
      }
      .onPreviewKeyEvent { evt ->
        if (durationMs <= 0) return@onPreviewKeyEvent false
        val dir = when (evt.key) {
          Key.DirectionLeft -> -1
          Key.DirectionRight -> 1
          else -> return@onPreviewKeyEvent false
        }
        when (evt.type) {
          KeyEventType.KeyDown -> {
            if (scrub.dir == 0) {
              scrub.begin(dir, positionMs)
            } else {
              scrub.lastKeyAt = android.os.SystemClock.uptimeMillis()
              scrub.dir = dir
            }
            true
          }
          KeyEventType.KeyUp -> {
            commit(); true
          }
          else -> false
        }
      }
      .focusable(),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(if (highlighted) 6.dp else 3.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(if (highlighted) colors.trackFocused else colors.track),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth(fraction)
          .fillMaxHeight()
          .background(colors.accent),
      )
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(
        fmt(shownMs),
        color = if (highlighted) AppColors.AccentGreen else colors.textMuted,
        fontSize = 11.sp,
        fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
      )
      Text(fmt(durationMs), color = colors.textMuted, fontSize = 11.sp)
    }
  }
}

@Composable
private fun LyricPane(
  lyrics: List<com.kitv.music.playback.LyricLine>,
  positionMs: Long,
  lyricSize: com.kitv.music.data.store.LyricSize,
  showTranslation: Boolean,
  colors: PlayerColors = DarkPlayerColors,
  // 咖啡屋设计稿：歌词左对齐；默认（别的样式）仍居中。
  alignLeft: Boolean = false,
  modifier: Modifier = Modifier,
) {
  if (lyrics.isEmpty()) {
    Box(modifier, contentAlignment = Alignment.Center) { Text("暂无歌词", color = colors.textMuted) }
    return
  }
  val active = LyricParser.activeIndex(positionMs / 1000.0, lyrics)
  val listState = rememberLazyListState()
  LaunchedEffect(active) {
    if (active >= 0) runCatching { listState.animateScrollToItem(active, scrollOffset = -160) }
  }
  LazyColumn(
    state = listState,
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(14.dp),
    horizontalAlignment = if (alignLeft) Alignment.Start else Alignment.CenterHorizontally,
    contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 80.dp),
  ) {
    itemsIndexed(lyrics) { i, line ->
      val isActive = i == active
      val distance = if (active >= 0) abs(i - active) else 0
      val a = if (isActive) 1f else (1f - distance * 0.22f).coerceAtLeast(0.18f)
      Column(horizontalAlignment = if (alignLeft) Alignment.Start else Alignment.CenterHorizontally) {
        Text(
          line.text,
          color = if (isActive) colors.lyricActive else colors.textSecondary,
          fontSize = if (isActive) lyricSize.activeSp.sp else lyricSize.inactiveSp.sp,
          // 显式行高：默认行高跟不上大字号，长歌词换行时上下两行会重叠（#21）。
          lineHeight = ((if (isActive) lyricSize.activeSp else lyricSize.inactiveSp) * 1.3f).sp,
          fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
          textAlign = if (alignLeft) TextAlign.Start else TextAlign.Center,
          modifier = Modifier.alpha(a),
        )
        line.translation?.takeIf { showTranslation }?.let {
          Text(
            it,
            color = if (isActive) colors.lyricActive.copy(alpha = 0.7f) else colors.textMuted,
            fontSize = lyricSize.translationSp.sp,
            lineHeight = (lyricSize.translationSp * 1.3f).sp,
            textAlign = if (alignLeft) TextAlign.Start else TextAlign.Center,
            modifier = Modifier.alpha(a),
          )
        }
      }
    }
  }
}

@Composable
private fun IconPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  active: Boolean = false,
  large: Boolean = false,
  focusRequester: FocusRequester? = null,
  modifier: Modifier = Modifier,
  filled: Boolean = false,
  colors: PlayerColors = DarkPlayerColors,
  onClick: () -> Unit,
) {
  // 深色播放页：按钮是深色半透明底 + 浅色图标；播放键是绿底（设计图里发光的绿暂停键）。
  // 浅色播放页（白底海报）：按钮按 1.0.14 之前原样，普通胶囊色，播放键也不做绿底填充。
  TvPill(
    onClick = onClick,
    modifier = modifier,
    shape = androidx.compose.foundation.shape.CircleShape,
    contentPadding = androidx.compose.foundation.layout.PaddingValues(if (large) 14.dp else 10.dp),
    containerColor = if (filled) colors.filledPillBg else colors.pillBg,
    contentColor = if (filled) colors.filledPillContent else colors.pillContent,
    accent = colors.accent,
    selected = active,
    focusRequester = focusRequester,
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(if (large) 30.dp else 22.dp))
  }
}

private fun fmt(ms: Long): String {
  val s = (ms / 1000).toInt()
  return "%02d:%02d".format(s / 60, s % 60)
}

private suspend fun tryRequestFocus(target: FocusRequester) {
  // requestFocus() returns Unit and never throws, so checking isSuccess is always true
  // and the old early-return made this retry loop dead (it never retried). Retry
  // unconditionally a few times; requesting focus on an already-focused node is a no-op.
  repeat(5) {
    runCatching { target.requestFocus() }
    kotlinx.coroutines.delay(50)
  }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MvQueueDrawer(
  visible: Boolean,
  queue: List<Track>,
  currentIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val firstFocus = remember { FocusRequester() }
  // 抽屉里有没有焦点：重试只在焦点还没进抽屉时继续，一旦落上（或用户自己移进来了）
  // 就停，不把用户随后移走的焦点抢回来。
  var drawerHasFocus by remember { mutableStateOf(false) }

  LaunchedEffect(visible) {
    if (visible && queue.isNotEmpty()) {
      val target = currentIndex.coerceIn(0, queue.size - 1)
      runCatching { listState.scrollToItem(target) }
      // 单次请求在慢电视上可能落在当前行还没组合好之前：重试几次直到落上。
      repeat(5) {
        if (drawerHasFocus) return@LaunchedEffect
        delay(80)
        runCatching { firstFocus.requestFocus() }
      }
    }
  }

  AnimatedVisibility(
    visible = visible,
    enter = slideInHorizontally(initialOffsetX = { it }),
    exit = slideOutHorizontally(targetOffsetX = { it }),
    modifier = modifier,
  ) {
    // 咖啡屋配色（Yang 2026-12-14：白底面板跟咖啡屋不搭）：深棕半透明透出一点底图，
    // 米白字、当前歌琥珀金（跟底部栏 WaveformAmber 一个色）。位置/大小/遥控不动。
    Box(modifier = Modifier.fillMaxHeight().width(360.dp).background(Color(0xFF1A120B).copy(alpha = 0.90f)).onFocusChanged { drawerHasFocus = it.hasFocus }) {
      Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
          "播放队列 (${queue.size})",
          color = Color(0xFFF7EFE3),
          fontSize = 16.sp,
          fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        val rowKeys = remember(queue) { com.kitv.music.ui.components.uniqueKeys(queue.map { it.id }) }
        LazyColumn(
          state = listState,
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          itemsIndexed(queue, key = { i, _ -> rowKeys[i] }) { idx, track ->
            val isCurrent = idx == currentIndex
            QueueRow(
              track = track,
              index = idx,
              isCurrent = isCurrent,
              // 队列拉到头/尾：按下/按上停住吃键，别漏到抽屉外面去——抽屉盖住了控制栏，
              // 焦点漏出去会落在被盖住的键上，屏幕上就看不到焦点框了（2026-11-28，
              // Yang 实测：拉到最后一条 21 陀螺 (Live) 时焦点框不见了）。
              modifier = Modifier
                .then(if (isCurrent) Modifier.focusRequester(firstFocus) else Modifier)
                .then(if (idx == 0) Modifier.focusProperties { up = FocusRequester.Cancel } else Modifier)
                .then(if (idx == queue.size - 1) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier),
              onClick = { onSelect(idx) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun QueueRow(
  track: Track,
  index: Int,
  isCurrent: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  TvFocusable(
    onClick = onClick,
    modifier = modifier.fillMaxWidth(),
    container = if (isCurrent) AppColors.WaveformAmber.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
    focusedContainer = AppColors.WaveformAmber.copy(alpha = 0.24f),
    focusedBorderColor = AppColors.WaveformAmber,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier.width(22.dp),
        contentAlignment = Alignment.Center,
      ) {
        if (isCurrent) {
          com.kitv.music.ui.components.MiniWaveform(
            modifier = Modifier.size(width = 18.dp, height = 14.dp),
            color = AppColors.WaveformAmber,
          )
        } else {
          Text(
            "${index + 1}",
            color = Color(0xFF9A938A),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
          )
        }
      }
      Spacer(Modifier.width(8.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          track.name,
          color = if (isCurrent) AppColors.WaveformAmber else Color(0xFFF7EFE3),
          fontSize = 13.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          track.singer,
          color = if (isCurrent) Color(0xFFD8C9B0) else Color(0xFFB9C0BB),
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

// ============== Turntable (1.0.17：写实黑胶机，渲染图底座 + Canvas 黑胶) ============================
// 底座是渲染图（res/drawable/turntable_plinth.png，1024px，透明底 + 落桌阴影）：
// 复古木质底座（胡桃木纹），暖色调，跟咖啡屋搭。平放正视图（Yang 2026-12-04：
// “黑胶机是立起来的，换成立体感的才会好看，机器摆放的那种”——之前那张是俯视，
// 放在屏上像画框竖在桌子上；这张是正前方稍俯视，底座横着、前沿水平、能看到前侧面厚度，
// 黑胶盘面是平躺的宽椭圆，像台真机器摆在桌子上）。图里没有黑胶没有封面，也没有唱针。
// 上面叠三层：①黑胶纹路圈（Canvas 画，45 秒一圈慢转、暂停停住），②封面贴中间固定不动，
// ③黄铜唱针渲染图（res/drawable/turntable_tonearm.png，跟底座图同一角度、同一暖光，
// 从原底座图里原位抠出来的一层，盖在黑胶上面，针尖落在纹路外圈）。
// 三层对齐（实测转盘几何，单位是底座图边长的分数）：转盘中心 (0.476, 0.494)，
// 转盘宽 0.566、高 0.303（竖/横 0.535，平躺的椭圆透视、不倾斜）；封面直径是黑胶的 0.44。
// 底座图前沿水平，不用旋转。
// 1.0.16 那套代码画的唱机（底座 slab + PlinthDetails + Tonearm）这次整个撤掉，不留。
// 代码画的 TonearmOverlay 也撤了（扁平单色像塑料，还跟图里那根重影，Yang 2026-12-04
// 电视上看出来了）；唱针只留渲染图这一层。

/** 黑胶配色：盘面底色 / 径向渐变 / 内外描边 / 外圈光晕。 */
private class VinylPalette(
  val base: Color,
  val body: List<Color>,
  val rim: Color,
  val glow: Color,
  val glowStrength: Float = 1f,
)

// 写实黑胶（1.0.17 黑底座 + 1.0.18 改回黑色）：盘面是黑色的，跟“晚潮”图里一样黑；
// 1.0.17 那版 body 渐变收到 0xFF4A3520（棕）、描边是暖金 0xFFC9A26B，电视上整个盘面
// 泛棕铜色、太黄了。1.0.18 改回黑：底色到边缘都是黑色系，只留一点淡淡的暖色高光。
// 16:19 自然一点：径向渐变再收敛（边缘 0xFF1E → 0xFF17），盘面黑得更匀，光泽交给
// 左上那道暖光，不靠盘面自己往边缘亮。
private val PhotoVinylPalette = VinylPalette(
  base = Color(0xFF0A0A0A),
  body = listOf(Color(0xFF0A0A0A), Color(0xFF101010), Color(0xFF171717)),
  rim = Color(0xFF3D3D3D),
  glow = Color(0xFFFFE0B0),
  glowStrength = 0.12f,
)

@Composable
private fun Turntable(
  picURL: String?,
  isPlaying: Boolean,
  modifier: Modifier = Modifier,
) {
  val palette = PhotoVinylPalette
  // 只转纹路那圈：一圈 45 秒，慢而稳；封面是眼睛的锚点，固定不动就不晕。
  val rotation = remember { Animatable(0f) }
  LaunchedEffect(isPlaying) {
    if (isPlaying) {
      while (true) {
        rotation.animateTo(
          rotation.value + 360f,
          animationSpec = tween(durationMillis = 45_000, easing = LinearEasing),
        )
      }
    }
  }
  val circle = androidx.compose.foundation.shape.CircleShape

  BoxWithConstraints(modifier = modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
    val w = maxWidth
    // 0) 底座渲染图（静态）：复古木质底座（不带唱针），平放正视图，透明底，跟咖啡屋背景融在一起。
    androidx.compose.foundation.Image(
      painter = painterResource(R.drawable.turntable_plinth),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.FillBounds,
    )
    // 1) 黑胶 + 封面：定位到转盘中心（底座图里的转盘中心在 (0.476, 0.494)，相对
    // 正中心偏左一点、偏上一点），平躺的椭圆透视：竖压 0.535（竖/横）+ 不倾斜。
    // 黑胶直径是底座图边长的 0.593（转盘宽 0.566，留一点边盖住转盘边缘）。
    Box(
      modifier = Modifier
        .size(w * 0.593f)
        .offset(x = w * -0.024f, y = w * -0.006f)
        .graphicsLayer { scaleY = 0.535f; rotationZ = 0f },
      contentAlignment = Alignment.Center,
    ) {
      // 1a) 纹路圈（转）：盘面 + 纹路都在这层，封面不在这层，所以封面不跟着转
      Box(
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer { rotationZ = rotation.value },
        contentAlignment = Alignment.Center,
      ) {
        VinylGrooves(palette, modifier = Modifier.fillMaxSize())
      }
      // 1b) 暖色反光（不动）：左上打过来的暖光，柔和的径向光晕，光跟着灯走，不跟着纹路转。
      // 16:19 自然一点：1.0.17 那道斜向 linearGradient 条带边缘太实、还有第二道光带，
      // 像贴上去的，看着假；改成左上柔和径向暖光（跟底座图暖光左上的方向一致），中心
      // alpha 0.10 向外慢慢淡到 0，只留淡淡的一点，盘面还是黑的。
      // 1.0.19：暖光再调淡一半（0.10 → 0.05、0.04 → 0.02），电视上盘面还是泛棕的
      // 话，暖光不能再重了，只留一丝，黑胶必须是黑的。
      androidx.compose.foundation.Canvas(
        modifier = Modifier.fillMaxSize().clip(circle),
      ) {
        drawCircle(
          brush = Brush.radialGradient(
            0.00f to Color(0xFFFFD9A8).copy(alpha = 0.05f),
            0.45f to Color(0xFFFFD9A8).copy(alpha = 0.02f),
            1.00f to Color.Transparent,
            center = Offset(size.width * 0.28f, size.height * 0.22f),
            radius = size.minDimension * 0.80f,
          ),
          radius = size.minDimension / 2f,
          center = center,
        )
      }
      // 1c) 封面（不动，贴中间当标签）：直径是黑胶的 0.44，跟“晚潮”图里的比例一样。
      // 1.0.21 核过：已经是圆形居中裁切（clip(circle) + Artwork 里 ContentScale.Crop），
      // 歌源带的图片不是正方形也不会变形，跟着歌换，不动。
      Box(
        modifier = Modifier
          .fillMaxSize(0.44f)
          .aspectRatio(1f)
          .clip(circle)
          .background(PlayerBg),
      ) {
        Artwork(picURL, modifier = Modifier.fillMaxSize(), shape = circle)
      }
    }
    // 2) 唱针渲染图（盖在黑胶上面）：透明底黄铜唱针 PNG（转轴柱、J 形臂管、唱针头、
    // 针尖都在里面，跟底座图同一角度、同一暖光），跟底座图同一个 Box 里 fillMaxSize，
    // 一比一对齐，针尖落在纹路外圈。
    androidx.compose.foundation.Image(
      painter = painterResource(R.drawable.turntable_tonearm),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.FillBounds,
    )
  }
}

@Composable
private fun VinylGrooves(palette: VinylPalette, modifier: Modifier) {
  androidx.compose.foundation.Canvas(modifier = modifier.aspectRatio(1f)) {
    val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
    val outerRadius = size.minDimension / 2f
    // 纹路从 0.47 起：封面直径是黑胶的 0.44，封面边到纹路起圈留一点死蜡区
    val innerRadius = outerRadius * 0.47f

    val baseScale = outerRadius / 150.dp.toPx()

    drawCircle(color = palette.base, radius = outerRadius, center = center)

    drawCircle(
      brush = Brush.radialGradient(
        colors = palette.body,
        center = center,
        radius = outerRadius,
      ),
      radius = outerRadius,
      center = center,
    )

    val grooveCount = 36
    for (i in 0 until grooveCount) {
      val frac = i / (grooveCount - 1).toFloat()
      val r = innerRadius + (outerRadius - innerRadius) * frac
      // 1.0.18：盘面改回黑色后，黑纹路在黑底上看不见了，改成淡淡的白色细圈（像真黑胶反光
      // 的纹路），alpha 放小一点，别看着像划痕。
      val alpha = 0.05f + 0.08f * ((i % 5) / 5f)
      val w = (if (i % 9 == 0) 1.2.dp.toPx() else 0.6.dp.toPx()) * baseScale
      drawCircle(
        color = Color.White.copy(alpha = alpha),
        radius = r,
        center = center,
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
      )
    }

    // 曲目分隔带：几道宽一点的暗纹，像真唱片上的曲目分界
    for (frac in listOf(0.60f, 0.75f, 0.88f)) {
      val r = innerRadius + (outerRadius - innerRadius) * frac
      drawCircle(
        color = Color.White.copy(alpha = 0.10f),
        radius = r,
        center = center,
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx() * baseScale),
      )
    }

    // 16:19 自然一点：内外描边都调淡（0.45/0.55 → 0.30/0.35），别像画上去的轮廓线。
    drawCircle(
      color = palette.rim.copy(alpha = 0.30f),
      radius = innerRadius + 2.dp.toPx() * baseScale,
      center = center,
      style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx() * baseScale),
    )

    drawCircle(
      color = palette.rim.copy(alpha = 0.35f),
      radius = outerRadius - 1.dp.toPx() * baseScale,
      center = center,
      style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx() * baseScale),
    )
  }
}
