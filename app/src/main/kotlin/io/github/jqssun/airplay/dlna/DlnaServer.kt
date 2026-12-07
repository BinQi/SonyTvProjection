package io.github.jqssun.airplay.dlna

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import java.util.concurrent.Executors

/**
 * DLNA MediaRenderer 服务端：SSDP 发现 + HTTP 描述/控制/事件 + ExoPlayer 播放。
 * 同时实现 [DlnaActions]，供电视端 UI 直接控制。
 */
class DlnaServer(
    private val context: Context,
    val udn: String,
    private val preferredPort: Int,
    private val deviceName: () -> String,
    private val defaultVolume: Int,
    private val onLog: (String) -> Unit,
) : DlnaHttpHost, DlnaActions {

    companion object {
        private const val TAG = "DlnaServer"
        private const val USER_AGENT = "TVCast/1.0 (Android; DLNA MediaRenderer)"
    }

    private val main = Handler(Looper.getMainLooper())
    private val gena = GenaSubscriptions()
    private val eventExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "dlna-event").apply { isDaemon = true } }

    private val http = DlnaHttpServer(preferredPort, this)
    private var ssdp: SsdpServer? = null

    @Volatile
    private var ip: String? = null

    @Volatile
    private var session = DlnaSession(volume = defaultVolume.coerceIn(0, 100))

    private var nextUri = ""

    private val exo: ExoPlayer by lazy {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(15000)
        val factory = DefaultMediaSourceFactory(
            DefaultDataSource.Factory(context, httpFactory),
            DefaultExtractorsFactory(),
        )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(factory)
            .build()
            .also { player ->
                player.volume = session.volume / 100f
                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        syncFromPlayer()
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        syncFromPlayer()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        mutate {
                            it.copy(
                                videoWidth = videoSize.width,
                                videoHeight = videoSize.height,
                            )
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        onLog("播放失败：${error.errorCodeName}")
                        DlnaController.reportError("播放失败（${error.errorCodeName}）")
                        mutate { it.copy(state = TransportState.STOPPED) }
                        notifyAvt()
                    }
                })
            }
    }

    private val poller = object : Runnable {
        override fun run() {
            if (session.state == TransportState.PLAYING || session.state == TransportState.TRANSITIONING) {
                val position = runCatching { exo.currentPosition }.getOrDefault(0L)
                val duration = runCatching { exo.duration }.getOrDefault(C.TIME_UNSET)
                mutate {
                    it.copy(
                        positionMs = position.coerceAtLeast(0),
                        durationMs = if (duration > 0) duration else it.durationMs,
                    )
                }
            }
            main.postDelayed(this, 1000)
        }
    }

    val isRunning: Boolean get() = DlnaController.running.value

    fun start(): Boolean {
        if (DlnaController.running.value) return true
        val localIp = DlnaNetwork.localIp()
        if (localIp == null) {
            onLog("未获取到局域网 IP，DLNA 无法启动")
            return false
        }
        ip = localIp
        if (!http.start()) {
            onLog("DLNA HTTP 端口启动失败")
            return false
        }
        ssdp = SsdpServer(udn, { location() }, { DlnaNetwork.interfaceFor(ip) }).also {
            if (!it.start()) onLog("SSDP 启动失败，电视可能仍可被部分 App 发现")
        }
        exo
        DlnaController.actions = this
        DlnaController.running.value = true
        DlnaController.update(session)
        main.post(poller)
        onLog("DLNA 已启动：${location()}")
        return true
    }

    fun shutdown() {
        main.removeCallbacks(poller)
        ssdp?.stop()
        ssdp = null
        http.stop()
        gena.clear()
        runCatching { exo.stop() }
        DlnaController.actions = null
        DlnaController.running.value = false
        onLog("DLNA 已停止")
    }

    fun release() {
        shutdown()
        runCatching { exo.release() }
        eventExecutor.shutdownNow()
    }

    private fun location(): String = "http://${ip}:${http.listeningPort}/dd.xml"

    // ---------- DlnaHttpHost ----------

    override fun deviceDescription(): String =
        DlnaXml.deviceDescription(udn, deviceName(), ip.orEmpty(), http.listeningPort)

    override fun scpd(service: String): String? = when (service) {
        DlnaXml.SERVICE_AVT, DlnaXml.SERVICE_RCS, DlnaXml.SERVICE_CMS -> DlnaXml.scpd(service)
        else -> null
    }

    override fun onSoap(service: String, soapAction: String?, body: String, clientIp: String): DlnaHttpReply {
        val request = DlnaXml.parseSoapRequest(soapAction, body)
            ?: return DlnaHttpReply.xml(500, DlnaXml.soapFault(401, "Invalid Action"))
        if (request.service != service) {
            return DlnaHttpReply.xml(500, DlnaXml.soapFault(401, "Invalid Action"))
        }
        val handler = SoapHandler(this)
        return handler.dispatch(request, clientIp)
    }

    override fun onSubscribe(service: String, headers: Map<String, String>): DlnaHttpReply {
        val sub = gena.subscribe(service, headers)
            ?: return DlnaHttpReply(412, "text/plain", "Precondition Failed".toByteArray())
        val (sid, timeout) = sub
        val initial = when (service) {
            DlnaXml.SERVICE_AVT -> DlnaXml.avtLastChange(session)
            DlnaXml.SERVICE_RCS -> DlnaXml.rcsLastChange(session)
            else -> return DlnaHttpReply(412, "text/plain", "Precondition Failed".toByteArray())
        }
        eventExecutor.execute { gena.notifyOne(sid, initial) }
        return DlnaHttpReply(
            status = 200,
            contentType = "text/xml; charset=\"utf-8\"",
            body = ByteArray(0),
            headers = mapOf("SID" to sid, "TIMEOUT" to "Second-$timeout"),
        )
    }

    override fun onUnsubscribe(service: String, sid: String): DlnaHttpReply =
        if (gena.unsubscribe(sid)) DlnaHttpReply(200) else DlnaHttpReply(412, "text/plain", "Precondition Failed".toByteArray())

    // ---------- 供 SoapHandler 调用的能力 ----------

    internal fun currentSession(): DlnaSession = session

    internal fun requestPlay() = play()

    internal fun requestPause() = pause()

    internal fun requestStop() = stop()

    internal fun requestSeek(positionMs: Long) = seekTo(positionMs)

    internal fun requestVolume(volume: Int) = setVolume(volume)

    internal fun requestMute(mute: Boolean) = setMute(mute)

    internal fun requestSetUri(uri: String, metadata: String, title: String) {
        mutate {
            if (uri.isBlank()) {
                it.copy(uri = "", metadata = "", title = "", state = TransportState.NO_MEDIA_PRESENT, positionMs = 0, durationMs = 0)
            } else {
                it.copy(uri = uri, metadata = metadata, title = title, state = TransportState.STOPPED, positionMs = 0, durationMs = 0)
            }
        }
        main.post {
            runCatching {
                exo.stop()
                exo.clearMediaItems()
                if (uri.isNotBlank()) {
                    exo.setMediaItem(MediaItem.fromUri(uri))
                    exo.prepare()
                }
            }
        }
        notifyAvt()
    }

    internal fun requestSetNextUri(uri: String) {
        nextUri = uri
    }

    internal fun currentNextUri(): String = nextUri

    // ---------- DlnaActions ----------

    override fun play() {
        if (!session.hasMedia) {
            if (nextUri.isNotBlank()) {
                requestSetUri(nextUri, "", "")
                nextUri = ""
            } else return
        }
        mutate { it.copy(state = TransportState.TRANSITIONING) }
        notifyAvt()
        main.post {
            runCatching {
                if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
                exo.play()
            }
        }
    }

    override fun pause() {
        if (!session.hasMedia) return
        main.post { runCatching { exo.pause() } }
        mutate { it.copy(state = TransportState.PAUSED) }
        notifyAvt()
    }

    override fun stop() {
        main.post {
            runCatching {
                exo.pause()
                exo.seekTo(0)
            }
        }
        mutate {
            if (it.hasMedia) it.copy(state = TransportState.STOPPED, positionMs = 0) else it.copy(state = TransportState.NO_MEDIA_PRESENT)
        }
        notifyAvt()
    }

    override fun seekTo(positionMs: Long) {
        main.post { runCatching { exo.seekTo(positionMs.coerceAtLeast(0)) } }
        mutate { it.copy(positionMs = positionMs.coerceAtLeast(0)) }
        notifyAvt()
    }

    override fun setVolume(volume: Int) {
        val v = volume.coerceIn(0, 100)
        main.post { runCatching { exo.volume = if (session.mute) 0f else v / 100f } }
        mutate { it.copy(volume = v, mute = false) }
        notifyRcs()
    }

    override fun setMute(mute: Boolean) {
        main.post { runCatching { exo.volume = if (mute) 0f else session.volume / 100f } }
        mutate { it.copy(mute = mute) }
        notifyRcs()
    }

    override fun setSurface(surface: Surface?) {
        main.post { runCatching { exo.setVideoSurface(surface) } }
    }

    override fun disconnect() {
        nextUri = ""
        main.post {
            runCatching {
                exo.stop()
                exo.clearMediaItems()
            }
        }
        mutate { DlnaSession(volume = it.volume, mute = it.mute) }
        notifyAvt()
        notifyRcs()
    }

    // ---------- 内部 ----------

    private fun syncFromPlayer() {
        val state = when (exo.playbackState) {
            Player.STATE_BUFFERING -> TransportState.TRANSITIONING
            Player.STATE_READY -> if (exo.playWhenReady) TransportState.PLAYING else TransportState.PAUSED
            Player.STATE_ENDED -> TransportState.STOPPED
            else -> if (session.hasMedia) TransportState.STOPPED else TransportState.NO_MEDIA_PRESENT
        }
        val duration = runCatching { exo.duration }.getOrDefault(C.TIME_UNSET)
        val position = runCatching { exo.currentPosition }.getOrDefault(0L)
        mutate {
            it.copy(
                state = state,
                positionMs = position.coerceAtLeast(0),
                durationMs = if (duration > 0) duration else it.durationMs,
            )
        }
        notifyAvt()
    }

    @Synchronized
    private fun mutate(block: (DlnaSession) -> DlnaSession) {
        session = block(session)
        DlnaController.update(session)
    }

    private fun notifyAvt() {
        val xml = DlnaXml.avtLastChange(session)
        eventExecutor.execute { gena.notify(DlnaXml.SERVICE_AVT, xml) }
    }

    private fun notifyRcs() {
        val xml = DlnaXml.rcsLastChange(session)
        eventExecutor.execute { gena.notify(DlnaXml.SERVICE_RCS, xml) }
    }
}
