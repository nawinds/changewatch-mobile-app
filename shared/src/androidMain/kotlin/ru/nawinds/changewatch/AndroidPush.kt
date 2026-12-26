package ru.nawinds.changewatch

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import ru.nawinds.changewatch.shared.R

private const val channelId = "monitor_changes"
private const val logTag = "ChangeWatchPush"
private const val installationKey = "installationId"
private const val monitorKey = "monitorId"

@Composable
internal fun BoxScope.AndroidPushEffects(model: WatchModel, pushIntent: Intent?, consumePush: () -> Unit) {
    val activityContext = LocalContext.current
    val context = activityContext.applicationContext
    val installationId = model.session?.pushInstallationId
    val scope = rememberCoroutineScope()
    val snackbar = remember(installationId) { SnackbarHostState() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (installationId != null) AndroidPush.refresh(context, installationId)
    }

    LifecycleResumeEffect(installationId) {
        if (installationId != null) {
            AndroidPush.ensureChannel(context)
            val preferences = context.getSharedPreferences("changewatch_push", Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !preferences.getBoolean("permissionAsked", false)
            ) {
                preferences.edit().putBoolean("permissionAsked", true).apply()
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                AndroidPush.refresh(context, installationId)
            }
        }
        val notifications = scope.launch {
            AndroidPush.receivedChanges.collectLatest { change ->
                if (change.installationId != installationId) return@collectLatest
                val result = snackbar.showSnackbar(
                    message = change.foregroundMessage(activityContext),
                    actionLabel = activityContext.getString(R.string.notification_open),
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    snapshotFlow { model.busy }.first { it == null }
                    if (model.session?.pushInstallationId == installationId) model.openPushHistory(change.monitorId)
                }
            }
        }
        onPauseOrDispose { notifications.cancel() }
    }

    SnackbarHost(
        hostState = snackbar,
        modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 680.dp).padding(horizontal = 12.dp),
    )

    val busy = model.busy
    LaunchedEffect(pushIntent, installationId, busy) {
        if (pushIntent == null || busy != null) return@LaunchedEffect
        val monitorId = pushIntent.getStringExtra(monitorKey).asUuid()
        if (installationId != null && pushIntent.getStringExtra(installationKey) == installationId && monitorId != null) {
            model.openPushHistory(monitorId)
        }
        consumePush()
    }
}

internal data class ReceivedChange(
    val installationId: String,
    val monitorId: String,
    val monitorName: String?,
    val columns: String?,
) {
    fun body(context: Context): String =
        columns?.let { context.getString(R.string.notification_columns, it) }
            ?: context.getString(R.string.notification_change)

    fun foregroundMessage(context: Context): String {
        val body = body(context)
        return monitorName?.let { context.getString(R.string.notification_summary, it, body) } ?: body
    }
}

internal object AndroidPush {
    val receivedChanges = MutableSharedFlow<ReceivedChange>(extraBufferCapacity = 1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channelId, context.getString(R.string.notification_channel_changes), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun isEnabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(channelId)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun refresh(context: Context, installationId: String) {
        if (isEnabled(context)) {
            FirebaseMessaging.getInstance().register().addOnFailureListener {
                Log.w(logTag, "Firebase registration failed: ${it.javaClass.simpleName}")
            }
        } else {
            queueSync(context, installationId, null)
        }
    }

    fun queueSync(context: Context, installationId: String, fid: String?) {
        val work = OneTimeWorkRequestBuilder<PushInstallationWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(installationKey to installationId, "fid" to fid))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(installationId), ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }

    fun sessionCleared(context: Context, session: Session?) {
        context.getSystemService(NotificationManager::class.java).cancelAll()
        val installationId = session?.pushInstallationId ?: return
        val cancellation = WorkManager.getInstance(context).cancelUniqueWork(workName(installationId))
        cancellation.result.addListener({
            scope.launch {
                val api = ChangeWatchApi()
                try {
                    api.syncPushInstallation(session, null)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Log.w(logTag, "Could not unregister signed-out installation")
                } finally {
                    api.close()
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun workName(installationId: String) = "push-sync-$installationId"
}

class PushInstallationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val session = AndroidSessionStorage(applicationContext).readPushSession() ?: return Result.success()
        val installationId = session.pushInstallationId ?: return Result.success()
        if (installationId != inputData.getString(installationKey)) return Result.success()
        val fid = if (AndroidPush.isEnabled(applicationContext)) {
            inputData.getString("fid") ?: return Result.success()
        } else {
            null
        }
        val api = ChangeWatchApi()
        return try {
            api.syncPushInstallation(session, fid)
            Log.i(logTag, if (fid != null) "FCM installation synchronized" else "FCM installation removed")
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ApiFailure) {
            Log.w(logTag, "Push synchronization returned HTTP ${failure.status}")
            if ((failure.status >= 500 || failure.status == 429) && runAttemptCount < 5) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (_: Exception) {
            if (runAttemptCount < 5) Result.retry() else Result.success()
        } finally {
            api.close()
        }
    }
}

class ChangeWatchMessagingService : FirebaseMessagingService() {
    override fun onRegistered(installationId: String) {
        val id = AndroidSessionStorage(this).readPushSession()?.pushInstallationId ?: return
        AndroidPush.queueSync(this, id, installationId)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val payload = message.data
        if (payload["version"] != "1" || payload["kind"] != "MONITOR_CHANGE") return
        val sessionId = AndroidSessionStorage(this).readPushSession()?.pushInstallationId ?: return
        if (payload[installationKey] != sessionId) return
        val notificationId = payload["notificationId"].asUuid() ?: return
        val monitorId = payload[monitorKey].asUuid() ?: return
        val change = ReceivedChange(
            sessionId,
            monitorId,
            payload["monitorName"]?.takeIf(String::isNotBlank),
            payload["columns"]?.takeIf(String::isNotBlank),
        )
        AndroidPush.ensureChannel(this)
        if (!AndroidPush.isEnabled(this)) return

        val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            data = Uri.Builder().scheme("changewatch").authority("push").appendPath(notificationId).build()
            putExtra(installationKey, sessionId)
            putExtra(monitorKey, monitorId)
        } ?: return
        val open = PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val appName = applicationInfo.loadLabel(packageManager)
        val body = change.body(this)
        val publicNotification = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_monitor_change)
            .setContentTitle(appName)
            .setContentText(getString(R.string.notification_change))
            .build()
        val notification = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_monitor_change)
            .setContentTitle(change.monitorName ?: appName)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(notificationId, 0, notification)
        AndroidPush.receivedChanges.tryEmit(change)
        Log.i(logTag, "FCM change notification displayed")
    }
}

private fun String?.asUuid(): String? =
    this?.let { runCatching { UUID.fromString(it).toString() }.getOrNull()?.takeIf { uuid -> uuid == it } }
