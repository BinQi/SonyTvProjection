package io.github.jqssun.airplay.ui.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.dlna.DlnaController
import io.github.jqssun.airplay.viewmodel.MainViewModel
import kotlinx.coroutines.delay

private enum class Screen { HOME, SETTINGS, ABOUT }

/** 电视端根界面：待机页 / 设置 / 关于 / 投屏中 */
@Composable
fun ReceiverApp(viewModel: MainViewModel) {
    var screen by remember { mutableStateOf(Screen.HOME) }

    val mirroring by viewModel.mirroringActive.collectAsState()
    val videoActive by viewModel.videoPlaybackActive.collectAsState()
    val videoPending by viewModel.videoSessionPending.collectAsState()
    val audioOnly by viewModel.audioOnly.collectAsState()
    val dlna by DlnaController.session.collectAsState()
    val dlnaRunning by DlnaController.running.collectAsState()
    val dlnaError by DlnaController.error.collectAsState()
    val network = rememberNetworkStatus()

    val playing = mirroring || videoActive || videoPending || audioOnly || (dlnaRunning && dlna.hasMedia)

    LaunchedEffect(dlnaError) {
        if (dlnaError != null) {
            delay(5000)
            DlnaController.reportError(null)
        }
    }

    TvCastTheme {
        Box(Modifier.fillMaxSize()) {
            if (playing) {
                PlaybackScreen(viewModel) { screen = Screen.HOME }
            } else {
                when (screen) {
                    Screen.HOME -> HomeScreen(
                        viewModel = viewModel,
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onOpenAbout = { screen = Screen.ABOUT },
                    )

                    Screen.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        onBack = { screen = Screen.HOME },
                        onOpenAbout = { screen = Screen.ABOUT },
                    )

                    Screen.ABOUT -> AboutScreen(onBack = { screen = Screen.HOME })
                }
            }

            val message = when {
                !network.connected -> stringResource(R.string.error_network)
                dlnaError != null -> dlnaError
                else -> null
            }
            if (message != null) {
                ErrorBanner(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 36.dp),
                )
            }
        }
    }
}
