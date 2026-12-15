# Dilla Food Delivery - Phase 1 Firebase Console Checklist

This checklist is manual. The code and Gradle build do not perform any of these
Firebase Console or deployment actions.

Project: `dilla-food-delivery`
Android package / namespace: `com.dilla.food`
Config file: `app/google-services.json`

## 1. Confirm the Firebase project

1. Open https://console.firebase.google.com/project/dilla-food-delivery/overview
2. Confirm the project ID is exactly `dilla-food-delivery`.
3. Confirm the project is on the Spark or Blaze plan you intend to use.
4. Do not create a second Firebase project for this app.

## 2. Confirm the Android app registration

1. Open Project settings > Your apps.
2. Confirm an Android app exists with package name `com.dilla.food`.
3. Confirm the App ID in the console matches the `mobilesdk_app_id` in
   `app/google-services.json`.
4. If the app is missing or the App ID changed:
   - Register a new Android app with package `com.dilla.food`.
   - Download the new `google-services.json`.
   - Replace `app/google-services.json`.
   - Rebuild the app.

## 3. Add SHA-1 and SHA-256 fingerprints

For the debug keystore on Windows:

```powershell
keytool -list -v -alias androiddebugkey `
  -keystore "$env:USERPROFILE\.android\debug.keystore" `
  -storepass android -keypass android
```

For a release keystore:

```powershell
keytool -list -v -alias <release-alias> `
  -keystore <path-to-release-keystore>
```

Copy the SHA-1 and SHA-256 values into:

Firebase Console > Project settings > Your apps > Android app > Add fingerprint

SHA-1/SHA-256 are required later for Google Sign-In, phone auth, App Check, and
other services. They are not required for the diagnostics built in Phase 1, but
record them now so the app registration is complete.

## 4. Confirm Firestore Database

1. Open Build > Firestore Database.
2. Create the database if it does not exist. Choose a location close to your
   users and start in production mode.
3. The canonical rules file is `firestore.rules` at the repository root.
4. Deploy only after reviewing the file:

```powershell
firebase login
firebase use dilla-food-delivery
firebase deploy --only firestore:rules --project dilla-food-delivery
```

5. In the console, open the Rules tab and confirm the deployed rules match
   `firestore.rules`.
6. `firebase.json` explicitly points Firestore to `firestore.rules`.

Current canonical collections:

- `users/{uid}` - profile; role/status can only be changed by an admin.
- `addresses/{id}` - private saved addresses, owner-only.
- `orders/{id}` - created by the owning customer; client updates are admin-only.
- `connection_tests/{id}` - debug-only round-trip check, owner-only.

Unfinished collections (restaurants, menus, zones, payments, audit logs) are
intentionally not granted access until their server-side design is implemented.

## 5. Confirm Authentication providers

1. Open Build > Authentication > Sign-in method.
2. Enable Email/Password for the later real login phase.
3. For Phase 1 diagnostics only, you may enable Anonymous. The app only offers
   anonymous sign-in inside the debug-only diagnostics screen.
4. Disable Anonymous before a production release; it is not the production
   authentication solution.
5. If Anonymous stays disabled, sign in with a real seeded test user before
   running the Firestore and Storage diagnostics.

## 6. Confirm the Storage bucket

1. Open Build > Storage.
2. Confirm the bucket exists. It should match the value in
   `app/google-services.json` (currently `dilla-food-delivery.firebasestorage.app`).
3. The canonical rules file is `storage.rules` at the repository root.
4. Deploy only after reviewing the file:

```powershell
firebase deploy --only storage --project dilla-food-delivery
```

5. Confirm the deployed rules match `storage.rules`.
6. Current paths:
   - `profile_photos/{uid}/...` - owner-only, images up to 5 MB.
   - `food_photos/{uid}/...` - signed-in read, owner-only write, up to 5 MB.
   - `verification_docs/{uid}/...` - owner-only, PDF/JPEG/PNG up to 10 MB.
   - `diagnostics/{uid}/...` - owner-only text, up to 64 KB, debug test only.

## 7. Verify the Android configuration

1. Confirm `app/google-services.json` is present.
2. Confirm the Google Services Gradle plugin is applied in `app/build.gradle.kts`.
3. Confirm the Firebase BoM is `33.1.2` and the required SDKs are present.
4. Rebuild after replacing `google-services.json`:

```powershell
.\gradlew clean :app:assembleDebug
```

## 8. Run the on-device diagnostics

1. Install the debug APK on a device or emulator with network access.
2. Sign in as Admin in the demo UI.
3. Open Admin > Settings > Developer Diagnostics > Open Firebase Diagnostics.
4. Tap Run All Checks.
5. If no Firebase user exists, use the explicitly debug-only anonymous sign-in
   button (after enabling Anonymous in the console).
6. Expected results with a complete console setup:
   - Firebase initialization: PASS for project `dilla-food-delivery`.
   - Authentication: PASS when a user is signed in.
   - Firestore connection: PASS only after the rules are deployed and the
     authenticated user can write/read/delete `connection_tests`.
   - Storage configuration: PASS only after the rules are deployed and the
     authenticated user can upload/download/delete `diagnostics/{uid}/...`.
   - FCM token retrieval: PASS only when Google Play services/network and the
     Firebase project are usable. The token value is never displayed.
   - Cloud Functions availability: SKIPPED/NOT CONFIGURED in Phase 1.

A build success or a green check is not proof that production Firebase is
ready. Complete the console steps and keep the runtime results from the device.

## 9. Do not deploy yet if...

- The console project ID is not `dilla-food-delivery`.
- `app/google-services.json` belongs to a different project.
- You have not reviewed `firestore.rules` and `storage.rules`.
- You are not ready to remove the debug-only `connection_tests` and
  `diagnostics` paths before a production release.

## 10. Actual results from the 2026-12-13 emulator run

Environment: Android emulator (API 37 image), network connected, debug APK,
package `com.dilla.food`. No Firebase Console action and no rules deployment
was performed before this run.

| Check | Result | Detail |
| --- | --- | --- |
| Firebase initialization | PASS | Default app initialized for project `dilla-food-delivery`. |
| Authentication | WARN / `NOT_AUTHENTICATED` | Auth service object exists, but no user is signed in. |
| Debug anonymous sign-in | FAIL / `CONFIGURATION_NOT_FOUND` | The Firebase project rejects anonymous sign-in with `CONFIGURATION_NOT_FOUND`. |
| Firestore connection | SKIPPED / `NOT_AUTHENTICATED` | Skipped because no user is signed in. |
| Storage configuration | SKIPPED / `NOT_AUTHENTICATED` | Skipped because no user is signed in. Bucket reported by the SDK: `dilla-food-delivery.firebasestorage.app`. |
| FCM token retrieval | PASS | Token retrieved with length 142. The token value is never displayed. |
| Cloud Functions availability | SKIPPED / `NOT_CONFIGURED` | The Functions SDK is not included in Phase 1. |

### Interpretation

- `CONFIGURATION_NOT_FOUND` is returned by Firebase Authentication itself
  (reproduced both on-device and through the Identity Toolkit REST endpoint),
  which means Authentication is not initialized/configured for the project.
  Enabling the Anonymous provider alone is not enough; open
  Build > Authentication in the Firebase Console and finish the initial setup.
- A direct request to
  `https://firebasestorage.googleapis.com/v0/b/dilla-food-delivery.firebasestorage.app/o`
  returned HTTP 404, and the legacy bucket name
  `dilla-food-delivery.appspot.com` also returned 404. The Storage bucket does
  not appear to be provisioned under either name. Create the default bucket in
  the console and confirm its name matches `google-services.json`.
