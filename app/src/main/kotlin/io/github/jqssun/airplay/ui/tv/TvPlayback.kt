package io.github.jqssun.airplay.ui.tv

import android.content.Context
import android.media.AudioManager
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.dlna.DlnaController
import io.github.jqssun.airplay.dlna.DlnaSession
import io.github.jqssun.airplay.dlna.TransportState
import io.github.jqssun.airplay.get
import io.github.jqssun.airplay.ui.VideoContentFrame
import io.github.jqssun.airplay.ui.VideoSurfaceView
import io.github.jqssun.airplay.ui.gestures.VideoContentScale
import io.github.jqssun.airplay.viewmodel.MainViewModel
import kotlinx.coroutines.delay

private enum class PlayMode { NONE, MIRROR, VIDEO, DLNA, AUDIO }

@Composable
fun PlaybackScreen(
    viewModel: MainViewModel,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val mirroring by viewModel.mirroringActive.collectAsState()
    val videoActive by viewModel.videoPlaybackActive.collectAsState()
    val videoPending by viewModel.videoSessionPending.collectAsState()
    val audioOnly by viewModel.audioOnly.collectAsState()
    val dlna by DlnaController.session.collectAsState()
    val dlnaRunning by DlnaController.running.collectAsState()
    val aspectPref by viewModel.pref(Prefs.ASPECT_RATIO).collectAsState()

    val mode = when {
        videoActive || videoPending -> PlayMode.VIDEO
        mirroring -> PlayMode.MIRROR
        dlnaRunning && dlna.hasMedia -> PlayMode.DLNA
        audioOnly -> PlayMode.AUDIO
        else -> PlayMode.NONE
    }

    LaunchedEffect(mode) {
        if (mode == PlayMode.NONE) onExit()
    }

    var controlsVisible by remember { mutableStateOf(true) }
    val rootFocus = remember { FocusRequester() }
    val firstButtonFocus = remember { FocusRequester() }
    var lastActionAt by remember { mutableStateOf(System.currentTimeMillis()) }

    val showControls = {
        controlsVisible = true
        lastActionAt = System.currentTimeMillis()
    }

    BackHandler {
        when (mode) {
            PlayMode.AUDIO -> {
                viewModel.restartServer()
                onExit()
            }

            else -> if (controlsVisible) controlsVisible = false else showControls()
        }
    }

    LaunchedEffect(controlsVisible, lastActionAt) {
        if (controlsVisible) {
            delay(6000)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible) runCatching { firstButtonFocus.requestFocus() }
    }

    val scale = when (aspectPref) {
        "stretch" -> VideoContentScale.STRETCH
        "crop" -> VideoContentScale.CROP
        else -> VideoContentScale.BEST_FIT
    }
    val mirrorAspect by viewModel.videoAspect.collectAsState()
    val videoAspect by viewModel.videoPlaybackAspect.collectAsState()
    val videoSize by viewModel.videoPlaybackSize.collectAsState()
    val forcedAspect = if (aspectPref == "43") 4f / 3f else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Menu -> {
                        showControls()
                        true
                    }

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!controlsVisible) {
                            showControls()
                            true
                        } else false
                    }

                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (!controlsVisible) {
                            val delta = if (event.key == Key.DirectionLeft) -1 else 1
                            adjustSystemVolume(context, delta)
                            showControls()
                            true
                        } else false
                    }

                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!controlsVisible) {
                            when (mode) {
                                PlayMode.VIDEO -> {
                                    val step = if (event.key == Key.DirectionUp) 10_000L else -10_000L
                                    viewModel.seekVideoBy(step)
                                }

                                PlayMode.DLNA -> {
                                    val step = if (event.key == Key.DirectionUp) 10_000L else -10_000L
                                    DlnaController.seekTo((dlna.positionMs + step).coerceAtLeast(0))
                                }

                                else -> Unit
                            }
                            showControls()
                            true
                        } else false
                    }

                    else -> false
                }
            },
    ) {
        when (mode) {
            PlayMode.MIRROR -> VideoContentFrame(
                aspect = forcedAspect ?: mirrorAspect,
                videoSizePx = null,
                contentScale = scale,
                zoom = 1f,
            ) { m ->
                VideoSurfaceView(
                    onSurfaceAvailable = viewModel::onSurfaceAvailable,
                    onSurfaceDestroyed = viewModel::onSurfaceDestroyed,
                    applyAspectRatio = false,
                    modifier = m,
                )
            }

            PlayMode.VIDEO -> VideoContentFrame(
                aspect = forcedAspect ?: videoAspect,
                videoSizePx = videoSize,
                contentScale = scale,
                zoom = 1f,
            ) { m ->
                VideoSurfaceView(
                    onSurfaceAvailable = viewModel::onVideoPlaybackSurfaceAvailable,
                    onSurfaceDestroyed = viewModel::onVideoPlaybackSurfaceDestroyed,
                    applyAspectRatio = false,
                    modifier = m,
                )
            }

            PlayMode.DLNA -> {
                val dlnaAspect = if (dlna.videoWidth > 0 && dlna.videoHeight > 0) {
                    dlna.videoWidth.toFloat() / dlna.videoHeight
                } else 16f / 9f
                VideoContentFrame(
                    aspect = forcedAspect ?: dlnaAspect,
                    videoSizePx = null,
                    contentScale = scale,
                    zoom = 1f,
                ) { m ->
                    VideoSurfaceView(
                        onSurfaceAvailable = { DlnaController.setSurface(it) },
                        onSurfaceDestroyed = { DlnaController.setSurface(null) },
                        applyAspectRatio = false,
                        modifier = m,
                    )
                }
            }

            PlayMode.AUDIO -> AudioOnlyPanel(viewModel)
            PlayMode.NONE -> Unit
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            when (mode) {
                PlayMode.MIRROR -> MirrorControls(
                    viewModel = viewModel,
                    firstFocus = firstButtonFocus,
                    onDisconnect = {
                        viewModel.restartServer()
                        onExit()
                    },
                )

                PlayMode.VIDEO -> AirPlayVideoControls(
                    viewModel = viewModel,
                    firstFocus = firstButtonFocus,
                    onExit = {
                        viewModel.stopVideoPlayback()
                        onExit()
                    },
                )

                PlayMode.DLNA -> DlnaControls(
                    dlna = dlna,
                    firstFocus = firstButtonFocus,
                    onExit = {
                        DlnaController.disconnect()
                        onExit()
                    },
                )

                else -> Box(Modifier)
            }
        }
    }
}

