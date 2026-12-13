package com.example.mangaviewer.ui

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.example.mangaviewer.DriveItem
import com.example.mangaviewer.MainViewModel
import com.example.mangaviewer.Screen
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import kotlin.math.abs

private const val PREFETCH_NEXT = 3
private const val PREFETCH_PREVIOUS = 2

/** 画面の左右この割合までを、ページ送りのタップ領域にする */
private const val SIDE_ZONE = 0.3f

private enum class TapZone { Next, Previous, Center }

private fun pageRequest(context: Context, page: DriveItem): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(page.downloadUrl)
        .diskCacheKey(page.cacheKey)
        .memoryCacheKey(page.cacheKey)

/** 画面に出さずに端末のディスクキャッシュへ取り込む */
private fun prefetch(context: Context, page: DriveItem) {
    val request = pageRequest(context, page)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .size(64) // 目的はダウンロードなので、デコードは小さくする
        .build()
    SingletonImageLoader.get(context).enqueue(request)
}

@Composable
fun ViewerScreen(viewer: Screen.Viewer, vm: MainViewModel) {
    val context = LocalContext.current
    val pages = viewer.pages
    val pagerState = rememberPagerState(initialPage = viewer.startPage) { pages.size }
    val zoomStates = remember { mutableMapOf<Int, ZoomableState>() }
    val scope = rememberCoroutineScope()
    var showBar by rememberSaveable { mutableStateOf(false) }
    var sliderDrag by remember { mutableStateOf<Float?>(null) }
    var moveBy by rememberSaveable { mutableIntStateOf(0) } // +1:次の話 -1:前の話 0:ダイアログなし

    fun askMove(direction: Int) {
        if (viewer.index + direction in viewer.episodes.indices) {
            moveBy = direction
        } else {
            val text = if (direction > 0) "これが最後の話です" else "これが最初の話です"
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    /** delta=+1 で次のページ、-1 で前のページ。端では話の移動確認を出す */
    fun turn(delta: Int) {
        val target = pagerState.settledPage + delta
        if (target in pages.indices) scope.launch { pagerState.animateScrollToPage(target) }
        else askMove(delta)
    }

    ImmersiveMode(barsVisible = showBar)

    // ページが落ち着くたびに、位置の保存と前後の先読みを行う
    LaunchedEffect(pagerState.settledPage) {
        val current = pagerState.settledPage
        vm.savePosition(viewer, current)

        val offsets = (1..PREFETCH_NEXT) + (1..PREFETCH_PREVIOUS).map { -it }
        offsets.mapNotNull { pages.getOrNull(current + it) }.forEach { prefetch(context, it) }

        // 話の端に近づいたら、隣の話も先読みする
        if (current >= pages.lastIndex - 2) {
            viewer.episodes.getOrNull(viewer.index + 1)?.let { next ->
                vm.pagesOf(next).take(PREFETCH_NEXT).forEach { prefetch(context, it) }
            }
        }
        if (current <= 1) {
            viewer.episodes.getOrNull(viewer.index - 1)?.let { previous ->
                vm.pagesOf(previous).takeLast(PREFETCH_PREVIOUS).forEach { prefetch(context, it) }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (pages.isEmpty()) {
            EmptyEpisode(onMove = ::askMove)
        } else {
            HorizontalPager(
                state = pagerState,
                // 日本の漫画と同じ右→左の並び。指を右へ動かすと次のページ
                reverseLayout = true,
                beyondViewportPageCount = 1,
                key = { pages[it].id },
                modifier = Modifier
                    .fillMaxSize()
                    // 端のページでのスワイプを検出する(イベントは消費せず観察するだけ)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            val startPage = pagerState.settledPage
                            // 拡大中のドラッグは画像の移動なので対象外
                            val zoomed = (zoomStates[startPage]?.zoomFraction ?: 0f) > 0.01f
                            var multiTouch = false
                            var end = down.position
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.count { it.pressed } > 1) multiTouch = true
                                val change =
                                    event.changes.firstOrNull { it.id == down.id } ?: break
                                end = change.position
                                if (!change.pressed) break
                            }
                            val dx = end.x - down.position.x
                            val dy = end.y - down.position.y
                            val horizontal =
                                abs(dx) > 64.dp.toPx() && abs(dx) > abs(dy) * 1.5f
                            if (!multiTouch && !zoomed && horizontal) {
                                if (dx > 0 && startPage == pages.lastIndex) askMove(+1)
                                if (dx < 0 && startPage == 0) askMove(-1)
                            }
                        }
                    },
            ) { index ->
                MangaPage(
                    page = pages[index],
                    isCurrent = pagerState.settledPage == index,
                    onZoomState = { zoomStates[index] = it },
                    onTap = { zone ->
                        when (zone) {
                            TapZone.Next -> turn(+1)
                            TapZone.Previous -> turn(-1)
                            TapZone.Center -> showBar = !showBar
                        }
                    },
                )
            }
        }

        if (showBar || pages.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.75f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { vm.openTitle(viewer.title) }) { Text("戻る") }
                Text(
                    viewer.episodes[viewer.index].name,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pages.isNotEmpty()) {
                    Text("${pagerState.currentPage + 1} / ${pages.size}", color = Color.White)
                }
            }
        }

        if (showBar && pages.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.75f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shown = (sliderDrag?.roundToInt() ?: pagerState.currentPage) + 1
                Text("$shown / ${pages.size} ページ", color = Color.White)
                if (pages.size > 1) {
                    // 右→左の並びに合わせて、スライドバーも右が1ページ目
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Slider(
                            value = sliderDrag ?: pagerState.currentPage.toFloat(),
                            onValueChange = { sliderDrag = it },
                            onValueChangeFinished = {
                                sliderDrag?.let { target ->
                                    scope.launch { pagerState.scrollToPage(target.roundToInt()) }
                                }
                                sliderDrag = null
                            },
                            valueRange = 0f..pages.lastIndex.toFloat(),
                        )
                    }
                }
            }
        }
    }

    if (moveBy != 0) {
        val label = if (moveBy > 0) "次の話" else "前の話"
        val target = viewer.index + moveBy
        AlertDialog(
            onDismissRequest = { moveBy = 0 },
            title = { Text("${label}へ移動しますか？") },
            text = { Text(viewer.episodes[target].name) },
            confirmButton = {
                TextButton(onClick = {
                    val fromEnd = moveBy < 0 // 前の話へ戻るときは最後のページから
                    moveBy = 0
                    vm.openEpisode(viewer.title, viewer.episodes, target, fromEnd)
                }) { Text("移動する") }
            },
            dismissButton = { TextButton(onClick = { moveBy = 0 }) { Text("キャンセル") } },
        )
    }
}

