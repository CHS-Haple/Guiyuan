package com.chaners.guiyuan.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.MainActivity
import com.chaners.guiyuan.R

/** Keeps an explicitly requested manual observation runnable outside the app page. */
internal class PerformanceCaptureService : Service() {
    private var token: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = intent?.getStringExtra(EXTRA_TOKEN)
        val session = (application as GyApplication).performanceSession
        if (request == null || !session.foreground.accepts(request)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            token = request
            session.foreground.ready(request, true)
        } catch (_: RuntimeException) {
            session.foreground.ready(request, false)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        val channel = NotificationChannel(CHANNEL, getString(R.string.performance_test_title), NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
        val content = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_material_symbol_speed)
            .setContentTitle(getString(R.string.performance_capture_running))
            .setContentText(getString(R.string.performance_manual_notification))
            .setContentIntent(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    override fun onDestroy() {
        val request = token
        token = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (request != null) (application as GyApplication).performanceSession.foreground.lost(request)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "performance_capture"
        private const val EXTRA_TOKEN = "performance.capture.token"
        private const val NOTIFICATION_ID = 701

        fun start(context: Context, token: String) {
            context.startForegroundService(Intent(context, PerformanceCaptureService::class.java).putExtra(EXTRA_TOKEN, token))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PerformanceCaptureService::class.java))
        }
    }
}
