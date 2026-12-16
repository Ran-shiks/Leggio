package app.leggio.hosting

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.leggio.MainActivity
import app.leggio.R
import app.leggio.core.model.ApprovalRequest
import app.leggio.core.model.ServerStatus
import app.leggio.core.port.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Posts the notifications of the server: "Server running" (ongoing, Stop, running time) and "New device wants to enter"
 * (Admin, Reject). It observes the controller and the inbox, so it works the same with a fake controller (UI tests)
 * and with the foreground service, which uses [serverNotification] for its own first notification.
 */
class ServerNotifier(
    private val context: Context,
    private val scope: CoroutineScope,
    private val status: StateFlow<ServerStatus>,
    private val inbox: ApprovalInbox,
    private val clock: Clock,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val shown = mutableSetOf<String>()

    fun start() {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVER, context.getString(R.string.channel_server), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_APPROVALS, context.getString(R.string.channel_approvals), NotificationManager.IMPORTANCE_HIGH),
        )
        scope.launch {
            status.collect { current ->
                if (current.running) post(current) else manager.cancel(ID_SERVER)
            }
        }
        scope.launch {
            while (true) {
                delay(REFRESH_MS)
                status.value.takeIf { it.running }?.let { post(it) }
            }
        }
        scope.launch { inbox.pending.collect { showApprovals(it) } }
    }

    private fun post(current: ServerStatus) {
        runCatching { manager.notify(ID_SERVER, serverNotification(current)) }
    }

    fun serverNotification(current: ServerStatus): Notification {
        val minutes = ((clock.now() - (current.startedAt ?: clock.now())) / 60_000L).coerceAtLeast(0).toInt()
        return NotificationCompat
            .Builder(context, CHANNEL_SERVER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_server_running))
            .setContentText(context.getString(R.string.server_running_for, minutes))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, context.getString(R.string.notification_stop), action(ServerActionReceiver.ACTION_STOP, null, ID_SERVER))
            .build()
    }

    private fun showApprovals(requests: List<ApprovalRequest>) {
        val ids = requests.map { it.id }.toSet()
        (shown - ids).forEach { manager.cancel(approvalId(it)) }
        shown.retainAll(ids)
        requests.filter { shown.add(it.id) }.forEach { request ->
            val text = context.getString(R.string.approval_notification_text, request.label, request.remoteAddress)
            val notification =
                NotificationCompat
                    .Builder(context, CHANNEL_APPROVALS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.approval_title))
                    .setContentText(text)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setAutoCancel(true)
                    .setContentIntent(openApp())
                    .addAction(
                        0,
                        context.getString(R.string.approval_admin),
                        action(ServerActionReceiver.ACTION_ADMIN, request.id, approvalId(request.id)),
                    ).addAction(
                        0,
                        context.getString(R.string.approval_guest),
                        action(ServerActionReceiver.ACTION_GUEST, request.id, approvalId(request.id) + GUEST_OFFSET),
                    ).addAction(
                        0,
                        context.getString(R.string.approval_reject),
                        action(ServerActionReceiver.ACTION_REJECT, request.id, approvalId(request.id)),
                    ).build()
            runCatching { manager.notify(approvalId(request.id), notification) }
        }
    }

    private fun approvalId(requestId: String) = ID_APPROVAL_BASE + (requestId.hashCode() and 0xffff)

    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun action(
        name: String,
        requestId: String?,
        code: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, ServerActionReceiver::class.java).setAction(name).putExtra(ServerActionReceiver.EXTRA_REQUEST, requestId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_SERVER = "server"
        const val CHANNEL_APPROVALS = "approvals"
        const val ID_SERVER = 3001
        private const val ID_APPROVAL_BASE = 4000
        private const val GUEST_OFFSET = 100_000
        private const val REFRESH_MS = 30_000L
    }
}

/** Notification buttons: Stop, Admin, Reject. Work runs in the application scope, off the main thread. */
class ServerActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val container = (context.applicationContext as app.leggio.LeggioApplication).container
        val requestId = intent.getStringExtra(EXTRA_REQUEST)
        container.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            when (intent.action) {
                ACTION_STOP -> container.serverController.stop()
                ACTION_ADMIN -> requestId?.let { container.access.approveAsAdmin(it) }
                ACTION_GUEST -> requestId?.let { container.guests.approveAsGuest(it) }
                ACTION_REJECT -> requestId?.let { container.access.reject(it) }
                ACTION_KEEP -> container.idle.keepRunning()
            }
            requestId?.let { container.approvalInbox.requestClosed(it) }
        }
    }

    companion object {
        const val ACTION_STOP = "app.leggio.action.STOP"
        const val ACTION_ADMIN = "app.leggio.action.APPROVE_ADMIN"
        const val ACTION_GUEST = "app.leggio.action.APPROVE_GUEST"
        const val ACTION_REJECT = "app.leggio.action.REJECT"
        const val ACTION_KEEP = "app.leggio.action.KEEP_RUNNING"
        const val EXTRA_REQUEST = "request"
    }
}
