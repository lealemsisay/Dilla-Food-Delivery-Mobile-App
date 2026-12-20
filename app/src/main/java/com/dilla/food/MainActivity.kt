package com.dilla.food

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.dilla.food.data.*
import com.dilla.food.messaging.NotificationHelper
import com.dilla.food.ui.*
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions

class MainActivity : ComponentActivity() {
    private var pendingOrderId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeIntent(intent)
        setContent {
            DillaAppTheme {
                App(
                    pendingOrderId = pendingOrderId,
                    onPendingOrderHandled = { pendingOrderId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val orderId = intent?.getStringExtra(NotificationHelper.EXTRA_ORDER_ID)
        if (!orderId.isNullOrBlank()) pendingOrderId = orderId
    }
}

@Composable
fun App(
    vm: AppVm = viewModel(),
    pendingOrderId: String? = null,
    onPendingOrderHandled: () -> Unit = {}
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    // Channels can be created without permission; the permission dialog is
    // requested later (see the sessionResolved effect below).
    LaunchedEffect(Unit) {
        NotificationHelper.ensureChannels(context)
    }

    // Ask for POST_NOTIFICATIONS only once, after the user signs in and
    // understands what notifications are for. The flag is stored before the
    // dialog opens, so a denial (or "don't ask again") is never repeated.
    // Android 12 and below have no runtime permission for notifications.
    LaunchedEffect(vm.sessionResolved) {
        if (!vm.sessionResolved || vm.role == null) return@LaunchedEffect
        NotificationHelper.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            NotificationHelper.shouldRequestPermission(context) &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            NotificationHelper.markPermissionRequested(context)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Post brand-new notifications (order updates, approvals...) to the
    // Android notification bar. FCM messages are shown by the messaging
    // service itself; NotificationHelper de-duplicates the echo from the
    // Firestore history listener. Old history entries are never re-posted.
    val latestNotification = vm.notifications.firstOrNull()
    LaunchedEffect(latestNotification?.id) {
        val notification = latestNotification ?: return@LaunchedEffect
        if (notification.isRead) return@LaunchedEffect
        if (System.currentTimeMillis() - notification.createdAt > 30_000) return@LaunchedEffect
        NotificationHelper.show(
            context = context,
            title = notification.title,
            body = notification.message,
            orderId = notification.orderId
        )
    }

    fun signOut(n: NavHostController) {        vm.signOutAccount()
        try {
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .requestEmail()
                .build()
            GoogleSignIn.getClient(context, options).signOut()
        } catch (_: Exception) {}
        n.navigate("signin") { popUpTo(n.graph.id) { inclusive = true } }
    }

    fun destinationFor(role: Role?, status: String?): String = when {
        role == null -> "signin"
        status != null && status != "Active" -> "pending"
        else -> role.name.lowercase()
    }

    // A notification tap that arrives while the app is already running (the
    // cold-start case is handled by the splash screen below).
    LaunchedEffect(pendingOrderId, vm.sessionResolved) {
        val orderId = pendingOrderId ?: return@LaunchedEffect
        val currentRoute = nav.currentBackStackEntry?.destination?.route
        if (currentRoute == null || currentRoute == "splash") return@LaunchedEffect
        if (vm.repository.isAuthenticated) {
            nav.navigate("order/$orderId") { launchSingleTop = true }
        } else {
            nav.navigate("signin") { launchSingleTop = true }
        }
        onPendingOrderHandled()
    }

    Box(Modifier.fillMaxWidth()) {
    NavHost(nav, startDestination = "splash") {
        composable("splash") {
            SplashScreen {
                vm.resolveSession { role, status, _ ->
                    val orderId = pendingOrderId
                    val target = when {
                        orderId != null && role != null -> "order/$orderId"
                        orderId != null -> "signin"
                        else -> destinationFor(role, status)
                    }
                    nav.navigate(target) {
                        popUpTo("splash") { inclusive = true }
                        launchSingleTop = true
                    }
                    if (orderId != null) onPendingOrderHandled()
                }
            }
        }
        composable("signin") {
            SignInScreen(vm) { role, status ->
                nav.navigate(destinationFor(role, status)) {
                    popUpTo("signin") { inclusive = true }
                }
            }
        }
        composable("pending") {
            PendingApprovalScreen(vm.role?.label ?: "Account", onSignOut = { signOut(nav) })
        }
        composable("customer") {
            CustomerShell(
                vm = vm,
                onPickRestaurant = { nav.navigate("friends") },
                onOpenOrder = { nav.navigate("order/$it") },
                onOpenProfile = { nav.navigate("profile") },
                onOpenChangePass = { nav.navigate("change_pass") },
                onOpenReports = { nav.navigate("customer_reports") },
                onOpenRestaurant = { nav.navigate("food") },
                onOpenCheckout = { nav.navigate("checkout") },
                onSignOut = { signOut(nav) }
            )
        }
        composable("restaurant") {
            RestaurantScreen(
                vm = vm,
                onOpenProfile = { nav.navigate("profile") },
                onOpenChangePass = { nav.navigate("change_pass") },
                onSignOut = { signOut(nav) }
            )
        }
        composable("rider") {
            RiderScreen(
                vm = vm,
                onOpenProfile = { nav.navigate("profile") },
                onOpenChangePass = { nav.navigate("change_pass") },
                onSignOut = { signOut(nav) }
            )
        }
        composable("admin") {
            AdminScreen(
                vm = vm,
                onOpenProfile = { nav.navigate("profile") },
                onOpenChangePass = { nav.navigate("change_pass") },
                onOpenFirebaseDiagnostics = { nav.navigate("firebase_diagnostics") },
                onSignOut = { signOut(nav) }
            )
        }
        composable("profile") { UserProfileScreen(vm) { nav.popBackStack() } }
        composable("change_pass") { ChangePasswordScreen(vm) { nav.popBackStack() } }
        composable("friends") { FriendsScreen(vm, { nav.popBackStack() }, { nav.navigate("food") }) }
        composable("food") { FoodScreen(vm, { nav.popBackStack() }, { nav.navigate("checkout") }) }
        composable("checkout") {
            CheckoutScreen(vm, { nav.popBackStack() }) { id: String -> nav.navigate("order/$id") { popUpTo("customer") } }
        }
        composable("order/{id}") { e -> OrderDetailScreen(vm, e.arguments?.getString("id") ?: "") { nav.popBackStack() } }
        composable("customer_reports") { CustomerReportScreen(vm) { nav.popBackStack() } }

        // Debug-only Firebase diagnostics. The route does not exist in release builds.
        if (BuildConfig.DEBUG) {
            composable("firebase_diagnostics") {
                FirebaseDiagnosticsScreen { nav.popBackStack() }
            }
        }
    }

    // Surface the last Firestore write failure instead of failing silently.
    vm.syncError?.let { message ->
        Surface(
            color = Color(0xFFFFE3E3),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Sync: $message",
                    Modifier.weight(1f),
                    fontSize = 11.sp,
                    color = Color(0xFF8B1E1E),
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { vm.syncError = null }) {
                    Text("Dismiss", fontSize = 11.sp, color = Color(0xFF8B1E1E))
                }
            }
        }
    }
    }
}