@Composable
private fun MangaPage(
    page: DriveItem,
    isCurrent: Boolean,
    onZoomState: (ZoomableState) -> Unit,
    onTap: (TapZone) -> Unit,
) {
    val context = LocalContext.current
    val zoomableState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f))
    val imageState = rememberZoomableImageState(zoomableState)
    var widthPx by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val request = remember(page.cacheKey, attempt) {
        pageRequest(context, page)
            .listener(
                onStart = { error = null },
                onError = { _, result -> error = result.throwable.message ?: "読み込み失敗" },
            )
            .build()
    }

    DisposableEffect(zoomableState) {
        onZoomState(zoomableState)
        onDispose { }
    }
    // 他のページへ移ったら拡大率を元に戻す
    LaunchedEffect(isCurrent) { if (!isCurrent) zoomableState.resetZoom() }

    Box(
        Modifier.fillMaxSize().onSizeChanged { widthPx = it.width },
        contentAlignment = Alignment.Center,
    ) {
        // attempt が変わると作り直して再読み込みする
        androidx.compose.runtime.key(attempt) {
            ZoomableAsyncImage(
                model = request,
                contentDescription = page.name,
                state = imageState,
                modifier = Modifier.fillMaxSize(),
                onClick = { offset ->
                    val zoomed = (zoomableState.zoomFraction ?: 0f) > 0.01f
                    val ratio = if (widthPx > 0) offset.x / widthPx else 0.5f
                    onTap(
                        when {
                            zoomed -> TapZone.Center // 拡大中はページ送りしない
                            ratio < SIDE_ZONE -> TapZone.Next // 左側 → 次(右から左へ読む)
                            ratio > 1f - SIDE_ZONE -> TapZone.Previous // 右側 → 前
                            else -> TapZone.Center
                        },
                    )
                },
            )
        }
        val message = error
        if (message != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp),
            ) {
                Text(message, color = Color.White)
                Button(onClick = { error = null; attempt++ }) { Text("再読み込み") }
            }
        } else if (!imageState.isImageDisplayed) {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun EmptyEpisode(onMove: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("このフォルダにはjpegファイルがありません", color = Color.White)
        TextButton(onClick = { onMove(+1) }) { Text("次の話") }
        TextButton(onClick = { onMove(-1) }) { Text("前の話") }
    }
}

/** 読書中はシステムバーを隠し、画面を消灯させない */
@Composable
private fun ImmersiveMode(barsVisible: Boolean) {
    val view = LocalView.current
    val window = (view.context as Activity).window
    val controller = remember(view) { WindowCompat.getInsetsController(window, view) }

    LaunchedEffect(barsVisible) {
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (barsVisible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
