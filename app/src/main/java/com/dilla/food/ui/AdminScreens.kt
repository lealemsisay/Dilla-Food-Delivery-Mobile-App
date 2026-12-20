package com.dilla.food.ui

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.dilla.food.BuildConfig
import com.dilla.food.data.*
import java.util.Locale

@Composable
fun AdminMainShell(
    vm: AppVm,
    onOpenProfile: () -> Unit = {},
    onOpenChangePass: () -> Unit = {},
    onOpenFirebaseDiagnostics: () -> Unit = {},
    onSignOut: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    val customerTabLabel = if (vm.newCustomerCount > 0) "Customers (+${vm.newCustomerCount})" else "Customers"
    val tabs = listOf(
        "Dashboard" to Icons.Default.Home,
        customerTabLabel to Icons.Default.Person,
        "Restaurants" to Icons.Default.ShoppingCart,
        "Riders" to Icons.Default.Place,
        "Orders" to Icons.Default.List,
        "Categories" to Icons.Default.List,
        "Food Items" to Icons.Default.List,
        "Zones" to Icons.Default.LocationOn,
        "Reports" to Icons.Default.DateRange,
        "Audit" to Icons.Default.Lock,
        "Notifications" to Icons.Default.Notifications,
        "Settings" to Icons.Default.Settings
    )

    GlobalRoleDrawer(
        vm = vm,
        role = Role.Admin,
        currentSelectedLabel = tabs[selectedTab].first,
        onSelectItem = { routeKey ->
            when (routeKey) {
                "dashboard" -> selectedTab = 0
                "customers" -> selectedTab = 1
                "restaurants" -> selectedTab = 2
                "riders" -> selectedTab = 3
                "orders" -> selectedTab = 4
                "monitoring" -> selectedTab = 4
                "categories" -> selectedTab = 5
                "food_items" -> selectedTab = 6
                "zones" -> selectedTab = 7
                "fees" -> selectedTab = 7
                "reports" -> selectedTab = 8
                "notifications" -> selectedTab = 10
                "audit" -> selectedTab = 9
                "settings" -> selectedTab = 11
                "change_pass" -> onOpenChangePass()
                "logout" -> onSignOut()
            }
        },
        onSignOut = onSignOut
    ) { openDrawer ->
        Scaffold(
            containerColor = SurfaceBg,
            topBar = {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Column(Modifier.statusBarsPadding()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = openDrawer, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = InkColor)
                                }
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(PrimaryColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("DILLA PLATFORM ADMIN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor, letterSpacing = 1.sp)
                                    Text("Control & Management", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
                                }
                            }
                            IconButton(onClick = onSignOut) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign Out", tint = PrimaryColor)
                            }
                        }

                        // Navigation Tab Strip
                        ScrollableTabRow(
                            selectedTabIndex = selectedTab,
                            edgePadding = 16.dp,
                            containerColor = Color.White,
                            contentColor = PrimaryColor,
                            divider = {}
                        ) {
                            tabs.forEachIndexed { idx, (label, icon) ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = { Text(label, fontSize = 11.sp, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal) },
                                    icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp)) },
                                    selectedContentColor = PrimaryColor,
                                    unselectedContentColor = GrayColor
                                )
                            }
                        }
                    }
                }
            }
        ) { pad ->
            Column(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                when (selectedTab) {
                    0 -> AdminDashboardView(vm)
                    1 -> AdminCustomersView(vm)
                    2 -> AdminRestaurantsView(vm)
                    3 -> AdminRidersView(vm)
                    4 -> AdminOrdersView(vm)
                    5 -> AdminCategoriesView(vm)
                    6 -> AdminFoodItemsView(vm)
                    7 -> AdminZonesView(vm)
                    8 -> AdminReportsView(vm)
                    9 -> AdminAuditView(vm)
                    10 -> AdminNotificationsView(vm)
                    else -> AdminSettingsView(vm, onOpenFirebaseDiagnostics, onSignOut)
                }
            }
        }
    }
}

/* ---------- 1. Admin Dashboard View ---------- */
@Composable
private fun AdminDashboardView(vm: AppVm) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Real-Time Platform Overview", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)

        // Metrics Grid
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Total Customers", vm.customers.size.toString(), Icons.Default.Person, PrimaryColor, Modifier.weight(1f))
            MetricCard("Active Orders", vm.orders.count { it.status != OrderStatus.Delivered && it.status != OrderStatus.Rejected }.toString(), Icons.Default.ShoppingCart, SecondaryColor, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Completed Orders", vm.orders.count { it.status == OrderStatus.Delivered }.toString(), Icons.Default.CheckCircle, TertiaryColor, Modifier.weight(1f))
            MetricCard("Gross Revenue", etb(vm.orders.filter { it.status == OrderStatus.Delivered }.sumOf { it.totalEtb }), Icons.Default.ShoppingCart, PrimaryColor, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Pending Vendors", vm.restaurantApplications.count { it.status == "Pending" }.toString(), Icons.Default.Home, SecondaryColor, Modifier.weight(1f))
            MetricCard("Pending Riders", vm.riderApplications.count { it.status == "Pending" }.toString(), Icons.Default.Place, TertiaryColor, Modifier.weight(1f))
        }

        // Live Operational Summary
        SoftCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Dilla Town & Campus Service Status", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                StatusChip("Active Geofence", TertiaryColor)
            }
            Spacer(Modifier.height(6.dp))
            Text("Center: Dilla Town Center (6.4083, 38.3102) · Radius: 8.0 km", fontSize = 12.sp, color = GrayColor)
            Text("Service Zones Active: ${vm.serviceZones.count { it.isActive }} of ${vm.serviceZones.size} zones", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor, modifier = Modifier.padding(top = 2.dp))
        }

        // Audit Log Snapshot
        SoftCard {
            Text("Recent Administrative Actions", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
            Spacer(Modifier.height(6.dp))
            vm.auditLogs.take(3).forEach { log ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(log.action + " · " + log.targetRecord, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        Text(log.details, fontSize = 10.sp, color = GrayColor)
                    }
                    Text(log.timestamp, fontSize = 9.sp, color = GrayColor)
                }
            }
        }
    }
}

