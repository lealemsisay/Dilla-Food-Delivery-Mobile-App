package com.dilla.food.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.dilla.food.data.*
import com.dilla.food.messaging.NotificationHelper

@Composable
fun CustomerShell(
    vm: AppVm,
    onPickRestaurant: () -> Unit,
    onOpenOrder: (String) -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenChangePass: () -> Unit = {},
    onOpenReports: () -> Unit = {},
    onOpenRestaurant: () -> Unit = {},
    onOpenCheckout: () -> Unit = {},
    onSignOut: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    // Sub-page shown above the tabs (drawer destinations). "home" = the tab UI.
    var section by remember { mutableStateOf("home") }
    var selectedDish by remember { mutableStateOf<MenuItem?>(null) }
    val labels = listOf("Dashboard / Home", "My Orders", "Notifications", "Profile & Settings")
    val unreadNotifCount = vm.notifications.count { !it.isRead }

    fun goHome() {
        section = "home"
        selectedDish = null
        tab = 0
    }

    // System back leaves a drawer page instead of closing the app.
    BackHandler(enabled = section != "home" || selectedDish != null) {
        if (selectedDish != null) selectedDish = null else goHome()
    }

    val currentLabel = when {
        selectedDish != null -> "Food Details"
        section == "home" -> labels[tab]
        section == "restaurants" -> "Restaurants"
        section == "search" -> "Search Food"
        section == "food" -> "All Food"
        section == "categories" -> "Food Categories"
        section == "cart" -> "My Cart"
        section == "favorites" -> "Favorites"
        section == "settings" -> "Settings"
        section == "help" -> "Help & Support"
        else -> labels[tab]
    }

    GlobalRoleDrawer(
        vm = vm,
        role = Role.Customer,
        currentSelectedLabel = currentLabel,
        onSelectItem = { routeKey ->
            when (routeKey) {
                "home" -> goHome()
                "restaurants" -> section = "restaurants"
                "food" -> section = "food"
                "individual" -> {
                    vm.deliveryModeTab = "Individual"
                    goHome()
                }
                "friends" -> onPickRestaurant()
                "categories" -> section = "categories"
                "cart" -> section = "cart"
                "orders" -> {
                    selectedDish = null
                    section = "home"
                    tab = 1
                }
                "tracking" -> {
                    val active = vm.orders.firstOrNull {
                        it.status == OrderStatus.InTransit || it.status == OrderStatus.Preparing ||
                            it.status == OrderStatus.Pending || it.status == OrderStatus.Ready
                    } ?: vm.orders.firstOrNull()
                    if (active != null) onOpenOrder(active.id) else {
                        section = "home"
                        tab = 1
                    }
                }
                "favorites" -> section = "favorites"
                "alerts" -> {
                    selectedDish = null
                    section = "home"
                    tab = 2
                }
                "history" -> onOpenReports()
                "profile" -> onOpenProfile()
                "settings" -> section = "settings"
                "change_pass" -> onOpenChangePass()
                "logout" -> onSignOut()
            }
        },
        onSignOut = onSignOut
    ) { openDrawer ->
        Scaffold(
            containerColor = SurfaceBg,
            bottomBar = {
                NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                    listOf(
                        "Home" to Icons.Default.Home,
                        "Orders" to Icons.Default.List,
                        "Alerts" to Icons.Default.Notifications,
                        "Profile" to Icons.Default.Person
                    ).forEachIndexed { i, (l, ic) ->
                        NavigationBarItem(
                            selected = tab == i && section == "home" && selectedDish == null,
                            onClick = {
                                selectedDish = null
                                section = "home"
                                tab = i
                            },
                            icon = {
                                Box {
                                    Icon(ic, l)
                                    if (i == 2 && unreadNotifCount > 0) {
                                        Box(
                                            Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(PrimaryColor)
                                                .align(Alignment.TopEnd)
                                        )
                                    }
                                }
                            },
                            label = { Text(l, fontSize = 11.sp, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = PrimaryColor,
                                selectedTextColor = PrimaryColor,
                                indicatorColor = PrimaryColor.copy(alpha = 0.12f),
                                unselectedIconColor = GrayColor,
                                unselectedTextColor = GrayColor
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Column(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                val dish = selectedDish
                when {
                    dish != null -> CustomerDishDetailSection(
                        vm = vm,
                        dish = dish,
                        onBack = { selectedDish = null },
                        onOpenCart = {
                            selectedDish = null
                            section = "cart"
                        }
                    )
                    section == "restaurants" -> CustomerRestaurantsSection(
                        vm = vm,
                        onBack = { goHome() },
                        onOpenRestaurant = { restaurant ->
                            vm.restaurant = restaurant
                            onOpenRestaurant()
                        },
                        onOpenDish = { selectedDish = it }
                    )
                    section == "food" -> CustomerFoodListSection(
                        vm = vm,
                        onBack = { goHome() },
                        onOpenDish = { selectedDish = it }
                    )
                    section == "categories" -> CustomerCategoriesSection(
                        vm = vm,
                        onBack = { goHome() }
                    )
                    section == "cart" -> CustomerCartSection(
                        vm = vm,
                        onBack = { goHome() },
                        onCheckout = { onOpenCheckout() }
                    )
                    section == "favorites" -> CustomerFavoritesSection(
                        vm = vm,
                        onBack = { goHome() },
                        onBrowse = { section = "restaurants" },
                        onOpenDish = { selectedDish = it }
                    )
                    section == "settings" -> CustomerSettingsSection(
                        vm = vm,
                        onBack = { goHome() },
                        onOpenProfile = onOpenProfile,
                        onOpenChangePass = onOpenChangePass,
                        onOpenHelp = { section = "help" },
                        onSignOut = onSignOut
                    )
                    section == "help" -> CustomerHelpSection(onBack = { section = "settings" })
                    else -> when (tab) {
                        0 -> CustomerHome(
                            vm = vm,
                            onPick = onPickRestaurant,
                            onOpenOrder = onOpenOrder,
                            onOpenDish = { selectedDish = it },
                            openDrawer = openDrawer
                        )
                        1 -> {
                            ScreenHeader("My Orders", onMenuClick = openDrawer)
                            OrdersList(vm, onOpenOrder, onPickRestaurant)
                        }
                        2 -> CustomerNotificationCenter(vm, onOpenOrder, openDrawer)
                        else -> {
                            ScreenHeader("Profile & Settings", onMenuClick = openDrawer)
                            ProfileCard(vm, onOpenProfile, onOpenChangePass, onSignOut)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerHome(
    vm: AppVm,
    onPick: () -> Unit,
    onOpenOrder: (String) -> Unit,
    onOpenDish: (MenuItem) -> Unit,
    openDrawer: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showAddressModal by remember { mutableStateOf(false) }
    var lastAdded by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lastAdded) {
        if (lastAdded != null) {
            kotlinx.coroutines.delay(2000)
            lastAdded = null
        }
    }

    // Smooth Coral-Red Entrance Transition (Section 7)
    val headerAnimBg = remember { Animatable(PrimaryColor.copy(alpha = 0.15f)) }
    LaunchedEffect(Unit) {
        headerAnimBg.animateTo(Color.White, animationSpec = tween(600))
    }

    // Category & Cuisine Filter Logic. Keyed on the actual list contents so a
    // Firestore/price/metadata update recalculates the results immediately.
    val menuItems = vm.restaurantMenuList.toList()
    val unavailableIds = vm.unavailable.toList()
    val filteredDishes = remember(
        query,
        vm.activeCategoryFilter,
        vm.activeDietaryFilter,
        vm.activeSortOption,
        menuItems,
        unavailableIds
    ) {
        filterAndSortDishes(
            items = menuItems,
            unavailableIds = unavailableIds,
            query = query,
            categoryFilter = vm.activeCategoryFilter,
            dietaryFilter = vm.activeDietaryFilter,
            sortOption = vm.activeSortOption
        )
    }

    // Foods posted within previous 7 days ("New This Week", Section 5) - only
    // shown when no filter is hiding items from the main list.
    val sevenDaysAgo = remember { System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L }
    val hasActiveFilters = query.isNotBlank() ||
        vm.activeCategoryFilter != "All Feeds" ||
        vm.activeDietaryFilter != "All Cuisines"
    val newThisWeekDishes = remember(hasActiveFilters, vm.restaurantMenuList.size) {
        if (hasActiveFilters) emptyList() else vm.restaurantMenuList.filter { m ->
            m.id !in vm.unavailable && m.createdAt >= sevenDaysAgo
        }.sortedByDescending { it.createdAt }
    }

    val activeOrder = vm.orders.firstOrNull {
        it.status == OrderStatus.InTransit || it.status == OrderStatus.Preparing ||
                it.status == OrderStatus.Pending || it.status == OrderStatus.Ready
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(headerAnimBg.value)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp)
    ) {
        ScreenHeader("Dilla Food Delivery", onMenuClick = openDrawer)
        LocationDropoffBanner(
            address = vm.selectedAddress,
            onChangeLocation = { showAddressModal = true }
        )

        lastAdded?.let { name ->
            Surface(
                color = TertiaryColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    "✓ $name added to cart",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TertiaryColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Active Order Banner on Home Screen
        if (activeOrder != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clickable { onOpenOrder(activeOrder.id) },
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 3.dp,
                border = BorderStroke(1.5.dp, PrimaryColor)
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(PrimaryColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Place, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ACTIVE ORDER #${activeOrder.id}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            Spacer(Modifier.width(6.dp))
                            StatusChip(activeOrder.status.label, TertiaryColor)
                        }
                        Text("${activeOrder.restaurant} · ${etb(activeOrder.totalEtb)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        Text("To: ${activeOrder.deliveryAddress.addressText}", fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = PrimaryColor
                    ) {
                        Text("Track Order", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }

        SearchBarWithFilters(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search shiro, tibs, burgers, juice..."
        )
        DeliveryModeToggleBar(
            activeTab = vm.deliveryModeTab,
            onTabSelected = { mode ->
                vm.deliveryModeTab = mode
                when (mode) {
                    "Group Order" -> onPick()
                    "Family Feasts" -> vm.activeDietaryFilter = "Family Sized (4-8p)"
                    else -> vm.activeDietaryFilter = "All Cuisines"
                }
            }
        )
        DietaryChipsBar(
            selectedFilter = vm.activeDietaryFilter,
            onSelectFilter = { vm.activeDietaryFilter = it }
        )

        // Sort Control Bar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sort by:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Lowest Price", "Highest Price", "Newest").forEach { sort ->
                    Pill(sort, vm.activeSortOption == sort) { vm.activeSortOption = sort }
                }
            }
        }

        ActiveFilterSummary(vm)

        PromotionalHeroCard(
            onStartGroup = onPick
        )

        // Section 5: Foods Posted Within the Last Seven Days ("New This Week")
        if (newThisWeekDishes.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("New This Week 🌟", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
                StatusChip("Posted Recently", SecondaryColor)
            }
            LazyRow(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(newThisWeekDishes) { dish ->
                    Surface(
                        modifier = Modifier
                            .width(160.dp)
                            .clickable { onOpenDish(dish) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        shadowElevation = 3.dp
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(dish.emoji, fontSize = 32.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(dish.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dish.restaurantName, fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(etb(dish.priceEtb), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryColor, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }

        val categoryChips = remember(vm.globalFoodCategories.size) {
            // "Low Prices" and "Halal Food" are pseudo categories covered by
            // the price and halal filters, so they are not shown as chips.
            listOf("All Feeds" to "🍲") + vm.globalFoodCategories
                .filter { it.isActive && it.name !in setOf("Low Prices", "Halal Food") }
                .map { it.name to it.emoji }
        }
        CategoryChipsCarousel(
            selectedCategory = vm.activeCategoryFilter,
            categories = categoryChips,
            onSelectCategory = { vm.activeCategoryFilter = it }
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Featured Dilla Kitchen Dishes (${filteredDishes.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkColor)
                Text("Hot meals delivered anywhere in Dilla service area", fontSize = 11.sp, color = GrayColor)
            }
            StatusChip("${filteredDishes.size} Available", TertiaryColor)
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filteredDishes.isEmpty()) {
                EmptyState("No food items match your filters.", "Try another category, diet or price filter.")
                OutlineButton("Clear All Filters", Modifier.fillMaxWidth()) { vm.clearCustomerFilters() }
            } else {
                filteredDishes.forEach { dish ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDish(dish) },
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        shadowElevation = 3.dp
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SurfaceBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(dish.emoji, fontSize = 34.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(dish.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
                                        Spacer(Modifier.width(6.dp))
                                        if (dish.isFasting) StatusChip("Fasting", TertiaryColor)
                                        if (dish.isHalalCertified) {
                                            Spacer(Modifier.width(4.dp))
                                            StatusChip("Halal", TertiaryColor)
                                        }
                                        if (dish.isFamilySize) {
                                            Spacer(Modifier.width(4.dp))
                                            StatusChip("Family", SecondaryColor)
                                        }
                                    }
                                    Text("By ${dish.restaurantName} · ${dish.category}", fontSize = 12.sp, color = GrayColor)
                                    Text(
                                        etb(dish.priceEtb),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PrimaryColor,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                PrimaryButton("Add to Cart", modifier = Modifier.width(96.dp)) {
                                    vm.add("me", dish.id)
                                    lastAdded = dish.name
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddressModal) {
        AddressSelectionModal(
            vm = vm,
            onDismiss = { showAddressModal = false }
        )
    }
}

/** Notification Center with read/unread status, unread count badge, and order navigation. */
@Composable
fun CustomerNotificationCenter(
    vm: AppVm,
    onOpenOrder: (String) -> Unit,
    openDrawer: () -> Unit
) {
    val unreadCount = vm.notifications.count { !it.isRead }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Notification Center", onMenuClick = openDrawer) {
            if (unreadCount > 0) {
                TextButton(onClick = { vm.markAllNotificationsAsRead() }) {
                    Text("Mark All Read", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                }
            }
        }

        if (vm.notifications.isEmpty()) {
            EmptyState("No notifications yet", "Order updates, rider tracking alerts, and new restaurant announcements will appear here.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(vm.notifications) { notif ->
                    SoftCard(
                        modifier = Modifier.clickable {
                            vm.markNotificationAsRead(notif.id)
                            notif.orderId?.let { onOpenOrder(it) }
                        }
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
                                    if (notif.title.contains("Delivered")) Icons.Default.CheckCircle else Icons.Default.Notifications,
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OrdersList(
    vm: AppVm,
    onOpen: (String) -> Unit,
    onReorder: () -> Unit
) {
    if (vm.orders.isEmpty()) {
        EmptyState("No orders yet", "Your placed orders will show up here.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(vm.orders) { o ->
            SoftCard(Modifier.clickable { onOpen(o.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${o.restaurant} · ${o.id}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                        Text("${o.itemCount} items · ${etb(o.totalEtb)}", fontSize = 12.sp, color = GrayColor)
                        Text("Destination: ${o.deliveryAddress.addressText}", fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StatusChip(o.status.label, if (o.status == OrderStatus.InTransit) PrimaryColor else TertiaryColor)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlineButton("Reorder") {
                        vm.reorder(o.id)
                        onReorder()
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileCard(
    vm: AppVm,
    onOpenProfile: () -> Unit,
    onOpenChangePass: () -> Unit,
    onSignOut: () -> Unit
) {
    var showAddressModal by remember { mutableStateOf(false) }

    // Notification preferences: the push state comes from the system, the
    // order-alert toggle is stored and honoured by DillaMessagingService.
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dilla_prefs", android.content.Context.MODE_PRIVATE) }
    val pushEnabled = NotificationHelper.canPostNotifications(context)
    var orderNotify by remember { mutableStateOf(prefs.getBoolean("order_alerts_enabled", true)) }

    Column(
        Modifier
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(vm.me, size = 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(vm.userName, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = InkColor)
                        Spacer(Modifier.width(6.dp))
                        StatusChip("Active", TertiaryColor)
                    }
                    Text("Role: ${vm.role?.label ?: "Customer"}", color = GrayColor, fontSize = 12.sp)
                    Text("Active Address: ${vm.selectedAddress.label}", color = PrimaryColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton("Manage Profile", Modifier.weight(1f)) { onOpenProfile() }
                OutlineButton("Change Password", Modifier.weight(1f)) { onOpenChangePass() }
            }
        }

        // Notification Preferences Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("Notification Preferences", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Push Notifications", fontSize = 12.sp, color = InkColor)
                    StatusChip(if (pushEnabled) "Enabled" else "Disabled", if (pushEnabled) TertiaryColor else PrimaryColor)
                }
                if (!pushEnabled) {
                    TextButton(onClick = { NotificationHelper.openNotificationSettings(context) }) {
                        Text("Enable notifications in system settings", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Order Status Alerts", fontSize = 12.sp, color = InkColor)
                    Switch(
                        orderNotify,
                        {
                            orderNotify = it
                            prefs.edit().putBoolean("order_alerts_enabled", it).apply()
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = PrimaryColor)
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Saved Delivery Addresses", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                    TextButton(onClick = { showAddressModal = true }) {
                        Text("Manage", fontSize = 12.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                vm.savedAddresses.forEach { addr ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (addr.isSelected) Icons.Default.LocationOn else Icons.Default.Place,
                            contentDescription = null,
                            tint = if (addr.isSelected) PrimaryColor else GrayColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(addr.label + " (" + addr.areaZone + ")", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                            Text(addr.addressText, fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (addr.isSelected) {
                            StatusChip("Active", PrimaryColor)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        PrimaryButton("Sign Out", onClick = onSignOut)
    }

    if (showAddressModal) {
        AddressSelectionModal(
            vm = vm,
            onDismiss = { showAddressModal = false }
        )
    }
}

/** Comprehensive User Profile Management Screen for all roles with Android System Gallery Picker. */
@Composable
fun UserProfileScreen(
    vm: AppVm,
    onBack: () -> Unit
) {
    val repository = remember { FirebaseRepository() }
    var fullName by remember { mutableStateOf(vm.userName) }
    var phone by remember { mutableStateOf(repository.currentUserPhone ?: "+251 91 234 5678") }
    var email by remember { mutableStateOf(repository.currentUserEmail ?: "user@dilla.edu.et") }
    var address by remember { mutableStateOf(vm.selectedAddress.addressText) }
    var landmark by remember { mutableStateOf(vm.selectedAddress.landmark) }
    var bio by remember { mutableStateOf("Food lover in Dilla Town & Campus.") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var hasCustomPhoto by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var savedMsg by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    // Native Android System Gallery Picker Launcher
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val uid = repository.currentUserId
            photoUri = uri
            hasCustomPhoto = true

            // Storage rules require an authenticated owner path. Keep the local
            // preview working for the demo flow when no Firebase user exists.
            isUploading = uid != null
            if (uid != null) {
                repository.uploadImage(
                    path = "profile_photos/$uid/${System.currentTimeMillis()}.jpg",
                    imageUri = uri,
                    onProgress = {},
                    onSuccess = {
                        isUploading = false
                    },
                    onError = {
                        isUploading = false
                    }
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("My Profile", onBack = onBack)

        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(PrimaryColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(fullName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fullName, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = InkColor)
                        Text("Role: ${vm.role?.label ?: "Customer"}", fontSize = 12.sp, color = GrayColor)
                        Text(
                            when {
                                isUploading -> "Uploading photo to Firebase..."
                                hasCustomPhoto -> "✓ Custom profile photo active"
                                else -> "Default profile avatar active"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasCustomPhoto) TertiaryColor else PrimaryColor
                        )
                    }
                    OutlineButton("Change Photo") {
                        galleryLauncher.launch("image/*")
                    }
                }
            }

            SoftCard {
                Text("Personal Profile Details", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = fullName, onValueChange = { fullName = it; savedMsg = false }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it; savedMsg = false }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it; savedMsg = false }, label = { Text("Email Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it; savedMsg = false }, label = { Text("Delivery Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = landmark, onValueChange = { landmark = it; savedMsg = false }, label = { Text("Landmark") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = bio, onValueChange = { bio = it; savedMsg = false }, label = { Text("Biography / Notes") }, modifier = Modifier.fillMaxWidth())
            }

            if (savedMsg) {
                Text("✓ Profile information saved successfully!", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TertiaryColor)
            }

            saveError?.let {
                Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            }

            PrimaryButton("Save Profile Changes") {
                if (fullName.isNotBlank()) vm.userName = fullName.trim()
                savedMsg = false
                saveError = null
                vm.updateAddress(vm.selectedAddress.copy(addressText = address, landmark = landmark))

                val uid = repository.currentUserId
                if (uid == null) {
                    savedMsg = true
                } else {
                    repository.updateUserProfile(
                        userId = uid,
                        updates = mapOf(
                            "name" to fullName.trim(),
                            "phone" to phone,
                            "email" to email,
                            "bio" to bio
                        ),
                        onSuccess = { savedMsg = true },
                        onError = { saveError = it.localizedMessage ?: "Could not save your profile." }
                    )
                }
            }
        }
    }
}

/** Customer Personal Financial & Order History Report Screen. */
@Composable
fun CustomerReportScreen(
    vm: AppVm,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var selectedPeriod by remember { mutableStateOf("This Month") }
    val periods = listOf("Today", "This Week", "This Month", "Custom Range")

    val completedOrders = vm.orders.filter { it.status == OrderStatus.Delivered }
    val cancelledOrders = vm.orders.filter { it.status == OrderStatus.Rejected }
    val pendingOrders = vm.orders.filter { it.status == OrderStatus.Pending || it.status == OrderStatus.Preparing || it.status == OrderStatus.Ready || it.status == OrderStatus.InTransit }
    val totalSpending = completedOrders.sumOf { it.totalEtb }

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Order History & Spending Report", onBack = onBack)

        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Period Selector
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Select Reporting Period:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(periods) { p ->
                        Pill(p, selectedPeriod == p) { selectedPeriod = p }
                    }
                }
            }

            // Summary Metrics Cards
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Total Spending", etb(totalSpending), Icons.Default.ShoppingCart, PrimaryColor, Modifier.weight(1f))
                MetricCard("Completed", "${completedOrders.size} orders", Icons.Default.CheckCircle, TertiaryColor, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Active Pending", "${pendingOrders.size} orders", Icons.Default.DateRange, SecondaryColor, Modifier.weight(1f))
                MetricCard("Cancelled", "${cancelledOrders.size} orders", Icons.Default.Clear, GrayColor, Modifier.weight(1f))
            }

            // Payment Breakdown Card
            SoftCard {
                Text("PAYMENT METHOD BREAKDOWN ($selectedPeriod)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                Spacer(Modifier.height(8.dp))
                ReportRow("Cash on Delivery (COD)", etb(totalSpending))
                ReportRow("Digital Wallet / CBE Birr", etb(0))
                ReportRow("Equal Group Splits Paid", etb(if (vm.splitOn) totalSpending / 2 else 0))
            }

            // Export Controls Card
            SoftCard {
                Text("Export Authorized Customer Report", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Text("Download or share verified order history and financial totals.", fontSize = 11.sp, color = GrayColor)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Export CSV (.csv)", Modifier.weight(1f)) {
                        ReportExportService.exportCustomerReportCsv(context, vm, selectedPeriod)
                    }
                    OutlineButton("Export Excel (.xlsx)", Modifier.weight(1f)) {
                        ReportExportService.exportCustomerReportExcel(context, vm, selectedPeriod)
                    }
                }
            }

            // Orders Table List
            Text("Detailed Order Logs", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkColor)
            if (vm.orders.isEmpty()) {
                EmptyState("No orders found for $selectedPeriod", "Your completed orders will appear here.")
            } else {
                vm.orders.forEach { o ->
                    SoftCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("ORDER #${o.id} · ${o.restaurant}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                                Text("Items: ${o.itemCount} · Total: ${etb(o.totalEtb)}", fontSize = 11.sp, color = GrayColor)
                                Text("Payment: ${o.payment}", fontSize = 11.sp, color = PrimaryColor, fontWeight = FontWeight.Bold)
                            }
                            StatusChip(o.status.label, if (o.status == OrderStatus.Delivered) TertiaryColor else PrimaryColor)
                        }
                    }
                }
            }
        }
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

@Composable
fun OrderDetailScreen(vm: AppVm, id: String, onBack: () -> Unit) {
    val o = vm.order(id)
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Live Delivery Tracker", onBack = onBack)
        if (o == null) {
            EmptyState("Order not found", "It may have been removed or not synced yet.")
            return
        }
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Status Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 3.dp
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ORDER #${o.id}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                        StatusChip("Live GPS Tracking", SecondaryColor)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (o.status == OrderStatus.InTransit) "Rider ${o.riderName} is on the way!" else o.status.label,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkColor
                    )
                    Text(
                        when {
                            o.status == OrderStatus.Delivered -> "Delivered - thank you for ordering!"
                            o.riderLastUpdated.isNotBlank() ->
                                "Rider ${o.riderName}: ${o.riderLastUpdated}. Live distance and ETA are on the map below."
                            else -> "Live ETA appears on the map once a rider is on the way."
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            // Delivery Destination & Pickup Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("PICKUP: ${o.pickupLocation}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFFEAEAEA))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text("DESTINATION: ${o.deliveryAddress.label.uppercase()} (${o.deliveryAddress.areaZone})", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
                            Text(o.deliveryAddress.addressText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkColor)
                            if (o.deliveryAddress.landmark.isNotBlank()) {
                                Text("Landmark: ${o.deliveryAddress.landmark}", fontSize = 11.sp, color = GrayColor)
                            }
                            if (o.deliveryAddress.deliveryInstructions.isNotBlank()) {
                                Text("Instructions: ${o.deliveryAddress.deliveryInstructions}", fontSize = 11.sp, color = GrayColor)
                            }
                        }
                    }
                }
            }

            // Interactive TomTom Map Canvas Box
            TomTomMapView(order = o)

            // Delivery Milestones Timeline
            SoftCard {
                Text("Delivery Milestones", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Modifier.padding(bottom = 10.dp).let { InkColor })
                val stages = listOf(
                    OrderStatus.Pending to "Order Placed at ${o.restaurant}",
                    OrderStatus.Preparing to "Prepared & Packed in Thermal Bag",
                    OrderStatus.Ready to "Handed over to Rider ${o.riderName}",
                    OrderStatus.InTransit to "In Transit to ${o.deliveryAddress.label}",
                    OrderStatus.Delivered to "Delivered & PIN Confirmed"
                )
                stages.forEach { (st, label) ->
                    val done = st.ordinal <= o.status.ordinal
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (done) TertiaryColor else Color(0xFFE0E0E0)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (done) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            label,
                            fontWeight = if (st == o.status) FontWeight.Bold else FontWeight.Normal,
                            color = if (st == o.status) PrimaryColor else InkColor,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Handover Delivery PIN Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 3.dp
            ) {
                Column(
                    Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("SECURITY HANDOVER PIN", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
                    Text(o.pin, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryColor, letterSpacing = 4.sp)
                    Text("Give this 4-digit PIN to rider ${o.riderName} when receiving your food.", fontSize = 11.sp, color = GrayColor, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/* ==================================================================
 * Drawer destinations - every hamburger entry opens one of these.
 * ================================================================== */

/** Compact dish row used by restaurant menus, search and favorites. */
@Composable
private fun DishListCard(
    dish: MenuItem,
    onOpen: () -> Unit,
    onAdd: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 3.dp
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceBg),
                contentAlignment = Alignment.Center
            ) { Text(dish.emoji, fontSize = 30.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(dish.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Text("By ${dish.restaurantName} � ${dish.category}", fontSize = 11.sp, color = GrayColor)
                Text(etb(dish.priceEtb), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryColor)
            }
            IconButton(onClick = onAdd) {
                Icon(Icons.Default.AddCircle, contentDescription = "Add ${dish.name} to cart", tint = PrimaryColor)
            }
        }
    }
}

@Composable
fun CustomerRestaurantsSection(
    vm: AppVm,
    onBack: () -> Unit,
    onOpenRestaurant: (Restaurant) -> Unit,
    onOpenDish: (MenuItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var openOnly by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf("Rating") }
    val restaurants = remember(query, openOnly, sortBy) {
        Demo.restaurants
            .filter { r ->
                (!openOnly || r.open) &&
                    (query.isBlank() ||
                        r.name.contains(query, ignoreCase = true) ||
                        r.cuisine.contains(query, ignoreCase = true))
            }
            .let {
                when (sortBy) {
                    "Delivery fee" -> it.sortedBy { r -> r.feeEtb }
                    "Fastest" -> it.sortedBy { r -> r.etaMin }
                    else -> it.sortedByDescending { r -> r.rating }
                }
            }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Restaurants in Dilla", onBack = onBack)
        SearchBarWithFilters(query = query, onQueryChange = { query = it }, placeholder = "Search restaurants or cuisines...")
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Pill("Open now", openOnly) { openOnly = !openOnly }
            listOf("Rating", "Delivery fee", "Fastest").forEach { option ->
                Pill(option, sortBy == option) { sortBy = option }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (restaurants.isEmpty()) {
                item { EmptyState("No restaurants match", "Try another search or clear the filters.") }
            }
            items(restaurants) { r ->
                val isFavorite = r.id in vm.favoriteRestaurants
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenRestaurant(r) },
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 3.dp
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceBg),
                                contentAlignment = Alignment.Center
                            ) { Text(r.emoji, fontSize = 28.sp) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor)
                                Text(r.cuisine, fontSize = 11.sp, color = GrayColor)
                                Text(
                                    "? ${r.rating} � ${r.etaMin} min � ${etb(r.feeEtb)} delivery",
                                    fontSize = 11.sp,
                                    color = GrayColor
                                )
                                Text(r.address, fontSize = 11.sp, color = GrayColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { vm.toggleFavorite(r.id) }) {
                                Icon(
                                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = if (isFavorite) "Remove ${r.name} from favorites" else "Add ${r.name} to favorites",
                                    tint = PrimaryColor
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlineButton("View Menu", Modifier.weight(1f)) { onOpenRestaurant(r) }
                            StatusChip(if (r.open) "Open now" else "Closed", if (r.open) TertiaryColor else GrayColor)
                        }
                    }
                }
            }
            item {
                Text("Featured dishes", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkColor, modifier = Modifier.padding(top = 8.dp))
            }
            items(vm.restaurantMenuList.filter { it.id !in vm.unavailable }) { dish ->
                DishListCard(
                    dish = dish,
                    onOpen = { onOpenDish(dish) },
                    onAdd = { vm.add("me", dish.id) }
                )
            }
        }
    }
}

/** All food + search: one filterable list over the live menu. */
@Composable
fun CustomerFoodListSection(
    vm: AppVm,
    onBack: () -> Unit,
    onOpenDish: (MenuItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val menuItems = vm.restaurantMenuList.toList()
    val unavailableIds = vm.unavailable.toList()
    val dishes = remember(
        query,
        vm.activeCategoryFilter,
        vm.activeDietaryFilter,
        vm.activeSortOption,
        menuItems,
        unavailableIds
    ) {
        filterAndSortDishes(
            items = menuItems,
            unavailableIds = unavailableIds,
            query = query,
            categoryFilter = vm.activeCategoryFilter,
            dietaryFilter = vm.activeDietaryFilter,
            sortOption = vm.activeSortOption
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("All Food & Search", onBack = onBack)
        SearchBarWithFilters(query = query, onQueryChange = { query = it }, placeholder = "Search dishes, categories, restaurants...")
        DietaryChipsBar(
            selectedFilter = vm.activeDietaryFilter,
            onSelectFilter = { vm.activeDietaryFilter = it }
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sort by:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GrayColor)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Lowest Price", "Highest Price", "Newest").forEach { sort ->
                    Pill(sort, vm.activeSortOption == sort) { vm.activeSortOption = sort }
                }
            }
        }
        ActiveFilterSummary(vm)
        if (dishes.isEmpty()) {
            EmptyState("No dishes match your filters", "Try another name, category, diet or price filter.")
            OutlineButton("Clear All Filters", Modifier.padding(horizontal = 16.dp)) { vm.clearCustomerFilters() }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("${dishes.size} dishes available", fontSize = 11.sp, color = GrayColor) }
                items(dishes) { dish ->
                    DishListCard(
                        dish = dish,
                        onOpen = { onOpenDish(dish) },
                        onAdd = { vm.add("me", dish.id) }
                    )
                }
            }
        }
    }
}

/** Dish details with a real quantity stepper bound to the cart. */
@Composable
fun CustomerDishDetailSection(
    vm: AppVm,
    dish: MenuItem,
    onBack: () -> Unit,
    onOpenCart: () -> Unit
) {
    val qty = vm.qtyOf("me", dish.id)
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Food Details", onBack = onBack)
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(SurfaceBg),
                        contentAlignment = Alignment.Center
                    ) { Text(dish.emoji, fontSize = 40.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dish.name, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = InkColor)
                        Text("By ${dish.restaurantName}", fontSize = 12.sp, color = GrayColor)
                        Text(etb(dish.priceEtb), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = PrimaryColor)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(dish.description, fontSize = 12.sp, color = GrayColor)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dish.isFasting) StatusChip("Fasting", TertiaryColor)
                    if (dish.isHalalCertified) StatusChip("Halal Certified", TertiaryColor)
                    if (dish.isFamilySize) StatusChip("Family Size", SecondaryColor)
                    StatusChip("${dish.prepTimeMin} min prep", SecondaryColor)
                    StatusChip(dish.category, PrimaryColor)
                }
            }

            SoftCard {
                Text("Quantity", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { vm.remove("me", dish.id) },
                        enabled = qty > 0
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "Decrease quantity", tint = if (qty > 0) PrimaryColor else GrayColor)
                    }
                    Text(qty.toString(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkColor, modifier = Modifier.padding(horizontal = 12.dp))
                    IconButton(onClick = { vm.add("me", dish.id) }) {
                        Icon(Icons.Default.AddCircle, contentDescription = "Increase quantity", tint = PrimaryColor)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(etb(dish.priceEtb * qty), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = PrimaryColor)
                }
            }

            PrimaryButton("Add to Cart", enabled = qty >= 0) { vm.add("me", dish.id) }
            OutlineButton("View My Cart (${vm.cartCount()} items)", Modifier.fillMaxWidth()) { onOpenCart() }
        }
    }
}

/** Cart page with real quantity controls and checkout hand-off. */
@Composable
fun CustomerCartSection(
    vm: AppVm,
    onBack: () -> Unit,
    onCheckout: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("My Cart", onBack = onBack)
        if (vm.cart.isEmpty()) {
            EmptyState("Your cart is empty", "Add dishes from the Restaurants or All Food page.")
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(vm.cart) { line ->
                    val dish = vm.menu.firstOrNull { it.id == line.itemId }
                        ?: vm.restaurantMenuList.firstOrNull { it.id == line.itemId }
                    if (dish != null) {
                        SoftCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(dish.emoji, fontSize = 26.sp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(dish.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                                    Text("${etb(dish.priceEtb)} x ${line.qty} = ${etb(dish.priceEtb * line.qty)}", fontSize = 11.sp, color = GrayColor)
                                }
                                IconButton(onClick = { vm.remove(line.personId, line.itemId) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.Clear, contentDescription = "Decrease", tint = PrimaryColor)
                                }
                                Text(line.qty.toString(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                                IconButton(onClick = { vm.add(line.personId, line.itemId) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.AddCircle, contentDescription = "Increase", tint = PrimaryColor)
                                }
                            }
                        }
                    }
                }
                item {
                    SoftCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal", fontSize = 12.sp, color = GrayColor)
                            Text(etb(vm.cart.sumOf { vm.price(it.itemId) * it.qty }), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Delivery + service fee", fontSize = 12.sp, color = GrayColor)
                            Text(etb(vm.feesTotal()), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0xFFEAEAEA))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Grand total", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Text(etb(vm.grandTotal()), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = PrimaryColor)
                        }
                    }
                }
            }
            Surface(Modifier.fillMaxWidth(), color = Color.White, shadowElevation = 12.dp) {
                Column(Modifier.padding(16.dp)) {
                    PrimaryButton("Proceed to Checkout (${etb(vm.grandTotal())})", enabled = vm.cart.isNotEmpty()) {
                        onCheckout()
                    }
                }
            }
        }
    }
}

/** Food categories - selecting one applies the home filter. */
@Composable
fun CustomerCategoriesSection(
    vm: AppVm,
    onBack: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Food Categories", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(vm.globalFoodCategories.filter { it.isActive }) { category ->
                val count = vm.restaurantMenuList.count {
                    it.category.equals(category.name, ignoreCase = true) ||
                        it.category.contains(category.name, ignoreCase = true)
                }
                SoftCard(
                    Modifier.clickable {
                        when (category.name) {
                            "Low Prices" -> {
                                vm.activeCategoryFilter = "All Feeds"
                                vm.activeDietaryFilter = "Under 150 ETB"
                            }
                            "Halal Food" -> {
                                vm.activeCategoryFilter = "All Feeds"
                                vm.activeDietaryFilter = "Halal Certified"
                            }
                            else -> {
                                vm.activeCategoryFilter = category.name
                                vm.activeDietaryFilter = "All Cuisines"
                            }
                        }
                        onBack()
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(category.emoji, fontSize = 26.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(category.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                            Text("$count dishes available", fontSize = 11.sp, color = GrayColor)
                        }
                        if (vm.activeCategoryFilter == category.name) StatusChip("Selected", PrimaryColor)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = GrayColor)
                    }
                }
            }
        }
    }
}

/** Favorites persisted on the signed-in user's Firestore profile. */
@Composable
fun CustomerFavoritesSection(
    vm: AppVm,
    onBack: () -> Unit,
    onBrowse: () -> Unit,
    onOpenDish: (MenuItem) -> Unit
) {
    val favoriteRestaurants = Demo.restaurants.filter { it.id in vm.favoriteRestaurants }
    val favoriteDishes = vm.restaurantMenuList.filter {
        it.restaurantId in vm.favoriteRestaurants || it.id in vm.favoriteRestaurants
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Favorites", onBack = onBack)
        if (favoriteRestaurants.isEmpty() && favoriteDishes.isEmpty()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EmptyState("No favorites yet", "Tap the heart on a restaurant to keep it here.")
                OutlineButton("Browse Restaurants", Modifier.fillMaxWidth()) { onBrowse() }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (favoriteRestaurants.isNotEmpty()) {
                    item { Text("Favorite restaurants", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor) }
                    items(favoriteRestaurants) { r ->
                        SoftCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(r.emoji, fontSize = 24.sp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = InkColor)
                                    Text("${r.cuisine} � ? ${r.rating}", fontSize = 11.sp, color = GrayColor)
                                }
                                IconButton(onClick = { vm.toggleFavorite(r.id) }) {
                                    Icon(Icons.Default.Favorite, contentDescription = "Remove from favorites", tint = PrimaryColor)
                                }
                            }
                        }
                    }
                }
                if (favoriteDishes.isNotEmpty()) {
                    item { Text("Favorite dishes", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor) }
                    items(favoriteDishes) { dish ->
                        DishListCard(dish = dish, onOpen = { onOpenDish(dish) }, onAdd = { vm.add("me", dish.id) })
                    }
                }
            }
        }
    }
}

/** Settings: real notification state, addresses, account actions. */
@Composable
fun CustomerSettingsSection(
    vm: AppVm,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenChangePass: () -> Unit,
    onOpenHelp: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var showAddressModal by remember { mutableStateOf(false) }
    val notificationsEnabled = NotificationHelper.canPostNotifications(context)

    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Settings", onBack = onBack)
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Text("Notifications", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (notificationsEnabled) "Order and account notifications are enabled."
                    else "Notifications are disabled. Enable them to receive order updates.",
                    fontSize = 11.sp,
                    color = GrayColor
                )
                Spacer(Modifier.height(8.dp))
                OutlineButton("Open Notification Settings", Modifier.fillMaxWidth()) {
                    NotificationHelper.openNotificationSettings(context)
                }
            }

            SoftCard {
                Text("Delivery Addresses", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(4.dp))
                Text("Active: ${vm.selectedAddress.label} - ${vm.selectedAddress.addressText}", fontSize = 11.sp, color = GrayColor)
                Spacer(Modifier.height(8.dp))
                OutlineButton("Manage Addresses", Modifier.fillMaxWidth()) { showAddressModal = true }
            }

            SoftCard {
                Text("Account", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton("Edit Profile", Modifier.weight(1f)) { onOpenProfile() }
                    OutlineButton("Change Password", Modifier.weight(1f)) { onOpenChangePass() }
                }
            }

            SoftCard(Modifier.clickable { onOpenHelp() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = PrimaryColor)
                    Spacer(Modifier.width(8.dp))
                    Text("Help & Support", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = GrayColor)
                }
            }

            PrimaryButton("Sign Out", onClick = onSignOut)
        }
    }

    if (showAddressModal) {
        AddressSelectionModal(vm = vm, onDismiss = { showAddressModal = false })
    }
}

/** Help & support page with real contact details. */
@Composable
fun CustomerHelpSection(onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        ScreenHeader("Help & Support", onBack = onBack)
        Column(
            Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SoftCard {
                Text("Contact Dilla Food", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(6.dp))
                HelpRow(Icons.Default.Person, "Support phone", "+251 91 111 2233")
                HelpRow(Icons.Default.Email, "Email", "support@dillafood.com")
                HelpRow(Icons.Default.LocationOn, "Office", "Piazza Center, Dilla Town, Ethiopia")
                HelpRow(Icons.Default.DateRange, "Hours", "08:00 AM - 10:00 PM, every day")
            }
            SoftCard {
                Text("Common questions", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkColor)
                Spacer(Modifier.height(6.dp))
                HelpFaq("How do I track my order?", "Open My Orders, choose the active order and see the live rider map.")
                HelpFaq("How do I pay?", "Cash on delivery or split payment between group participants at checkout.")
                HelpFaq("How do I change my delivery address?", "Settings -> Manage Addresses, or tap the address banner on the Home page.")
                HelpFaq("How do I get a refund?", "Call the support phone above with your order number.")
            }
        }
    }
}

@Composable
private fun HelpRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = PrimaryColor, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("$label: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = InkColor)
        Text(value, fontSize = 12.sp, color = GrayColor)
    }
}

@Composable
private fun HelpFaq(question: String, answer: String) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Text(question, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = InkColor)
        Text(answer, fontSize = 11.sp, color = GrayColor)
    }
}

/** Removable chips for every active filter plus a Clear All action. */
@Composable
private fun ActiveFilterSummary(vm: AppVm) {
    val hasCategory = vm.activeCategoryFilter != "All Feeds"
    val hasDiet = vm.activeDietaryFilter != "All Cuisines"
    val hasSort = vm.activeSortOption != "Lowest Price"
    if (!hasCategory && !hasDiet && !hasSort) return

    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasCategory) {
            RemovableFilterChip("Category: ${vm.activeCategoryFilter}") { vm.activeCategoryFilter = "All Feeds" }
        }
        if (hasDiet) {
            RemovableFilterChip("Diet: ${vm.activeDietaryFilter}") { vm.activeDietaryFilter = "All Cuisines" }
        }
        if (hasSort) {
            RemovableFilterChip("Sort: ${vm.activeSortOption}") { vm.activeSortOption = "Lowest Price" }
        }
        TextButton(onClick = { vm.clearCustomerFilters() }) {
            Text("Clear All", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
        }
    }
}

@Composable
private fun RemovableFilterChip(label: String, onRemove: () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = PrimaryColor.copy(alpha = 0.12f)) {
        Row(
            Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PrimaryColor)
            IconButton(onClick = onRemove, modifier = Modifier.size(20.dp)) {
                Icon(
                    Icons.Default.Clear,
                    contentDescription = "Remove $label filter",
                    tint = PrimaryColor,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
