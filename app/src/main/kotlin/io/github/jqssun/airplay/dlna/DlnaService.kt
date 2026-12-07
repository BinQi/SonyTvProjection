package io.github.jqssun.airplay.dlna

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.jqssun.airplay.MainActivity
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.get
import java.util.UUID

/** DLNA 前台服务：保活 + 宿主 DlnaServer */
class DlnaService : Service() {

    companion object {
        private const val TAG = "DlnaService"
        private const val CHANNEL_ID = "dlna_service"
        private const val NOTIFICATION_ID = 2

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DlnaService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DlnaService::class.java))
        }
    }

    private lateinit var prefs: SharedPreferences
    private var server: DlnaServer? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
        createChannel()
        promoteToForeground()
        acquireMulticastLock()
        startServerIfEnabled()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground()
        startServerIfEnabled()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        server?.release()
        server = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        super.onDestroy()
    }

    private fun startServerIfEnabled() {
        if (!prefs[Prefs.DLNA_ENABLED]) {
            server?.release()
            server = null
            return
        }
        if (server != null) return
        val udn = prefs[Prefs.DLNA_UDN].takeIf { it.isNotBlank() } ?: run {
            val value = "uuid:${UUID.randomUUID()}"
            prefs.edit().putString(Prefs.DLNA_UDN.key, value).apply()
            value
        }
        val displayName = { prefs[Prefs.SERVER_NAME].ifBlank { Prefs.SERVER_NAME.def } }
        server = DlnaServer(
            context = applicationContext,
            udn = udn,
            preferredPort = prefs[Prefs.DLNA_PORT],
            deviceName = displayName,
            defaultVolume = prefs[Prefs.DEFAULT_VOLUME],
            onLog = { Log.i(TAG, it) },
        ).also { it.start() }
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("tvcast-dlna").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(getString(R.string.home_dlna_on))
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
        )
        .setOngoing(true)
        .build()

    private fun promoteToForeground() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }
}
