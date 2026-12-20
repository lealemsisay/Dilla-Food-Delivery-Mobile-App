package com.dilla.food.messaging

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives Firebase Cloud Messaging pushes and token refreshes.
 *
 * Every incoming message is stored in the signed-in user's notification
 * history (`users/{uid}/notifications`) even when the system permission is
 * denied, and is then shown in the notification bar through
 * [NotificationHelper]. Data-only messages fall back to the `title`/`body`
 * (or `message`) data keys.
 */
class DillaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Keep the latest token locally so it can be registered after the
        // next sign-in even when no user is signed in right now.
        NotificationHelper.storeFcmToken(this, token)
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull() ?: return
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .set(
                mapOf(
                    "fcmToken" to token,
                    "fcmUpdatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data
        val notification = message.notification
        val title = notification?.title
            ?: data["title"]
            ?: "Dilla Food Delivery"
        val body = notification?.body
            ?: data["body"]
            ?: data["message"]
        val orderId = data["orderId"]
        val type = data["type"] ?: "OrderUpdate"

        if (!body.isNullOrBlank()) {
            persistToHistory(title, body, orderId, type)
        }

        // Order alerts can be muted from Profile > Notification Preferences.
        val orderAlertsEnabled = getSharedPreferences("dilla_prefs", MODE_PRIVATE)
            .getBoolean("order_alerts_enabled", true)
        if (type !in ACCOUNT_TYPES && !orderAlertsEnabled) return

        NotificationHelper.show(
            context = this,
            title = title,
            body = body ?: return,
            orderId = orderId,
            channelId = if (type in ACCOUNT_TYPES) {
                NotificationHelper.CHANNEL_ACCOUNT
            } else {
                NotificationHelper.CHANNEL_ORDERS
            }
        )
    }

    /** Store the push in `users/{uid}/notifications` so history survives restarts. */
    private fun persistToHistory(title: String, body: String, orderId: String?, type: String) {
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull() ?: return
        val id = "notif_${System.currentTimeMillis()}"
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .collection("notifications")
            .document(id)
            .set(
                mapOf(
                    "id" to id,
                    "userId" to uid,
                    "title" to title,
                    "message" to body,
                    "timestamp" to "Just Now",
                    "isRead" to false,
                    "orderId" to orderId,
                    "type" to type,
                    "createdAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
    }

    private companion object {
        val ACCOUNT_TYPES = setOf(
            "ApplicationApproved",
            "ApplicationRejected",
            "AccountUpdate",
            "GroupInvite"
        )
    }
}
