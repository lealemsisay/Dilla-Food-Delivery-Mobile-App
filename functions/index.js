const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");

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
