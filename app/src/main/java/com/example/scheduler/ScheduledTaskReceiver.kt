package com.example.scheduler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.MayaLocalRepository
import com.example.data.TaskActionType
import com.example.data.TaskStatus

class ScheduledTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        val actionTypeName = intent.getStringExtra(EXTRA_ACTION_TYPE) ?: TaskActionType.REMINDER.name
        val label = intent.getStringExtra(EXTRA_LABEL) ?: "Maya Scheduled Task"
        val targetPhone = intent.getStringExtra(EXTRA_TARGET_PHONE).orEmpty()
        val messageText = intent.getStringExtra(EXTRA_MESSAGE_TEXT).orEmpty()
        val appPackage = intent.getStringExtra(EXTRA_APP_PACKAGE).orEmpty()

        val repo = MayaLocalRepository.getInstance(context)
        val existing = repo.getTaskById(taskId)
        if (existing != null && existing.status != TaskStatus.PENDING) {
            return
        }
        repo.updateTaskStatus(taskId, TaskStatus.EXECUTED)

        val actionType = runCatching { TaskActionType.valueOf(actionTypeName) }
            .getOrDefault(TaskActionType.REMINDER)

        val actionIntent = ScheduledTaskManager.buildActionIntent(
            context = context,
            actionType = actionType,
            targetPhone = targetPhone,
            messageText = messageText,
            appPackage = appPackage
        ) ?: Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

        // Post high-priority notification with instant tap-to-execute PendingIntent
        showTaskNotification(context, taskId.hashCode(), label, actionIntent)

        // Broadcast to foreground ViewModel if Maya is currently open
        val broadcast = Intent(ACTION_TASK_TRIGGERED).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_TASK_ID, taskId)
        }
        context.sendBroadcast(broadcast)
    }

    private fun showTaskNotification(
        context: Context,
        notificationId: Int,
        label: String,
        actionIntent: Intent
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.scheduler_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            actionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Maya • समय पूरा हो गया!")
            .setContentText(label)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSound(alarmSound)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "अभी चलाएँ", pendingIntent)
            .build()

        runCatching { nm.notify(notificationId, notification) }
    }

    companion object {
        const val CHANNEL_ID = "maya_scheduled_tasks_channel"
        const val ACTION_TASK_TRIGGERED = "com.akshay.maya.cyberorb.TASK_TRIGGERED"
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_ACTION_TYPE = "extra_action_type"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_TARGET_PHONE = "extra_target_phone"
        const val EXTRA_MESSAGE_TEXT = "extra_message_text"
        const val EXTRA_APP_PACKAGE = "extra_app_package"
    }
}
