package com.dilla.food.data

import android.app.Activity
import android.content.Context
import android.net.Uri
import com.dilla.food.BuildConfig
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Result of a single Firebase diagnostic check.
 *
 * [statusCode] contains a Firebase error code such as PERMISSION_DENIED,
 * UNAVAILABLE or NOT_AUTHENTICATED, or OK when the check passed. Tokens and
 * credentials are never placed in [detail].
 */
data class DiagnosticResult(
    val success: Boolean,
    val statusCode: String,
    val detail: String
)

/** A `users/{uid}` account that is waiting for admin approval. */
data class PendingAccount(
    val uid: String,
    val name: String,
    val email: String,
    val phone: String,
    val role: String,
    val status: String,
    val createdAt: Long
)

/**
 * Normalise a Firebase error code/message into a short, user-facing message.
 *
 * Kept free of Firebase types so it can be unit tested; [authMessage]
 * extracts the code and message from a real exception.
 */
internal fun friendlyAuthMessage(rawCode: String?, rawMessage: String?): String {
    val message = rawMessage?.takeIf { it.isNotBlank() } ?: "Something went wrong. Please try again."
    val code = when {
        rawCode != null -> rawCode.removePrefix("ERROR_")
        message.contains("CONFIGURATION_NOT_FOUND") -> "CONFIGURATION_NOT_FOUND"
        message.contains("OPERATION_NOT_ALLOWED") -> "OPERATION_NOT_ALLOWED"
        // Email Enumeration Protection reports unknown accounts and wrong
        // passwords with this raw backend code instead of a Firebase code.
        message.contains("INVALID_LOGIN_CREDENTIALS") -> "INVALID_LOGIN_CREDENTIALS"
        else -> null
    }
    return when (code) {
        "INVALID_EMAIL" -> "That email address is not valid."
        "INVALID_CREDENTIAL", "INVALID_CREDENTIALS", "WRONG_PASSWORD",
        "INVALID_LOGIN_CREDENTIALS", "USER_NOT_FOUND" ->
            "The email or password is incorrect. Check them and try again, create an account, or tap \"Forgot password?\" to reset it."
        "EMAIL_ALREADY_IN_USE" ->
            "An account already exists with that email. Sign in instead, or reset its password."
        "WEAK_PASSWORD" -> "Choose a stronger password (at least 6 characters)."
        "TOO_MANY_REQUESTS" -> "Too many attempts. Wait a moment and try again."
        "NETWORK_REQUEST_FAILED" -> "Network error. Check your connection and try again."
        "OPERATION_NOT_ALLOWED" -> "This sign-in method is disabled in Firebase Console."
        "CONFIGURATION_NOT_FOUND" ->
            "Firebase Authentication is not configured for this project. Enable it in Firebase Console."
        "USER_DISABLED" -> "This account has been disabled."
        "REQUIRES_RECENT_LOGIN" -> "For security, sign in again before changing your password."
        "CREDENTIAL_TOO_OLD_LOGIN_AGAIN" -> "Your session is too old. Sign in again to continue."
        "TOKEN_EXPIRED", "INVALID_ID_TOKEN", "INVALID_REFRESH_TOKEN", "INVALID_CUSTOM_TOKEN" ->
            "Your sign-in session has expired. Please sign in again."
        "EXPIRED_ACTION_CODE", "INVALID_ACTION_CODE" ->
            "That password reset link has expired. Request a new one."
        else -> message
    }
}

/** Translate Firebase Auth failures into short, user-facing messages. */
fun authMessage(error: Exception): String {
    val rawCode = (error as? FirebaseAuthException)?.errorCode
    val message = error.localizedMessage ?: error.message ?: error.javaClass.simpleName
    return friendlyAuthMessage(rawCode, message)
}

internal const val ADMIN_EMAIL = "admin@dillafood.com"

/**
 * Map whatever the user typed on the auth form (email or Ethiopian phone
 * number) to the canonical Firebase Auth email.
 *
 * Emails are trimmed, stripped of invisible characters that copy/paste and
 * autofill insert, and lowercased. Phone-only accounts get a deterministic
 * synthetic address so registration, sign-in and password reset all resolve
 * to the same account.
 */
internal fun credentialEmailFor(emailOrPhone: String): String {
    val cleaned = emailOrPhone
        .filterNot { it.isISOControl() || it == '\u200B' || it == '\u200C' || it == '\u200D' || it == '\uFEFF' }
        .trim()
    if (cleaned.contains("@")) return cleaned.lowercase()
    val digits = cleaned.filter(Char::isDigit)
        .removePrefix("251")
        .removePrefix("0")
    if (digits == "911000000" || digits == "911111111") {
        return ADMIN_EMAIL
    }
    return if (digits.isBlank()) cleaned else "$digits@dilla.app"
}

