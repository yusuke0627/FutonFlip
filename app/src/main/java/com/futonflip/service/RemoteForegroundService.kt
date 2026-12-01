package com.futonflip.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.futonflip.AppConfig
import com.futonflip.MainActivity
import com.futonflip.R
import com.futonflip.server.AndroidWebAssetProvider
import com.futonflip.server.LocalRemoteServer
import com.futonflip.util.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ktorローカルサーバーをバックグラウンドで常駐稼働させるフォアグラウンドサービス。
 */
class RemoteForegroundService : Service() {

    private var remoteServer: LocalRemoteServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }

        val port = intent?.getIntExtra(EXTRA_PORT, AppConfig.DEFAULT_SERVER_PORT)
            ?: AppConfig.DEFAULT_SERVER_PORT

        createNotificationChannel()
        val ip = NetworkUtils.getLocalWifiIpAddress() ?: "Wi-Fi未接続"
        val notification = buildNotification("待受中: http://$ip:$port")

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)

        if (remoteServer == null) {
            val server = LocalRemoteServer(
                port = port,
                dispatcher = PageTurnAccessibilityService,
                assetProvider = AndroidWebAssetProvider(assets),
                onClientCountChanged = { count -> _connectedClients.value = count },
            )
            runCatching {
                server.start()
                remoteServer = server
                _serverPort.value = port
                _isRunning.value = true
            }.onFailure {
                stopServerAndSelf()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        remoteServer?.stop()
        remoteServer = null
        _isRunning.value = false
        _connectedClients.value = 0
        super.onDestroy()
    }

    private fun stopServerAndSelf() {
        remoteServer?.stop()
        remoteServer = null
        _isRunning.value = false
        _connectedClients.value = 0
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RemoteForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "futonflip_server_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "com.futonflip.action.START_SERVER"
        private const val ACTION_STOP = "com.futonflip.action.STOP_SERVER"
        private const val EXTRA_PORT = "extra_port"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _connectedClients = MutableStateFlow(0)
        val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

        private val _serverPort = MutableStateFlow(AppConfig.DEFAULT_SERVER_PORT)
        val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

        fun start(context: Context, port: Int = AppConfig.DEFAULT_SERVER_PORT) {
            val intent = Intent(context, RemoteForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, RemoteForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
