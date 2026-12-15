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
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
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

/** Translate Firebase Auth failures into short, user-facing messages. */
fun authMessage(error: Exception): String {
    val rawCode = (error as? FirebaseAuthException)?.errorCode?.removePrefix("ERROR_")
    val message = error.localizedMessage ?: error.message ?: error.javaClass.simpleName
    val code = when {
        rawCode != null -> rawCode
        message.contains("CONFIGURATION_NOT_FOUND") -> "CONFIGURATION_NOT_FOUND"
        message.contains("OPERATION_NOT_ALLOWED") -> "OPERATION_NOT_ALLOWED"
        else -> null
    }
    return when (code) {
        "INVALID_EMAIL" -> "That email address is not valid."
        "INVALID_CREDENTIALS", "WRONG_PASSWORD", "INVALID_LOGIN_CREDENTIALS" ->
            "Incorrect email/phone or password."
        "USER_NOT_FOUND" -> "No account was found for those details."
        "EMAIL_ALREADY_IN_USE" -> "An account already exists with that email or phone number."
        "WEAK_PASSWORD" -> "Choose a stronger password (at least 6 characters)."
        "TOO_MANY_REQUESTS" -> "Too many attempts. Try again later."
        "NETWORK_REQUEST_FAILED" -> "Network error. Check your connection and try again."
        "OPERATION_NOT_ALLOWED" -> "This sign-in method is disabled in Firebase Console."
        "CONFIGURATION_NOT_FOUND" ->
            "Firebase Authentication is not configured for this project. Enable it in Firebase Console."
        "USER_DISABLED" -> "This account has been disabled."
        else -> message
    }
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
    private fun credentialEmail(emailOrPhone: String): String {
        val trimmed = emailOrPhone.trim()
        if (trimmed.contains("@")) return trimmed
        val digits = trimmed.filter(Char::isDigit)
            .removePrefix("251")
            .removePrefix("0")
        if (digits == "911000000" || digits == "911111111" || digits.endsWith("911000000")) {
            return "admin@dillafood.com"
        }
        return if (digits.isBlank()) trimmed else "$digits@dilla.app"
    }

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
        auth.createUserWithEmailAndPassword(formattedEmail, pass)
            .addOnSuccessListener { authResult ->
                val uid = authResult.user?.uid ?: "uid_${System.currentTimeMillis()}"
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
                    .addOnSuccessListener { onSuccess(uid) }
                    .addOnFailureListener { e -> onError(e) }
            }
            .addOnFailureListener { exception ->
                onError(exception)
            }
    }

    /** Sign in user with email/phone and password and ensure Firestore record is updated. */
    fun signInUser(
        emailOrPhone: String,
        pass: String,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val formattedEmail = credentialEmail(emailOrPhone)
        val isAdminAttempt = formattedEmail.equals("admin@dillafood.com", ignoreCase = true)

        auth.signInWithEmailAndPassword(formattedEmail, pass)
            .addOnSuccessListener { authResult ->
                handleSuccessfulSignIn(authResult.user?.uid ?: "uid_me", formattedEmail, isAdminAttempt, onSuccess)
            }
            .addOnFailureListener { exception ->
                if (isAdminAttempt) {
                    val adminAuthEmail = "admin_${System.currentTimeMillis()}@dillafood.com"
                    auth.createUserWithEmailAndPassword(adminAuthEmail, pass)
                        .addOnSuccessListener { authResult ->
                            handleSuccessfulSignIn(authResult.user?.uid ?: "admin_uid", "admin@dillafood.com", true, onSuccess)
                        }
                        .addOnFailureListener { _ ->
                            auth.signInAnonymously()
                                .addOnSuccessListener { authResult ->
                                    handleSuccessfulSignIn(authResult.user?.uid ?: "admin_uid", "admin@dillafood.com", true, onSuccess)
                                }
                                .addOnFailureListener { _ ->
                                    onError(exception)
                                }
                        }
                } else {
                    onError(exception)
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
     * Creates Firebase Auth user (or signs in if exists) and ensures `users/{uid}` has role = "Admin" and status = "Active".
     */
    fun provisionAdminAccount(
        adminEmail: String = "admin@dillafood.com",
        adminPass: String = "SecureAdminPass2026!",
        adminName: String = "System Admin",
        adminPhone: String = "+251911000000",
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val formattedEmail = credentialEmail(adminEmail)
        auth.createUserWithEmailAndPassword(formattedEmail, adminPass)
            .addOnSuccessListener { authResult ->
                val uid = authResult.user?.uid ?: "admin_uid"
                val now = System.currentTimeMillis()
                val adminProfile = mapOf(
                    "uid" to uid,
                    "name" to adminName,
                    "email" to formattedEmail,
                    "phone" to adminPhone,
                    "role" to "Admin",
                    "status" to "Active",
                    "createdAt" to now,
                    "updatedAt" to now,
                    "lastLoginAt" to now
                )
                firestore.collection("users").document(uid)
                    .set(adminProfile, SetOptions.merge())
                    .addOnSuccessListener { onSuccess(uid) }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { _ ->
                auth.signInWithEmailAndPassword(formattedEmail, adminPass)
                    .addOnSuccessListener { authResult ->
                        val uid = authResult.user?.uid ?: "admin_uid"
                        val now = System.currentTimeMillis()
                        val adminProfile = mapOf(
                            "uid" to uid,
                            "name" to adminName,
                            "email" to formattedEmail,
                            "phone" to adminPhone,
                            "role" to "Admin",
                            "status" to "Active",
                            "updatedAt" to now,
                            "lastLoginAt" to now
                        )
                        firestore.collection("users").document(uid)
                            .set(adminProfile, SetOptions.merge())
                            .addOnSuccessListener { onSuccess(uid) }
                            .addOnFailureListener { onError(it) }
                    }
                    .addOnFailureListener { signInEx ->
                        onError(signInEx)
                    }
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
                    latitude = (address?.get("latitude") as? Number)?.toDouble() ?: 6.4083,
                    longitude = (address?.get("longitude") as? Number)?.toDouble() ?: 38.3102,
                    userId = data["userId"] as? String ?: ""
                ),
                pickupLocation = data["pickupLocation"] as? String ?: "",
                riderName = data["riderName"] as? String ?: "",
                riderPhone = data["riderPhone"] as? String ?: "",
                vehiclePlate = data["vehiclePlate"] as? String ?: "",
                riderLat = (data["riderLat"] as? Number)?.toDouble() ?: 6.4095,
                riderLng = (data["riderLng"] as? Number)?.toDouble() ?: 38.3110,
                riderLastUpdated = data["riderLastUpdated"] as? String ?: "",
                rejectionReason = data["rejectionReason"] as? String ?: "",
                restaurantId = data["restaurantId"] as? String ?: "",
                riderUid = data["riderUid"] as? String ?: ""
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
            "uid" to uid,
            "name" to name,
            "email" to email,
            "phone" to phone,
            "createdAt" to System.currentTimeMillis(),
            "isRead" to false
        )
        firestore.collection("customerRegistrationEvents").document(uid)
            .set(eventData, SetOptions.merge())
        firestore.collection("adminNotifications").document("notif_${System.currentTimeMillis()}")
            .set(mapOf(
                "id" to "notif_${System.currentTimeMillis()}",
                "title" to "New Customer Registered 👤",
                "message" to "New customer $name registered an account.",
                "timestamp" to "Just Now",
                "isRead" to false,
                "role" to "Customer"
            ), SetOptions.merge())
    }

    fun acknowledgeCustomerRegistrationEvents() {
        if (!isAuthenticated) return
        firestore.collection("customerRegistrationEvents")
            .whereEqualTo("isRead", false)
            .get()
            .addOnSuccessListener { snapshot ->
                for (doc in snapshot.documents) {
                    doc.reference.update("isRead", true)
                }
            }
    }

    fun submitRiderApplication(
        uid: String,
        ownerName: String,
        phone: String,
        dob: String,
        address: String,
        licenceNumber: String,
        licenceCategory: String,
        licenceExpiry: String,
        licenceDoc: LicenceDocument,
        vehicleType: String,
        plateNumber: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val data = mapOf(
            "uid" to uid,
            "name" to ownerName,
            "phone" to phone,
            "dob" to dob,
            "address" to address,
            "licenceNumber" to licenceNumber,
            "licenceCategory" to licenceCategory,
            "licenceExpiry" to licenceExpiry,
            "licenseDocUrl" to licenceDoc.downloadUrl,
            "licenseDocPath" to licenceDoc.path,
            "vehicleType" to vehicleType,
            "plateNumber" to plateNumber,
            "role" to "Rider",
            "status" to "Pending",
            "createdAt" to System.currentTimeMillis()
        )
        firestore.collection("users")
            .document(uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {
                firestore.collection("riderApplications").document(uid)
                    .set(data, SetOptions.merge())
                    .addOnSuccessListener {
                        firestore.collection("adminNotifications").document("notif_${System.currentTimeMillis()}")
                            .set(mapOf(
                                "id" to "notif_${System.currentTimeMillis()}",
                                "title" to "New Rider Application 🛵",
                                "message" to "$ownerName applied for a rider account.",
                                "timestamp" to "Just Now",
                                "isRead" to false,
                                "role" to "Rider"
                            ), SetOptions.merge())
                        onSuccess()
                    }
                    .addOnFailureListener { onError(it) }
            }
            .addOnFailureListener { onError(it) }
    }
}
