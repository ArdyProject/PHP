package com.dev.phpserver

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class ServerForegroundService : Service() {
    companion object {
        const val CHANNEL_ID = "pocket_php_server_channel_v2"
        const val NOTIF_ID = 101
        const val ACTION_START = "ACTION_START_SERVER"
        const val ACTION_STOP = "ACTION_STOP_SERVER"
        const val ACTION_REFRESH = "ACTION_REFRESH_NOTIFICATION"

        fun start(context: Context) {
            val intent = Intent(context, ServerForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ServerForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun refreshNotification(context: Context) {
            try {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    return
                }
                if (ServerManager.isPhpRunning.value || ServerManager.isMysqlRunning.value) {
                    createNotificationChannel(context)
                    nm.notify(NOTIF_ID, createNotification(context))
                }
            } catch (_: Exception) {
            }
        }

        private fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Status Server PHP & MySQL",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Menampilkan status server PHP & MySQL dan tombol Berhenti di bar notifikasi"
                        setSound(null, null)
                        enableVibration(false)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        private fun createNotification(context: Context): Notification {
            val phpPort = ServerManager.getPhpPort(context)
            val mysqlPort = ServerManager.getMysqlPort(context)
            val phpActive = ServerManager.isPhpRunning.value
            val mysqlActive = ServerManager.isMysqlRunning.value
            val docRoot = ServerManager.documentRoot.value

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val stopServiceIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, ServerForegroundService::class.java).apply {
                    action = ACTION_STOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openBrowserIntent = PendingIntent.getActivity(
                context,
                2,
                Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$phpPort")),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val phpLabel = if (phpActive) "PHP :$phpPort (Aktif)" else "PHP (Mati)"
            val mysqlLabel = if (mysqlActive) "MySQL :$mysqlPort (Aktif)" else "MySQL (Mati)"
            val summaryText = "$phpLabel • $mysqlLabel"
            val expandedText = "$summaryText\nRoot: $docRoot\nServer tetap berjalan walau aplikasi ditutup. Tekan 'Berhenti' untuk mematikan."

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("PocketPHP & MySQL Server")
                .setContentText(summaryText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentIntent(openAppIntent)
                .addAction(android.R.drawable.ic_media_pause, "Berhenti", stopServiceIntent)
                .addAction(android.R.drawable.ic_menu_view, "Buka Web", openBrowserIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ServerManager.addLog("SYS", "Server dihentikan melalui tombol Berhenti di notifikasi.")
                ServerManager.stopAll()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                refreshNotification(this)
            }
            else -> {
                createNotificationChannel(this)
                ServerManager.init(this)
                val notification = createNotification(this)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    startForeground(NOTIF_ID, notification)
                }
                acquireWakeLock()
                ServerManager.startAll(this)
                refreshNotification(this)
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Pastikan service & notifikasi tetap bertahan saat aplikasi di-swipe dari Recent Apps
        if (ServerManager.isPhpRunning.value || ServerManager.isMysqlRunning.value) {
            refreshNotification(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketPhpServer::ServerWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(24 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && ServerManager.isAutoStartEnabled(context)) {
            ServerForegroundService.start(context)
        }
    }
}
