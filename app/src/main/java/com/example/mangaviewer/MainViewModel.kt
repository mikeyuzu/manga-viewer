package com.example.mangaviewer

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Loading : Screen
    data class Login(val consent: PendingIntent?, val message: String? = null) : Screen
    data class FolderPicker(val path: List<DriveItem>, val folders: List<DriveItem>) : Screen
    data class Titles(val titles: List<DriveItem>) : Screen
    data class Episodes(
        val title: DriveItem,
        val episodes: List<DriveItem>,
        val progress: Progress?,
    ) : Screen

    data class Viewer(
        val title: DriveItem,
        val episodes: List<DriveItem>,
        val index: Int,
        val pages: List<DriveItem>,
        val startPage: Int,
    ) : Screen

    data class Failure(val message: String, val retry: () -> Unit) : Screen
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MangaApp
    private val store = ProgressStore(application)
    private var job: Job? = null

    var screen by mutableStateOf<Screen>(Screen.Loading)
        private set

    val hasRoot: Boolean get() = store.rootFolderId != null

    init {
        signIn()
    }

    // ---- ログイン ----

    fun signIn() {
        job?.cancel()
        job = viewModelScope.launch {
            screen = Screen.Loading
            try {
                val result = app.auth.authorize()
                if (result.hasResolution()) screen = Screen.Login(result.pendingIntent)
                else resumeReading()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                screen = Screen.Login(null, "ログインできません: ${e.message}")
            }
        }
    }

    fun onConsentResult(data: Intent?) {
        try {
            app.auth.acceptResult(data)
            resumeReading()
        } catch (e: Exception) {
            screen = Screen.Login(null, "ログインできません: ${e.message}")
        }
    }

    // ---- 画面遷移 ----

    private fun load(block: suspend () -> Screen) {
        job?.cancel()
        job = viewModelScope.launch {
            screen = Screen.Loading
            try {
                screen = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthRequiredException) {
                signIn()
            } catch (e: Exception) {
                screen = Screen.Failure(e.message ?: e.toString()) { load(block) }
            }
        }
    }

    private fun resumeReading() {
        val title = store.lastTitle
        when {
            !hasRoot -> pickRoot()
            title == null -> showTitles()
            else -> load {
                val episodes = app.repository.folders(title.id)
                val progress = store.progressOf(title.id)
                val index = episodes.indexOfFirst { it.id == progress?.episodeId }
                if (index < 0) Screen.Episodes(title, episodes, null)
                else viewer(title, episodes, index)
            }
        }
    }

    fun pickRoot() = openPickerFolder(listOf(DriveItem("root", "マイドライブ")))

    fun openPickerFolder(path: List<DriveItem>) = load {
        Screen.FolderPicker(path, app.repository.folders(path.last().id))
    }

    fun chooseRoot(folder: DriveItem) {
        store.rootFolderId = folder.id
        store.clearLastTitle()
        showTitles()
    }

    fun showTitles() = load {
        Screen.Titles(app.repository.folders(checkNotNull(store.rootFolderId)))
    }

    fun openTitle(title: DriveItem) = load {
        Screen.Episodes(title, app.repository.folders(title.id), store.progressOf(title.id))
    }

    fun openEpisode(
        title: DriveItem,
        episodes: List<DriveItem>,
        index: Int,
        fromEnd: Boolean = false,
    ) = load { viewer(title, episodes, index, fromEnd) }

    /** 保存位置のある話なら続きのページから。fromEnd は前の話へ戻るとき用 */
    private suspend fun viewer(
        title: DriveItem,
        episodes: List<DriveItem>,
        index: Int,
        fromEnd: Boolean? = null,
    ): Screen.Viewer {
        val episode = episodes[index]
        val pages = app.repository.images(episode.id)
        val saved = store.progressOf(title.id)?.takeIf { it.episodeId == episode.id }
        val start = when {
            fromEnd == true -> pages.lastIndex
            saved != null -> pages.indexOfFirst { it.id == saved.pageId }
                .takeIf { it >= 0 } ?: saved.pageIndex
            else -> 0
        }.coerceIn(0, maxOf(pages.lastIndex, 0))
        return Screen.Viewer(title, episodes, index, pages, start)
    }

    fun reload() {
        app.repository.clearCache()
        when (val current = screen) {
            is Screen.Titles -> showTitles()
            is Screen.Episodes -> openTitle(current.title)
            is Screen.FolderPicker -> openPickerFolder(current.path)
            else -> Unit
        }
    }

    // ---- ビューア ----

    fun savePosition(viewer: Screen.Viewer, pageIndex: Int) {
        val page = viewer.pages.getOrNull(pageIndex) ?: return
        store.save(viewer.title, Progress(viewer.episodes[viewer.index].id, page.id, pageIndex))
    }

    /** 先読み用。失敗しても読書は続けられるので空を返す */
    suspend fun pagesOf(episode: DriveItem): List<DriveItem> =
        try {
            app.repository.images(episode.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
}
