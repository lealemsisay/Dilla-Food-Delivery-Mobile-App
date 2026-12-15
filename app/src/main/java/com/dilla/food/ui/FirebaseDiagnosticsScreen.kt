package com.dilla.food.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dilla.food.BuildConfig
import com.dilla.food.data.*
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage

private enum class CheckState { IDLE, RUNNING, PASS, FAIL, WARN, SKIPPED }

private data class CheckUi(
    val state: CheckState = CheckState.IDLE,
    val detail: String = "Not run yet.",
    val code: String? = null
)

private fun DiagnosticResult.toUi(): CheckUi = CheckUi(
    state = if (success) CheckState.PASS else CheckState.FAIL,
    detail = detail,
    code = statusCode
)

/**
 * Debug-only Firebase diagnostics.
 *
 * Each check reports its own real result. A passing check means the operation
 * was actually performed against the configured Firebase project; it does not
 * prove that every feature or Console setting is production-ready.
 */
@Composable
fun FirebaseDiagnosticsScreen(onBack: () -> Unit) {
    if (!BuildConfig.DEBUG) {
        Column(
            Modifier
                .fillMaxSize()
                .background(SurfaceBg)
        ) {
            ScreenHeader("Firebase Diagnostics", onBack = onBack)
            Text(
                "This screen is available in debug builds only.",
                Modifier.padding(20.dp),
                color = InkColor
            )
        }
        return
    }

    val context = LocalContext.current
    val repositoryResult = remember { runCatching { FirebaseRepository() } }
    val repository = repositoryResult.getOrNull()

    var initCheck by remember { mutableStateOf(CheckUi()) }
    var authCheck by remember { mutableStateOf(CheckUi()) }
    var firestoreCheck by remember { mutableStateOf(CheckUi()) }
    var storageCheck by remember { mutableStateOf(CheckUi()) }
    var messagingCheck by remember { mutableStateOf(CheckUi()) }
    var functionsCheck by remember { mutableStateOf(CheckUi()) }
    var actionMessage by remember { mutableStateOf<String?>(null) }

    fun refreshAuthCheck(): Boolean {
        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
        if (auth == null) {
            authCheck = CheckUi(
                CheckState.FAIL,
                "FirebaseAuth could not be initialized. Check the Firebase configuration.",
                "NOT_INITIALIZED"
            )
            return false
        }

        val user = auth.currentUser
        if (user == null) {
            authCheck = CheckUi(
                CheckState.WARN,
                "Authentication service is available, but no user is signed in.",
                "NOT_AUTHENTICATED"
            )
            return false
        }

        val providers = user.providerData
            .mapNotNull { it.providerId }
            .ifEmpty { listOf("anonymous") }
            .joinToString(", ")
        authCheck = CheckUi(
            CheckState.PASS,
            "Signed in. UID: ${user.uid}; providers: $providers.",
            "OK"
        )
        return true
    }

    fun runChecks() {
        actionMessage = null

        // 1. Firebase initialization / default app / project id.
        val apps = runCatching { FirebaseApp.getApps(context) }.getOrElse { emptyList() }
        val defaultApp = runCatching { FirebaseApp.getInstance() }.getOrNull()
        if (apps.isEmpty() || defaultApp == null) {
            initCheck = CheckUi(
                CheckState.FAIL,
                "No default FirebaseApp is initialized. Verify app/google-services.json and the Google Services Gradle plugin.",
                "NOT_INITIALIZED"
            )
        } else {
            val projectId = defaultApp.options.projectId
            val expectedProject = "dilla-food-delivery"
            initCheck = if (projectId == expectedProject) {
                CheckUi(
                    CheckState.PASS,
                    "Default FirebaseApp '${defaultApp.name}' initialized for project '$projectId'.",
                    "OK"
                )
            } else {
                CheckUi(
                    CheckState.FAIL,
                    "Default FirebaseApp is using project '${projectId ?: "unknown"}', expected '$expectedProject'.",
                    "PROJECT_MISMATCH"
                )
            }
        }

        // 2. Authentication availability and current session.
        val authenticated = refreshAuthCheck()

        // 3. Firestore: real write/read/verify/delete round trip.
        if (repository == null) {
            val detail = repositoryResult.exceptionOrNull()?.let {
                "FirebaseRepository could not be created: ${it.localizedMessage ?: it.javaClass.simpleName}"
            } ?: "FirebaseRepository could not be created."
            val failed = CheckUi(CheckState.FAIL, detail, "NOT_INITIALIZED")
            firestoreCheck = failed
            storageCheck = failed
            messagingCheck = failed
        } else {
            if (authenticated) {
                firestoreCheck = CheckUi(CheckState.RUNNING, "Creating, reading, verifying, and deleting a temporary document...")
                repository.runFirestoreDiagnostic { result ->
                    firestoreCheck = result.toUi()
                }
            } else {
                firestoreCheck = CheckUi(
                    CheckState.SKIPPED,
                    "Skipped: the Firestore round-trip test requires an authenticated user.",
                    "NOT_AUTHENTICATED"
                )
            }

            // 4. Storage: real upload/download/verify/delete round trip.
            val bucket = runCatching {
                FirebaseStorage.getInstance().app.options.storageBucket
            }.getOrNull()
            if (authenticated) {
                storageCheck = CheckUi(
                    CheckState.RUNNING,
                    "Uploading, downloading, verifying, and deleting a temporary object in bucket '${bucket ?: "unknown"}'..."
                )
                repository.runStorageDiagnostic { result ->
                    storageCheck = result.toUi()
                }
            } else {
                storageCheck = CheckUi(
                    CheckState.SKIPPED,
                    "Skipped: the Storage round-trip test requires an authenticated user. Configured bucket: '${bucket ?: "unknown"}'.",
                    "NOT_AUTHENTICATED"
                )
            }

            // 5. FCM token retrieval (token value is never displayed).
            messagingCheck = CheckUi(CheckState.RUNNING, "Requesting an FCM registration token...")
            repository.runMessagingDiagnostic { result ->
                messagingCheck = result.toUi()
            }
        }

        // 6. Cloud Functions availability: call the deployed `ping` function.
        val functionsOnClasspath = runCatching {
            Class.forName("com.google.firebase.functions.FirebaseFunctions")
        }.isSuccess
        if (!functionsOnClasspath) {
            functionsCheck = CheckUi(
                CheckState.SKIPPED,
                "The Firebase Functions SDK is not included in this build.",
                "NOT_CONFIGURED"
            )
        } else if (repository == null) {
            functionsCheck = CheckUi(
                CheckState.SKIPPED,
                "FirebaseRepository is unavailable, so the 'ping' function cannot be called.",
                "NOT_INITIALIZED"
            )
        } else {
            functionsCheck = CheckUi(CheckState.RUNNING, "Calling the 'ping' Cloud Function...")
            repository.runFunctionsDiagnostic { result ->
                functionsCheck = result.toUi()
            }
        }
    }

    LaunchedEffect(Unit) { runChecks() }

    val running = listOf(initCheck, authCheck, firestoreCheck, storageCheck, messagingCheck, functionsCheck)
        .any { it.state == CheckState.RUNNING }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Firebase Diagnostics", onBack = onBack)

        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = PrimaryColor)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("DEBUG BUILD ONLY", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                        Text("Real Firebase checks", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "These checks run against the configured Firebase project. They require network access, an authenticated user for Firestore/Storage, and deployed security rules. A passing check is not proof that later feature phases are complete.",
                    fontSize = 12.sp,
                    color = GrayColor
                )
            }

            SoftCard {
                Text("Authentication Session", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkColor)
                Spacer(Modifier.height(6.dp))

                val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
                val user = auth?.currentUser
                if (user == null) {
                    Text("No Firebase user is currently signed in.", fontSize = 12.sp, color = GrayColor)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Debug-only option: anonymous authentication can create a temporary Firebase session for these diagnostics. It is not used as a production login method.",
                        fontSize = 11.sp,
                        color = GrayColor
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (repository == null) {
                                actionMessage = "FirebaseRepository is unavailable."
                            } else {
                                actionMessage = "Signing in anonymously..."
                                repository.signInAnonymouslyForDiagnostics { result ->
                                    runChecks()
                                    actionMessage = result.detail
                                }
                            }
                        },
                        enabled = !running,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5C6BC0))
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Debug anonymous sign-in", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text("Signed in UID: ${user.uid}", fontSize = 12.sp, color = InkColor, fontWeight = FontWeight.Bold)
                    Text(
                        "Providers: " + user.providerData.mapNotNull { it.providerId }
                            .ifEmpty { listOf("anonymous") }
                            .joinToString(", "),
                        fontSize = 11.sp,
                        color = GrayColor
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            runCatching { FirebaseAuth.getInstance().signOut() }
                            actionMessage = "Debug session signed out."
                            runChecks()
                        }
                    ) {
                        Text("Sign out debug session", color = PrimaryColor)
                    }
                }

                actionMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 11.sp, color = PrimaryColor)
                }
            }

            CheckCard("Firebase initialization", initCheck)
            CheckCard("Authentication", authCheck)
            CheckCard("Firestore connection", firestoreCheck)
            CheckCard("Storage configuration", storageCheck)
            CheckCard("FCM token retrieval", messagingCheck)
            CheckCard("Cloud Functions availability", functionsCheck)

            Button(
                onClick = { runChecks() },
                enabled = !running,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) {
                if (running) {
                    CircularProgressIndicator(
                        modifier = Modifier.height(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Run All Checks", fontWeight = FontWeight.Bold)
                }
            }

            Text(
                "Reminder: a successful build or a green diagnostic is not proof that Firebase is connected for production. Complete the Firebase Console steps and test on a device or emulator with network access.",
                fontSize = 11.sp,
                color = GrayColor
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CheckCard(title: String, check: CheckUi) {
    SoftCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.weight(1f))
            CheckBadge(check.state)
        }
        Spacer(Modifier.height(6.dp))
        Text(check.detail, fontSize = 12.sp, color = GrayColor)
        check.code?.let {
            Spacer(Modifier.height(4.dp))
            Text("Code: $it", fontSize = 10.sp, color = GrayColor, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CheckBadge(state: CheckState) {
    val (label, color) = when (state) {
        CheckState.IDLE -> "NOT RUN" to GrayColor
        CheckState.RUNNING -> "RUNNING" to SecondaryColor
        CheckState.PASS -> "PASS" to TertiaryColor
        CheckState.FAIL -> "FAIL" to PrimaryColor
        CheckState.WARN -> "WARN" to Color(0xFFB26A00)
        CheckState.SKIPPED -> "SKIPPED" to GrayColor
    }
    StatusChip(label, color)
}