@Composable
private fun MirrorControls(
    viewModel: MainViewModel,
    firstFocus: FocusRequester,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val volume by rememberSystemVolume()
    val aspect by viewModel.pref(Prefs.ASPECT_RATIO).collectAsState()
    ControlSurface {
        Text(stringResource(R.string.mirror_volume), color = TvMuted, fontSize = 16.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvActionButton("-", { adjustSystemVolume(context, -1) })
            Spacer(Modifier.width(10.dp))
            Text("$volume%", color = TvText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            TvActionButton("+", { adjustSystemVolume(context, 1) })
        }
        Spacer(Modifier.width(28.dp))
        Text(stringResource(R.string.mirror_aspect), color = TvMuted, fontSize = 16.sp)
        TvActionButton(aspectName(aspect), {
            viewModel.set(Prefs.ASPECT_RATIO, nextAspect(aspect))
        })
        Spacer(Modifier.width(28.dp))
        TvActionButton(
            text = stringResource(R.string.mirror_disconnect),
            onClick = onDisconnect,
            primary = true,
            modifier = Modifier.focusRequester(firstFocus),
        )
    }
}

@Composable
private fun AirPlayVideoControls(
    viewModel: MainViewModel,
    firstFocus: FocusRequester,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val playing by viewModel.videoPlaying.collectAsState()
    val position by viewModel.videoPositionMs.collectAsState()
    val duration by viewModel.videoDurationMs.collectAsState()
    val volume by rememberSystemVolume()
    ControlSurface {
        Column(Modifier.weight(1f)) {
            Text(
                viewModel.videoTitle.collectAsState().value.ifBlank { stringResource(R.string.now_playing) },
                color = TvText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(10.dp))
            ProgressBar(position, duration)
            Spacer(Modifier.height(6.dp))
            Text("${formatTime(position)} / ${formatTime(duration)}", color = TvMuted, fontSize = 14.sp)
        }
        Spacer(Modifier.width(32.dp))
        TvActionButton("-10s", {
            viewModel.seekVideoBy(-10_000)
        })
        Spacer(Modifier.width(8.dp))
        TvActionButton(
            text = if (playing) "暂停" else "播放",
            onClick = { viewModel.toggleVideoPlayPause() },
            modifier = Modifier.focusRequester(firstFocus),
        )
        Spacer(Modifier.width(8.dp))
        TvActionButton("+10s", { viewModel.seekVideoBy(10_000) })
        Spacer(Modifier.width(20.dp))
        TvActionButton("-", { adjustSystemVolume(context, -1) })
        Text("$volume%", color = TvText, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
        TvActionButton("+", { adjustSystemVolume(context, 1) })
        Spacer(Modifier.width(20.dp))
        TvActionButton(stringResource(R.string.play_stop), onExit, primary = true)
    }
}

@Composable
private fun DlnaControls(
    dlna: DlnaSession,
    firstFocus: FocusRequester,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val volume by rememberSystemVolume()
    ControlSurface {
        Column(Modifier.weight(1f)) {
            Text(
                dlna.title.ifBlank { stringResource(R.string.dlna_playing) },
                color = TvText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(10.dp))
            ProgressBar(dlna.positionMs, dlna.durationMs)
            Spacer(Modifier.height(6.dp))
            Text("${formatTime(dlna.positionMs)} / ${formatTime(dlna.durationMs)}", color = TvMuted, fontSize = 14.sp)
        }
        Spacer(Modifier.width(32.dp))
        TvActionButton("-10s", { DlnaController.seekTo((dlna.positionMs - 10_000).coerceAtLeast(0)) })
        Spacer(Modifier.width(8.dp))
        TvActionButton(
            text = if (dlna.state == TransportState.PLAYING) "暂停" else "播放",
            onClick = {
                if (dlna.state == TransportState.PLAYING) DlnaController.pause() else DlnaController.play()
            },
            modifier = Modifier.focusRequester(firstFocus),
        )
        Spacer(Modifier.width(8.dp))
        TvActionButton("+10s", { DlnaController.seekTo(dlna.positionMs + 10_000) })
        Spacer(Modifier.width(20.dp))
        TvActionButton("-", { adjustSystemVolume(context, -1) })
        Text("$volume%", color = TvText, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
        TvActionButton("+", { adjustSystemVolume(context, 1) })
        Spacer(Modifier.width(20.dp))
        TvActionButton(stringResource(R.string.play_stop), onExit, primary = true)
    }
}

@Composable
private fun AudioOnlyPanel(viewModel: MainViewModel) {
    val track by viewModel.trackInfo.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1220)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.audio_playing), color = TvAccent, fontSize = 20.sp)
        Spacer(Modifier.height(24.dp))
        Text(track.title.ifBlank { stringResource(R.string.unknown) }, color = TvText, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(track.artist, color = TvMuted, fontSize = 22.sp)
        Spacer(Modifier.height(10.dp))
        Text(track.album, color = TvMuted, fontSize = 18.sp)
    }
}

