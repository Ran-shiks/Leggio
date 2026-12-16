package app.leggio.hosting

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import app.leggio.MainActivity
import app.leggio.R
import app.leggio.core.port.AppVersionProvider
import app.leggio.core.port.BatteryOptimisationAdvisor
import app.leggio.core.port.IdleNotifier

/** PowerManager.isIgnoringBatteryOptimizations plus the two system intents (US-5.05). */
class AndroidBatteryAdvisor(
    private val context: Context,
) : BatteryOptimisationAdvisor {
    override fun isIgnoringOptimisations(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    @SuppressLint("BatteryLife")
    override fun openSystemRequest() {
        open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
    }

    override fun openSystemSettings() {
        open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun open(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/**
 * The idle warning: a notification "The server will stop in 2 minutes" with the action "Keep running"
 * (a broadcast to `ServerActionReceiver`, which calls `IdleShutdownService.keepRunning()`).
 */
class AndroidIdleNotifier(
    private val context: Context,
) : IdleNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun warn(inSeconds: Int) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_IDLE, context.getString(R.string.channel_idle), NotificationManager.IMPORTANCE_HIGH),
        )
        val keep =
            PendingIntent.getBroadcast(
                context,
                ID_IDLE,
                Intent(context, ServerActionReceiver::class.java).setAction(ServerActionReceiver.ACTION_KEEP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val open =
            PendingIntent.getActivity(
                context,
                ID_IDLE,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_IDLE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_idle_warning))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.notification_keep_running), keep)
                .build()
        runCatching { manager.notify(ID_IDLE, notification) }
    }

    override fun clear() {
        manager.cancel(ID_IDLE)
    }

    private companion object {
        const val ID_IDLE = 3002
        const val CHANNEL_IDLE = "idle"
    }
}

/** `PackageInfo.versionName` of the app. */
class AndroidAppVersion(
    private val context: Context,
) : AppVersionProvider {
    override fun appVersion(): String =
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
}
