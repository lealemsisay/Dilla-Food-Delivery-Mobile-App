package com.dilla.food.messaging

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dilla.food.MainActivity
import com.dilla.food.R

/**
 * Creates the notification channels, tracks the one-time permission request
 * and displays FCM messages in the Android notification bar.
 */
object NotificationHelper {

    const val CHANNEL_ORDERS = "dilla_orders"
    const val CHANNEL_ACCOUNT = "dilla_account"

    const val EXTRA_ORDER_ID = "orderId"
    const val EXTRA_DESTINATION = "destination"
    const val DESTINATION_ORDERS = "orders"
    const val DESTINATION_NOTIFICATIONS = "notifications"

    private const val CHANNEL_ORDERS_NAME = "Order updates"
    private const val CHANNEL_ORDERS_DESCRIPTION = "Order status, rider and delivery updates"
    private const val CHANNEL_ACCOUNT_NAME = "Account updates"
    private const val CHANNEL_ACCOUNT_DESCRIPTION = "Application approvals, account and group invites"

    private const val PREFS = "dilla_prefs"
    private const val PREF_PERMISSION_REQUESTED = "notification_permission_requested"
    private const val PREF_FCM_TOKEN = "fcm_token"

    /** How long an identical notification is suppressed as a duplicate. */
    private const val DEDUPE_WINDOW_MS = 90_000L
    private const val DEDUPE_MAX_ENTRIES = 50

    private val recentNotifications = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > DEDUPE_MAX_ENTRIES
    }

    fun ensureChannel(context: Context) {
        ensureChannels(context)
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ORDERS, CHANNEL_ORDERS_NAME, NotificationManager.IMPORTANCE_HIGH)
                .apply { description = CHANNEL_ORDERS_DESCRIPTION }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ACCOUNT, CHANNEL_ACCOUNT_NAME, NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = CHANNEL_ACCOUNT_DESCRIPTION }
        )
    }

    /** Runtime permission check (Android 13+); always true on older versions. */
    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    /** Whether the user currently accepts notifications (permission + app switch). */
    fun canPostNotifications(context: Context): Boolean =
        hasPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * True only when the Android 13+ permission dialog has never been shown
     * from this app. After the first attempt the flag is stored so the dialog
     * is not repeated on every launch or after a denial.
     */
    fun shouldRequestPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasPermission(context) &&
            !prefs(context).getBoolean(PREF_PERMISSION_REQUESTED, false)

    fun markPermissionRequested(context: Context) {
        prefs(context).edit().putBoolean(PREF_PERMISSION_REQUESTED, true).apply()
    }

    /** Opens this app's notification settings so the user can enable them later. */
    fun openNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${context.packageName}"))
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun storeFcmToken(context: Context, token: String) {
        prefs(context).edit().putString(PREF_FCM_TOKEN, token).apply()
    }

    fun storedFcmToken(context: Context): String? =
        prefs(context).getString(PREF_FCM_TOKEN, null)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True when the same notification was already shown recently (or re-shown for the same order). */
    private fun isDuplicate(key: String): Boolean {
        synchronized(recentNotifications) {
            val now = System.currentTimeMillis()
            val last = recentNotifications[key]
            if (last != null && now - last < DEDUPE_WINDOW_MS) return true
            recentNotifications[key] = now
            return false
        }
    }

    /**
     * Display a notification in the system bar.
     *
     * The notification id is stable per order so an order update replaces its
     * previous notification instead of stacking duplicates. Returns true when
     * the notification was posted.
     */
    @SuppressLint("MissingPermission") // canPostNotifications() performs the real check.
    fun show(
        context: Context,
        title: String,
        body: String,
        orderId: String? = null,
        destination: String? = null,
        channelId: String = CHANNEL_ORDERS
    ): Boolean {
        ensureChannels(context)
        if (!canPostNotifications(context)) return false
        if (isDuplicate("$channelId|$title|$body|${orderId.orEmpty()}")) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            orderId?.let { putExtra(EXTRA_ORDER_ID, it) }
            destination?.let { putExtra(EXTRA_DESTINATION, it) }
        }
        val notificationId = orderId?.hashCode() ?: "$title|$body".hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        return true
    }
}