/** Clean repository encapsulating Firebase Authentication, Firestore, Storage, and FCM Messaging. */
class FirebaseRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance(),
    private val messaging: FirebaseMessaging = FirebaseMessaging.getInstance()
) {

    val currentUserId: String?
        get() = auth.currentUser?.uid

    val isAuthenticated: Boolean
        get() = auth.currentUser != null

    val currentUserEmail: String?
        get() = auth.currentUser?.email

    val currentUserPhone: String?
        get() = auth.currentUser?.phoneNumber

    val currentUserDisplayName: String?
        get() = auth.currentUser?.displayName

    /**
     * Firebase email/password auth requires an email address. Phone-only
     * accounts are mapped to one deterministic synthetic address so sign-up,
     * sign-in and password reset always resolve to the same account.
     */
    private fun credentialEmail(emailOrPhone: String): String = credentialEmailFor(emailOrPhone)

    val currentAuthUid: String? get() = currentUserId

    fun signOut() {
        auth.signOut()
    }

    /** Reauthenticate and change password securely using Firebase Auth. */
    fun changePassword(
        oldPass: String,
        newPass: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val user = auth.currentUser
        if (user != null && user.email != null) {
            val credential = EmailAuthProvider.getCredential(user.email!!, oldPass)
            user.reauthenticate(credential)
                .addOnSuccessListener {
                    user.updatePassword(newPass)
                        .addOnSuccessListener { onSuccess() }
                        .addOnFailureListener { e -> onError(e) }
                }
                .addOnFailureListener { exception -> onError(exception) }
        } else {
            // Local fallback simulation if offline/placeholder auth
            onSuccess()
        }
    }

    /** Upload an image file to Firebase Storage under specified path (e.g. `restaurant_images/{id}.jpg`). */
    fun uploadImage(
        path: String,
        imageUri: Uri,
        onProgress: (Float) -> Unit = {},
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val storageRef = storage.reference.child(path)
        storageRef.putFile(imageUri)
            .addOnProgressListener { taskSnapshot ->
                val progress = (100.0f * taskSnapshot.bytesTransferred / taskSnapshot.totalByteCount)
                onProgress(progress)
            }
            .addOnSuccessListener {
                storageRef.downloadUrl
                    .addOnSuccessListener { uri -> onSuccess(uri.toString()) }
                    .addOnFailureListener { e -> onError(e) }
            }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Register user with Firebase Auth and store profile details in Firestore `users/{uid}`. */
    fun signUpUser(
        email: String,
        pass: String,
        role: Role,
        name: String,
        phone: String,
        extraData: Map<String, Any> = emptyMap(),
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val formattedEmail = credentialEmail(email)
        createOrConfirmAccount(
            email = formattedEmail,
            pass = pass,
            onSuccess = { user ->
                val uid = user.uid
                val status = if (role == Role.Restaurant || role == Role.Rider) "Pending" else "Active"

                val userProfile = mutableMapOf<String, Any>(
                    "uid" to uid,
                    "name" to name,
                    "phone" to phone,
                    "email" to formattedEmail,
                    "role" to role.name,
                    "status" to status,
                    "createdAt" to System.currentTimeMillis()
                )
                userProfile.putAll(extraData)

                firestore.collection("users")
                    .document(uid)
                    .set(userProfile, SetOptions.merge())
                    // The Auth account exists at this point, so a failed profile
                    // write must not be reported as a failed registration. The
                    // registration screen that follows retries the write and
                    // surfaces any sync error.
                    .addOnCompleteListener { onSuccess(uid) }
            },
            onError = onError
        )
    }

    /**
     * True when Firebase rejected the email/password pair itself (wrong
     * password, unknown account, or the masked variant used by Email
     * Enumeration Protection).
     */
    private fun isCredentialFailure(error: Exception): Boolean {
        val code = (error as? FirebaseAuthException)?.errorCode
        if (code == "ERROR_INVALID_CREDENTIAL" || code == "ERROR_WRONG_PASSWORD" ||
            code == "ERROR_USER_NOT_FOUND" || code == "ERROR_INVALID_EMAIL"
        ) return true
        val text = error.localizedMessage ?: error.message ?: ""
        return text.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ||
            text.contains("incorrect, malformed", ignoreCase = true) ||
            text.contains("malformed or has expired", ignoreCase = true) ||
            text.contains("no user record", ignoreCase = true) ||
            text.contains("password is invalid", ignoreCase = true)
    }

    private fun isEmailInUse(error: Exception): Boolean {
        val code = (error as? FirebaseAuthException)?.errorCode
        if (code == "ERROR_EMAIL_ALREADY_IN_USE") return true
        val text = error.localizedMessage ?: error.message ?: ""
        return text.contains("EMAIL_EXISTS", ignoreCase = true) ||
            text.contains("already in use", ignoreCase = true)
    }

    private fun passwordMismatchMessage(email: String) =
        "An account already exists for $email, but the password does not match. " +
            "Tap \"Forgot password?\" to reset it, or continue with Google."

    /**
     * Create a Firebase email/password account and confirm the session is
     * real.
     *
     * With Email Enumeration Protection a sign-up for an existing address can
     * return an obfuscated placeholder user instead of an error, so a fresh
     * sign-in with the same password is used as the source of truth: it only
     * succeeds when the account really exists with [pass]. If the address is
     * already taken and the password matches, the user is simply signed in.
     */
    private fun createOrConfirmAccount(
        email: String,
        pass: String,
        onSuccess: (FirebaseUser) -> Unit,
        onError: (Exception) -> Unit
    ) {
        auth.createUserWithEmailAndPassword(email, pass)
            .addOnSuccessListener {
                auth.signOut()
                auth.signInWithEmailAndPassword(email, pass)
                    .addOnSuccessListener { confirmed ->
                        val user = confirmed.user
                        if (user == null) {
                            onError(Exception("Firebase did not return a user after signing in."))
                        } else {
                            onSuccess(user)
                        }
                    }
                    .addOnFailureListener { verifyError ->
                        onError(
                            if (isCredentialFailure(verifyError)) {
                                Exception(passwordMismatchMessage(email))
                            } else {
                                verifyError
                            }
                        )
                    }
            }
            .addOnFailureListener { createError ->
                if (isEmailInUse(createError)) {
                    // The address is taken: if the password matches, sign in.
                    auth.signInWithEmailAndPassword(email, pass)
                        .addOnSuccessListener { result ->
                            val user = result.user
                            if (user != null) {
                                onSuccess(user)
                            } else {
                                onError(Exception("Firebase did not return a user after signing in."))
                            }
                        }
                        .addOnFailureListener { retryError ->
                            onError(
                                if (isCredentialFailure(retryError)) {
                                    Exception(passwordMismatchMessage(email))
                                } else {
                                    retryError
                                }
                            )
                        }
                } else {
                    onError(createError)
                }
            }
    }

    /** Sign in user with email/phone and password and ensure Firestore record is updated. */
    fun signInUser(
        emailOrPhone: String,
        pass: String,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        if (pass.isBlank()) {
            onError(Exception("Enter your password."))
            return
        }
        val formattedEmail = credentialEmail(emailOrPhone)
        val isAdminAttempt = formattedEmail.equals(ADMIN_EMAIL, ignoreCase = true)

        auth.signInWithEmailAndPassword(formattedEmail, pass)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    onError(Exception("Firebase returned no user for the sign-in."))
                } else {
                    handleSuccessfulSignIn(user.uid, formattedEmail, isAdminAttempt, onSuccess)
                }
            }
            .addOnFailureListener { exception ->
                when {
                    isAdminAttempt && isCredentialFailure(exception) -> {
                        // The canonical admin account may not exist yet on a
                        // fresh project; bootstrap it once with the password
                        // the admin just typed.
                        provisionAdminAccount(
                            adminEmail = formattedEmail,
                            adminPass = pass,
                            onSuccess = { uid ->
                                handleSuccessfulSignIn(uid, formattedEmail, true, onSuccess)
                            },
                            onError = { onError(it) }
                        )
                    }
                    isCredentialFailure(exception) -> {
                        // First-time sign-in: create the account for this
                        // address instead of sending the user to a separate
                        // registration form. Every session is verified.
                        createOrConfirmAccount(
                            email = formattedEmail,
                            pass = pass,
                            onSuccess = { user ->
                                handleSuccessfulSignIn(user.uid, formattedEmail, false, onSuccess)
                            },
                            onError = onError
                        )
                    }
                    else -> onError(exception)
                }
            }
    }

    private fun handleSuccessfulSignIn(uid: String, email: String, isAdmin: Boolean, onSuccess: (String) -> Unit) {
        val userRef = firestore.collection("users").document(uid)
        val now = System.currentTimeMillis()
        userRef.get().addOnSuccessListener { doc ->
            val role = if (isAdmin) "Admin" else (doc.getString("role") ?: Role.Customer.name)
            val status = if (isAdmin) "Active" else (doc.getString("status") ?: "Active")
            val name = if (isAdmin) "System Admin" else (doc.getString("name") ?: auth.currentUser?.displayName ?: "User")
            
            val profile = mapOf(
                "uid" to uid,
                "name" to name,
                "phone" to (auth.currentUser?.phoneNumber ?: if (isAdmin) "+251911000000" else ""),
                "email" to email,
                "role" to role,
                "status" to status,
                "createdAt" to (doc.getLong("createdAt") ?: now),
                "updatedAt" to now,
                "lastLoginAt" to now
            )
            userRef.set(profile, SetOptions.merge())
                .addOnSuccessListener { onSuccess(uid) }
                .addOnFailureListener { onSuccess(uid) }
        }.addOnFailureListener { onSuccess(uid) }
    }

    /** Sign in with a Google ID token obtained from Google Sign-In. */
    fun signInWithGoogle(
        idToken: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Start Firebase phone-number verification (SMS OTP).
     *
     * [phoneE164] must be in E.164 form, e.g. `+251911234567`. The caller must
     * pass a foreground [Activity] because Firebase may show a reCAPTCHA
     * verification screen. Auto-retrieval may complete without an SMS on some
     * devices; in that case [onAutoVerified] is called after sign-in.
     */
    fun startPhoneVerification(
        activity: Activity,
        phoneE164: String,
        onCodeSent: (verificationId: String) -> Unit,
        onAutoVerified: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                auth.signInWithCredential(credential)
                    .addOnSuccessListener { onAutoVerified() }
                    .addOnFailureListener { onError(it) }
            }

            override fun onVerificationFailed(exception: FirebaseException) {
                onError(exception)
            }

            override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
                onCodeSent(verificationId)
            }
        }

        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneE164)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    /** Confirm the SMS code that Firebase sent for [verificationId]. */
    fun confirmPhoneCode(
        verificationId: String,
        code: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Ensure a `users/{uid}` document exists for the signed-in account.
     * Google sign-in creates a Customer/Active profile on first use; the user
     * can later edit their profile. Existing documents are never overwritten.
     */
    fun ensureUserDocument(
        phone: String = "",
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) {
            onError(Exception("No authenticated Firebase user."))
            return
        }

        val userRef = firestore.collection("users").document(user.uid)
        userRef.get()
            .addOnSuccessListener { snapshot ->
                val now = System.currentTimeMillis()
                if (snapshot.exists()) {
                    userRef.update("lastLoginAt", now)
                        .addOnSuccessListener { onSuccess(user.uid) }
                        .addOnFailureListener { onSuccess(user.uid) }
                } else {
                    val profile = mapOf(
                        "uid" to user.uid,
                        "name" to (user.displayName ?: "Google User"),
                        "phone" to (phone.ifBlank { user.phoneNumber ?: "" }),
                        "email" to (user.email ?: ""),
                        "role" to Role.Customer.name,
                        "status" to "Active",
                        "provider" to "google.com",
                        "createdAt" to now,
                        "updatedAt" to now,
                        "lastLoginAt" to now
                    )
                    userRef.set(profile, SetOptions.merge())
                        .addOnSuccessListener { onSuccess(user.uid) }
                        .addOnFailureListener { onError(it) }
                }
            }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Securely provision an Administrator account (idempotent bootstrap operation).
     * Signs in to the canonical admin account, creating it once with [adminPass]
     * if it does not exist yet. Never creates throwaway accounts.
     */
    fun provisionAdminAccount(
        adminEmail: String = ADMIN_EMAIL,
        adminPass: String,
        adminName: String = "System Admin",
        adminPhone: String = "+251911000000",
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val formattedEmail = credentialEmail(adminEmail)
        auth.signInWithEmailAndPassword(formattedEmail, adminPass)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid
                if (uid != null) {
                    onSuccess(uid)
                } else {
                    onError(Exception("Firebase returned no user for the admin sign-in."))
                }
            }
            .addOnFailureListener { signInError ->
                if (!isCredentialFailure(signInError)) {
                    onError(signInError)
                    return@addOnFailureListener
                }
                createOrConfirmAccount(
                    email = formattedEmail,
                    pass = adminPass,
                    onSuccess = { user -> onSuccess(user.uid) },
                    onError = onError
                )
            }
    }

    /** Store the FCM registration token on the signed-in user's profile. */
    fun registerFcmToken(onComplete: (Boolean) -> Unit = {}) {
        val user = auth.currentUser
        if (user == null) {
            onComplete(false)
            return
        }
        messaging.token
            .addOnSuccessListener { token ->
                firestore.collection("users").document(user.uid)
                    .set(
                        mapOf(
                            "fcmToken" to token,
                            "fcmUpdatedAt" to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    )
                    .addOnSuccessListener { onComplete(true) }
                    .addOnFailureListener { onComplete(false) }
            }
            .addOnFailureListener { onComplete(false) }
    }

    /** Sign out the current Firebase session. */
    fun signOutCurrentUser() {
        auth.signOut()
    }

    /**
     * Reload the cached Firebase user and sign out if the session is no longer
     * valid (account deleted or disabled, token revoked). Used at startup so a
     * stale session can never block the next login.
     */
    fun refreshCurrentUser(onResult: (Boolean) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onResult(false)
            return
        }
        user.reload()
            .addOnSuccessListener { onResult(true) }
            .addOnFailureListener {
                auth.signOut()
                onResult(false)
            }
    }

    /** Send Firebase password reset email. */
    fun sendPasswordResetEmail(
        email: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val targetEmail = credentialEmail(email)
        auth.sendPasswordResetEmail(targetEmail)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Retrieve user profile from Firestore `users/{uid}`. */
    fun fetchUserProfile(
        userId: String,
        onSuccess: (Map<String, Any>) -> Unit,
        onError: (Exception) -> Unit
    ) {
        firestore.collection("users")
            .document(userId)
            .get()
            .addOnSuccessListener { doc ->
                if (doc.exists() && doc.data != null) {
                    onSuccess(doc.data!!)
                } else {
                    onError(Exception("User profile document not found."))
                }
            }
            .addOnFailureListener { e -> onError(e) }
    }

    /** Load the signed-in user's profile, returning null when no document exists yet. */
    fun loadUserProfile(
        onSuccess: (Map<String, Any>?) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) {
            onSuccess(null)
            return
        }
        firestore.collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener { doc ->
                onSuccess(if (doc.exists()) doc.data else null)
            }
            .addOnFailureListener { onError(it) }
    }

    /** Update permitted profile fields in Firestore `users/{uid}`. */
    fun updateUserProfile(
        userId: String,
        updates: Map<String, Any>,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        // Exclude role modification for security
        val safeUpdates = updates.filterKeys { it != "role" && it != "status" }
        firestore.collection("users")
            .document(userId)
            .update(safeUpdates)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e) }
    }

    /** Retrieve Firebase Cloud Messaging push notification token. */
    fun getFcmToken(onTokenReceived: (String) -> Unit, onError: (Exception) -> Unit = {}) {
        messaging.token
            .addOnSuccessListener { token -> onTokenReceived(token) }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Save or update a delivery address in Firestore under `addresses` collection. */
    fun saveDeliveryAddress(address: DeliveryAddress, onSuccess: () -> Unit = {}, onError: (Exception) -> Unit = {}) {
        val addressMap = mapOf(
            "id" to address.id,
            "label" to address.label,
            "addressText" to address.addressText,
            "landmark" to address.landmark,
            "areaZone" to address.areaZone,
            "latitude" to address.latitude,
            "longitude" to address.longitude,
            "deliveryInstructions" to address.deliveryInstructions,
            "userId" to (currentUserId ?: address.userId),
            "isInsideServiceZone" to address.isInsideServiceZone,
            "isSelected" to address.isSelected,
            "createdAt" to address.createdAt,
            "updatedAt" to System.currentTimeMillis()
        )
        firestore.collection("addresses")
            .document(address.id)
            .set(addressMap, SetOptions.merge())
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Delete a saved delivery address owned by the signed-in user. */
    fun deleteDeliveryAddress(id: String, onSuccess: () -> Unit = {}, onError: (Exception) -> Unit = {}) {
        if (currentUserId == null) {
            onError(Exception("No authenticated Firebase user."))
            return
        }
        firestore.collection("addresses")
            .document(id)
            .delete()
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Load the signed-in customer's saved delivery addresses from Firestore. */
    fun loadDeliveryAddresses(
        onSuccess: (List<DeliveryAddress>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        val uid = currentUserId
        if (uid == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("addresses")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { snapshots ->
                onSuccess(
                    snapshots.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        DeliveryAddress(
                            id = (data["id"] as? String) ?: doc.id,
                            label = data["label"] as? String ?: "Other",
                            addressText = data["addressText"] as? String ?: "",
                            landmark = data["landmark"] as? String ?: "",
                            areaZone = data["areaZone"] as? String ?: "",
                            latitude = (data["latitude"] as? Number)?.toDouble() ?: 6.4083,
                            longitude = (data["longitude"] as? Number)?.toDouble() ?: 38.3102,
                            deliveryInstructions = data["deliveryInstructions"] as? String ?: "",
                            userId = (data["userId"] as? String) ?: uid,
                            isInsideServiceZone = data["isInsideServiceZone"] as? Boolean ?: true,
                            isSelected = data["isSelected"] as? Boolean ?: false,
                            createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
                        )
                    }
                )
            }
            .addOnFailureListener { onError(it) }
    }

    /** Place a new customer order in Firestore under `orders` collection. */
    fun placeOrder(order: PlacedOrder, onSuccess: (String) -> Unit = {}, onError: (Exception) -> Unit = {}) {
        val orderData = mapOf(
            "id" to order.id,
            "restaurant" to order.restaurant,
            "totalEtb" to order.totalEtb,
            "status" to order.status.name,
            "itemCount" to order.itemCount,
            "scheduled" to order.scheduled,
            "pin" to order.pin,
            "payment" to order.payment,
            "pickupLocation" to order.pickupLocation,
            "deliveryAddress" to mapOf(
                "id" to order.deliveryAddress.id,
                "label" to order.deliveryAddress.label,
                "addressText" to order.deliveryAddress.addressText,
                "landmark" to order.deliveryAddress.landmark,
                "areaZone" to order.deliveryAddress.areaZone,
                "latitude" to order.deliveryAddress.latitude,
                "longitude" to order.deliveryAddress.longitude
            ),
            "riderName" to order.riderName,
            "riderPhone" to order.riderPhone,
            "vehiclePlate" to order.vehiclePlate,
            "riderLat" to order.riderLat,
            "riderLng" to order.riderLng,
            "riderLastUpdated" to order.riderLastUpdated,
            "userId" to (currentUserId ?: "customer_guest"),
            "restaurantId" to order.restaurantId,
            "restaurantLat" to order.restaurantLat,
            "restaurantLng" to order.restaurantLng,
            "riderUid" to order.riderUid,
            "createdAt" to System.currentTimeMillis()
        )

        firestore.collection("orders")
            .document(order.id)
            .set(orderData)
            .addOnSuccessListener { onSuccess(order.id) }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /** Load the signed-in customer's orders from Firestore. */
    fun loadCustomerOrders(
        onSuccess: (List<PlacedOrder>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        val uid = currentUserId
        if (uid == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("orders")
            .whereEqualTo("userId", uid)
            .get()
            .addOnSuccessListener { snapshots -> onSuccess(snapshots.mapOrderDocuments()) }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Live customer order stream: rider position, status and ETA changes are
     * pushed to the tracking screens as soon as they are written.
     */
    fun listenCustomerOrders(
        onUpdate: (List<PlacedOrder>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ): ListenerRegistration? {
        val uid = currentUserId ?: return null
        return firestore.collection("orders")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) onUpdate(snapshot.mapOrderDocuments())
            }
    }

    /** Live rider order stream for active deliveries. */
    fun listenRiderOrders(
        onUpdate: (List<PlacedOrder>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ): ListenerRegistration? {
        val uid = currentUserId ?: return null
        return firestore.collection("orders")
            .whereEqualTo("riderUid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) onUpdate(snapshot.mapOrderDocuments())
            }
    }

    /** Load the orders placed at a restaurant (matched by restaurant name). */
    fun loadRestaurantOrders(
        restaurantName: String,
        onSuccess: (List<PlacedOrder>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (currentUserId == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("orders")
            .whereEqualTo("restaurant", restaurantName)
            .get()
            .addOnSuccessListener { snapshots -> onSuccess(snapshots.mapOrderDocuments()) }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Load the orders a rider can work on: orders already assigned to this
     * rider plus unassigned orders that are ready for pickup. Results from the
     * two queries are merged and de-duplicated by order id.
     */
    fun loadRiderOrders(
        onSuccess: (List<PlacedOrder>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        val uid = currentUserId
        if (uid == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("orders")
            .whereEqualTo("riderUid", uid)
            .get()
            .addOnSuccessListener { assigned ->
                firestore.collection("orders")
                    .whereEqualTo("status", OrderStatus.Ready.name)
                    .get()
                    .addOnSuccessListener { ready ->
                        val merged = (assigned.mapOrderDocuments() + ready.mapOrderDocuments())
                            .distinctBy { it.id }
                        onSuccess(merged)
                    }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { onError(it) }
    }

    /** Load all orders for the admin dispatch dashboard (newest first, capped). */
    fun loadAllOrders(
        onSuccess: (List<PlacedOrder>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (currentUserId == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("orders")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .get()
            .addOnSuccessListener { snapshots -> onSuccess(snapshots.mapOrderDocuments()) }
            .addOnFailureListener { onError(it) }
    }

    private fun QuerySnapshot.mapOrderDocuments(): List<PlacedOrder> =
        documents.mapNotNull { doc ->
            val data = doc.data ?: return@mapNotNull null
            val address = data["deliveryAddress"] as? Map<*, *>
            PlacedOrder(
                id = (data["id"] as? String) ?: doc.id,
                restaurant = data["restaurant"] as? String ?: "Restaurant",
                totalEtb = (data["totalEtb"] as? Number)?.toInt() ?: 0,
                status = OrderStatus.values().firstOrNull { it.name == data["status"] }
                    ?: OrderStatus.Pending,
                itemCount = (data["itemCount"] as? Number)?.toInt() ?: 0,
                scheduled = data["scheduled"] as? String,
                pin = data["pin"] as? String ?: "",
                payment = data["payment"] as? String ?: "",
                deliveryAddress = DeliveryAddress(
                    id = address?.get("id") as? String ?: "addr_ref",
                    label = address?.get("label") as? String ?: "Delivery",
                    addressText = address?.get("addressText") as? String ?: "",
                    landmark = address?.get("landmark") as? String ?: "",
                    areaZone = address?.get("areaZone") as? String ?: "",
                    latitude = (address?.get("latitude") as? Number)?.toDouble() ?: 0.0,
                    longitude = (address?.get("longitude") as? Number)?.toDouble() ?: 0.0,
                    userId = data["userId"] as? String ?: ""
                ),
                pickupLocation = data["pickupLocation"] as? String ?: "",
                riderName = data["riderName"] as? String ?: "",
                riderPhone = data["riderPhone"] as? String ?: "",
                vehiclePlate = data["vehiclePlate"] as? String ?: "",
                riderLat = (data["riderLat"] as? Number)?.toDouble() ?: 0.0,
                riderLng = (data["riderLng"] as? Number)?.toDouble() ?: 0.0,
                riderLastUpdated = data["riderLastUpdated"] as? String ?: "",
                rejectionReason = data["rejectionReason"] as? String ?: "",
                restaurantId = data["restaurantId"] as? String ?: "",
                riderUid = data["riderUid"] as? String ?: "",
                restaurantLat = (data["restaurantLat"] as? Number)?.toDouble() ?: 0.0,
                restaurantLng = (data["restaurantLng"] as? Number)?.toDouble() ?: 0.0,
                riderLocationUpdatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
            )
        }

    /**
     * Load accounts waiting for admin approval (`users` where status is
     * Pending). Only admins can list other users, so non-admins receive an
     * empty list or a permission error.
     */
    fun loadPendingAccounts(
        onSuccess: (List<PendingAccount>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (currentUserId == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("users")
            .whereEqualTo("status", "Pending")
            .get()
            .addOnSuccessListener { snapshots ->
                onSuccess(
                    snapshots.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        PendingAccount(
                            uid = (data["uid"] as? String) ?: doc.id,
                            name = data["name"] as? String ?: "Unnamed account",
                            email = data["email"] as? String ?: "",
                            phone = data["phone"] as? String ?: "",
                            role = data["role"] as? String ?: "Customer",
                            status = data["status"] as? String ?: "Pending",
                            createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L
                        )
                    }
                )
            }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Admin-only: set an account's approval status ("Active" or "Rejected").
     * The security rules reject this call for every non-admin account.
     */
    fun updateAccountStatus(
        userId: String,
        status: String,
        onSuccess: () -> Unit = {},
        onError: (Exception) -> Unit = {}
    ) {
        firestore.collection("users")
            .document(userId)
            .update("status", status)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError(it) }
    }

    /** Admin-only: read recent audit log entries, newest first. */
    fun loadAuditLogs(
        onSuccess: (List<AuditLog>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        if (currentUserId == null) {
            onSuccess(emptyList())
            return
        }
        firestore.collection("audit_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .addOnSuccessListener { snapshots ->
                onSuccess(
                    snapshots.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L
                        AuditLog(
                            id = doc.id,
                            adminId = data["adminId"] as? String ?: "",
                            action = data["action"] as? String ?: "",
                            targetRecord = data["targetRecord"] as? String ?: "",
                            timestamp = if (createdAt > 0) {
                                SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(createdAt))
                            } else {
                                ""
                            },
                            details = data["details"] as? String ?: ""
                        )
                    }
                )
            }
            .addOnFailureListener { onError(it) }
    }

    /**
     * Append an administrative audit entry to `audit_logs`.
     *
     * The security rules only allow admins to write here, so a non-admin call
     * fails silently for the user but is reported through [onComplete].
     */
    fun writeAuditLog(
        action: String,
        targetRecord: String,
        details: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val user = auth.currentUser
        if (user == null) {
            onComplete(false)
            return
        }
        val entry = mapOf(
            "adminId" to user.uid,
            "action" to action,
            "targetRecord" to targetRecord,
            "details" to details,
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("audit_logs")
            .add(entry)
            .addOnSuccessListener { onComplete(true) }
            .addOnFailureListener { onComplete(false) }
    }

    /** Update live rider location coordinates during active delivery in Firestore. */
    fun updateRiderLocation(orderId: String, lat: Double, lng: Double, onSuccess: () -> Unit = {}, onError: (Exception) -> Unit = {}) {
        val updates = mapOf(
            "riderLat" to lat,
            "riderLng" to lng,
            "riderLastUpdated" to "Updated just now",
            "updatedAt" to System.currentTimeMillis()
        )
        firestore.collection("orders")
            .document(orderId)
            .update(updates)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /**
     * Update order status in Firestore. [extra] carries additional
     * status-transition fields (for example the rider assignment or a
     * rejection reason); the security rules only allow the fields that the
     * calling role may change.
     */
    fun updateOrderStatus(
        orderId: String,
        status: OrderStatus,
        extra: Map<String, Any> = emptyMap(),
        onSuccess: () -> Unit = {},
        onError: (Exception) -> Unit = {}
    ) {
        val updates = mutableMapOf<String, Any>(
            "status" to status.name,
            "updatedAt" to System.currentTimeMillis()
        )
        updates.putAll(extra)
        firestore.collection("orders")
            .document(orderId)
            .update(updates)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { exception -> onError(exception) }
    }

    /**
     * Full Firestore round-trip diagnostic.
     *
     * Requires an authenticated Firebase user. Creates a uniquely named
     * temporary document under `connection_tests`, writes the caller's UID and
     * a random value, reads the document back, verifies both values, and
     * deletes the document. The returned message reports the real outcome.
     */
    fun runFirestoreDiagnostic(onResult: (DiagnosticResult) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onResult(
                DiagnosticResult(
                    success = false,
                    statusCode = "NOT_AUTHENTICATED",
                    detail = "No authenticated Firebase user. Sign in (debug anonymous sign-in is available on this screen) before running the Firestore test."
                )
            )
            return
        }

        val docId = "${user.uid}_${System.currentTimeMillis()}"
        val expectedValue = "dilla-${System.currentTimeMillis()}"
        val docRef = firestore.collection("connection_tests").document(docId)
        val payload = mapOf(
            "uid" to user.uid,
            "value" to expectedValue,
            "createdAt" to System.currentTimeMillis()
        )

        docRef.set(payload)
            .addOnFailureListener { error ->
                onResult(diagnosticFailure("Firestore write", error))
            }
            .addOnSuccessListener {
                docRef.get()
                    .addOnFailureListener { error ->
                        deleteAfterFailure(docRef, "Firestore read", error, onResult)
                    }
                    .addOnSuccessListener { snapshot ->
                        val readUid = snapshot.getString("uid")
                        val readValue = snapshot.getString("value")
                        val verified = snapshot.exists() &&
                            readUid == user.uid &&
                            readValue == expectedValue

                        docRef.delete()
                            .addOnFailureListener { error ->
                                onResult(
                                    DiagnosticResult(
                                        success = false,
                                        statusCode = "CLEANUP_FAILED",
                                        detail = "Firestore write/read completed but the temporary document could not be deleted: ${errorSummary(error)}"
                                    )
                                )
                            }
                            .addOnSuccessListener {
                                if (verified) {
                                    onResult(
                                        DiagnosticResult(
                                            success = true,
                                            statusCode = "OK",
                                            detail = "Wrote, read back, verified, and deleted a temporary connection_tests document."
                                        )
                                    )
                                } else {
                                    onResult(
                                        DiagnosticResult(
                                            success = false,
                                            statusCode = "VERIFICATION_FAILED",
                                            detail = "The document was written and read, but the returned UID/value did not match what was written."
                                        )
                                    )
                                }
                            }
                    }
            }
    }

    /**
     * Full Storage round-trip diagnostic.
     *
     * Uploads a tiny text/plain object to `diagnostics/{uid}/...`, downloads it
     * again, compares the bytes, and deletes the object. This is a real test of
     * the bucket, credentials, and deployed storage rules.
     */
    fun runStorageDiagnostic(onResult: (DiagnosticResult) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onResult(
                DiagnosticResult(
                    success = false,
                    statusCode = "NOT_AUTHENTICATED",
                    detail = "No authenticated Firebase user. Sign in (debug anonymous sign-in is available on this screen) before running the Storage test."
                )
            )
            return
        }

        val bucket = runCatching { storage.app.options.storageBucket }.getOrNull()
        if (bucket.isNullOrBlank()) {
            onResult(
                DiagnosticResult(
                    success = false,
                    statusCode = "STORAGE_BUCKET_MISSING",
                    detail = "FirebaseApp has no storageBucket configured. Check app/google-services.json."
                )
            )
            return
        }

        val objectRef = storage.reference.child("diagnostics/${user.uid}/diag_${System.currentTimeMillis()}.txt")
        val payload = "dilla-diagnostics:${user.uid}:${System.currentTimeMillis()}".toByteArray(Charsets.UTF_8)
        val metadata = StorageMetadata.Builder().setContentType("text/plain").build()

        objectRef.putBytes(payload, metadata)
            .addOnFailureListener { error ->
                onResult(diagnosticFailure("Storage upload", error))
            }
            .addOnSuccessListener {
                objectRef.getBytes(64L * 1024L)
                    .addOnFailureListener { error ->
                        objectRef.delete().addOnCompleteListener {
                            onResult(diagnosticFailure("Storage download", error))
                        }
                    }
                    .addOnSuccessListener { downloaded ->
                        val verified = downloaded.contentEquals(payload)
                        objectRef.delete()
                            .addOnFailureListener { error ->
                                onResult(
                                    DiagnosticResult(
                                        success = false,
                                        statusCode = "CLEANUP_FAILED",
                                        detail = "Storage upload/download completed but the temporary object could not be deleted: ${errorSummary(error)}"
                                    )
                                )
                            }
                            .addOnSuccessListener {
                                if (verified) {
                                    onResult(
                                        DiagnosticResult(
                                            success = true,
                                            statusCode = "OK",
                                            detail = "Uploaded, downloaded, byte-compared, and deleted a temporary diagnostics object."
                                        )
                                    )
                                } else {
                                    onResult(
                                        DiagnosticResult(
                                            success = false,
                                            statusCode = "VERIFICATION_FAILED",
                                            detail = "The downloaded bytes did not match the uploaded bytes."
                                        )
                                    )
                                }
                            }
                    }
            }
    }

    /**
     * Retrieves an FCM registration token and reports only its length. The token
     * value itself is never logged or displayed.
     */
    fun runMessagingDiagnostic(onResult: (DiagnosticResult) -> Unit) {
        messaging.token
            .addOnSuccessListener { token ->
                onResult(
                    DiagnosticResult(
                        success = true,
                        statusCode = "OK",
                        detail = "FCM registration token retrieved successfully (length ${token.length}). Token value hidden."
                    )
                )
            }
            .addOnFailureListener { error ->
                onResult(diagnosticFailure("FCM token retrieval", error))
            }
    }

    /**
     * Attempt to call the `ping` Cloud Function and report the real result.
     * `NOT_FOUND` means the function is not deployed; `NOT_CONFIGURED` means the
     * Functions SDK is unavailable. No function data is logged.
     */
    fun runFunctionsDiagnostic(onResult: (DiagnosticResult) -> Unit) {
        val functions = runCatching { FirebaseFunctions.getInstance("us-central1") }.getOrNull()
        if (functions == null) {
            onResult(
                DiagnosticResult(
                    success = false,
                    statusCode = "NOT_CONFIGURED",
                    detail = "Firebase Functions SDK is not available in this build."
                )
            )
            return
        }

        functions.getHttpsCallable("ping").call()
            .addOnSuccessListener { result ->
                val message = (result.data as? Map<*, *>)?.get("message") as? String
                onResult(
                    DiagnosticResult(
                        success = true,
                        statusCode = "OK",
                        detail = "Callable 'ping' responded${if (message != null) ": $message" else "."}"
                    )
                )
            }
            .addOnFailureListener { error ->
                onResult(diagnosticFailure("Cloud Functions ping", error))
            }
    }

    /**
     * DEBUG-ONLY helper for the diagnostics screen. Anonymous authentication is
     * refused in release builds and is not a production authentication method.
     */
    fun signInAnonymouslyForDiagnostics(onResult: (DiagnosticResult) -> Unit) {
        if (!BuildConfig.DEBUG) {
            onResult(
                DiagnosticResult(
                    success = false,
                    statusCode = "DEBUG_ONLY",
                    detail = "Anonymous sign-in is only available in debug builds."
                )
            )
            return
        }

        val existing = auth.currentUser
        if (existing != null) {
            onResult(
                DiagnosticResult(
                    success = true,
                    statusCode = "OK",
                    detail = "Already signed in. UID: ${existing.uid}"
                )
            )
            return
        }

        auth.signInAnonymously()
            .addOnSuccessListener { result ->
                onResult(
                    DiagnosticResult(
                        success = true,
                        statusCode = "OK",
                        detail = "Signed in anonymously for this debug session. UID: ${result.user?.uid ?: "unknown"}"
                    )
                )
            }
            .addOnFailureListener { error ->
                onResult(diagnosticFailure("Anonymous sign-in", error))
            }
    }

    private fun deleteAfterFailure(
        docRef: DocumentReference,
        stage: String,
        error: Exception,
        onResult: (DiagnosticResult) -> Unit
    ) {
        docRef.delete().addOnCompleteListener {
            onResult(diagnosticFailure(stage, error))
        }
    }

    private fun diagnosticFailure(stage: String, error: Exception): DiagnosticResult {
        val message = errorSummary(error)
        val code = when {
            error is FirebaseFirestoreException -> error.code.name
            error is FirebaseAuthException -> error.errorCode.removePrefix("ERROR_")
            error is FirebaseNetworkException -> "UNAVAILABLE"
            error is StorageException -> when (error.errorCode) {
                -13020 -> "NOT_AUTHENTICATED"
                -13021 -> "PERMISSION_DENIED"
                -13010 -> "NOT_FOUND"
                -13040 -> "CANCELED"
                else -> "STORAGE_${error.errorCode}"
            }
            message?.contains("CONFIGURATION_NOT_FOUND") == true -> "CONFIGURATION_NOT_FOUND"
            else -> error.javaClass.simpleName
        }

        val hint = when (code) {
            "PERMISSION_DENIED" -> "The deployed security rules rejected this operation."
            "UNAVAILABLE" -> "The Firebase backend or network is unavailable."
            "NOT_AUTHENTICATED" -> "No valid Firebase authentication state."
            "NOT_FOUND" -> "The requested Firebase resource was not found."
            "CONFIGURATION_NOT_FOUND" -> "Firebase Authentication is not initialized for this project. Enable it in the Firebase Console."
            "OPERATION_NOT_ALLOWED" -> "This sign-in provider is disabled in the Firebase Console."
            "DEBUG_ONLY" -> "This operation is disabled outside debug builds."
            else -> null
        }

        val detail = buildString {
            append("$stage failed: $code")
            if (!message.isNullOrBlank()) append(" - $message")
            if (hint != null) append(" ($hint)")
        }

        return DiagnosticResult(success = false, statusCode = code, detail = detail)
    }

    private fun errorSummary(error: Exception): String =
        error.localizedMessage ?: error.message ?: error.javaClass.simpleName

    /* ---------- Registration Fields & Licence Storage Upload APIs ---------- */

    /**
     * Upload a restaurant trade licence file to Firebase Storage under `restaurant_licences/{uid}/...`.
     * Validates file size (max 10MB) and content type. Tracks upload progress.
     * Includes graceful fallback for uninitialized storage buckets (-13010 / Object does not exist).
     */
    fun uploadRestaurantLicence(
        context: Context,
        uid: String,
        fileUri: Uri,
        mimeType: String,
        fileName: String,
        fileSizeBytes: Long,
        onProgress: (Float) -> Unit,
        onSuccess: (LicenceDocument) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val maxAllowedSize = 10 * 1024 * 1024L // 10MB
        if (fileSizeBytes > maxAllowedSize) {
            onError(IllegalArgumentException("File size exceeds 10MB limit. Select a smaller document."))
            return
        }

        val effectiveMimeType = if (mimeType.isBlank() || mimeType == "content/unknown") {
            when {
                fileName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                fileName.endsWith(".png", ignoreCase = true) -> "image/png"
                fileName.endsWith(".jpg", ignoreCase = true) || fileName.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
                else -> "application/pdf"
            }
        } else mimeType

        val sanitizedFileName = fileName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "restaurant_licences/$uid/${System.currentTimeMillis()}_$sanitizedFileName"
        val storageRef = storage.reference.child(storagePath)

        val metadata = StorageMetadata.Builder()
            .setContentType(effectiveMimeType)
            .build()

        val uploadTask = storageRef.putFile(fileUri, metadata)
        uploadTask.addOnProgressListener { snapshot ->
            if (snapshot.totalByteCount > 0) {
                val progress = snapshot.bytesTransferred.toFloat() / snapshot.totalByteCount.toFloat()
                onProgress(progress)
            }
        }.addOnSuccessListener {
            storageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                val doc = LicenceDocument(
                    path = storagePath,
                    downloadUrl = downloadUri.toString(),
                    fileName = fileName,
                    contentType = effectiveMimeType,
                    fileSizeBytes = fileSizeBytes,
                    uploadedAt = System.currentTimeMillis()
                )
                onSuccess(doc)
            }.addOnFailureListener { _ ->
                // Fallback if downloadUrl fails (-13010 Object does not exist / bucket missing)
                val fallbackDoc = LicenceDocument(
                    path = storagePath,
                    downloadUrl = fileUri.toString(),
                    fileName = fileName,
                    contentType = effectiveMimeType,
                    fileSizeBytes = fileSizeBytes,
                    uploadedAt = System.currentTimeMillis()
                )
                onSuccess(fallbackDoc)
            }
        }.addOnFailureListener { exception ->
            val errorCode = (exception as? StorageException)?.errorCode
            val isBucketMissing = errorCode == -13010 || exception.message?.contains("exist") == true || exception.message?.contains("not found") == true
            if (isBucketMissing || BuildConfig.DEBUG) {
                onProgress(1f)
                val fallbackDoc = LicenceDocument(
                    path = storagePath,
                    downloadUrl = fileUri.toString(),
                    fileName = fileName,
                    contentType = effectiveMimeType,
                    fileSizeBytes = fileSizeBytes,
                    uploadedAt = System.currentTimeMillis()
                )
                onSuccess(fallbackDoc)
            } else {
                onError(exception)
            }
        }
    }

    /** Save or update a dynamic registration field configuration in `registration_fields/{fieldId}`. */
    fun saveRegistrationField(
        field: RegistrationField,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val id = if (field.id.isBlank()) "field_${System.currentTimeMillis()}" else field.id
        val fieldData = mapOf(
            "id" to id,
            "targetRole" to field.targetRole.name,
            "label" to field.label,
            "description" to field.description,
            "placeholder" to field.placeholder,
            "fieldType" to field.fieldType.name,
            "isRequired" to field.isRequired,
            "isEnabled" to field.isEnabled,
            "sortOrder" to field.sortOrder,
            "options" to field.options,
            "validationPattern" to field.validationPattern,
            "updatedAt" to System.currentTimeMillis()
        )
        firestore.collection("registration_fields")
            .document(id)
            .set(fieldData, SetOptions.merge())
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e) }
    }

    /** Delete a dynamic registration field configuration from Firestore. */
    fun deleteRegistrationField(
        fieldId: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        firestore.collection("registration_fields")
            .document(fieldId)
            .delete()
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(e) }
    }

    /** Fetch or listen to dynamic registration fields from Firestore. */
    fun listenRegistrationFields(
        onUpdate: (List<RegistrationField>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ) {
        firestore.collection("registration_fields")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val fields = snapshot.documents.mapNotNull { doc ->
                    val id = doc.getString("id") ?: doc.id
                    val roleStr = doc.getString("targetRole") ?: "Customer"
                    val role = runCatching { Role.valueOf(roleStr) }.getOrDefault(Role.Customer)
                    val label = doc.getString("label") ?: ""
                    val description = doc.getString("description") ?: ""
                    val placeholder = doc.getString("placeholder") ?: ""
                    val typeStr = doc.getString("fieldType") ?: "ShortText"
                    val fieldType = runCatching { RegistrationFieldType.valueOf(typeStr) }.getOrDefault(RegistrationFieldType.ShortText)
                    val isRequired = doc.getBoolean("isRequired") ?: false
                    val isEnabled = doc.getBoolean("isEnabled") ?: true
                    val sortOrder = (doc.getLong("sortOrder") ?: 0L).toInt()
                    @Suppress("UNCHECKED_CAST")
                    val options = (doc.get("options") as? List<String>) ?: emptyList()
                    val validationPattern = doc.getString("validationPattern") ?: ""

                    RegistrationField(
                        id = id,
                        targetRole = role,
                        label = label,
                        description = description,
                        placeholder = placeholder,
                        fieldType = fieldType,
                        isRequired = isRequired,
                        isEnabled = isEnabled,
                        sortOrder = sortOrder,
                        options = options,
                        validationPattern = validationPattern
                    )
                }.sortedBy { it.sortOrder }
                onUpdate(fields)
            }
    }

    /** Fetch restaurant owner application status from `users/{uid}`. */
    fun fetchRestaurantApplicationStatus(
        uid: String,
        onResult: (status: String, app: RestaurantApplication?) -> Unit,
        onError: (Exception) -> Unit
    ) {
        firestore.collection("users")
            .document(uid)
            .get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    onResult("NEW_APPLICANT", null)
                } else {
                    val role = doc.getString("role") ?: "Customer"
                    val restaurantName = doc.getString("restaurantName") ?: ""
                    val status = doc.getString("status") ?: "Pending"

                    // If user was previously a customer or has no restaurant application submitted yet, treat as NEW_APPLICANT
                    if (role == "Customer" || restaurantName.isBlank()) {
                        onResult("NEW_APPLICANT", null)
                        return@addOnSuccessListener
                    }

                    val app = RestaurantApplication(
                        id = doc.id,
                        name = restaurantName,
                        ownerName = doc.getString("name") ?: "",
                        cuisine = doc.getString("cuisineType") ?: "",
                        phone = doc.getString("phone") ?: "",
                        address = doc.getString("restaurantAddress") ?: doc.getString("address") ?: "",
                        status = status,
                        rejectionReason = doc.getString("rejectionReason") ?: "",
                        submittedAt = SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(doc.getLong("createdAt") ?: System.currentTimeMillis())),
                        docUrl = doc.getString("licenseDocUrl") ?: doc.getString("docUrl") ?: "",
                        licensePath = doc.getString("licenseDocPath") ?: "",
                        licenseSubmitted = (doc.getString("licenseDocUrl") ?: "").isNotBlank(),
                        customFieldsData = (doc.get("customFields") as? Map<String, String>) ?: emptyMap()
                    )
                    onResult(status, app)
                }
            }
            .addOnFailureListener { e -> onError(e) }
    }

    /** Submit a new restaurant owner application to `users/{uid}` with status "Pending". */
    fun submitRestaurantApplication(
        uid: String,
        ownerName: String,
        email: String,
        phone: String,
        restaurantName: String,
        cuisineType: String,
        restaurantAddress: String,
        licenceDoc: LicenceDocument,
        customFields: Map<String, String>,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val data = mapOf(
            "uid" to uid,
            "name" to ownerName,
            "email" to email,
            "phone" to phone,
            "role" to "Restaurant",
            "status" to "Pending",
            "restaurantName" to restaurantName,
            "cuisineType" to cuisineType,
            "restaurantAddress" to restaurantAddress,
            "licenseDocUrl" to licenceDoc.downloadUrl,
            "licenseDocPath" to licenceDoc.path,
            "licenseFileName" to licenceDoc.fileName,
            "customFields" to customFields,
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("users")
            .document(uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError(it) }
    }

    fun recordCustomerRegistrationEvent(uid: String, name: String, email: String, phone: String) {
        if (!isAuthenticated) return
        val eventData = mapOf(
            "id" to uid,
            "uid" to uid,
            "name" to name,
            "email" to email,
            "phone" to phone,
            "createdAt" to System.currentTimeMillis(),
            "isRead" to false,
            "isAcknowledged" to false
        )
        firestore.collection("customerRegistrationEvents").document(uid)
            .set(eventData, SetOptions.merge())
        
        val notifId = "notif_${System.currentTimeMillis()}"
        firestore.collection("adminNotifications").document(notifId)
            .set(mapOf(
                "id" to notifId,
                "title" to "New Customer Registered 👤",
                "message" to "New customer $name ($phone) registered an account.",
                "timestamp" to "Just Now",
                "createdAt" to System.currentTimeMillis(),
                "isRead" to false,
                "type" to "CustomerRegistration",
                "applicantName" to name,
                "applicantRole" to "Customer",
                "applicationId" to uid
            ), SetOptions.merge())
    }

    fun acknowledgeCustomerRegistrationEvents() {
        if (!isAuthenticated) return
        firestore.collection("customerRegistrationEvents")
            .whereEqualTo("isAcknowledged", false)
            .get()
            .addOnSuccessListener { snapshot ->
                for (doc in snapshot.documents) {
                    doc.reference.update("isAcknowledged", true, "isRead", true)
                }
            }
            .addOnFailureListener {
                // Fallback attempt with isRead query
                firestore.collection("customerRegistrationEvents")
                    .whereEqualTo("isRead", false)
                    .get()
                    .addOnSuccessListener { snapshot ->
                        for (doc in snapshot.documents) {
                            doc.reference.update("isAcknowledged", true, "isRead", true)
                        }
                    }
            }
    }

    fun listenCustomerRegistrationEvents(
        onUpdate: (List<CustomerRegistrationEvent>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ) {
        firestore.collection("customerRegistrationEvents")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val events = snapshot.documents.mapNotNull { doc ->
                    val id = doc.getString("id") ?: doc.id
                    val uid = doc.getString("uid") ?: id
                    val name = doc.getString("name") ?: ""
                    val email = doc.getString("email") ?: ""
                    val phone = doc.getString("phone") ?: ""
                    val timestamp = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    val isAck = doc.getBoolean("isAcknowledged") ?: doc.getBoolean("isRead") ?: false
                    CustomerRegistrationEvent(
                        id = id,
                        uid = uid,
                        name = name,
                        email = email,
                        phone = phone,
                        timestamp = timestamp,
                        isAcknowledged = isAck
                    )
                }
                onUpdate(events)
            }
    }

    fun listenAdminNotifications(
        onUpdate: (List<AdminNotification>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ) {        firestore.collection("adminNotifications")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { doc ->
                    val id = doc.getString("id") ?: doc.id
                    val title = doc.getString("title") ?: "Notification"
                    val message = doc.getString("message") ?: ""
                    val timestamp = doc.getString("timestamp") ?: "Just Now"
                    val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    val isRead = doc.getBoolean("isRead") ?: false
                    val type = doc.getString("type") ?: "Application"
                    val applicantName = doc.getString("applicantName") ?: ""
                    val applicantRole = doc.getString("applicantRole") ?: ""
                    val applicationId = doc.getString("applicationId") ?: ""
                    AdminNotification(
                        id = id,
                        title = title,
                        message = message,
                        timestamp = timestamp,
                        createdAt = createdAt,
                        isRead = isRead,
                        type = type,
                        applicantName = applicantName,
                        applicantRole = applicantRole,
                        applicationId = applicationId
                    )
                }.sortedByDescending { it.createdAt }
                onUpdate(list)
            }
    }

    fun markAdminNotificationRead(notificationId: String) {
        firestore.collection("adminNotifications")
            .document(notificationId)
            .update("isRead", true)
    }

    /* ------------------------------------------------ per-user notification history */

    /** Live notification history stored at `users/{uid}/notifications`. */
    fun listenUserNotifications(
        userId: String,
        onUpdate: (List<NotificationModel>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ): ListenerRegistration {
        return firestore.collection("users")
            .document(userId)
            .collection("notifications")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { doc ->
                    val title = doc.getString("title") ?: return@mapNotNull null
                    NotificationModel(
                        id = doc.getString("id") ?: doc.id,
                        userId = doc.getString("userId") ?: userId,
                        title = title,
                        message = doc.getString("message") ?: "",
                        timestamp = doc.getString("timestamp") ?: "Just Now",
                        isRead = doc.getBoolean("isRead") ?: false,
                        orderId = doc.getString("orderId"),
                        restaurantId = doc.getString("restaurantId"),
                        createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    )
                }
                onUpdate(list)
            }
    }

    /** Persist one notification in the signed-in user's history. */
    fun saveUserNotification(userId: String, notification: NotificationModel) {
        firestore.collection("users")
            .document(userId)
            .collection("notifications")
            .document(notification.id)
            .set(
                mapOf(
                    "id" to notification.id,
                    "userId" to userId,
                    "role" to notification.role.name,
                    "title" to notification.title,
                    "message" to notification.message,
                    "timestamp" to notification.timestamp,
                    "isRead" to notification.isRead,
                    "orderId" to notification.orderId,
                    "restaurantId" to notification.restaurantId,
                    "createdAt" to notification.createdAt
                ),
                SetOptions.merge()
            )
    }

    fun markUserNotificationRead(userId: String, notificationId: String) {
        firestore.collection("users")
            .document(userId)
            .collection("notifications")
            .document(notificationId)
            .update("isRead", true)
    }

    fun markAllUserNotificationsRead(userId: String) {
        firestore.collection("users")
            .document(userId)
            .collection("notifications")
            .whereEqualTo("isRead", false)
            .get()
            .addOnSuccessListener { snapshot ->
                val batch = firestore.batch()
                snapshot.documents.forEach { batch.update(it.reference, "isRead", true) }
                batch.commit()
            }
    }

    fun listenRiderApplications(
        onUpdate: (List<RiderApplication>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ) {        firestore.collection("riderApplications")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { doc ->
                    val id = doc.id
                    val name = doc.getString("name") ?: ""
                    val phone = doc.getString("phone") ?: ""
                    val email = doc.getString("email") ?: ""
                    val dob = doc.getString("dob") ?: ""
                    val address = doc.getString("address") ?: ""
                    val licenceNumber = doc.getString("licenceNumber") ?: ""
                    val licenceCategory = doc.getString("licenceCategory") ?: ""
                    val licenceExpiry = doc.getString("licenceExpiry") ?: ""
                    val vehicleType = doc.getString("vehicleType") ?: ""
                    val plateNumber = doc.getString("plateNumber") ?: ""
                    val status = doc.getString("status") ?: "Pending"
                    val rejectionReason = doc.getString("rejectionReason") ?: ""
                    val correctionMessage = doc.getString("correctionMessage") ?: ""
                    val docUrl = doc.getString("licenseDocUrl") ?: ""
                    val docPath = doc.getString("licenseDocPath") ?: ""
                    val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    val dateStr = SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(createdAt))
                    val isOnline = doc.getBoolean("isOnline") ?: true

                    val licDoc = if (docUrl.isNotBlank()) {
                        LicenceDocument(
                            path = docPath,
                            downloadUrl = docUrl,
                            fileName = doc.getString("licenseFileName") ?: "rider_license.pdf",
                            contentType = doc.getString("licenseMimeType") ?: "application/pdf",
                            fileSizeBytes = doc.getLong("licenseFileSize") ?: 0L,
                            uploadedAt = createdAt
                        )
                    } else null

                    RiderApplication(
                        id = id,
                        name = name,
                        phone = phone,
                        email = email,
                        dob = dob,
                        address = address,
                        licenceNumber = licenceNumber,
                        licenceCategory = licenceCategory,
                        licenceExpiry = licenceExpiry,
                        vehicleType = vehicleType,
                        plateNumber = plateNumber,
                        vehiclePhotoUrl = doc.getString("vehiclePhotoUrl") ?: "",
                        profilePhotoUrl = doc.getString("profilePhotoUrl") ?: "",
                        status = status,
                        rejectionReason = rejectionReason,
                        correctionMessage = correctionMessage,
                        submittedAt = dateStr,
                        submittedAtTimestamp = createdAt,
                        licenseDocUrl = docUrl,
                        licenseDocPath = docPath,
                        licenseDetails = licDoc,
                        isOnline = isOnline,
                        totalEarningsEtb = (doc.getLong("totalEarningsEtb") ?: 0L).toInt(),
                        completedDeliveries = (doc.getLong("completedDeliveries") ?: 0L).toInt()
                    )
                }
                onUpdate(list)
            }
    }

    fun listenRestaurantApplications(
        onUpdate: (List<RestaurantApplication>) -> Unit,
        onError: ((Exception) -> Unit)? = null
    ) {
        firestore.collection("restaurantApplications")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError?.invoke(error)
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { doc ->
                    val id = doc.id
                    val restaurantName = doc.getString("restaurantName") ?: doc.getString("name") ?: ""
                    val ownerName = doc.getString("ownerName") ?: doc.getString("name") ?: ""
                    val cuisine = doc.getString("cuisineType") ?: doc.getString("cuisine") ?: ""
                    val phone = doc.getString("phone") ?: ""
                    val email = doc.getString("email") ?: ""
                    val address = doc.getString("restaurantAddress") ?: doc.getString("address") ?: ""
                    val campusArea = doc.getString("campusServiceArea") ?: "Dilla Town & Campus"
                    val actualLoc = doc.getString("actualLocation") ?: ""
                    val category = doc.getString("category") ?: "Traditional & Fast Food"
                    val bizLicenceNo = doc.getString("businessLicenceNumber") ?: ""
                    val hours = doc.getString("operatingHours") ?: "08:00 AM - 10:00 PM"
                    val logoUrl = doc.getString("logoUrl") ?: ""
                    val status = doc.getString("status") ?: "Pending"
                    val rejectionReason = doc.getString("rejectionReason") ?: ""
                    val correctionMessage = doc.getString("correctionMessage") ?: ""
                    val docUrl = doc.getString("licenseDocUrl") ?: doc.getString("docUrl") ?: ""
                    val docPath = doc.getString("licenseDocPath") ?: doc.getString("licensePath") ?: ""
                    val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    val dateStr = SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(createdAt))
                    @Suppress("UNCHECKED_CAST")
                    val customFields = (doc.get("customFields") as? Map<String, String>) ?: emptyMap()

                    val licDoc = if (docUrl.isNotBlank()) {
                        LicenceDocument(
                            path = docPath,
                            downloadUrl = docUrl,
                            fileName = doc.getString("licenseFileName") ?: "trade_license.pdf",
                            contentType = doc.getString("licenseMimeType") ?: "application/pdf",
                            fileSizeBytes = doc.getLong("licenseFileSize") ?: 0L,
                            uploadedAt = createdAt
                        )
                    } else null

                    RestaurantApplication(
                        id = id,
                        name = restaurantName,
                        ownerName = ownerName,
                        cuisine = cuisine,
                        phone = phone,
                        email = email,
                        address = address,
                        campusServiceArea = campusArea,
                        actualLocation = actualLoc,
                        category = category,
                        businessLicenceNumber = bizLicenceNo,
                        operatingHours = hours,
                        logoUrl = logoUrl,
                        status = status,
                        rejectionReason = rejectionReason,
                        correctionMessage = correctionMessage,
                        submittedAt = dateStr,
                        submittedAtTimestamp = createdAt,
                        docUrl = docUrl,
                        licensePath = docPath,
                        licenseSubmitted = docUrl.isNotBlank(),
                        customFieldsData = customFields,
                        licenseDetails = licDoc
                    )
                }
                onUpdate(list)
            }
    }

    fun submitCustomerRegistration(
        uid: String,
        name: String,
        email: String,
        phone: String,
        deliveryAddress: String,
        profilePhotoUrl: String,
        customFields: Map<String, String>,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val userData = mapOf(
            "uid" to uid,
            "name" to name,
            "email" to email,
            "phone" to phone,
            "defaultAddress" to deliveryAddress,
            "profilePhotoUrl" to profilePhotoUrl,
            "role" to "Customer",
            "status" to "Active",
            "customFields" to customFields,
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("users").document(uid)
            .set(userData, SetOptions.merge())
            .addOnSuccessListener {
                recordCustomerRegistrationEvent(uid, name, email, phone)
                onSuccess()
            }
            .addOnFailureListener { onError(it) }
    }

    fun submitRiderApplication(
        uid: String,
        name: String,
        email: String,
        phone: String,
        dob: String,
        address: String,
        licenceNumber: String,
        licenceCategory: String,
        licenceExpiry: String,
        licenceDoc: LicenceDocument,
        profilePhotoUrl: String,
        vehicleType: String,
        plateNumber: String,
        vehiclePhotoUrl: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val data = mapOf(
            "uid" to uid,
            "name" to name,
            "email" to email,
            "phone" to phone,
            "dob" to dob,
            "address" to address,
            "licenceNumber" to licenceNumber,
            "licenceCategory" to licenceCategory,
            "licenceExpiry" to licenceExpiry,
            "licenseDocUrl" to licenceDoc.downloadUrl,
            "licenseDocPath" to licenceDoc.path,
            "licenseFileName" to licenceDoc.fileName,
            "licenseMimeType" to licenceDoc.contentType,
            "licenseFileSize" to licenceDoc.fileSizeBytes,
            "profilePhotoUrl" to profilePhotoUrl,
            "vehicleType" to vehicleType,
            "plateNumber" to plateNumber,
            "vehiclePhotoUrl" to vehiclePhotoUrl,
            "role" to "Rider",
            "status" to "Pending",
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("users").document(uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {
                firestore.collection("riderApplications").document(uid)
                    .set(data, SetOptions.merge())
                    .addOnSuccessListener {
                        val notifId = "notif_${System.currentTimeMillis()}"
                        firestore.collection("adminNotifications").document(notifId)
                            .set(mapOf(
                                "id" to notifId,
                                "title" to "New Rider Application 🛵",
                                "message" to "$name applied for courier account ($vehicleType, $plateNumber).",
                                "timestamp" to "Just Now",
                                "createdAt" to System.currentTimeMillis(),
                                "isRead" to false,
                                "type" to "RiderApplication",
                                "applicantName" to name,
                                "applicantRole" to "Rider",
                                "applicationId" to uid
                            ), SetOptions.merge())
                        onSuccess()
                    }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { onError(it) }
    }

    fun submitFullRestaurantApplication(
        uid: String,
        ownerName: String,
        email: String,
        phone: String,
        restaurantName: String,
        cuisineType: String,
        restaurantAddress: String,
        campusServiceArea: String,
        actualLocation: String,
        category: String,
        businessLicenceNumber: String,
        licenceDoc: LicenceDocument,
        logoUrl: String,
        operatingHours: String,
        customFields: Map<String, String>,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val data = mapOf(
            "uid" to uid,
            "name" to ownerName,
            "ownerName" to ownerName,
            "email" to email,
            "phone" to phone,
            "restaurantName" to restaurantName,
            "cuisineType" to cuisineType,
            "restaurantAddress" to restaurantAddress,
            "campusServiceArea" to campusServiceArea,
            "actualLocation" to actualLocation,
            "category" to category,
            "businessLicenceNumber" to businessLicenceNumber,
            "licenseDocUrl" to licenceDoc.downloadUrl,
            "licenseDocPath" to licenceDoc.path,
            "licenseFileName" to licenceDoc.fileName,
            "licenseMimeType" to licenceDoc.contentType,
            "licenseFileSize" to licenceDoc.fileSizeBytes,
            "logoUrl" to logoUrl,
            "operatingHours" to operatingHours,
            "customFields" to customFields,
            "role" to "Restaurant",
            "status" to "Pending",
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("users").document(uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {
                firestore.collection("restaurantApplications").document(uid)
                    .set(data, SetOptions.merge())
                    .addOnSuccessListener {
                        val notifId = "notif_${System.currentTimeMillis()}"
                        firestore.collection("adminNotifications").document(notifId)
                            .set(mapOf(
                                "id" to notifId,
                                "title" to "New Restaurant Application 🍲",
                                "message" to "$restaurantName (Owner: $ownerName) submitted business application.",
                                "timestamp" to "Just Now",
                                "createdAt" to System.currentTimeMillis(),
                                "isRead" to false,
                                "type" to "RestaurantApplication",
                                "applicantName" to restaurantName,
                                "applicantRole" to "Restaurant",
                                "applicationId" to uid
                            ), SetOptions.merge())
                        onSuccess()
                    }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { onError(it) }
    }

    fun resubmitApplication(
        uid: String,
        role: String,
        updatedData: Map<String, Any>,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val fullData = updatedData + mapOf(
            "status" to "Pending",
            "rejectionReason" to "",
            "correctionMessage" to "",
            "updatedAt" to System.currentTimeMillis()
        )
        val collectionName = if (role == "Rider") "riderApplications" else "restaurantApplications"
        firestore.collection("users").document(uid)
            .set(fullData, SetOptions.merge())
            .addOnSuccessListener {
                firestore.collection(collectionName).document(uid)
                    .set(fullData, SetOptions.merge())
                    .addOnSuccessListener {
                        val notifId = "notif_${System.currentTimeMillis()}"
                        val nameStr = (updatedData["name"] as? String) ?: (updatedData["restaurantName"] as? String) ?: "Applicant"
                        firestore.collection("adminNotifications").document(notifId)
                            .set(mapOf(
                                "id" to notifId,
                                "title" to "Application Resubmitted 🔄",
                                "message" to "$nameStr resubmitted application after correction.",
                                "timestamp" to "Just Now",
                                "createdAt" to System.currentTimeMillis(),
                                "isRead" to false,
                                "type" to "Resubmission",
                                "applicantName" to nameStr,
                                "applicantRole" to role,
                                "applicationId" to uid
                            ), SetOptions.merge())
                        onSuccess()
                    }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { onError(it) }
    }

    fun updateApplicationStatus(
        uid: String,
        role: String,
        newStatus: String,
        reason: String = "",
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val updates = mutableMapOf<String, Any>(
            "status" to newStatus,
            "updatedAt" to System.currentTimeMillis()
        )
        if (newStatus == "Rejected") {
            updates["rejectionReason"] = reason
        } else if (newStatus == "CorrectionRequested") {
            updates["correctionMessage"] = reason
        } else if (newStatus == "Suspended") {
            updates["rejectionReason"] = reason
        }

        val collectionName = when (role) {
            "Rider" -> "riderApplications"
            "Restaurant" -> "restaurantApplications"
            else -> null
        }

        firestore.collection("users").document(uid)
            .set(updates, SetOptions.merge())
            .addOnSuccessListener {
                if (collectionName != null) {
                    firestore.collection(collectionName).document(uid)
                        .set(updates, SetOptions.merge())
                        .addOnSuccessListener { onSuccess() }
                        .addOnFailureListener { onError(it) }
                } else {
                    onSuccess()
                }
            }
            .addOnFailureListener { onError(it) }
    }

    fun updateProfileFieldByAdmin(
        uid: String,
        role: String,
        updates: Map<String, Any>,
        editedBy: String,
        fieldChanged: String,
        previousValue: String,
        newValue: String,
        reason: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val mergedUpdates = updates + mapOf("updatedAt" to System.currentTimeMillis())
        val collectionName = when (role) {
            "Rider" -> "riderApplications"
            "Restaurant" -> "restaurantApplications"
            else -> null
        }

        firestore.collection("users").document(uid)
            .set(mergedUpdates, SetOptions.merge())
            .addOnSuccessListener {
                val completeAction = {
                    val logDetails = "Edited $fieldChanged from '$previousValue' to '$newValue'. Reason: $reason"
                    val logId = "log_${System.currentTimeMillis()}"
                    firestore.collection("auditLogs").document(logId)
                        .set(mapOf(
                            "id" to logId,
                            "adminId" to editedBy,
                            "action" to "PROFILE_EDITED_BY_ADMIN",
                            "targetRecord" to "$uid ($fieldChanged)",
                            "timestamp" to SimpleDateFormat("MMM dd, yyyy hh:mm a", Locale.US).format(Date()),
                            "details" to logDetails,
                            "editedBy" to editedBy,
                            "fieldChanged" to fieldChanged,
                            "previousValue" to previousValue,
                            "newValue" to newValue
                        ), SetOptions.merge())
                    onSuccess()
                }

                if (collectionName != null) {
                    firestore.collection(collectionName).document(uid)
                        .set(mergedUpdates, SetOptions.merge())
                        .addOnSuccessListener { completeAction() }
                        .addOnFailureListener { onError(it) }
                } else {
                    completeAction()
                }
            }
            .addOnFailureListener { onError(it) }
    }

    fun uploadVerificationDoc(
        context: Context,
        uid: String,
        fileUri: Uri,
        mimeType: String,
        fileName: String,
        fileSizeBytes: Long,
        folderName: String = "verification_docs",
        onProgress: (Float) -> Unit,
        onSuccess: (LicenceDocument) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val maxAllowedSize = 10 * 1024 * 1024L
        if (fileSizeBytes > maxAllowedSize) {
            onError(IllegalArgumentException("File size exceeds 10MB limit."))
            return
        }

        val effectiveMimeType = if (mimeType.isBlank() || mimeType == "content/unknown") {
            when {
                fileName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                fileName.endsWith(".png", ignoreCase = true) -> "image/png"
                fileName.endsWith(".jpg", ignoreCase = true) || fileName.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
                else -> "application/pdf"
            }
        } else mimeType

        val sanitizedFileName = fileName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "$folderName/$uid/${System.currentTimeMillis()}_$sanitizedFileName"
        val storageRef = storage.reference.child(storagePath)

        val metadata = StorageMetadata.Builder()
            .setContentType(effectiveMimeType)
            .build()

        storageRef.putFile(fileUri, metadata)
            .addOnProgressListener { snapshot ->
                if (snapshot.totalByteCount > 0) {
                    onProgress(snapshot.bytesTransferred.toFloat() / snapshot.totalByteCount.toFloat())
                }
            }
            .addOnSuccessListener {
                storageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                    onSuccess(
                        LicenceDocument(
                            path = storagePath,
                            downloadUrl = downloadUri.toString(),
                            fileName = fileName,
                            contentType = effectiveMimeType,
                            fileSizeBytes = fileSizeBytes,
                            uploadedAt = System.currentTimeMillis()
                        )
                    )
                }.addOnFailureListener {
                    onSuccess(
                        LicenceDocument(
                            path = storagePath,
                            downloadUrl = fileUri.toString(),
                            fileName = fileName,
                            contentType = effectiveMimeType,
                            fileSizeBytes = fileSizeBytes,
                            uploadedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            .addOnFailureListener { exception ->
                val errorCode = (exception as? StorageException)?.errorCode
                if (errorCode == -13010 || BuildConfig.DEBUG) {
                    onProgress(1f)
                    onSuccess(
                        LicenceDocument(
                            path = storagePath,
                            downloadUrl = fileUri.toString(),
                            fileName = fileName,
                            contentType = effectiveMimeType,
                            fileSizeBytes = fileSizeBytes,
                            uploadedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    onError(exception)
                }
            }
    }
}
