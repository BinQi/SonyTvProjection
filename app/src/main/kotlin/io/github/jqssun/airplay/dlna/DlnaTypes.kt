package io.github.jqssun.airplay.dlna

import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow

/** UPnP AVTransport 传输状态（与 DMR 规范字符串一一对应） */
enum class TransportState(val upnp: String, val label: String) {
    NO_MEDIA_PRESENT("NO_MEDIA_PRESENT", "无媒体"),
    STOPPED("STOPPED", "已停止"),
    PLAYING("PLAYING", "播放中"),
    PAUSED("PAUSED_PLAYBACK", "已暂停"),
    TRANSITIONING("TRANSITIONING", "缓冲中"),
}

/** DLNA 会话快照，UI 与服务端共用 */
data class DlnaSession(
    val uri: String = "",
    val metadata: String = "",
    val title: String = "",
    val state: TransportState = TransportState.NO_MEDIA_PRESENT,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 80,
    val mute: Boolean = false,
    val source: String = "",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
) {
    val hasMedia: Boolean get() = uri.isNotEmpty()
}

/** UI -> 服务端的控制接口 */
interface DlnaActions {
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Int)
    fun setMute(mute: Boolean)
    fun setSurface(surface: Surface?)
    fun disconnect()
}

/**
 * DLNA 全局状态入口。服务端写入，Compose 直接 collectAsState 观察。
 */
object DlnaController {
    val session = MutableStateFlow(DlnaSession())
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    @Volatile
    var actions: DlnaActions? = null

    fun update(value: DlnaSession) {
        session.value = value
    }

    fun reportError(message: String?) {
        error.value = message
    }

    fun play() = actions?.play()
    fun pause() = actions?.pause()
    fun stop() = actions?.stop()
    fun seekTo(positionMs: Long) = actions?.seekTo(positionMs)
    fun setVolume(volume: Int) = actions?.setVolume(volume)
    fun setMute(mute: Boolean) = actions?.setMute(mute)
    fun setSurface(surface: Surface?) = actions?.setSurface(surface)
    fun disconnect() = actions?.disconnect()
}

/** UPnP 时间格式 HH:MM:SS，用于 GetPositionInfo / GetMediaInfo */
fun formatDlnaTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
}

/** 解析 HH:MM:SS / MM:SS / 纯秒数，解析失败返回 null */
fun parseDlnaTime(text: String?): Long? {
    val t = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (t == "NOT_IMPLEMENTED" || t == "00:00:00") return 0L
    val parts = t.split(":")
    return try {
        when (parts.size) {
            1 -> (parts[0].toDouble() * 1000).toLong()
            2 -> ((parts[0].toLong() * 60 + parts[1].toDouble()) * 1000).toLong()
            3 -> ((parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toDouble()) * 1000).toLong()
            else -> null
        }
    } catch (_: NumberFormatException) {
        null
    }
}

fun xmlEscape(value: String): String = buildString(value.length + 16) {
    value.forEach { c ->
        when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }
}

fun xmlUnescape(value: String): String = value
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&#39;", "'")
    .replace("&amp;", "&")
