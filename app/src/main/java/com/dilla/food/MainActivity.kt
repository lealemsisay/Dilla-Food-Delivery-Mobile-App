package com.dilla.food

import android.Manifest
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DillaAppTheme {
                App()
            }
        }
    }
}

@Composable
fun App(vm: AppVm = viewModel()) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        NotificationHelper.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun signOut(n: NavHostController) {
        vm.signOutAccount()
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

    Box(Modifier.fillMaxWidth()) {
    NavHost(nav, startDestination = "splash") {
        composable("splash") {
            SplashScreen {
                vm.resolveSession { role, status, _ ->
                    nav.navigate(destinationFor(role, status)) {
                        popUpTo("splash") { inclusive = true }
                    }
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
