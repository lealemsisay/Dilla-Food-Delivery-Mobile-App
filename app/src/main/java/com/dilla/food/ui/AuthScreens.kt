package com.dilla.food.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.util.Locale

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
    var isSubmitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var showEmailLogin by remember { mutableStateOf(false) }

    // Secondary Email/Password sign in fields
    var emailInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var isCreateAccount by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                isSubmitting = false
                error = "Google did not return an ID token. Check OAuth web client configuration."
                return@rememberLauncherForActivityResult
            }

            vm.repository.signInWithGoogle(
                idToken = idToken,
                onSuccess = {
                    vm.resolveSession { resolvedRole, resolvedStatus, resolveError ->
                        isSubmitting = false
                        if (resolvedRole != null) {
                            onSignedIn(resolvedRole, resolvedStatus ?: "Active")
                        } else if (resolveError != null) {
                            error = resolveError
                        }
                    }
                },
                onError = { exception ->
                    isSubmitting = false
                    error = authMessage(exception)
                }
            )
        } catch (exception: ApiException) {
            isSubmitting = false
            error = "Google Sign-In failed (${exception.statusCode}). Please check connection and account credentials."
        }
    }

    val googleSignOutHelper = {
        vm.signOutAccount()
        try {
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .requestEmail()
                .build()
            GoogleSignIn.getClient(context, options).signOut()
        } catch (_: Exception) {}
        vm.authStage = AuthStage.SIGN_IN
    }

    fun startGoogleSignIn() {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
            error = "Google Sign-In is not configured. Add an OAuth web client in Firebase Console."
            return
        }
        isSubmitting = true
        error = null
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

    // Route based on current AuthStage
    when (vm.authStage) {
        AuthStage.ROLE_SELECTION -> {
            AccountTypeSelectionScreen(
                onSelectRole = { chosenRole ->
                    when (chosenRole) {
                        Role.Customer -> vm.authStage = AuthStage.CUSTOMER_REGISTRATION
                        Role.Rider -> vm.authStage = AuthStage.RIDER_REGISTRATION
                        Role.Restaurant -> vm.authStage = AuthStage.RESTAURANT_REGISTRATION
                        Role.Admin -> vm.authStage = AuthStage.CUSTOMER_REGISTRATION
                    }
                },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.CUSTOMER_REGISTRATION -> {
            CustomerRegistrationScreen(
                vm = vm,
                onSubmitted = {
                    vm.resolveSession { role, status, _ ->
                        if (role != null) onSignedIn(role, status ?: "Active")
                    }
                },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.RIDER_REGISTRATION -> {
            RiderRegistrationScreen(
                vm = vm,
                onSubmitted = {
                    vm.authStage = AuthStage.PENDING_APPROVAL
                },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.RESTAURANT_REGISTRATION -> {
            RestaurantRegistrationScreen(
                vm = vm,
                onSubmitted = {
                    vm.authStage = AuthStage.PENDING_APPROVAL
                },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.PENDING_APPROVAL -> {
            PendingApprovalScreen(
                roleName = vm.role?.label ?: "Account",
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.REJECTED -> {
            RestaurantRejectedScreen(
                app = vm.restaurantApplications.firstOrNull { it.id == vm.uid },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.SUSPENDED -> {
            RestaurantSuspendedScreen(
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.CORRECTION_REQUESTED -> {
            CorrectionRequestedScreen(
                vm = vm,
                onResubmitted = {
                    vm.authStage = AuthStage.PENDING_APPROVAL
                },
                onSignOut = googleSignOutHelper
            )
            return
        }
        AuthStage.SIGN_IN -> Unit
    }

    // Default Main Sign In Screen - Unified "Continue with Google" Entry Point
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .imePadding()
    ) {
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.app_icon),
                contentDescription = "App Icon",
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("DILLA FOOD DELIVERY", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor, letterSpacing = 1.sp)
                Text("Town & Campus Network", fontSize = 13.sp, color = GrayColor)
            }
        }

        Spacer(Modifier.height(32.dp))
        Text(
            "Welcome to Dilla Food",
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            color = InkColor
        )

        Spacer(Modifier.height(8.dp))
        Text(
            "One unified access point for Customers, Riders, and Restaurant Partners across Dilla.",
            fontSize = 13.sp,
            color = GrayColor
        )

        Spacer(Modifier.height(36.dp))

        // UNIFIED PRIMARY GOOGLE ENTRY POINT
        Button(
            onClick = { startGoogleSignIn() },
            enabled = !isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountCircle, contentDescription = "Google", tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (isSubmitting) "Authenticating..." else "Continue with Google",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        error?.let {
            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = PrimaryColor.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    it,
                    color = PrimaryColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        info?.let {
            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFE7F6EC),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    it,
                    color = Color(0xFF1B7F3B),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = SurfaceContainer)
        Spacer(Modifier.height(16.dp))

        // Expandable Secondary Authentication Options (Email/Phone)
        TextButton(
            onClick = { showEmailLogin = !showEmailLogin },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(
                if (showEmailLogin) "Hide traditional email sign in" else "Sign in with email or password instead",
                fontSize = 12.sp,
                color = GrayColor,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (showEmailLogin) {
            Spacer(Modifier.height(12.dp))
            SoftCard {
                Text(
                    if (isCreateAccount) "Create Email Account" else "Email Sign In",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryColor
                )

                if (isCreateAccount) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it.filter(Char::isDigit).take(9) },
                        label = { Text("Phone Number") },
                        prefix = { Text("+251 ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = passInput,
                    onValueChange = { passInput = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                PrimaryButton(if (isCreateAccount) "Register Account" else "Email Sign In") {
                    if (emailInput.isBlank() || passInput.isBlank()) {
                        error = "Enter email and password."
                        return@PrimaryButton
                    }
                    isSubmitting = true
                    error = null
                    info = null
                    if (isCreateAccount) {
                        vm.repository.signUpUser(
                            email = emailInput.trim(),
                            pass = passInput,
                            role = Role.Customer,
                            name = nameInput,
                            phone = "+251 $phoneInput",
                            extraData = emptyMap(),
                            onSuccess = {
                                vm.resolveSession { r, s, resolveError ->
                                    isSubmitting = false
                                    when {
                                        r != null -> onSignedIn(r, s ?: "Active")
                                        resolveError != null -> error = resolveError
                                    }
                                }
                            },
                            onError = { e -> isSubmitting = false; error = authMessage(e) }
                        )
                    } else {
                        vm.repository.signInUser(
                            emailOrPhone = emailInput.trim(),
                            pass = passInput,
                            onSuccess = {
                                vm.resolveSession { r, s, resolveError ->
                                    isSubmitting = false
                                    when {
                                        r != null -> onSignedIn(r, s ?: "Active")
                                        resolveError != null -> error = resolveError
                                    }
                                }
                            },
                            onError = { e -> isSubmitting = false; error = authMessage(e) }
                        )
                    }
                }

                if (!isCreateAccount) {
                    TextButton(
                        onClick = {
                            val target = emailInput.trim()
                            if (target.isBlank()) {
                                error = "Enter your email address first, then tap Forgot password."
                                return@TextButton
                            }
                            isSubmitting = true
                            error = null
                            info = null
                            vm.repository.sendPasswordResetEmail(
                                email = target,
                                onSuccess = {
                                    isSubmitting = false
                                    info = "If an account exists for $target, a password reset link is on its way. " +
                                        "Open it to set a new password, then sign in here."
                                },
                                onError = { e ->
                                    isSubmitting = false
                                    error = authMessage(e)
                                }
                            )
                        }
                    ) {
                        Text(
                            "Forgot password?",
                            fontSize = 11.sp,
                            color = GrayColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                TextButton(onClick = {
                    isCreateAccount = !isCreateAccount
                    error = null
                    info = null
                }) {
                    Text(
                        if (isCreateAccount) "Existing User? Sign In" else "New Customer? Register",
                        fontSize = 11.sp,
                        color = PrimaryColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** 1. Account Type Selection Screen shown to new Google Users */
@Composable
fun AccountTypeSelectionScreen(
    onSelectRole: (Role) -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Select Account Type", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                Text("Choose how you wish to use Dilla Food Delivery.", fontSize = 11.sp, color = GrayColor)
            }
            TextButton(onClick = onSignOut) {
                Text("Sign Out", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(24.dp))

        // Role 1: Customer
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectRole(Role.Customer) },
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, PrimaryColor.copy(alpha = 0.3f))
        ) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = PrimaryColor.copy(alpha = 0.12f),
                    modifier = Modifier.size(54.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🛒", fontSize = 26.sp)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Customer Account", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
                    Text("Order food from top kitchens across Dilla town & campus.", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
                    Text("Instant Access • Free Registration", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TertiaryColor, modifier = Modifier.padding(top = 4.dp))
                }
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = PrimaryColor)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Role 2: Rider / Courier
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectRole(Role.Rider) },
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, SecondaryColor.copy(alpha = 0.4f))
        ) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = SecondaryColor.copy(alpha = 0.12f),
                    modifier = Modifier.size(54.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🛵", fontSize = 26.sp)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Rider / Courier Partner", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
                    Text("Deliver food orders using motorcycle or bicycle and earn.", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
                    Text("Requires Driver Licence & Vehicle Registration", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SecondaryColor, modifier = Modifier.padding(top = 4.dp))
                }
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = SecondaryColor)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Role 3: Restaurant Owner
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectRole(Role.Restaurant) },
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, TertiaryColor.copy(alpha = 0.4f))
        ) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = TertiaryColor.copy(alpha = 0.12f),
                    modifier = Modifier.size(54.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🍲", fontSize = 26.sp)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Restaurant Owner", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
                    Text("Register your commercial kitchen, publish menu & accept orders.", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
                    Text("Requires Gedeo Trade Licence & Health Permit", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TertiaryColor, modifier = Modifier.padding(top = 4.dp))
                }
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = TertiaryColor)
            }
        }
    }
}

/** 2. Customer Registration Screen */
@Composable
fun CustomerRegistrationScreen(
    vm: AppVm,
    onSubmitted: () -> Unit,
    onSignOut: () -> Unit
) {
    val uid = vm.repository.currentAuthUid ?: ""
    var name by remember { mutableStateOf(vm.repository.currentUserDisplayName ?: "") }
    val email = vm.repository.currentUserEmail ?: ""
    var phone by remember { mutableStateOf("") }
    var addressText by remember { mutableStateOf("") }
    var selectedZone by remember { mutableStateOf(DeliveryZoneConfig.supportedZones.first()) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val customValues = remember { mutableStateMapOf<String, String>() }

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
                Text("Customer Profile Setup", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                Text("Complete your profile for instant food delivery.", fontSize = 11.sp, color = GrayColor)
            }
            TextButton(onClick = onSignOut) {
                Text("Sign Out", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("PERSONAL DETAILS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Full Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = email,
                onValueChange = {},
                readOnly = true,
                label = { Text("Google Email (Verified)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(9) },
                label = { Text("Phone Number *") },
                prefix = { Text("+251 ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = addressText,
                onValueChange = { addressText = it },
                label = { Text("Delivery Address / Landmark *") },
                placeholder = { Text("e.g. CBE Building Office 304, Piazza") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Dynamic Customer Fields
        val customerFields = vm.dynamicRegistrationFields.filter { it.targetRole == Role.Customer }
        if (customerFields.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            SoftCard {
                Text("ADDITIONAL REGISTRATION FIELDS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                Spacer(Modifier.height(8.dp))
                DynamicFormRenderer(
                    fields = customerFields,
                    values = customValues,
                    onValueChange = { k, v -> customValues[k] = v }
                )
            }
        }

        errorMessage?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton(
            if (isSubmitting) "Saving Profile..." else "Complete Registration & Start Ordering",
            enabled = !isSubmitting
        ) {
            if (name.isBlank()) { errorMessage = "Enter your full name."; return@PrimaryButton }
            if (phone.length != 9) { errorMessage = "Enter a valid 9-digit Ethiopian phone number."; return@PrimaryButton }
            if (addressText.isBlank()) { errorMessage = "Enter delivery address."; return@PrimaryButton }

            isSubmitting = true
            vm.repository.submitCustomerRegistration(
                uid = uid,
                name = name.trim(),
                email = email,
                phone = "+251 $phone",
                deliveryAddress = addressText.trim(),
                profilePhotoUrl = "",
                customFields = customValues.toMap(),
                onSuccess = {
                    isSubmitting = false
                    onSubmitted()
                },
                onError = { e ->
                    isSubmitting = false
                    errorMessage = authMessage(e)
                }
            )
        }
    }
}

/** 3. Rider Registration Screen */
@Composable
fun RiderRegistrationScreen(
    vm: AppVm,
    onSubmitted: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val uid = vm.repository.currentAuthUid ?: ""

    var name by remember { mutableStateOf(vm.repository.currentUserDisplayName ?: "") }
    val email = vm.repository.currentUserEmail ?: ""
    var phone by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("1998-05-12") }
    var address by remember { mutableStateOf("Kebele 01, Dilla") }

    var licenceNumber by remember { mutableStateOf("") }
    var licenceCategory by remember { mutableStateOf("Motorcycle (Category 3)") }
    var licenceExpiry by remember { mutableStateOf("2028-12-31") }

    var vehicleType by remember { mutableStateOf("TVS Motorcycle") }
    var plateNumber by remember { mutableStateOf("") }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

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
            val (fName, size) = getFileDetailsFromUri(context, uri)
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            selectedLicenceUri = uri
            licenceFileName = fName
            licenceFileSize = size
            licenceMimeType = mime
            uploadError = null
        }
    }

    fun submitApplication() {
        errorMessage = when {
            name.isBlank() -> "Enter full name."
            phone.length != 9 -> "Enter valid 9-digit Ethiopian phone number."
            licenceNumber.isBlank() -> "Enter driving licence number."
            plateNumber.isBlank() -> "Enter vehicle registration plate number."
            selectedLicenceUri == null -> "Please attach driving licence document (PDF, JPG, PNG)."
            else -> null
        }
        if (errorMessage != null) return

        isSubmitting = true
        isUploading = true
        uploadError = null

        vm.repository.uploadVerificationDoc(
            context = context,
            uid = uid,
            fileUri = selectedLicenceUri!!,
            mimeType = licenceMimeType ?: "application/pdf",
            fileName = licenceFileName ?: "driver_license.pdf",
            fileSizeBytes = licenceFileSize,
            folderName = "verification_docs",
            onProgress = { p -> uploadProgress = p },
            onSuccess = { licDoc ->
                vm.repository.submitRiderApplication(
                    uid = uid,
                    name = name.trim(),
                    email = email,
                    phone = "+251 $phone",
                    dob = dob,
                    address = address,
                    licenceNumber = licenceNumber.trim(),
                    licenceCategory = licenceCategory,
                    licenceExpiry = licenceExpiry,
                    licenceDoc = licDoc,
                    profilePhotoUrl = "",
                    vehicleType = vehicleType,
                    plateNumber = plateNumber.trim(),
                    vehiclePhotoUrl = "",
                    onSuccess = {
                        isSubmitting = false
                        isUploading = false
                        onSubmitted()
                    },
                    onError = { e ->
                        isSubmitting = false
                        isUploading = false
                        uploadError = authMessage(e)
                    }
                )
            },
            onError = { e ->
                isSubmitting = false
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
                Text("Rider Partner Application", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                Text("Submit driver licence & vehicle info for admin review.", fontSize = 11.sp, color = GrayColor)
            }
            TextButton(onClick = onSignOut) {
                Text("Sign Out", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("PERSONAL INFORMATION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Full Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(9) },
                label = { Text("Phone Number *") },
                prefix = { Text("+251 ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = dob,
                onValueChange = { dob = it },
                label = { Text("Date of Birth (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("DRIVING LICENCE DETAILS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = licenceNumber,
                onValueChange = { licenceNumber = it },
                label = { Text("Licence Number *") },
                placeholder = { Text("e.g. DL-908122") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = licenceCategory,
                onValueChange = { licenceCategory = it },
                label = { Text("Licence Category") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = licenceExpiry,
                onValueChange = { licenceExpiry = it },
                label = { Text("Licence Expiry Date") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("VEHICLE DETAILS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = vehicleType,
                onValueChange = { vehicleType = it },
                label = { Text("Vehicle Type") },
                placeholder = { Text("e.g. TVS Motorcycle, Bajaj, Bicycle") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = plateNumber,
                onValueChange = { plateNumber = it },
                label = { Text("Plate Number / Registration *") },
                placeholder = { Text("e.g. ET-3-4819") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("DRIVING LICENCE DOCUMENT ATTACHMENT *", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Text("Attach your official driving licence (PDF, JPG, PNG up to 10MB).", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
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
                }
            )
        }

        errorMessage?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton(
            if (isSubmitting || isUploading) "Submitting Application..." else "Submit Rider Application for Admin Review",
            enabled = !isSubmitting && !isUploading
        ) {
            submitApplication()
        }
    }
}

/** 4. Restaurant Registration Screen */
@Composable
fun RestaurantRegistrationScreen(
    vm: AppVm,
    onSubmitted: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val currentUid = vm.repository.currentAuthUid ?: ""

    var restaurantName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf(vm.repository.currentUserDisplayName ?: "") }
    val email = vm.repository.currentUserEmail ?: ""
    var phone by remember { mutableStateOf("") }
    var cuisineType by remember { mutableStateOf("") }
    var restaurantAddress by remember { mutableStateOf("") }
    var campusArea by remember { mutableStateOf("Kebele 01 (Piazza Town Center)") }
    var bizLicenceNumber by remember { mutableStateOf("") }
    var operatingHours by remember { mutableStateOf("08:00 AM - 10:00 PM") }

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
            ownerName.isBlank() -> "Enter owner name."
            cuisineType.isBlank() -> "Enter cuisine type (e.g. Ethiopian, Traditional)."
            restaurantAddress.isBlank() -> "Enter restaurant location in Dilla."
            phone.length != 9 -> "Enter a valid 9-digit Ethiopian phone number."
            selectedLicenceUri == null -> "Please attach your trade license document (PDF, JPG, PNG)."
            else -> null
        }
        if (errorMessage != null) return

        isUploading = true
        isSubmitting = true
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
                vm.repository.submitFullRestaurantApplication(
                    uid = currentUid,
                    ownerName = ownerName.trim(),
                    email = email,
                    phone = "+251 $phone",
                    restaurantName = restaurantName.trim(),
                    cuisineType = cuisineType.trim(),
                    restaurantAddress = restaurantAddress.trim(),
                    campusServiceArea = campusArea,
                    actualLocation = restaurantAddress.trim(),
                    category = cuisineType.trim(),
                    businessLicenceNumber = bizLicenceNumber.trim(),
                    licenceDoc = licenceDoc,
                    logoUrl = "",
                    operatingHours = operatingHours,
                    customFields = restaurantCustomValues.toMap(),
                    onSuccess = {
                        isUploading = false
                        isSubmitting = false
                        onSubmitted()
                    },
                    onError = { e ->
                        isUploading = false
                        isSubmitting = false
                        uploadError = authMessage(e)
                    }
                )
            },
            onError = { e ->
                isUploading = false
                isSubmitting = false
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
            Text("BUSINESS INFORMATION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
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
                value = ownerName,
                onValueChange = { ownerName = it; errorMessage = null },
                label = { Text("Owner Full Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cuisineType,
                onValueChange = { cuisineType = it; errorMessage = null },
                label = { Text("Cuisine Category *") },
                placeholder = { Text("e.g. Ethiopian, Tibs, Fasting") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = restaurantAddress,
                onValueChange = { restaurantAddress = it; errorMessage = null },
                label = { Text("Location / Address in Dilla *") },
                placeholder = { Text("e.g. Piazza Center, Kebele 01") },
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

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bizLicenceNumber,
                onValueChange = { bizLicenceNumber = it },
                label = { Text("Business Trade License Number") },
                placeholder = { Text("e.g. TL-88421") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Dynamic Restaurant Fields
        val restaurantFields = vm.dynamicRegistrationFields.filter { it.targetRole == Role.Restaurant }
        if (restaurantFields.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            SoftCard {
                Text("ADDITIONAL CONFIGURATION FIELDS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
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
            Text("Upload official Gedeo Zone trade license or registration certificate (PDF, JPG, PNG up to 10MB).", fontSize = 11.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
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
    }
}

/** 5. Correction Requested Screen for Resubmission */
@Composable
fun CorrectionRequestedScreen(
    vm: AppVm,
    onResubmitted: () -> Unit,
    onSignOut: () -> Unit
) {
    val uid = vm.repository.currentAuthUid ?: ""
    val role = vm.role ?: Role.Restaurant
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val correctionMsg = when (role) {
        Role.Restaurant -> vm.restaurantApplications.firstOrNull { it.id == uid }?.correctionMessage ?: "Please update licence documents."
        Role.Rider -> vm.riderApplications.firstOrNull { it.id == uid }?.correctionMessage ?: "Please update licence info."
        else -> "Please update your application details."
    }

    var textInput by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Correction Requested", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
            TextButton(onClick = onSignOut) {
                Text("Sign Out", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = SecondaryColor.copy(alpha = 0.15f),
            border = BorderStroke(1.dp, SecondaryColor)
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = SecondaryColor, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("ADMINISTRATOR FEEDBACK", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = InkColor)
                }
                Text(correctionMsg, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.padding(top = 4.dp))
            }
        }

        Spacer(Modifier.height(16.dp))

        SoftCard {
            Text("UPDATE APPLICATION INFORMATION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                label = { Text("Updated Information / Response") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }

        errorMessage?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = PrimaryColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton(if (isSubmitting) "Resubmitting..." else "Resubmit Application") {
            isSubmitting = true
            val updates = mapOf(
                "correctionNotes" to textInput,
                "updatedAt" to System.currentTimeMillis()
            )
            vm.repository.resubmitApplication(
                uid = uid,
                role = role.name,
                updatedData = updates,
                onSuccess = {
                    isSubmitting = false
                    onResubmitted()
                },
                onError = { e ->
                    isSubmitting = false
                    errorMessage = authMessage(e)
                }
            )
        }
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
            "Your $roleName registration documents have been received. Dilla Administrators are reviewing your submitted files.",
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
                Text("Status: Pending Administrator Review", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.padding(top = 2.dp))
                Text("Dashboard Access: Blocked until Admin Approval", fontSize = 11.sp, color = SecondaryColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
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
            "Your application was reviewed and not approved by Dilla Administrators.",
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
            "This account has been suspended by Dilla Administrators. Please contact platform support.",
            fontSize = 13.sp,
            color = GrayColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(Modifier.height(24.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
    }
}

private fun getFileDetailsFromUri(context: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = "document.pdf"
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
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = PrimaryColor,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (fileName.isNullOrBlank()) "Licence Document *" else fileName,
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
                    "Uploading document to Storage... ${(uploadProgress * 100).toInt()}%",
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

/** Standalone Change Password Screen */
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
                    newPass != confirmPass -> "New password confirmation does not match."
                    else -> null
                }
                if (errorMessage != null) return@PrimaryButton

                isLoading = true
                vm.repository.changePassword(
                    oldPass = oldPass,
                    newPass = newPass,
                    onSuccess = {
                        isLoading = false
                        successMessage = "Password updated successfully!"
                    },
                    onError = { e ->
                        isLoading = false
                        errorMessage = authMessage(e)
                    }
                )
            }
        }
    }
}
