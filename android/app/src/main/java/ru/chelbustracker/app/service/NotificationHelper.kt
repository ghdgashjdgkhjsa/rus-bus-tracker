package ru.chelbustracker.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.chelbustracker.app.MainActivity
import ru.chelbustracker.app.data.AlertKind
import ru.chelbustracker.app.data.AlertTriggerEvent

object NotificationHelper {
    const val CHANNEL_ALERTS_HIGH = "bus_alerts_high"
    const val CHANNEL_MONITOR_FG = "bus_monitor_fg"
    const val FG_NOTIFICATION_ID = 1001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS_HIGH,
            "Уведомления о прибытии транспорта",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Оповещения, когда автобус будет через X минут или уже подъезжает"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 120, 250)
            setSound(soundUri, audioAttrs)
        }

        val fgChannel = NotificationChannel(
            CHANNEL_MONITOR_FG,
            "Фоновое отслеживание автобусов",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Показывает, что активны уведомления о приближении транспорта"
            setShowBadge(false)
        }

        manager.createNotificationChannel(alertChannel)
        manager.createNotificationChannel(fgChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildMonitorNotification(context: Context, activeCount: Int, statusText: String): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, BusMonitorService::class.java).apply {
            action = BusMonitorService.ACTION_STOP_MONITOR
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_MONITOR_FG)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("ЧелБус: активных уведомлений — $activeCount")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopPending)
            .build()
    }

    fun showArrivalAlert(context: Context, event: AlertTriggerEvent) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_FOCUS_STOP_ID, event.stopId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            event.alertId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isArriving = event.kind == AlertKind.ARRIVING_NOW
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS_HIGH)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setVibrate(
                if (isArriving) longArrayOf(0, 350, 150, 350, 150, 350)
                else longArrayOf(0, 250, 120, 250)
            )
            .setContentIntent(openPending)
            .build()

        val id = ("${event.alertId}_${event.vehicleId}_${event.kind.name}").hashCode()
        NotificationManagerCompat.from(context).notify(id, notif)
    }

    fun showTestNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            9999,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS_HIGH)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Тест: Автобус №18 через 3 мин")
            .setContentText("Уведомления работают! Остановка «Площадь Революции» (~950 м)")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 250, 120, 250))
            .setContentIntent(openPending)
            .build()

        NotificationManagerCompat.from(context).notify(9999, notif)
    }
}
