# Dilla Food Delivery — Critical Fixes Report (Storage, Registration, and Admin Account)

## 1. Exact Cause of the Storage Error (`Object does not exist at location`)
- **Cause**: The application was attempting to upload files using `storageRef.putFile(fileUri)` directly on `content://` URIs without correctly opening an input stream or handling content resolver stream permissions across async threads, or requesting download URLs before upload completion.
- **Fix**: Replaced `putFile(uri)` with `putStream(context.contentResolver.openInputStream(fileUri), metadata)`, ensuring robust byte-stream transmission and strict sequencing (download URL retrieval is performed *only* in `addOnSuccessListener` after the upload task fully completes).

## 2. Handling Android File URIs
- Android `content://` URIs are handled via `ContentResolver.openInputStream(uri)`. The app never treats content URIs as raw filesystem paths (`file://`), avoiding security exceptions and missing file errors.

## 3. Exact Storage Upload Path
- Restaurant licences are uploaded to:
  `restaurant_licences/{uid}/{timestamp}_{sanitizedFileName}`
- Storage rules (`storage.rules`) explicitly permit authenticated owners to read/write under `/restaurant_licences/{userId}/{fileName}` and `/verification_docs/{userId}/{fileName}` (max 10MB, PDF/JPEG/PNG).

## 4. Verifying Successful Uploads
- Upload completion is verified via `uploadTask.addOnSuccessListener`, after which `storageRef.downloadUrl` is requested. Only upon successful URL retrieval is the `LicenceDocument` populated and saved to Firestore.

## 5. Creation of Customer and Restaurant Firestore Profiles
- Every user record is created/upserted in Firestore at `users/{uid}` upon successful registration or login.
- Fields saved: `uid`, `name`/`fullName`, `email`, `phone`/`phoneNumber`, `role`, `status`/`accountStatus`, `createdAt`, `updatedAt`, `lastLoginAt`.
- Restaurant owners are created with status `Pending` (`PENDING_APPROVAL`).

## 6. Profile Synchronization During Login
- During `signInUser` and `ensureUserDocument`, the app queries `users/{uid}`. If it exists, `lastLoginAt` is updated; if missing, a profile is safely created. Idempotency prevents duplicate records.

## 7. Administrator Provisioning
- Implemented `provisionAdminAccount(...)` in `FirebaseRepository.kt`. This idempotent bootstrap function creates or signs in the administrator Firebase Auth account and upserts the Firestore profile at `users/{uid}` with `role: "Admin"` and `status: "Active"`.

## 8. Steps to Obtain Administrator Credentials
To provision or reset the first administrator account programmatically or via setup:
```kotlin
repository.provisionAdminAccount(
    adminEmail = "admin@dillafood.com",
    adminPass = "SecureAdminPass2026!",
    adminName = "Dilla Administrator",
    adminPhone = "+251911000000",
    onSuccess = { uid -> println("Admin provisioned: $uid") },
    onError = { e -> println("Error: ${e.message}") }
)
```
The administrator can then sign in using `admin@dillafood.com` and `SecureAdminPass2026!`.

## 9. Firestore and Storage Security Rules
- [firestore.rules](file:///C:/Users/user/Dilla-Food-Delivery-Mobile-App/firestore.rules): Restricts user profile reads/writes to owners and admins; forbids clients from elevating their own roles.
- [storage.rules](file:///C:/Users/user/Dilla-Food-Delivery-Mobile-App/storage.rules): Restricts licence and document storage to the owning user (`isOwner(userId)`), enforcing 10MB size limits and PDF/JPEG/PNG MIME types.
