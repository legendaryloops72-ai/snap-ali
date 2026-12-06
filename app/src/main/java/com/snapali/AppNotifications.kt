package com.snapali

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

internal object AppNotifications {
    private const val CHANNEL_ID = "snapali_downloads"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تنزيلات Snap Ali", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "إشعارات اكتمال التنزيلات"
                }
            )
        }
    }

    fun completed(context: Context, success: Boolean, filename: String) {
        val prefs = context.getSharedPreferences("snapali_preferences", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("notify_done", false)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return

        createChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (success) "اكتمل تنزيل Snap Ali" else "تعذر تنزيل الوسائط")
            .setContentText(filename)
            .setAutoCancel(true)
            .build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }
}