- A direct Firestore REST request returned HTTP 403 `ACCESS_DENIED` from
  `firestore.googleapis.com`. This run cannot tell whether the database exists,
  whether the Firestore API/key is restricted, or whether the rules rejected the
  request. Complete the console setup and re-run the on-device diagnostic.
- FCM token retrieval succeeding only proves that the app is registered for
  messaging. It does not prove that Authentication, Firestore, or Storage are
  configured.

### Known build blocker in the working tree

**Resolved:** the three unused dependency lines are no longer present in
`app/build.gradle.kts`, so `:app:checkDebugAarMetadata` succeeds with AGP 8.5.2
and `compileSdk = 34`. The note below is kept for history.

At 11:42 local time an unrelated edit added these unused dependencies to
`app/build.gradle.kts`:

```kotlin
implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
implementation("androidx.credentials:credentials:1.6.0")
implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
```

Those libraries require Android Gradle Plugin 8.6.0+ and `compileSdk` 35+. The
project still uses AGP 8.5.2 and `compileSdk = 34`, so
`:app:checkDebugAarMetadata` fails with the current working tree. No Kotlin
source in the repository references those libraries yet. Remove them, or
upgrade AGP and `compileSdk` as a separate change. Do not mix that upgrade into
the Firebase Phase 1 change.

The Phase 1 code itself was verified with those three lines temporarily set
aside (and then restored byte-for-byte). Results: `:app:compileDebugKotlin`,
`:app:assembleDebug`, `testDebugUnitTest`, and `:app:lintDebug` all succeeded
with JDK 17 (Microsoft OpenJDK 17.0.21.1). There are no unit-test sources, so
`testDebugUnitTest` is `NO-SOURCE`. Lint reported 0 errors and 14 warnings.

