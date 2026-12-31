package ru.chelbustracker.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.chelbustracker.app.data.TransitRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BusMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private lateinit var repository: TransitRepository

    override fun onCreate() {
        super.onCreate()
        repository = TransitRepository(this)
        NotificationHelper.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_MONITOR) {
            // Disable all enabled alert rules when user taps "Остановить" in notification
            val disabled = repository.loadAlertRules().map { it.copy(enabled = false) }
            repository.saveAlertRules(disabled)
            sendBroadcast(Intent(ACTION_ALERTS_DISABLED).setPackage(packageName))
            stopSelf()
            return START_NOT_STICKY
        }

        val activeCount = repository.loadAlertRules().count { it.enabled }
        if (activeCount == 0) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat(activeCount, "Отслеживаем приближение транспорта...")
        startPollingLoop()
        return START_STICKY
    }

    private fun startForegroundCompat(activeCount: Int, statusText: String) {
        val notification = NotificationHelper.buildMonitorNotification(this, activeCount, statusText)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.FG_NOTIFICATION_ID,
            notification,
            fgType
        )
    }

    private fun startPollingLoop() {
        if (pollJob?.isActive == true) return
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        pollJob = serviceScope.launch {
            repository.ensureStaticLoadedForBackground()

            while (isActive) {
                val rules = repository.loadAlertRules()
                val activeCount = rules.count { it.enabled }
                if (activeCount == 0) {
                    stopSelf()
                    break
                }

                val poll = repository.refreshGpsAndEvaluateAlerts(rules)
                poll.events.forEach { event ->
                    NotificationHelper.showArrivalAlert(this@BusMonitorService, event)
                }

                val statusText = if (poll.error == null) {
                    "Обновлено ${timeFmt.format(Date())} • машин: ${poll.vehiclesCount}"
                } else {
                    "Ожидание связи..."
                }
                startForegroundCompat(activeCount, statusText)

                delay(POLL_INTERVAL_MS)
            }
        }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_MONITOR = "ru.chelbustracker.app.action.START_MONITOR"
        const val ACTION_STOP_MONITOR = "ru.chelbustracker.app.action.STOP_MONITOR"
        const val ACTION_ALERTS_DISABLED = "ru.chelbustracker.app.action.ALERTS_DISABLED"
        private const val POLL_INTERVAL_MS = 15_000L

        fun syncState(context: Context, activeAlertsCount: Int) {
            val intent = Intent(context, BusMonitorService::class.java)
            if (activeAlertsCount > 0) {
                intent.action = ACTION_START_MONITOR
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
