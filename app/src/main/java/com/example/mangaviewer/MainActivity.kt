package com.example.mangaviewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mangaviewer.ui.EpisodesScreen
import com.example.mangaviewer.ui.FailureScreen
import com.example.mangaviewer.ui.FolderPickerScreen
import com.example.mangaviewer.ui.LoadingScreen
import com.example.mangaviewer.ui.LoginScreen
import com.example.mangaviewer.ui.TitlesScreen
import com.example.mangaviewer.ui.ViewerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface { App() }
            }
        }
    }
}

@Composable
private fun App(vm: MainViewModel = viewModel()) {
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { vm.onConsentResult(it.data) }

    when (val screen = vm.screen) {
        Screen.Loading -> LoadingScreen()

        is Screen.Login -> LoginScreen(screen.message) {
            val consent = screen.consent
            if (consent == null) vm.signIn()
            else consentLauncher.launch(IntentSenderRequest.Builder(consent.intentSender).build())
        }

        is Screen.FolderPicker -> {
            val goUp = { vm.openPickerFolder(screen.path.dropLast(1)) }
            BackHandler(enabled = screen.path.size > 1) { goUp() }
            BackHandler(enabled = screen.path.size == 1 && vm.hasRoot) { vm.showTitles() }
            FolderPickerScreen(
                screen = screen,
                onOpen = { vm.openPickerFolder(screen.path + it) },
                onChoose = { vm.chooseRoot(screen.path.last()) },
            )
        }

        is Screen.Titles -> TitlesScreen(
            titles = screen.titles,
            onOpen = vm::openTitle,
            onChangeRoot = { vm.pickRoot() },
            onReload = vm::reload,
        )

        is Screen.Episodes -> {
            BackHandler { vm.showTitles() }
            EpisodesScreen(
                screen = screen,
                onOpen = { vm.openEpisode(screen.title, screen.episodes, it) },
                onBack = { vm.showTitles() },
                onReload = vm::reload,
            )
        }

        is Screen.Viewer -> {
            BackHandler { vm.openTitle(screen.title) }
            // 話が変わったらページ位置などの状態を作り直す
            key(screen.episodes[screen.index].id) { ViewerScreen(screen, vm) }
        }

        is Screen.Failure -> {
            BackHandler(enabled = vm.hasRoot) { vm.showTitles() }
            FailureScreen(screen.message, screen.retry)
        }
    }
}
