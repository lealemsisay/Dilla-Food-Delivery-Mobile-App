package com.dilla.food.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.net.Uri
import java.util.Locale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.dilla.food.BuildConfig
import com.dilla.food.R
import com.dilla.food.data.*
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) { delay(1400); onDone() }
    Box(Modifier.fillMaxSize().background(PrimaryColor), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(id = R.drawable.app_icon),
                contentDescription = "Dilla Food App Icon",
                modifier = Modifier
                    .size(100.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(16.dp))
            Text("Dilla Food Delivery", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Dilla Town & Campus Network", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
    }
}

@Composable
fun SignInScreen(
    vm: AppVm,
    onSignedIn: (Role, String?) -> Unit
) {
    val context = LocalContext.current
    var createAccount by remember { mutableStateOf(false) }
    var showForgotPassword by remember { mutableStateOf(false) }
    var showRestaurantAuthDialog by remember { mutableStateOf(false) }

    // Restaurant Google / Application State Management
    var restaurantAppStatus by remember { mutableStateOf<String?>(null) } // null, "NEW_APPLICANT", "Pending", "Approved", "Rejected", "Suspended"
    var currentRestaurantApp by remember { mutableStateOf<RestaurantApplication?>(null) }
    var showRestaurantRegistrationForm by remember { mutableStateOf(false) }

    // Common Auth Form Fields
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var resetSent by remember { mutableStateOf(false) }
    var otpVerificationId by remember { mutableStateOf<String?>(null) }
    var otpCode by remember { mutableStateOf("") }
    var otpError by remember { mutableStateOf<String?>(null) }
    var otpSending by remember { mutableStateOf(false) }

    // Dynamic Customer Form Values
    val customerCustomValues = remember { mutableStateMapOf<String, String>() }

    fun finishSession() {
        vm.resolveSession { resolvedRole, resolvedStatus, resolveError ->
            if (resolvedRole != null) {
                isSubmitting = false
                infoMessage = null
                error = null
                onSignedIn(resolvedRole, resolvedStatus ?: "Active")
            } else {
                isSubmitting = false
                error = resolveError ?: "Signed in, but your account profile could not be loaded."
            }
        }
    }

    fun signInWithEmailOrPhone() {
        error = when {
            !createAccount && email.isBlank() && phone.length != 9 ->
                "Enter your email address or a valid 9-digit Ethiopian phone number."
            !createAccount && email.isNotBlank() && !email.contains("@") ->
                "Enter a valid email address or leave it blank and use your phone number."
            !createAccount && pass.isBlank() -> "Enter your password."
            createAccount && name.isBlank() -> "Please enter your full name."
            createAccount && phone.length != 9 -> "Please enter a valid 9-digit Ethiopian phone number after +251."
            createAccount && pass.length < 6 -> "Password must be at least 6 characters."
            else -> null
        }
        if (error != null) return

        isSubmitting = true
        val identifier = if (email.isNotBlank()) email.trim() else phone

        if (createAccount) {
            val extraData = buildMap<String, Any> {
                put("phone", "+251 $phone")
                if (customerCustomValues.isNotEmpty()) put("customFields", customerCustomValues.toMap())
            }
            vm.repository.signUpUser(
                email = identifier,
                pass = pass,
                role = Role.Customer, // Public self-registration is strictly Customer role
                name = name,
                phone = "+251 $phone",
                extraData = extraData,
                onSuccess = { finishSession() },
                onError = { exception ->
                    isSubmitting = false
                    error = authMessage(exception)
                }
            )
        } else {
            vm.repository.signInUser(
                emailOrPhone = identifier,
                pass = pass,
                onSuccess = { finishSession() },
                onError = { exception ->
                    isSubmitting = false
                    error = authMessage(exception)
                }
            )
        }
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                isSubmitting = false
                error = "Google did not return an ID token. Check the OAuth client configuration and SHA-1 fingerprint."
                return@rememberLauncherForActivityResult
            }
            vm.repository.signInWithGoogle(
                idToken = idToken,
                onSuccess = {
                    val uid = vm.repository.currentAuthUid
                    if (showRestaurantAuthDialog && uid != null) {
                        vm.repository.fetchRestaurantApplicationStatus(
                            uid = uid,
                            onResult = { status, app ->
                                isSubmitting = false
                                restaurantAppStatus = status
                                currentRestaurantApp = app
                                if (status == "NEW_APPLICANT") {
                                    showRestaurantRegistrationForm = true
                                } else if (status == "Approved") {
                                    finishSession()
                                }
                            },
                            onError = { e ->
                                isSubmitting = false
                                error = authMessage(e)
                            }
                        )
                    } else {
                        vm.repository.ensureUserDocument(
                            phone = if (phone.length == 9) "+251 $phone" else "",
                            onSuccess = { finishSession() },
                            onError = { exception ->
                                isSubmitting = false
                                error = authMessage(exception)
                            }
                        )
                    }
                },
                onError = { exception ->
                    isSubmitting = false
                    error = authMessage(exception)
                }
            )
        } catch (exception: ApiException) {
            isSubmitting = false
            error = "Google Sign-In failed (${exception.statusCode}). Check the OAuth client, SHA-1 fingerprint, and network connection."
        }
    }

    val googleSignOutHelper = {
        vm.repository.signOutCurrentUser()
        try {
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .requestEmail()
                .build()
            GoogleSignIn.getClient(context, options).signOut()
        } catch (_: Exception) {}
        restaurantAppStatus = null
        currentRestaurantApp = null
        showRestaurantRegistrationForm = false
        showRestaurantAuthDialog = false
    }

    fun signInWithGoogle(forRestaurant: Boolean = false) {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            error = "Google Sign-In is not configured. Add an OAuth web client for package com.dilla.food in Firebase Console, re-download google-services.json, then rebuild."
            return
        }
        showRestaurantAuthDialog = forRestaurant
        isSubmitting = true
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .requestEmail()
            .build()
        val client = GoogleSignIn.getClient(context, options)
        client.signOut().addOnCompleteListener {
            client.signInIntent.also { intent ->
                googleSignInLauncher.launch(intent)
            }
        }
    }

    fun startPhoneOtp() {
        error = null
        if (phone.length != 9) {
            error = "Enter a valid 9-digit Ethiopian phone number after +251 to receive an SMS code."
            return
        }
        val activity = context as? android.app.Activity
        if (activity == null) {
            error = "Phone verification needs a foreground activity."
            return
        }
        otpSending = true
        vm.repository.startPhoneVerification(
            activity = activity,
            phoneE164 = "+251$phone",
            onCodeSent = { verificationId ->
                otpSending = false
                otpCode = ""
                otpError = null
                otpVerificationId = verificationId
            },
            onAutoVerified = {
                otpSending = false
                vm.repository.ensureUserDocument(
                    phone = "+251 $phone",
                    onSuccess = { finishSession() },
                    onError = { exception ->
                        isSubmitting = false
                        error = authMessage(exception)
                    }
                )
            },
            onError = { exception ->
                otpSending = false
                error = authMessage(exception)
            }
        )
    }

    fun confirmPhoneOtp() {
        val verificationId = otpVerificationId ?: return
        if (otpCode.length != 6) {
            otpError = "Enter the 6-digit code from the SMS."
            return
        }
        isSubmitting = true
        vm.repository.confirmPhoneCode(
            verificationId = verificationId,
            code = otpCode,
            onSuccess = {
                otpVerificationId = null
                otpCode = ""
                vm.repository.ensureUserDocument(
                    phone = "+251 $phone",
                    onSuccess = { finishSession() },
                    onError = { exception ->
                        isSubmitting = false
                        otpError = authMessage(exception)
                    }
                )
            },
            onError = { exception ->
                isSubmitting = false
                otpError = authMessage(exception)
            }
        )
    }

    // Handle Restaurant Application & Registration Screens
    if (showRestaurantRegistrationForm && restaurantAppStatus == "NEW_APPLICANT") {
        RestaurantRegistrationScreen(
            vm = vm,
            onSubmitted = {
                restaurantAppStatus = "Pending"
                showRestaurantRegistrationForm = false
            },
            onSignOut = googleSignOutHelper
        )
        return
    }

    if (restaurantAppStatus == "Pending") {
        PendingApprovalScreen(
            roleName = "Restaurant Owner",
            onSignOut = googleSignOutHelper
        )
        return
    }

    if (restaurantAppStatus == "Rejected") {
        RestaurantRejectedScreen(
            app = currentRestaurantApp,
            onSignOut = googleSignOutHelper
        )
        return
    }

    if (restaurantAppStatus == "Suspended") {
        RestaurantSuspendedScreen(
            onSignOut = googleSignOutHelper
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .imePadding()
    ) {
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.app_icon),
                contentDescription = "App Icon",
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text("DILLA FOOD DELIVERY", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor, letterSpacing = 1.sp)
                Text("Town & Campus Network", fontSize = 12.sp, color = GrayColor)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            if (createAccount) "Customer Registration" else "Customer Sign In",
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = InkColor
        )

        Spacer(Modifier.height(8.dp))
        Text(
            if (createAccount) "Create a customer account to order food across Dilla town & campus."
            else "Sign in with your email, phone, or Google account.",
            fontSize = 11.sp,
            color = GrayColor
        )

        if (createAccount) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Full Name *") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }

        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter(Char::isDigit).take(9) },
            label = { Text("Phone Number") },
            prefix = { Text("+251 ") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        )

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email Address (Optional)") },
            placeholder = { Text("e.g. user@dilla.edu.et") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        )

        OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        )

        // Dynamic Customer Registration Fields Configured by Admin
        if (createAccount) {
            val customerFields = vm.dynamicRegistrationFields.filter { it.targetRole == Role.Customer }
            if (customerFields.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Additional Registration Fields", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                DynamicFormRenderer(
                    fields = customerFields,
                    values = customerCustomValues,
                    onValueChange = { k, v -> customerCustomValues[k] = v }
                )
            }
        }

        error?.let {
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }

        infoMessage?.let {
            Text(it, color = TertiaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }

        vm.authError?.let {
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            if (isSubmitting) "Please wait..." else if (createAccount) "Create Account" else "Sign In",
            enabled = !isSubmitting
        ) {
            signInWithEmailOrPhone()
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = { showForgotPassword = true }) {
                Text("Forgot Password?", fontSize = 11.sp, color = GrayColor)
            }
            TextButton(onClick = {
                createAccount = !createAccount
                error = null
                infoMessage = null
            }) {
                Text(
                    if (createAccount) "Existing Customer? Sign In" else "New Customer? Register",
                    fontSize = 12.sp,
                    color = PrimaryColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        // Google Authentication Option
        OutlinedButton(
            onClick = { signInWithGoogle(forRestaurant = false) },
            enabled = !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountCircle, contentDescription = "Google", tint = PrimaryColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Continue with Google", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor)
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { startPhoneOtp() },
            enabled = !isSubmitting && !otpSending,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Phone, contentDescription = "SMS", tint = PrimaryColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (otpSending) "Sending SMS code..." else "Sign in with SMS code (+251 $phone)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkColor
                )
            }
        }

        // Dedicated Restaurant Owner Application Card
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = PrimaryColor.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, PrimaryColor.copy(alpha = 0.2f))
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Restaurant Owner Portal", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                Text(
                    "Register your kitchen/restaurant with Dilla Food Delivery or check your application status.",
                    fontSize = 11.sp,
                    color = GrayColor,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { signInWithGoogle(forRestaurant = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restaurant Sign In / Continue with Google", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showForgotPassword) {
        AlertDialog(
            onDismissRequest = { showForgotPassword = false },
            title = { Text("Reset Password") },
            text = {
                Column {
                    Text("Enter your email address to receive password reset instructions.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (resetSent) {
                        Spacer(Modifier.height(6.dp))
                        Text("Password reset email sent!", color = TertiaryColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (email.isNotBlank()) {
                            vm.repository.sendPasswordResetEmail(
                                email = email.trim(),
                                onSuccess = { resetSent = true },
                                onError = { e -> error = authMessage(e) }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) {
                    Text("Send Reset Email", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotPassword = false }) {
                    Text("Close", color = GrayColor)
                }
            }
        )
    }

    if (otpVerificationId != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Verify Phone Number") },
            text = {
                Column {
                    Text("Enter the 6-digit verification code sent via SMS to +251 $phone.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("6-Digit SMS Code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    otpError?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { confirmPhoneOtp() },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) {
                    Text(if (isSubmitting) "Verifying..." else "Verify Code", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    otpVerificationId = null
                    otpCode = ""
                    otpError = null
                }) {
                    Text("Cancel", color = GrayColor)
                }
            }
        )
    }
}

/** Restaurant Registration Screen with Dynamic Fields & Trade Licence File Picker Upload */
@Composable
fun RestaurantRegistrationScreen(
    vm: AppVm,
    onSubmitted: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val currentUid = vm.repository.currentAuthUid ?: ""

    var restaurantName by remember { mutableStateOf("") }
    var cuisineType by remember { mutableStateOf("") }
    var restaurantAddress by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val restaurantCustomValues = remember { mutableStateMapOf<String, String>() }

    // Licence file state
    var selectedLicenceUri by remember { mutableStateOf<Uri?>(null) }
    var licenceFileName by remember { mutableStateOf<String?>(null) }
    var licenceFileSize by remember { mutableStateOf(0L) }
    var licenceMimeType by remember { mutableStateOf<String?>(null) }

    var isUploading by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableStateOf(0f) }
    var uploadError by remember { mutableStateOf<String?>(null) }

    val licencePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            val (name, size) = getFileDetailsFromUri(context, uri)
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            selectedLicenceUri = uri
            licenceFileName = name
            licenceFileSize = size
            licenceMimeType = mime
            uploadError = null
        }
    }

    fun submitApplication() {
        errorMessage = when {
            restaurantName.isBlank() -> "Enter your restaurant name."
            cuisineType.isBlank() -> "Enter cuisine type (e.g. Ethiopian, Traditional)."
            restaurantAddress.isBlank() -> "Enter restaurant address/location in Dilla."
            phone.length != 9 -> "Enter a valid 9-digit Ethiopian phone number."
            selectedLicenceUri == null -> "Please attach your trade license document (PDF, JPG, PNG)."
            else -> null
        }
        if (errorMessage != null) return

        isUploading = true
        uploadError = null

        vm.repository.uploadRestaurantLicence(
            context = context,
            uid = currentUid,
            fileUri = selectedLicenceUri!!,
            mimeType = licenceMimeType ?: "application/pdf",
            fileName = licenceFileName ?: "trade_license.pdf",
            fileSizeBytes = licenceFileSize,
            onProgress = { p -> uploadProgress = p },
            onSuccess = { licenceDoc ->
                vm.repository.submitRestaurantApplication(
                    uid = currentUid,
                    ownerName = vm.repository.currentUserDisplayName ?: "Restaurant Owner",
                    email = vm.repository.currentUserEmail ?: "",
                    phone = "+251 $phone",
                    restaurantName = restaurantName.trim(),
                    cuisineType = cuisineType.trim(),
                    restaurantAddress = restaurantAddress.trim(),
                    licenceDoc = licenceDoc,
                    customFields = restaurantCustomValues.toMap(),
                    onSuccess = {
                        isUploading = false
                        onSubmitted()
                    },
                    onError = { e ->
                        isUploading = false
                        uploadError = authMessage(e)
                    }
                )
            },
            onError = { e ->
                isUploading = false
                uploadError = authMessage(e)
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .imePadding()
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Restaurant Onboarding", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                Text("Complete your business profile & upload trade license.", fontSize = 11.sp, color = GrayColor)
            }
            TextButton(onClick = onSignOut) {
                Text("Sign Out", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("REQUIRED BUSINESS INFORMATION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = restaurantName,
                onValueChange = { restaurantName = it; errorMessage = null },
                label = { Text("Restaurant Name *") },
                placeholder = { Text("e.g. Abyssinia Traditional Kitchen") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cuisineType,
                onValueChange = { cuisineType = it; errorMessage = null },
                label = { Text("Cuisine Type *") },
                placeholder = { Text("e.g. Ethiopian, Tibs, Fasting & Non-Fasting") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = restaurantAddress,
                onValueChange = { restaurantAddress = it; errorMessage = null },
                label = { Text("Restaurant Location / Address in Dilla *") },
                placeholder = { Text("e.g. Piazza Center, near University Main Gate") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(9); errorMessage = null },
                label = { Text("Owner Phone Number *") },
                prefix = { Text("+251 ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Dynamic Restaurant Fields configured by Admin
        val restaurantFields = vm.dynamicRegistrationFields.filter { it.targetRole == Role.Restaurant }
        if (restaurantFields.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            SoftCard {
                Text("ADDITIONAL ADMIN CONFIGURATION FIELDS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                Spacer(Modifier.height(8.dp))
                DynamicFormRenderer(
                    fields = restaurantFields,
                    values = restaurantCustomValues,
                    onValueChange = { k, v -> restaurantCustomValues[k] = v }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        SoftCard {
            Text("TRADE LICENSE DOCUMENT UPLOAD *", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Text("Upload your official Gedeo Zone trade license or registration certificate (PDF, JPG, PNG up to 10MB).", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(10.dp))
            LicenceAttachmentPicker(
                selectedUri = selectedLicenceUri,
                fileName = licenceFileName,
                fileSize = licenceFileSize,
                mimeType = licenceMimeType,
                isUploading = isUploading,
                uploadProgress = uploadProgress,
                uploadError = uploadError,
                onPickFileClick = {
                    licencePickerLauncher.launch(arrayOf("application/pdf", "image/jpeg", "image/png", "image/jpg"))
                },
                onRemoveFileClick = {
                    selectedLicenceUri = null
                    licenceFileName = null
                    licenceFileSize = 0L
                    licenceMimeType = null
                    uploadError = null
                }
            )
        }

        errorMessage?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton(
            if (isSubmitting || isUploading) "Submitting Application..." else "Submit Application for Admin Review",
            enabled = !isSubmitting && !isUploading
        ) {
            submitApplication()
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun getFileDetailsFromUri(context: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = "trade_license.pdf"
    var size = 0L
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex != -1) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
            }
        }
    } catch (_: Exception) {}
    return Pair(name, size)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicFormRenderer(
    fields: List<RegistrationField>,
    values: Map<String, String>,
    onValueChange: (fieldId: String, value: String) -> Unit
) {
    val enabledFields = fields.filter { it.isEnabled }.sortedBy { it.sortOrder }
    if (enabledFields.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        enabledFields.forEach { field ->
            val currentValue = values[field.id] ?: ""
            val isError = field.isRequired && currentValue.isBlank()

            Column(Modifier.fillMaxWidth()) {
                val labelText = if (field.isRequired) "${field.label} *" else field.label

                when (field.fieldType) {
                    RegistrationFieldType.ShortText -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            label = { Text(labelText) },
                            placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                            isError = isError,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.LongText -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            label = { Text(labelText) },
                            placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                            isError = isError,
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.Number -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it.filter(Char::isDigit)) },
                            label = { Text(labelText) },
                            placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                            isError = isError,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.Email -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            label = { Text(labelText) },
                            placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                            isError = isError,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.Phone -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            label = { Text(labelText) },
                            placeholder = { if (field.placeholder.isNotBlank()) Text(field.placeholder) },
                            isError = isError,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.Date -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            label = { Text(labelText) },
                            placeholder = { Text(if (field.placeholder.isNotBlank()) field.placeholder else "YYYY-MM-DD") },
                            isError = isError,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    RegistrationFieldType.Dropdown -> {
                        var expanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = !expanded }
                        ) {
                            OutlinedTextField(
                                value = currentValue,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(labelText) },
                                isError = isError,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                            )
                            ExposedDropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false }
                            ) {
                                field.options.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(opt) },
                                        onClick = {
                                            onValueChange(field.id, opt)
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    RegistrationFieldType.Radio -> {
                        Text(labelText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        field.options.forEach { opt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onValueChange(field.id, opt) }
                            ) {
                                RadioButton(selected = currentValue == opt, onClick = { onValueChange(field.id, opt) })
                                Text(opt, fontSize = 13.sp)
                            }
                        }
                    }
                    RegistrationFieldType.Checkbox -> {
                        Text(labelText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        val selectedOptions = currentValue.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
                        field.options.forEach { opt ->
                            val isChecked = opt in selectedOptions
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val newSet = if (isChecked) selectedOptions - opt else selectedOptions + opt
                                        onValueChange(field.id, newSet.joinToString(", "))
                                    }
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        val newSet = if (checked) selectedOptions + opt else selectedOptions - opt
                                        onValueChange(field.id, newSet.joinToString(", "))
                                    }
                                )
                                Text(opt, fontSize = 13.sp)
                            }
                        }
                    }
                    RegistrationFieldType.FileAttachment -> {
                        Text(labelText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.id, it) },
                            placeholder = { Text("File URL or Attachment Info") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (field.description.isNotBlank()) {
                    Text(field.description, fontSize = 10.sp, color = GrayColor, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                }
            }
        }
    }
}

@Composable
fun LicenceAttachmentPicker(
    selectedUri: Uri?,
    fileName: String?,
    fileSize: Long?,
    mimeType: String?,
    isUploading: Boolean,
    uploadProgress: Float,
    uploadError: String?,
    onPickFileClick: () -> Unit,
    onRemoveFileClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = SurfaceContainer,
        border = BorderStroke(1.dp, if (uploadError != null) PrimaryColor else OutlineVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    val isPdf = mimeType == "application/pdf" || fileName?.endsWith(".pdf", ignoreCase = true) == true
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = PrimaryColor,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (fileName.isNullOrBlank()) "Trade License Document *" else fileName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (fileSize != null && fileSize > 0) {
                            val formattedSize = if (fileSize > 1024 * 1024) {
                                String.format(Locale.US, "%.2f MB", fileSize.toFloat() / (1024 * 1024))
                            } else {
                                String.format(Locale.US, "%.1f KB", fileSize.toFloat() / 1024)
                            }
                            Text("Size: $formattedSize · Format: ${mimeType ?: "PDF/Image"}", fontSize = 10.sp, color = GrayColor)
                        } else {
                            Text("Accepted: PDF, JPG, JPEG, PNG (Max 10MB)", fontSize = 10.sp, color = GrayColor)
                        }
                    }
                }

                Row {
                    if (selectedUri != null && !isUploading) {
                        TextButton(onClick = onPickFileClick) {
                            Text("Replace", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onRemoveFileClick, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Remove File", tint = PrimaryColor, modifier = Modifier.size(16.dp))
                        }
                    } else if (!isUploading) {
                        Button(
                            onClick = onPickFileClick,
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Choose File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (isUploading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { uploadProgress },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                    color = PrimaryColor,
                )
                Text(
                    "Uploading license document to Storage... ${(uploadProgress * 100).toInt()}%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryColor,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (uploadError != null) {
                Spacer(Modifier.height(4.dp))
                Text(uploadError, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            }
        }
    }
}

@Composable
fun RestaurantRejectedScreen(
    app: RestaurantApplication?,
    onSignOut: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = PrimaryColor.copy(alpha = 0.15f),
            modifier = Modifier.size(80.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Application Rejected", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
        Text(
            "Your restaurant owner application was reviewed and not approved by Dilla Administrators.",
            fontSize = 13.sp,
            color = GrayColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        if (!app?.rejectionReason.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("REASON FOR REJECTION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                    Text(app!!.rejectionReason, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
    }
}

@Composable
fun RestaurantSuspendedScreen(
    onSignOut: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = PrimaryColor.copy(alpha = 0.15f),
            modifier = Modifier.size(80.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Account Suspended", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
        Text(
            "This restaurant account has been suspended by Dilla Administrators. Please contact platform support.",
            fontSize = 13.sp,
            color = GrayColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(Modifier.height(24.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
    }
}

/** Status screen shown when an application is pending administrator approval. Dashboard access is blocked. */
@Composable
fun PendingApprovalScreen(
    roleName: String,
    onSignOut: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = SecondaryColor.copy(alpha = 0.15f),
            modifier = Modifier.size(80.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.DateRange, contentDescription = null, tint = SecondaryColor, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Application Pending Admin Review", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
        Text(
            "Your $roleName trade license and registration documents have been received. Dilla Administrators are reviewing your submitted files.",
            fontSize = 13.sp,
            color = GrayColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(Modifier.height(12.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("DOCUMENT VERIFICATION STATUS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                Text("Trade License: gedeo_trade_license_2026.pdf (Submitted)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.padding(top = 2.dp))
                Text("Dashboard Access: Blocked until Admin Approval", fontSize = 11.sp, color = SecondaryColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
    }
}

/** Standalone Change Password Screen for all roles with old pass verification & show/hide controls. */
@Composable
fun ChangePasswordScreen(
    vm: AppVm,
    onBack: () -> Unit
) {
    var oldPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }

    var oldPassVisible by remember { mutableStateOf(false) }
    var newPassVisible by remember { mutableStateOf(false) }
    var confirmPassVisible by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    val repository = remember { FirebaseRepository() }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Change Password", onBack = onBack)

        Column(
            Modifier
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Text("Security Requirements", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Text("• All fields are required.\n• New password must be at least 6 characters.\n• New password cannot match old password.", fontSize = 11.sp, color = GrayColor)
            }

            OutlinedTextField(
                value = oldPass,
                onValueChange = { oldPass = it; errorMessage = null },
                label = { Text("Old Password") },
                singleLine = true,
                visualTransformation = if (oldPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { oldPassVisible = !oldPassVisible }) {
                        Icon(if (oldPassVisible) Icons.Default.Lock else Icons.Default.Lock, contentDescription = null, tint = GrayColor)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = newPass,
                onValueChange = { newPass = it; errorMessage = null },
                label = { Text("New Password") },
                singleLine = true,
                visualTransformation = if (newPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { newPassVisible = !newPassVisible }) {
                        Icon(if (newPassVisible) Icons.Default.Lock else Icons.Default.Lock, contentDescription = null, tint = GrayColor)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = confirmPass,
                onValueChange = { confirmPass = it; errorMessage = null },
                label = { Text("Confirm New Password") },
                singleLine = true,
                visualTransformation = if (confirmPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { confirmPassVisible = !confirmPassVisible }) {
                        Icon(if (confirmPassVisible) Icons.Default.Lock else Icons.Default.Lock, contentDescription = null, tint = GrayColor)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            errorMessage?.let {
                Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }

            successMessage?.let {
                Text(it, color = TertiaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }

            Spacer(Modifier.height(8.dp))
            PrimaryButton(if (isLoading) "Updating Password..." else "Update Password", enabled = !isLoading) {
                errorMessage = when {
                    oldPass.isBlank() -> "Please enter your old password."
                    newPass.isBlank() -> "Please enter your new password."
                    confirmPass.isBlank() -> "Please confirm your new password."
                    newPass.length < 6 -> "New password must be at least 6 characters long."
                    newPass == oldPass -> "New password must not be identical to your old password."
                    newPass != confirmPass -> "New password and confirmation password do not match."
                    else -> null
                }

                if (errorMessage == null) {
                    isLoading = true
                    repository.changePassword(
                        oldPass = oldPass,
                        newPass = newPass,
                        onSuccess = {
                            isLoading = false
                            successMessage = "✓ Password successfully updated!"
                            oldPass = ""
                            newPass = ""
                            confirmPass = ""
                        },
                        onError = { exception: Exception ->
                            isLoading = false
                            errorMessage = exception.message ?: "Incorrect old password or authentication error."
                        }
                    )
                }
            }
        }
    }
}