@Composable
private fun ControlSurface(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xE6121A26))
            .padding(horizontal = 48.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ProgressBar(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Color(0x33FFFFFF), RoundedCornerShape(3.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .background(TvAccent, RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun rememberSystemVolume(): androidx.compose.runtime.State<Int> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(systemVolumePercent(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            state.value = systemVolumePercent(context)
            delay(700)
        }
    }
    return state
}

private fun audioManager(context: Context) =
    context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

fun adjustSystemVolume(context: Context, delta: Int) {
    runCatching {
        audioManager(context).adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            delta,
            AudioManager.FLAG_SHOW_UI,
        )
    }
}

fun systemVolumePercent(context: Context): Int = runCatching {
    val am = audioManager(context)
    val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    current * 100 / max
}.getOrDefault(0)

private fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    return if (total >= 3600) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%02d:%02d".format(total / 60, total % 60)
    }
}

private fun aspectName(value: String): String = when (value) {
    "stretch" -> "拉伸铺满"
    "crop" -> "裁剪铺满"
    "43" -> "4:3"
    else -> "适应屏幕"
}

private val ASPECTS = listOf("fit", "stretch", "crop", "43")

private fun nextAspect(value: String): String {
    val idx = ASPECTS.indexOf(value).takeIf { it >= 0 } ?: 0
    return ASPECTS[(idx + 1) % ASPECTS.size]
}
