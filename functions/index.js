const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

/**
 * Connectivity check used by the debug Firebase diagnostics screen.
 * Requires an authenticated caller so it cannot be used anonymously.
 */
exports.ping = onCall({ region: "us-central1" }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in before calling ping.");
  }
  return {
    message: "pong",
    uid: request.auth.uid,
    at: Date.now()
  };
});

/**
 * Push order status / rider changes to the customer and the assigned rider.
 *
 * Sends an FCM notification to every stored `users/{uid}.fcmToken` and writes
 * the same message into `users/{uid}/notifications` so the history survives a
 * reinstall. Deploy with: firebase deploy --only functions
 */
exports.notifyOrderUpdate = onDocumentWritten("orders/{orderId}", async (event) => {
  const before = event.data?.before?.data();
  const after = event.data?.after?.data();
  if (!after) return;

  const statusChanged = before?.status !== after.status;
  const riderChanged = before?.riderUid !== after.riderUid;
  if (!statusChanged && !riderChanged) return;

  const orderId = event.params.orderId;
  const db = getFirestore();
  const recipients = [...new Set([after.userId, after.riderUid].filter(Boolean))];
  if (!recipients.length) return;

  const title = `Order #${orderId} update`;
  const body = riderChanged && after.riderName
    ? `Rider ${after.riderName} was assigned to your order (${after.status || "updated"}).`
    : `Your order status is now: ${after.status || "updated"}.`;

  const tokens = [];
  for (const uid of recipients) {
    const userSnap = await db.collection("users").doc(uid).get();
    const token = userSnap.get("fcmToken");
    if (token) tokens.push(token);
    await db.collection("users").doc(uid).collection("notifications").add({
      id: `notif_${Date.now()}_${uid}`,
      userId: uid,
      title,
      message: body,
      timestamp: "Just Now",
      isRead: false,
      orderId,
      type: "OrderUpdate",
      createdAt: Date.now()
    });
  }

  if (!tokens.length) return;
  await getMessaging().sendEachForMulticast({
    tokens,
    notification: { title, body },
    data: { orderId, type: "OrderUpdate" },
    android: { priority: "high" }
  });
});