/* ---------- 2. Customers Management View ---------- */
@Composable
private fun AdminCustomersView(vm: AppVm) {
    var query by remember { mutableStateOf("") }
    val filtered = vm.customers.filter { it.name.contains(query, ignoreCase = true) || it.phone.contains(query) }
    var editCustomer by remember { mutableStateOf<CustomerUser?>(null) }

    LaunchedEffect(Unit) {
        vm.acknowledgeNewCustomers()
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Registered Customers (${vm.customers.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
            if (vm.newCustomerCount > 0) {
                StatusChip("+${vm.newCustomerCount} New Unread", PrimaryColor)
            }
        }
        SearchBarWithFilters(query = query, onQueryChange = { query = it }, placeholder = "Search customer by name or phone...")

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered) { c ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                                Spacer(Modifier.width(6.dp))
                                StatusChip(if (c.isActive) "Active" else "Suspended", if (c.isActive) TertiaryColor else PrimaryColor)
                            }
                            Text(c.phone + " · " + c.email, fontSize = 11.sp, color = GrayColor)
                            Text("Registered: ${c.registeredDate} · Orders: ${c.totalOrders}", fontSize = 11.sp, color = GrayColor)
                            Text("Address: ${c.defaultAddress}", fontSize = 11.sp, color = InkColor, fontWeight = FontWeight.SemiBold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            OutlineButton(if (c.isActive) "Suspend" else "Activate") {
                                vm.toggleCustomerActive(c.id)
                            }
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { editCustomer = c }) {
                                Text("Edit Profile", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (editCustomer != null) {
        val fields = mapOf(
            "Full Name" to editCustomer!!.name,
            "Phone Number" to editCustomer!!.phone,
            "Address" to editCustomer!!.defaultAddress
        )
        AdminProfileEditModal(
            uid = editCustomer!!.id,
            role = Role.Customer,
            currentFields = fields,
            onSave = { fieldChanged, oldValue, newValue, reason, updates ->
                vm.updateProfileByAdmin(editCustomer!!.id, Role.Customer, updates, fieldChanged, oldValue, newValue, reason)
                editCustomer = null
            },
            onDismiss = { editCustomer = null }
        )
    }
}

/* ---------- Firebase account approvals (users/{uid} with status Pending) ---------- */
@Composable
private fun PendingFirebaseAccounts(vm: AppVm, roleFilter: String) {
    val accounts = vm.pendingAccounts.filter { it.role == roleFilter }
    if (accounts.isEmpty()) return

    Text("Firebase Accounts Awaiting Approval", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
    accounts.forEach { account ->
        SoftCard {
            Text(account.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
            Text(
                "Role: ${account.role} · Phone: ${account.phone.ifBlank { "-" }}",
                fontSize = 12.sp,
                color = GrayColor
            )
            Text("Email: ${account.email.ifBlank { "-" }}", fontSize = 12.sp, color = GrayColor)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Approve Account", Modifier.weight(1f)) { vm.approveAccount(account) }
                OutlineButton("Reject Account", Modifier.weight(1f)) { vm.rejectAccount(account) }
            }
        }
    }
}

/* ---------- 3. Restaurant Management View ---------- */
@Composable
private fun AdminRestaurantsView(vm: AppVm) {
    var filterStatus by remember { mutableStateOf("All") }
    val filters = listOf("All", "Pending", "Approved", "Rejected", "CorrectionRequested", "Suspended")

    var rejectAppId by remember { mutableStateOf<String?>(null) }
    var rejectionReasonInput by remember { mutableStateOf("") }

    var correctionAppId by remember { mutableStateOf<String?>(null) }
    var correctionMsgInput by remember { mutableStateOf("") }

    var suspendAppId by remember { mutableStateOf<String?>(null) }
    var suspendReasonInput by remember { mutableStateOf("") }

    var activeDocReviewApp by remember { mutableStateOf<RestaurantApplication?>(null) }
    var activeEditApp by remember { mutableStateOf<RestaurantApplication?>(null) }

    val filteredApps = vm.restaurantApplications.filter { app ->
        filterStatus == "All" || app.status.equals(filterStatus, ignoreCase = true)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PendingFirebaseAccounts(vm, "Restaurant")

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Restaurant Applications (${vm.restaurantApplications.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
        }

        // Status Filter Strip
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filters) { f ->
                Pill(f, filterStatus == f) { filterStatus = f }
            }
        }

        if (filteredApps.isEmpty()) {
            SoftCard { Text("No restaurant applications match '$filterStatus'.", fontSize = 12.sp, color = GrayColor) }
        } else {
            filteredApps.forEach { app ->
                SoftCard {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
                                    Spacer(Modifier.width(6.dp))
                                    StatusChip(
                                        app.status,
                                        when (app.status) {
                                            "Approved" -> TertiaryColor
                                            "Pending" -> SecondaryColor
                                            "CorrectionRequested" -> SecondaryColor
                                            else -> PrimaryColor
                                        }
                                    )
                                }
                                Text("Owner: ${app.ownerName} · Phone: ${app.phone} · Email: ${app.email.ifBlank { "-" }}", fontSize = 11.sp, color = GrayColor)
                                Text("Cuisine: ${app.cuisine} · Address: ${app.address}", fontSize = 11.sp, color = GrayColor)
                                Text("Service Area: ${app.campusServiceArea} · Hours: ${app.operatingHours}", fontSize = 11.sp, color = GrayColor)
                                Text("Licence File: ${if (app.docUrl.isNotBlank()) app.docUrl else "No Document Attached"}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            }
                        }

                        if (app.customFieldsData.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            app.customFieldsData.forEach { (k, v) ->
                                Text("$k: $v", fontSize = 11.sp, color = InkColor, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (app.docUrl.isNotBlank()) {
                                Button(
                                    onClick = { activeDocReviewApp = app },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Review Licence", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            OutlineButton("Edit Profile") { activeEditApp = app }

                            if (app.status != "Approved") {
                                PrimaryButton("Approve", onClick = { vm.approveRestaurantApplication(app.id) })
                            }
                            if (app.status != "Rejected") {
                                OutlineButton("Reject") { rejectAppId = app.id }
                            }
                            if (app.status != "CorrectionRequested") {
                                OutlineButton("Request Correction") { correctionAppId = app.id }
                            }
                            if (app.status == "Approved") {
                                OutlineButton("Suspend") { suspendAppId = app.id }
                            }
                        }
                    }
                }
            }
        }
    }

    // Document Review Dialog
    if (activeDocReviewApp != null) {
        val app = activeDocReviewApp!!
        val lic = app.licenseDetails
        DocumentViewerModal(
            documentName = lic?.fileName?.ifEmpty { app.docUrl } ?: app.docUrl,
            documentUrl = lic?.downloadUrl?.ifEmpty { app.docUrl } ?: app.docUrl,
            contentType = lic?.contentType?.ifEmpty { "application/pdf" } ?: "application/pdf",
            fileSize = lic?.fileSizeBytes ?: 0L,
            uploadDate = app.submittedAt,
            applicantName = app.ownerName,
            applicantRole = "Restaurant Owner (${app.name})",
            applicantDetails = mapOf(
                "Restaurant Name" to app.name,
                "Phone Number" to app.phone,
                "Cuisine" to app.cuisine,
                "Location" to app.address,
                "Trade Licence No" to app.businessLicenceNumber
            ),
            onDismiss = { activeDocReviewApp = null }
        )
    }

    // Admin Profile Edit Modal
    if (activeEditApp != null) {
        val app = activeEditApp!!
        val fields = mapOf(
            "Restaurant Name" to app.name,
            "Owner Name" to app.ownerName,
            "Phone Number" to app.phone,
            "Address" to app.address
        )
        AdminProfileEditModal(
            uid = app.id,
            role = Role.Restaurant,
            currentFields = fields,
            onSave = { fieldChanged, oldValue, newValue, reason, updates ->
                vm.updateProfileByAdmin(app.id, Role.Restaurant, updates, fieldChanged, oldValue, newValue, reason)
                activeEditApp = null
            },
            onDismiss = { activeEditApp = null }
        )
    }

    // Dialogs for Rejection, Correction, Suspension
    if (rejectAppId != null) {
        AlertDialog(
            onDismissRequest = { rejectAppId = null },
            title = { Text("Reject Restaurant Application", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = rejectionReasonInput,
                    onValueChange = { rejectionReasonInput = it },
                    label = { Text("Rejection Reason *") },
                    placeholder = { Text("e.g. Expired Gedeo zone trade license") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (rejectionReasonInput.isNotBlank()) {
                            rejectAppId?.let { id -> vm.rejectRestaurantApplication(id, rejectionReasonInput) }
                            rejectAppId = null
                            rejectionReasonInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Confirm Rejection", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { rejectAppId = null }) { Text("Cancel") } }
        )
    }

    if (correctionAppId != null) {
        AlertDialog(
            onDismissRequest = { correctionAppId = null },
            title = { Text("Request Application Correction", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = correctionMsgInput,
                    onValueChange = { correctionMsgInput = it },
                    label = { Text("Correction Request Details *") },
                    placeholder = { Text("e.g. Please re-upload clearer copy of trade license") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (correctionMsgInput.isNotBlank()) {
                            correctionAppId?.let { id -> vm.requestRestaurantCorrection(id, correctionMsgInput) }
                            correctionAppId = null
                            correctionMsgInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Send Correction Request", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { correctionAppId = null }) { Text("Cancel") } }
        )
    }

    if (suspendAppId != null) {
        AlertDialog(
            onDismissRequest = { suspendAppId = null },
            title = { Text("Suspend Restaurant Account", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = suspendReasonInput,
                    onValueChange = { suspendReasonInput = it },
                    label = { Text("Suspension Reason *") },
                    placeholder = { Text("e.g. Non-compliance with health standards") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (suspendReasonInput.isNotBlank()) {
                            suspendAppId?.let { id -> vm.suspendRestaurantAccount(id, suspendReasonInput) }
                            suspendAppId = null
                            suspendReasonInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Suspend Account", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { suspendAppId = null }) { Text("Cancel") } }
        )
    }
}

/* ---------- 4. Rider Management View ---------- */
@Composable
private fun AdminRidersView(vm: AppVm) {
    var filterStatus by remember { mutableStateOf("All") }
    val filters = listOf("All", "Pending", "Approved", "Rejected", "CorrectionRequested")

    var rejectRiderId by remember { mutableStateOf<String?>(null) }
    var reasonText by remember { mutableStateOf("") }

    var correctionRiderId by remember { mutableStateOf<String?>(null) }
    var correctionMsgText by remember { mutableStateOf("") }

    var activeDocReviewRider by remember { mutableStateOf<RiderApplication?>(null) }
    var activeEditRider by remember { mutableStateOf<RiderApplication?>(null) }

    val filteredRiders = vm.riderApplications.filter { r ->
        filterStatus == "All" || r.status.equals(filterStatus, ignoreCase = true)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PendingFirebaseAccounts(vm, "Rider")
        Text("Rider Courier Applications (${vm.riderApplications.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)

        // Status Filters
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filters) { f ->
                Pill(f, filterStatus == f) { filterStatus = f }
            }
        }

        if (filteredRiders.isEmpty()) {
            SoftCard { Text("No rider applications match '$filterStatus'.", fontSize = 12.sp, color = GrayColor) }
        } else {
            filteredRiders.forEach { r ->
                SoftCard {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
                                    Spacer(Modifier.width(6.dp))
                                    StatusChip(
                                        r.status,
                                        when (r.status) {
                                            "Approved" -> TertiaryColor
                                            "Pending" -> SecondaryColor
                                            "CorrectionRequested" -> SecondaryColor
                                            else -> PrimaryColor
                                        }
                                    )
                                }
                                Text("Phone: ${r.phone} · DOB: ${r.dob} · Address: ${r.address}", fontSize = 11.sp, color = GrayColor)
                                Text("Vehicle: ${r.vehicleType} (Plate: ${r.plateNumber})", fontSize = 11.sp, color = GrayColor)
                                Text("Licence No: ${r.licenceNumber} (${r.licenceCategory}) · Exp: ${r.licenceExpiry}", fontSize = 11.sp, color = GrayColor)
                                Text("Licence Document: ${if (r.licenseDocUrl.isNotBlank()) r.licenseDocUrl else "No Document Attached"}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (r.licenseDocUrl.isNotBlank()) {
                                Button(
                                    onClick = { activeDocReviewRider = r },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Review Licence", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            OutlineButton("Edit Profile") { activeEditRider = r }

                            if (r.status != "Approved") {
                                PrimaryButton("Approve", onClick = { vm.approveRiderApplication(r.id) })
                            }
                            if (r.status != "Rejected") {
                                OutlineButton("Reject") { rejectRiderId = r.id }
                            }
                            if (r.status != "CorrectionRequested") {
                                OutlineButton("Request Correction") { correctionRiderId = r.id }
                            }
                        }
                    }
                }
            }
        }
    }

    if (activeDocReviewRider != null) {
        val r = activeDocReviewRider!!
        val lic = r.licenseDetails
        DocumentViewerModal(
            documentName = lic?.fileName?.ifEmpty { r.licenseDocUrl } ?: r.licenseDocUrl,
            documentUrl = lic?.downloadUrl?.ifEmpty { r.licenseDocUrl } ?: r.licenseDocUrl,
            contentType = lic?.contentType?.ifEmpty { "application/pdf" } ?: "application/pdf",
            fileSize = lic?.fileSizeBytes ?: 0L,
            uploadDate = r.submittedAt,
            applicantName = r.name,
            applicantRole = "Rider Partner (${r.plateNumber})",
            applicantDetails = mapOf(
                "Rider Name" to r.name,
                "Phone Number" to r.phone,
                "Vehicle" to "${r.vehicleType} (${r.plateNumber})",
                "Licence Number" to r.licenceNumber,
                "Licence Expiry" to r.licenceExpiry
            ),
            onDismiss = { activeDocReviewRider = null }
        )
    }

    if (activeEditRider != null) {
        val r = activeEditRider!!
        val fields = mapOf(
            "Full Name" to r.name,
            "Phone Number" to r.phone,
            "Licence Number" to r.licenceNumber,
            "Plate Number" to r.plateNumber
        )
        AdminProfileEditModal(
            uid = r.id,
            role = Role.Rider,
            currentFields = fields,
            onSave = { fieldChanged, oldValue, newValue, reason, updates ->
                vm.updateProfileByAdmin(r.id, Role.Rider, updates, fieldChanged, oldValue, newValue, reason)
                activeEditRider = null
            },
            onDismiss = { activeEditRider = null }
        )
    }

    if (rejectRiderId != null) {
        AlertDialog(
            onDismissRequest = { rejectRiderId = null },
            title = { Text("Reject Rider Registration", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Rejection Reason *") },
                    placeholder = { Text("e.g. Expired driving license") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (reasonText.isNotBlank()) {
                            rejectRiderId?.let { id -> vm.rejectRiderApplication(id, reasonText) }
                            rejectRiderId = null
                            reasonText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Confirm Rejection", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { rejectRiderId = null }) { Text("Cancel") } }
        )
    }

    if (correctionRiderId != null) {
        AlertDialog(
            onDismissRequest = { correctionRiderId = null },
            title = { Text("Request Rider Correction", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = correctionMsgText,
                    onValueChange = { correctionMsgText = it },
                    label = { Text("Correction Request Details *") },
                    placeholder = { Text("e.g. Please upload clearer photo of driver's license") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (correctionMsgText.isNotBlank()) {
                            correctionRiderId?.let { id -> vm.requestRiderCorrection(id, correctionMsgText) }
                            correctionRiderId = null
                            correctionMsgText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Send Correction Request", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { correctionRiderId = null }) { Text("Cancel") } }
        )
    }
}

/* ---------- 5. Order & Live Map View ---------- */
@Composable
private fun AdminOrdersView(vm: AppVm) {
    var statusFilter by remember { mutableStateOf("All") }
    val statuses = listOf("All", "Pending", "Preparing", "Ready", "InTransit", "Delivered", "Rejected")

    val filteredOrders = vm.orders.filter { o ->
        statusFilter == "All" || o.status.name.equals(statusFilter, ignoreCase = true)
    }

    val activeOrderForMap = vm.orders.firstOrNull { it.status == OrderStatus.InTransit || it.status == OrderStatus.Ready } ?: vm.orders.firstOrNull()

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Live Delivery & Order Dispatch (${vm.orders.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)

        // Status Filter Strip
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(statuses) { s ->
                Pill(s, statusFilter == s) { statusFilter = s }
            }
        }

        // Live TomTom Map View Component
        if (activeOrderForMap != null) {
            TomTomMapView(order = activeOrderForMap)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filteredOrders) { o ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ORDER #${o.id} · ${o.restaurant}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Text("Total: ${etb(o.totalEtb)} · Payment: ${o.payment}", fontSize = 11.sp, color = GrayColor)
                            Text("Destination: ${o.deliveryAddress.addressText}", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                            Text("Rider: ${o.riderName} (${o.vehiclePlate})", fontSize = 11.sp, color = GrayColor)
                        }
                        StatusChip(o.status.label)
                    }
                    if (o.status != OrderStatus.Delivered && o.status != OrderStatus.Rejected) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineButton("Cancel Order") { vm.cancelOrder(o.id) }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- 6. Food Category Management View ---------- */
@Composable
private fun AdminCategoriesView(vm: AppVm) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Global Food Categories (${vm.globalFoodCategories.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) {
                Text("+ Add Category", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.globalFoodCategories) { cat ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cat.emoji, fontSize = 24.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(cat.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Text("Scope: Global Admin Category", fontSize = 11.sp, color = GrayColor)
                        }
                        StatusChip(if (cat.isActive) "Active" else "Disabled", if (cat.isActive) TertiaryColor else GrayColor)
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = cat.isActive,
                            onCheckedChange = { vm.toggleGlobalCategoryActive(cat.id) },
                            colors = SwitchDefaults.colors(checkedTrackColor = PrimaryColor)
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var catName by remember { mutableStateOf("") }
        var emojiInput by remember { mutableStateOf("🍲") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Create Global Category", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = catName, onValueChange = { catName = it }, label = { Text("Category Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = emojiInput, onValueChange = { emojiInput = it }, label = { Text("Emoji Icon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (catName.isNotBlank()) {
                            val newCat = FoodCategory(
                                id = "gc_" + System.currentTimeMillis(),
                                name = catName.trim(),
                                emoji = emojiInput,
                                isGlobal = true,
                                isActive = true
                            )
                            vm.addGlobalCategory(newCat)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Save Category", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel", color = GrayColor) } }
        )
    }
}

/* ---------- 7. Service Zones & Fees View ---------- */
@Composable
private fun AdminZonesView(vm: AppVm) {
    var showAddZoneDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Service Zones & Pricing", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
            Button(
                onClick = { showAddZoneDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) {
                Text("+ Add Zone", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        vm.serviceZones.forEach { z ->
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(z.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Spacer(Modifier.width(6.dp))
                            StatusChip(if (z.isActive) "Active" else "Inactive", if (z.isActive) TertiaryColor else GrayColor)
                        }
                        Text(z.areaDescription, fontSize = 11.sp, color = GrayColor)
                        Text("Base Delivery Fee: ${etb(z.baseFeeEtb)} · Min Order: ${etb(z.minOrderEtb)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                    }
                    Switch(z.isActive, { vm.toggleServiceZoneActive(z.id) }, colors = SwitchDefaults.colors(checkedTrackColor = PrimaryColor))
                }
            }
        }
    }

    if (showAddZoneDialog) {
        var zoneName by remember { mutableStateOf("") }
        var areaDesc by remember { mutableStateOf("") }
        var baseFeeInput by remember { mutableStateOf("30") }

        AlertDialog(
            onDismissRequest = { showAddZoneDialog = false },
            title = { Text("Add New Service Zone", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = zoneName, onValueChange = { zoneName = it }, label = { Text("Zone Name") }, placeholder = { Text("e.g. Oda Roba Sector") }, singleLine = true)
                    OutlinedTextField(value = areaDesc, onValueChange = { areaDesc = it }, label = { Text("Description") }, placeholder = { Text("Residential kebeles") }, singleLine = true)
                    OutlinedTextField(value = baseFeeInput, onValueChange = { baseFeeInput = it }, label = { Text("Base Delivery Fee (ETB)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (zoneName.isNotBlank()) {
                            val newZ = ServiceZone(
                                id = "z_${System.currentTimeMillis()}",
                                name = zoneName,
                                areaDescription = areaDesc,
                                baseFeeEtb = baseFeeInput.toIntOrNull() ?: 30,
                                minOrderEtb = 100,
                                isActive = true
                            )
                            vm.addServiceZone(newZ)
                            showAddZoneDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
                ) { Text("Save Zone", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddZoneDialog = false }) { Text("Cancel", color = GrayColor) } }
        )
    }
}

/* ---------- 8. Reports & Financial Analytics View ---------- */
@Composable
private fun AdminReportsView(vm: AppVm) {
    val context = LocalContext.current
    var selectedPeriod by remember { mutableStateOf("This Month") }
    val periods = listOf("Today", "This Week", "This Month", "Custom Range")

    val completedOrders = vm.orders.filter { it.status == OrderStatus.Delivered }
    val totalRevenue = completedOrders.sumOf { it.totalEtb }
    val platformServiceFees = vm.orders.size * 10
    val riderEarnings = vm.orders.size * 25
    val restaurantEarnings = (totalRevenue - platformServiceFees - riderEarnings).coerceAtLeast(0)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Financial & Operational Analytics", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(periods) { p ->
                    Pill(p, selectedPeriod == p) { selectedPeriod = p }
                }
            }
        }

        SoftCard {
            Text("FINANCIAL REVENUE BREAKDOWN ($selectedPeriod)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
            Spacer(Modifier.height(8.dp))
            ReportRow("Gross Order Value", etb(totalRevenue))
            ReportRow("Platform Service Fees (Dilla)", etb(platformServiceFees))
            ReportRow("Restaurant Net Earnings", etb(restaurantEarnings))
            ReportRow("Rider Courier Earnings", etb(riderEarnings))
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFFEAEAEA))
            ReportRow("Cash Collected (COD)", etb(totalRevenue))
        }

        SoftCard {
            Text("DELIVERY PERFORMANCE METRICS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
            Spacer(Modifier.height(8.dp))
            ReportRow("Total Orders Processed", vm.orders.size.toString())
            ReportRow("Successful Deliveries", vm.orders.count { it.status == OrderStatus.Delivered }.toString())
            ReportRow("Active In-Transit", vm.orders.count { it.status == OrderStatus.InTransit }.toString())
            ReportRow("Cancelled / Rejected", vm.orders.count { it.status == OrderStatus.Rejected }.toString())
        }

        SoftCard {
            Text("Export Admin Platform Reports", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
            Text("Download or share verified executive platform financial records.", fontSize = 11.sp, color = GrayColor)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Export CSV (.csv)", Modifier.weight(1f)) {
                    ReportExportService.exportAdminReportCsv(context, vm, selectedPeriod)
                }
                OutlineButton("Export Excel (.xlsx)", Modifier.weight(1f)) {
                    ReportExportService.exportAdminReportExcel(context, vm, selectedPeriod)
                }
            }
        }
    }
}

/* ---------- 9. Audit Logs & System Activity View ---------- */
@Composable
private fun AdminAuditView(vm: AppVm) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("System Audit Logs (${vm.auditLogs.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.auditLogs) { log ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(PrimaryColor.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(log.action, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            Text("Target: ${log.targetRecord}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                            Text(log.details, fontSize = 11.sp, color = GrayColor)
                        }
                        Text(log.timestamp, fontSize = 9.sp, color = GrayColor)
                    }
                }
            }
        }
    }
}

/* ---------- 10. Admin Settings & Dynamic Input Fields Configurator ---------- */
@Composable
private fun AdminSettingsView(
    vm: AppVm,
    onOpenFirebaseDiagnostics: () -> Unit,
    onSignOut: () -> Unit
) {
    var serviceFeeInput by remember { mutableStateOf("10") }
    var newUserFieldInput by remember { mutableStateOf("") }
    var newRestaurantFieldInput by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SoftCard {
            Text("Administrator Account", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
            Text("ID: admin_01 · Role: Platform Administrator", fontSize = 12.sp, color = GrayColor)
            Text("Authorized Scope: Dilla Town & Campus Network", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
        }

        // Dynamic Registration Fields Configurator (Form Builder)
        AdminFormBuilderSection(vm = vm)

        SoftCard {
            Text("Global Fee Configuration", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = serviceFeeInput,
                onValueChange = { serviceFeeInput = it },
                label = { Text("Platform Service Fee (ETB)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Save Fee Settings") {
                vm.addAuditLog("FEE_CONFIG_UPDATED", "Global Service Fee", "Set to $serviceFeeInput ETB")
            }
        }

        if (BuildConfig.DEBUG) {
            SoftCard {
                Text("Developer Diagnostics", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Debug builds only. Runs real Firebase initialization, Auth, Firestore, Storage, and FCM checks.",
                    fontSize = 11.sp,
                    color = GrayColor
                )
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Open Firebase Diagnostics", onClick = onOpenFirebaseDiagnostics)
            }
        }

        PrimaryButton("Sign Out of Admin Account", onClick = onSignOut)
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        shadowElevation = 2.dp
    ) {
        Column(Modifier.padding(12.dp)) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = InkColor)
            Text(title, fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReportRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = GrayColor)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
    }
}

/* ---------- Admin Form Builder Section ---------- */
@Composable
private fun AdminFormBuilderSection(vm: AppVm) {
    var selectedRole by remember { mutableStateOf(Role.Customer) }
    var fieldToEdit by remember { mutableStateOf<RegistrationField?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }

    val fieldsForRole = vm.dynamicRegistrationFields
        .filter { it.targetRole == selectedRole }
        .sortedBy { it.sortOrder }

    SoftCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Dynamic Form Builder", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkColor)
                Text("Manage registration input fields dynamically", fontSize = 11.sp, color = GrayColor)
            }
            Button(
                onClick = {
                    fieldToEdit = RegistrationField(
                        id = "",
                        targetRole = selectedRole,
                        sortOrder = fieldsForRole.size
                    )
                    showEditDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Field", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(Role.Customer, Role.Restaurant, Role.Rider).forEach { r ->
                FilterChip(
                    selected = selectedRole == r,
                    onClick = { selectedRole = r },
                    label = { Text("${r.label} Form (${vm.dynamicRegistrationFields.count { it.targetRole == r }})", fontSize = 11.sp) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        if (fieldsForRole.isEmpty()) {
            Text(
                "No fields configured for ${selectedRole.label} registration yet. Click 'Add Field' to create one.",
                fontSize = 12.sp,
                color = GrayColor,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            fieldsForRole.forEachIndexed { index, field ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceContainer
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Text("#${field.sortOrder + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                                Spacer(Modifier.width(6.dp))
                                Text(field.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor)
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = PrimaryColor.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        field.fieldType.label,
                                        Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryColor
                                    )
                                }
                                if (field.isRequired) {
                                    Spacer(Modifier.width(4.dp))
                                    Text("*Required", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val prev = fieldsForRole[index - 1]
                                            vm.saveDynamicRegistrationField(field.copy(sortOrder = prev.sortOrder))
                                            vm.saveDynamicRegistrationField(prev.copy(sortOrder = field.sortOrder))
                                        }
                                    },
                                    enabled = index > 0,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (index < fieldsForRole.size - 1) {
                                            val next = fieldsForRole[index + 1]
                                            vm.saveDynamicRegistrationField(field.copy(sortOrder = next.sortOrder))
                                            vm.saveDynamicRegistrationField(next.copy(sortOrder = field.sortOrder))
                                        }
                                    },
                                    enabled = index < fieldsForRole.size - 1,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                                }
                                Switch(
                                    checked = field.isEnabled,
                                    onCheckedChange = { isChecked ->
                                        vm.saveDynamicRegistrationField(field.copy(isEnabled = isChecked))
                                    },
                                    modifier = Modifier.scale(0.75f)
                                )
                                IconButton(
                                    onClick = {
                                        fieldToEdit = field
                                        showEditDialog = true
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = InkColor, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { vm.deleteDynamicRegistrationField(field.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = PrimaryColor, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (field.description.isNotBlank()) {
                            Text(field.description, fontSize = 11.sp, color = GrayColor)
                        }
                        if (field.options.isNotEmpty()) {
                            Text("Options: ${field.options.joinToString(", ")}", fontSize = 10.sp, color = PrimaryColor)
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && fieldToEdit != null) {
        RegistrationFieldEditDialog(
            field = fieldToEdit!!,
            onDismiss = { showEditDialog = false },
            onSave = { updatedField ->
                vm.saveDynamicRegistrationField(updatedField)
                showEditDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegistrationFieldEditDialog(
    field: RegistrationField,
    onDismiss: () -> Unit,
    onSave: (RegistrationField) -> Unit
) {
    var label by remember { mutableStateOf(field.label) }
    var description by remember { mutableStateOf(field.description) }
    var placeholder by remember { mutableStateOf(field.placeholder) }
    var targetRole by remember { mutableStateOf(field.targetRole) }
    var fieldType by remember { mutableStateOf(field.fieldType) }
    var isRequired by remember { mutableStateOf(field.isRequired) }
    var isEnabled by remember { mutableStateOf(field.isEnabled) }
    var validationPattern by remember { mutableStateOf(field.validationPattern) }
    var newOptionText by remember { mutableStateOf("") }
    val optionsList = remember { mutableStateListOf<String>().apply { addAll(field.options) } }

    var typeMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (field.id.isBlank()) "Create Registration Field" else "Edit Registration Field", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Field Label *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description / Help Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = placeholder,
                    onValueChange = { placeholder = it },
                    label = { Text("Placeholder / Hint Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Field Type Selector Dropdown
                ExposedDropdownMenuBox(
                    expanded = typeMenuExpanded,
                    onExpandedChange = { typeMenuExpanded = !typeMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = fieldType.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Input Field Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = typeMenuExpanded,
                        onDismissRequest = { typeMenuExpanded = false }
                    ) {
                        RegistrationFieldType.values().forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.label) },
                                onClick = {
                                    fieldType = type
                                    typeMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Options list manager for Dropdown, Radio, Checkbox
                if (fieldType == RegistrationFieldType.Dropdown || fieldType == RegistrationFieldType.Radio || fieldType == RegistrationFieldType.Checkbox) {
                    Spacer(Modifier.height(4.dp))
                    Text("Field Choice Options", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = PrimaryColor)
                    optionsList.forEachIndexed { optIdx, opt ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("• $opt", fontSize = 12.sp)
                            IconButton(onClick = { optionsList.removeAt(optIdx) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove Option", tint = PrimaryColor, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newOptionText,
                            onValueChange = { newOptionText = it },
                            label = { Text("Add Option") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                if (newOptionText.isNotBlank()) {
                                    optionsList.add(newOptionText.trim())
                                    newOptionText = ""
                                }
                            }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add Option", tint = PrimaryColor)
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Required Field", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = isRequired, onCheckedChange = { isRequired = it })
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Field Enabled", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = isEnabled, onCheckedChange = { isEnabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (label.isNotBlank()) {
                        onSave(
                            field.copy(
                                label = label.trim(),
                                description = description.trim(),
                                placeholder = placeholder.trim(),
                                targetRole = targetRole,
                                fieldType = fieldType,
                                isRequired = isRequired,
                                isEnabled = isEnabled,
                                options = optionsList.toList(),
                                validationPattern = validationPattern.trim()
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) {
                Text("Save Field", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun DocumentViewerModal(
    documentName: String,
    documentUrl: String,
    contentType: String,
    fileSize: Long,
    uploadDate: String,
    applicantName: String,
    applicantRole: String,
    applicantDetails: Map<String, String>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var zoomScale by remember { mutableStateOf(1f) }
    val isImage = contentType.startsWith("image/", ignoreCase = true) ||
            documentName.endsWith(".jpg", ignoreCase = true) ||
            documentName.endsWith(".jpeg", ignoreCase = true) ||
            documentName.endsWith(".png", ignoreCase = true)
    val isPdf = contentType.contains("pdf", ignoreCase = true) || documentName.endsWith(".pdf", ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Verification Document Review", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = InkColor)
                Text("Applicant: $applicantName ($applicantRole)", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Document Info Box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceContainer,
                    border = BorderStroke(1.dp, OutlineVariant)
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("DOCUMENT METADATA", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                        Text("Filename: $documentName", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        Text("Type: ${if (isPdf) "PDF Document" else if (isImage) "Image ($contentType)" else contentType}", fontSize = 11.sp, color = GrayColor)
                        val formattedSize = if (fileSize > 1024 * 1024) String.format(Locale.US, "%.2f MB", fileSize.toFloat() / (1024 * 1024)) else "${fileSize / 1024} KB"
                        Text("File Size: $formattedSize · Uploaded: $uploadDate", fontSize = 11.sp, color = GrayColor)
                    }
                }

                // Applicant Info Summary
                if (applicantDetails.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.White,
                        shadowElevation = 1.dp
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text("APPLICANT PROFILE DETAILS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            applicantDetails.forEach { (k, v) ->
                                Text("$k: $v", fontSize = 11.sp, color = InkColor, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Document Content Viewer
                if (isImage) {
                    Text("IMAGE DOCUMENT PREVIEW (Scale: ${(zoomScale * 100).toInt()}%)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { zoomScale = (zoomScale + 0.5f).coerceAtMost(4f) },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("+ Zoom In", fontSize = 10.sp) }
                        Button(
                            onClick = { zoomScale = (zoomScale - 0.5f).coerceAtLeast(1f) },
                            colors = ButtonDefaults.buttonColors(containerColor = GrayColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("- Zoom Out", fontSize = 10.sp) }
                        Button(
                            onClick = { zoomScale = 1f },
                            colors = ButtonDefaults.buttonColors(containerColor = GrayColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("Reset", fontSize = 10.sp) }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.05f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
                        ) {
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(documentName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                                Text("Verified Licence Photo", fontSize = 10.sp, color = GrayColor)
                            }
                        }
                    }
                } else if (isPdf) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = PrimaryColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PrimaryColor.copy(alpha = 0.3f))
                    ) {
                        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Info, contentDescription = "PDF Document", tint = PrimaryColor, modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(6.dp))
                            Text("PDF Licence Document", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor)
                            Text("Official Gedeo Zone License PDF File", fontSize = 11.sp, color = GrayColor)
                        }
                    }
                }

                // Open / Download External Document Intent Buttons
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try {
                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(documentUrl), if (isPdf) "application/pdf" else "image/*")
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPdf) "Open PDF Document" else "View Full Image", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close Document Review", color = PrimaryColor, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun AdminProfileEditModal(
    uid: String,
    role: Role,
    currentFields: Map<String, String>,
    onSave: (fieldChanged: String, oldValue: String, newValue: String, reason: String, updates: Map<String, Any>) -> Unit,
    onDismiss: () -> Unit
) {
    var fieldName by remember { mutableStateOf(currentFields.keys.firstOrNull() ?: "Phone Number") }
    var newValueInput by remember { mutableStateOf("") }
    var reasonInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldOptions = currentFields.keys.toList().ifEmpty { listOf("Full Name", "Phone Number", "Address", "Licence Number", "Plate Number") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Applicant Profile", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Select Field to Edit:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                fieldOptions.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { fieldName = f },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = fieldName == f, onClick = { fieldName = f })
                        Text("$f: ${currentFields[f] ?: "-"}", fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = newValueInput,
                    onValueChange = { newValueInput = it; errorMsg = null },
                    label = { Text("New Value for $fieldName *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it; errorMsg = null },
                    label = { Text("Reason for Administrative Edit *") },
                    placeholder = { Text("e.g. Corrected typo in licence number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorMsg?.let {
                    Text(it, color = PrimaryColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newValueInput.isBlank()) { errorMsg = "Enter new value."; return@Button }
                    if (reasonInput.isBlank()) { errorMsg = "Enter reason for edit."; return@Button }
                    val oldValue = currentFields[fieldName] ?: ""
                    val fieldKeyMap = mapOf(
                        "Full Name" to "name",
                        "Owner Name" to "ownerName",
                        "Phone Number" to "phone",
                        "Address" to "address",
                        "Restaurant Name" to "restaurantName",
                        "Licence Number" to "licenceNumber",
                        "Plate Number" to "plateNumber"
                    )
                    val jsonKey = fieldKeyMap[fieldName] ?: fieldName
                    onSave(fieldName, oldValue, newValueInput.trim(), reasonInput.trim(), mapOf(jsonKey to newValueInput.trim()))
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryColor)
            ) { Text("Save & Record Audit Log", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


/* ---------- Notifications View ---------- */
@Composable
private fun AdminNotificationsView(vm: AppVm) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Admin Notifications (${vm.adminNotifications.count { !it.isRead }} unread)",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = InkColor
            )
            TextButton(onClick = {
                vm.adminNotifications.filter { !it.isRead }.forEach { vm.markAdminNotificationRead(it.id) }
            }) {
                Text("Mark All Read", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            }
        }
        if (vm.adminNotifications.isEmpty()) {
            EmptyState("No notifications", "Application, rider and customer updates will appear here.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(vm.adminNotifications) { notif ->
                    SoftCard(
                        Modifier.clickable { if (!notif.isRead) vm.markAdminNotificationRead(notif.id) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (notif.isRead) SurfaceBg else PrimaryColor.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = if (notif.isRead) GrayColor else PrimaryColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(notif.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                                    Spacer(Modifier.width(6.dp))
                                    if (!notif.isRead) StatusChip("New", PrimaryColor)
                                }
                                Text(notif.message, fontSize = 11.sp, color = GrayColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(notif.timestamp, fontSize = 9.sp, color = GrayColor, modifier = Modifier.padding(top = 2.dp))
                            }
                            if (notif.applicantRole.isNotBlank()) StatusChip(notif.applicantRole, SecondaryColor)
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Food Item Verification View ---------- */
@Composable
private fun AdminFoodItemsView(vm: AppVm) {
    var query by remember { mutableStateOf("") }
    val items = vm.restaurantMenuList.filter {
        query.isBlank() ||
            it.name.contains(query, ignoreCase = true) ||
            it.restaurantName.contains(query, ignoreCase = true)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Food Item Verification (${items.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
        Text(
            "Halal certification and family-size flags are managed here. Customers only see a dish as halal after an administrator verifies it.",
            fontSize = 11.sp,
            color = GrayColor
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search dishes or restaurants") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items) { item ->
                val isAvailable = item.id !in vm.unavailable
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.emoji, fontSize = 24.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Text("${item.restaurantName} � ${item.category} � ${etb(item.priceEtb)}", fontSize = 11.sp, color = GrayColor)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusChip(
                            when (item.halalVerificationStatus) {
                                "Verified" -> "Halal Verified"
                                "Rejected" -> "Halal Rejected"
                                else -> "Halal Unverified"
                            },
                            when (item.halalVerificationStatus) {
                                "Verified" -> TertiaryColor
                                "Rejected" -> PrimaryColor
                                else -> GrayColor
                            }
                        )
                        StatusChip(if (isAvailable) "Available" else "Unavailable", if (isAvailable) TertiaryColor else GrayColor)
                        if (item.isFamilySize) StatusChip("Family Size", SecondaryColor)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.halalVerificationStatus != "Verified") {
                            OutlineButton("Verify Halal", Modifier.weight(1f)) { vm.setHalalVerification(item.id, "Verified") }
                        }
                        if (item.halalVerificationStatus != "Rejected") {
                            OutlineButton("Reject", Modifier.weight(1f)) { vm.setHalalVerification(item.id, "Rejected") }
                        }
                        if (item.halalVerificationStatus != "Unverified") {
                            OutlineButton("Reset", Modifier.weight(1f)) { vm.setHalalVerification(item.id, "Unverified") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Family size", fontSize = 12.sp, color = InkColor, modifier = Modifier.weight(1f))
                        Switch(
                            item.isFamilySize,
                            { vm.toggleFamilySize(item.id) },
                            colors = SwitchDefaults.colors(checkedTrackColor = PrimaryColor)
                        )
                        Text("Available", fontSize = 12.sp, color = InkColor)
                        Switch(
                            isAvailable,
                            { vm.toggleMenuItemAvailability(item.id) },
                            colors = SwitchDefaults.colors(checkedTrackColor = PrimaryColor)
                        )
                    }
                }
            }
        }
    }
}
