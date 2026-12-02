package com.ngstudio.lumosort.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ngstudio.lumosort.BuildConfig
import com.ngstudio.lumosort.MainActivity
import com.ngstudio.lumosort.R

/**
 * Push notifications (Firebase Cloud Messaging).
 *
 * Every install subscribes to the topic [TOPIC_ALL], so a message sent from the Firebase console
 * (Messaging → New campaign → Notifications, target: Topic "all") reaches all players.
 * Debug builds also join [TOPIC_DEBUG] so you can test on your own phone without reaching players.
 * While the app is in the background Android shows the message itself (channel + icon from the manifest);
 * while it is open, [LumoMessagingService] shows it.
 */
object Push {
    const val CHANNEL = "news"
    const val TOPIC_ALL = "all"
    const val TOPIC_DEBUG = "debug"

    fun init(ctx: Context) {
        createChannel(ctx)
        runCatching {
            val fm = FirebaseMessaging.getInstance()
            syncTopics()
            if (BuildConfig.DEBUG) {
                fm.subscribeToTopic(TOPIC_DEBUG)
                // the token lets you target just this phone from the Firebase console ("Send test message")
                fm.token.addOnSuccessListener { android.util.Log.i("LumoPush", "FCM token: $it") }
            }
        }
    }

    /** Follows Settings → "Game news": joins or leaves the broadcast topic. */
    fun syncTopics() {
        runCatching {
            val fm = FirebaseMessaging.getInstance()
            if (Store.settings.pushNews) fm.subscribeToTopic(TOPIC_ALL) else fm.unsubscribeFromTopic(TOPIC_ALL)
        }
    }

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.push_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }

    internal fun show(ctx: Context, title: String?, body: String?) {
        if (title.isNullOrBlank() && body.isNullOrBlank()) return
        if (Reminder.needsPermission(ctx)) return
        createChannel(ctx)
        val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setColor(0xFFFFC93C.toInt())
            .setContentTitle(title ?: ctx.getString(R.string.app_name))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify((System.currentTimeMillis() % 100_000).toInt() + 10_000, n) }
    }
}

class LumoMessagingService : FirebaseMessagingService() {
    /** Called for messages that arrive while the app is open (and for data-only messages). */
    override fun onMessageReceived(message: RemoteMessage) {
        if (!Store.settings.pushNews) return
        val n = message.notification
        Push.show(this, n?.title ?: message.data["title"], n?.body ?: message.data["body"])
    }

    override fun onNewToken(token: String) {
        if (BuildConfig.DEBUG) android.util.Log.i("LumoPush", "new FCM token: $token")
    }
}
