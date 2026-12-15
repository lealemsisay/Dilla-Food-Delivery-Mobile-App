package com.dilla.food.messaging

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives Firebase Cloud Messaging pushes and token refreshes.
 *
 * A refreshed token is written to the signed-in user's `users/{uid}` profile
 * (the same field the repository uses). Incoming messages are shown through
 * [NotificationHelper]; data-only messages fall back to the `title`/`body`
 * (or `message`) data keys.
 */
class DillaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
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

        val notification = message.notification
        val title = notification?.title
            ?: message.data["title"]
            ?: "Dilla Food Delivery"
        val body = notification?.body
            ?: message.data["body"]
            ?: message.data["message"]
            ?: return

        NotificationHelper.show(
            context = this,
            title = title,
            body = body,
            orderId = message.data["orderId"]
        )
    }
}