## 11. Code follow-up (implemented after the Phase 1 report)

These items were implemented in the app code. They do not replace the Console
steps above; anything that needs project credentials is still listed as pending.

### Implemented

- **FCM receiving path.** Added `messaging/DillaMessagingService`
  (`onNewToken` writes the token to `users/{uid}`; `onMessageReceived` displays
  the push) and `messaging/NotificationHelper` (notification channel, runtime
  permission check, order deep link). The manifest now declares the service,
  the `POST_NOTIFICATIONS` permission, and the default channel. `MainActivity`
  creates the channel and requests the notification permission on Android 13+.
- **Firestore persistence for customer flows.** The session now loads saved
  addresses and orders from Firestore, and the app writes address
  create/update/delete, placed orders, and profile changes through
  `FirebaseRepository`. The demo state is still used when signed out or when a
  collection is empty.
- **TomTom.** `TomTomMapService` now parses the real Search and Routing JSON
  responses and returns real distance, travel time and geometry. The map card
  displays the live ETA and no longer embeds a fallback API key; when
  `tomtom.api.key` is missing it explains the configuration instead of showing
  demo numbers.
- **Cloud Functions source.** Added `functions/` with a callable `ping`
  function and wired `firebase.json` to it. The diagnostics screen now calls
  `ping` instead of reporting a static `NOT_CONFIGURED`.
- **Auth consistency.** Phone-only accounts now derive the same synthetic
  email for sign-up, sign-in and password reset. Admin is no longer offered as
  a self-registration role because the security rules reject it.

### Verification in this environment

- `:app:compileDebugKotlin`, `:app:assembleDebug` and `:app:lintDebug` pass with
  JDK 17. Lint reports 0 errors and 15 warnings.
- No Firebase Console action, rules deployment, or on-device run was performed
  here, and no Firebase CLI / Node.js is installed, so the functions source and
  security rules are **not** deployed or emulator-tested.

### Still pending (Console / device)

1. Finish Authentication initial setup and enable Email/Password.
2. Create Firestore and deploy `firestore.rules`.
3. Create the Storage bucket and deploy `storage.rules`.
4. Confirm the `com.dilla.food` Android app and its SHA-1/SHA-256 fingerprints.
5. Register an OAuth web client so Google Sign-In has a web client ID.
6. `npm install` in `functions/`, then deploy `ping` (requires the Blaze plan).
7. Re-run Admin > Settings > Developer Diagnostics on a device.

Phase 2 readiness: still not complete until items 1-7 are done.

## 12. Phase 2 code completion (2026-12-15)

Additional code implemented on top of section 11:

- **Phone OTP sign-in.** `AuthScreens` now offers "Sign in with SMS code" using
  Firebase phone verification (`startPhoneVerification` / `confirmPhoneCode`),
  including a 6-digit code dialog and automatic reCAPTCHA/auto-retrieval
  handling. The account profile is created on first phone sign-in.
- **Role-aware Firestore loading.** After the session resolves, the app loads
  the signed-in role's data: all orders and pending accounts for Admin, the
  restaurant's orders for Restaurant, and ready/assigned orders for Rider.
  Customer addresses and orders keep loading as before.
- **Admin account approval.** Restaurant and Rider accounts registered in the
  app are created with status `Pending`; the admin Restaurant/Rider screens now
  list those real `users/{uid}` accounts and can approve (status `Active`) or
  reject them. Approvals are written to `audit_logs`.
- **Order status persistence.** Status changes from the restaurant, rider and
  admin screens are written to Firestore for orders that exist there (accept,
  prepare, ready, rider pickup with rider assignment, delivery, rejection,
  cancellation).
- **Audit log sync.** Admin actions append entries to Firestore and the admin
  audit view loads the latest 50 entries from `audit_logs`.
- **Role-scoped security rules.** `firestore.rules` now lets a Restaurant read
  and update status fields of its own orders (matched by the
  `restaurantName` in its user profile) and lets a Rider read ready orders and
  update only rider/status fields of the order they accepted. Prices, customer
  ownership and restaurant ownership remain immutable from the client.
- **Sync error visibility.** Firestore write failures are surfaced in a
  dismissible banner instead of failing silently.

### Verification (2026-12-15)

- `:app:assembleDebug`, `:app:testDebugUnitTest` (NO-SOURCE) and
  `:app:lintDebug` pass with JDK 17 (Microsoft OpenJDK 17.0.21.1).
- The rules were not deployed or emulator-tested (no Firebase CLI / Node.js
  here), and the phone/Google flows were not run on a device because the
  Firebase Console provisioning in items 1-7 is still pending.

