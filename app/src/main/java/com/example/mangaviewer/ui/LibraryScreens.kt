package com.example.mangaviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mangaviewer.DriveItem
import com.example.mangaviewer.Screen

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
fun LoadingScreen() = Centered { CircularProgressIndicator() }

@Composable
fun LoginScreen(message: String?, onLogin: () -> Unit) = Centered {
    message?.let { Text(it) }
    Button(onClick = onLogin) { Text("Googleアカウントでログイン") }
}

@Composable
fun FailureScreen(message: String, onRetry: () -> Unit) = Centered {
    Text(message)
    Button(onClick = onRetry) { Text("再試行") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderList(
    heading: String,
    items: List<DriveItem>,
    actions: @Composable () -> Unit,
    onOpen: (Int) -> Unit,
    header: @Composable () -> Unit = {},
    mark: (DriveItem) -> String? = { null },
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(heading, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { actions() },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { header() }
            if (items.isEmpty()) {
                item { Text("フォルダがありません", Modifier.padding(16.dp)) }
            }
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val note = mark(item)
                ListItem(
                    headlineContent = { Text(item.name) },
                    supportingContent = if (note != null) {
                        { Text(note) }
                    } else {
                        null
                    },
                    modifier = Modifier.clickable { onOpen(index) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun FolderPickerScreen(
    screen: Screen.FolderPicker,
    onOpen: (DriveItem) -> Unit,
    onChoose: () -> Unit,
) {
    FolderList(
        heading = screen.path.last().name,
        items = screen.folders,
        actions = {},
        onOpen = { onOpen(screen.folders[it]) },
        header = {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("タイトルフォルダが並んでいるフォルダを開いて、下のボタンを押してください")
                Button(onClick = onChoose) { Text("このフォルダを本棚にする") }
            }
        },
    )
}

@Composable
fun TitlesScreen(
    titles: List<DriveItem>,
    onOpen: (DriveItem) -> Unit,
    onChangeRoot: () -> Unit,
    onReload: () -> Unit,
) {
    FolderList(
        heading = "本棚",
        items = titles,
        actions = {
            TextButton(onClick = onReload) { Text("更新") }
            TextButton(onClick = onChangeRoot) { Text("フォルダ変更") }
        },
        onOpen = { onOpen(titles[it]) },
    )
}

@Composable
fun EpisodesScreen(
    screen: Screen.Episodes,
    onOpen: (Int) -> Unit,
    onBack: () -> Unit,
    onReload: () -> Unit,
) {
    val readingIndex = screen.episodes.indexOfFirst { it.id == screen.progress?.episodeId }
    FolderList(
        heading = screen.title.name,
        items = screen.episodes,
        actions = {
            TextButton(onClick = onReload) { Text("更新") }
            TextButton(onClick = onBack) { Text("本棚") }
        },
        onOpen = onOpen,
        header = {
            if (readingIndex >= 0) {
                Button(
                    onClick = { onOpen(readingIndex) },
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) { Text("続きから読む(${screen.episodes[readingIndex].name})") }
            }
        },
        mark = { item ->
            screen.progress
                ?.takeIf { it.episodeId == item.id }
                ?.let { "${it.pageIndex + 1}ページ目まで" }
        },
    )
}
