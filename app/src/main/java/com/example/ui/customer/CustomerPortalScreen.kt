package com.example.ui.customer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.UiState
import com.example.data.remote.TrackingFormatters
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.QuantityValidationResult
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.FarmerOrderGroup
import com.example.domain.model.FarmerProfile
import com.example.domain.model.GeoPointCoord
import com.example.domain.model.NotificationItem
import com.example.domain.model.OrderRecord
import com.example.ui.payment.VayalxPaymentGatewayDialog
import com.example.domain.model.OrderStatus
import com.example.domain.model.Product
import com.example.domain.model.ProductCategory
import com.example.domain.model.ReviewRecord
import com.example.domain.model.UserAccount
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyBottomNavBar
import com.example.ui.components.SwiggyCategoryBubbleItem
import com.example.ui.components.SwiggyCategoryBubbleStrip
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.SwiggyDirectionalTabHost
import com.example.ui.components.SwiggyEditorialHeroBanner
import com.example.ui.components.SwiggyEntranceReveal
import com.example.ui.components.SwiggyFloatingCartBar
import com.example.ui.components.SwiggyNavDestination
import com.example.ui.components.SwiggyOrderProgressRail
import com.example.ui.components.SwiggyPortalHeader
import com.example.ui.components.SwiggySearchBarPill
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.VayalxAsyncPhoto
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxDivider
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.VayalxThemeSelectorCard
import com.example.ui.components.ZeptoCustomerProductCard
import com.example.ui.components.formatInr
import com.example.ui.components.swiggyPressScale
import com.example.ui.farmer.ComplaintSubmissionDialog
import com.example.ui.farmer.NotificationsDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.LocalVayalxColors
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.tracking.ConfirmLocationPinDialog
import com.example.ui.tracking.LiveDeliveryTrackingDialog

private enum class CustomerTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    MARKET("Market", Icons.Filled.Storefront, Icons.Outlined.Storefront),
    CART("Cart", Icons.Filled.ShoppingCart, Icons.Outlined.ShoppingCart),
    ORDERS("Orders", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    PROFILE("Profile", Icons.Filled.Person, Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerPortalScreen(
    account: UserAccount,
    viewModel: CustomerViewModel,
    notifications: List<NotificationItem>,
    onMarkNotificationRead: (String) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val cartError by viewModel.cartError.collectAsStateWithLifecycle()
    val lastOrderConfirmation by viewModel.lastOrderConfirmation.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var inspectedProduct by remember { mutableStateOf<Product?>(null) }
    var showNotifications by remember { mutableStateOf(false) }
    var trackedDelivery by remember { mutableStateOf<DeliveryAssignment?>(null) }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message!!)
            viewModel.clearMessage()
        }
    }

    val unreadCount = remember(notifications) { notifications.count { !it.read } }
    val pricingConfig by viewModel.platformPricingConfig.collectAsStateWithLifecycle()
    val cartBadgeCount = remember(cartItems) { cartItems.sumOf { it.quantityKg } }
    val floatingCartTotal = remember(cartItems, pricingConfig) {
        if (cartItems.isEmpty()) 0.0
        else runCatching {
            DeliveryPricingEngine.calculateCheckoutSnapshot(cartItems, pricingConfig.clampedFeePercent).grandTotal
        }.getOrElse { cartItems.sumOf { it.pricePerKg * it.quantityKg } }
    }
    val tabs = CustomerTab.entries
    val navDestinations = remember(cartBadgeCount) {
        tabs.map { tab ->
            SwiggyNavDestination(
                label = tab.label,
                selectedIcon = tab.selectedIcon,
                unselectedIcon = tab.unselectedIcon,
                testTag = "customer_tab_${tab.name.lowercase()}",
                badgeCount = if (tab == CustomerTab.CART) cartBadgeCount else 0,
                badgeTestTag = if (tab == CustomerTab.CART) "customer_cart_badge" else null
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                SwiggyPortalHeader(
                    title = account.district.ifBlank { "Tamil Nadu" },
                    subtitle = account.fullName.ifBlank { strings.customer },
                    language = language,
                    onLanguageChange = onLanguageChange,
                    showLocationIcon = true,
                    unreadNotifications = unreadCount,
                    onNotificationsClick = { showNotifications = true },
                    notificationsTestTag = "customer_notifications_button"
                )
            },
            bottomBar = {
                if (!useRail) {
                    SwiggyBottomNavBar(
                        destinations = navDestinations,
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { idx, tab ->
                            val selected = selectedTab == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    if (tab == CustomerTab.CART && cartBadgeCount > 0) {
                                        BadgedBox(badge = { Badge(modifier = Modifier.testTag("customer_cart_badge")) { Text("$cartBadgeCount") } }) {
                                            Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("customer_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    SwiggyDirectionalTabHost(
                        targetState = tabs[selectedTab],
                        indexOf = { it.ordinal },
                        modifier = Modifier.fillMaxSize()
                    ) { activeTab ->
                        when (activeTab) {
                            CustomerTab.MARKET -> {
                                val productsState by viewModel.productsState.collectAsStateWithLifecycle()
                                val farmers by viewModel.farmersState.collectAsStateWithLifecycle()
                                val cartQtyMap = remember(cartItems) {
                                    cartItems.associate { it.productId.ifBlank { it.id } to it.quantityKg }
                                }
                                CustomerMarketplaceTab(
                                    customerDistrict = account.district,
                                    productsState = productsState,
                                    farmers = farmers,
                                    cartQtyMap = cartQtyMap,
                                    hasFloatingCartBar = cartBadgeCount > 0,
                                    onInspectProduct = { inspectedProduct = it },
                                    onIncrementProduct = { prod -> viewModel.incrementProduct(prod) },
                                    onDecrementProduct = { prod -> viewModel.decrementProduct(prod) }
                                )
                            }

                            CustomerTab.CART -> {
                                val snapshot by viewModel.checkoutSnapshot.collectAsStateWithLifecycle()
                                val savedAddress by viewModel.savedAddress.collectAsStateWithLifecycle()
                                val busy by viewModel.busy.collectAsStateWithLifecycle()
                                CustomerCartCheckoutTab(
                                    account = account,
                                    viewModel = viewModel,
                                    cartItems = cartItems,
                                    cartError = cartError,
                                    snapshot = snapshot,
                                    lastOrderConfirmation = lastOrderConfirmation,
                                    savedAddressText = savedAddress?.primaryValue ?: "",
                                    busy = busy,
                                    onBrowseMarket = {
                                        viewModel.dismissOrderConfirmation()
                                        selectedTab = CustomerTab.MARKET.ordinal
                                    },
                                    onTrackOrders = {
                                        viewModel.dismissOrderConfirmation()
                                        selectedTab = CustomerTab.ORDERS.ordinal
                                    }
                                )
                            }

                            CustomerTab.ORDERS -> {
                                val ordersState by viewModel.ordersState.collectAsStateWithLifecycle()
                                val orderGroups by viewModel.orderGroups.collectAsStateWithLifecycle()
                                val deliveries by viewModel.deliveries.collectAsStateWithLifecycle()
                                CustomerOrdersTab(
                                    ordersState = ordersState,
                                    orderGroups = orderGroups,
                                    deliveries = deliveries,
                                    onOpenLiveTracking = { assignment -> trackedDelivery = assignment },
                                    onConfirmReceipt = { order -> viewModel.confirmReceipt(order) },
                                    onReportProductIssue = { order, details -> viewModel.reportProductIssue(order, details) },
                                    onCancelOrder = { order, reason -> viewModel.cancelOrder(order, reason) },
                                    onRequestRefund = { order, reason -> viewModel.requestRefund(order, reason) }
                                )
                            }

                            CustomerTab.PROFILE -> {
                                val savedAddress by viewModel.savedAddress.collectAsStateWithLifecycle()
                                CustomerProfileTab(
                                    account = account,
                                    savedAddress = savedAddress?.primaryValue ?: "",
                                    savedLandmark = savedAddress?.secondaryValue ?: "",
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    deleteMyDataBusy = deleteMyDataBusy,
                                    onDeleteMyData = onDeleteMyData,
                                    onSave = { name, phone, dist, addr, lm ->
                                        viewModel.saveCustomerProfile(name, phone, dist, addr, lm)
                                    },
                                    onSubmitComplaint = { s, d -> viewModel.submitComplaint(s, d) },
                                    onSignOut = onSignOut
                                )
                            }
                        }
                    }

                    // Swiggy-style spring-animated Floating View Cart Pill Bar
                    SwiggyFloatingCartBar(
                        visible = tabs[selectedTab] == CustomerTab.MARKET && cartBadgeCount > 0,
                        itemCount = cartItems.size,
                        totalKg = cartBadgeCount,
                        grandTotalInr = floatingCartTotal,
                        onViewCart = { selectedTab = CustomerTab.CART.ordinal },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    inspectedProduct?.let { product ->
        val reviews by viewModel.reviews.collectAsStateWithLifecycle()
        val prodReviews = remember(reviews, product.id) { reviews.filter { it.productId == product.id } }
        val existingQty = cartItems.firstOrNull { it.productId == product.id || it.id == product.id }?.quantityKg ?: 1
        ProductDetailDialog(
            product = product,
            initialQtyKg = existingQty,
            reviews = prodReviews,
            onDismiss = { inspectedProduct = null },
            onAddToCart = { kg ->
                viewModel.addOrUpdateCart(product, kg, showSuccessToast = true)
                inspectedProduct = null
            },
            onSubmitReview = { rating, comment ->
                viewModel.submitReview(product, account, rating, comment)
            }
        )
    }

    if (showNotifications) {
        NotificationsDialog(
            notifications = notifications,
            onMarkRead = onMarkNotificationRead,
            onDismiss = { showNotifications = false }
        )
    }

    trackedDelivery?.let { selected ->
        val deliveries by viewModel.deliveries.collectAsStateWithLifecycle()
        val latest = deliveries.firstOrNull { it.id == selected.id } ?: selected
        LiveDeliveryTrackingDialog(
            assignment = latest,
            isDeliveryPartnerControls = false,
            onDismiss = { trackedDelivery = null }
        )
    }
}

@Composable
private fun CustomerMarketplaceTab(
    customerDistrict: String,
    productsState: UiState<List<Product>>,
    farmers: List<FarmerProfile>,
    cartQtyMap: Map<String, Int>,
    hasFloatingCartBar: Boolean,
    onInspectProduct: (Product) -> Unit,
    onIncrementProduct: (Product) -> Unit,
    onDecrementProduct: (Product) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedCategoryKey by remember { mutableStateOf("ALL") }

    val categoryBubbles = remember {
        buildList {
            add(SwiggyCategoryBubbleItem("ALL", "All", Icons.Outlined.GridView))
            add(SwiggyCategoryBubbleItem("NEARBY", "Nearby", Icons.Outlined.LocationOn))
            ProductCategory.entries.forEach { cat ->
                val icon = when (cat) {
                    ProductCategory.VEGETABLES -> Icons.Outlined.Eco
                    ProductCategory.FRUITS -> Icons.Outlined.Park
                    ProductCategory.GRAINS -> Icons.Outlined.Grain
                    ProductCategory.PULSES -> Icons.Outlined.Spa
                    ProductCategory.SPICES -> Icons.Outlined.LocalFireDepartment
                    ProductCategory.GREENS -> Icons.Outlined.Grass
                    ProductCategory.OTHER -> Icons.Outlined.Inventory2
                }
                add(SwiggyCategoryBubbleItem(cat.name, cat.displayNameEn, icon))
            }
        }
    }

    val allProducts = (productsState as? UiState.Success)?.data
    val filteredProducts = remember(allProducts, search, selectedCategoryKey, customerDistrict) {
        if (allProducts == null) emptyList()
        else {
            val q = search.trim().lowercase()
            allProducts.filter { p ->
                val matchesQuery = q.isEmpty() ||
                    p.name.lowercase().contains(q) ||
                    p.farmerName.lowercase().contains(q) ||
                    p.district.lowercase().contains(q)
                val matchesBubble = when (selectedCategoryKey) {
                    "ALL" -> true
                    "NEARBY" -> p.district.equals(customerDistrict, ignoreCase = true)
                    else -> p.parsedCategory.name == selectedCategoryKey
                }
                matchesQuery && matchesBubble && p.availableKg > 0
            }
        }
    }
    val productRows = remember(filteredProducts) { filteredProducts.chunked(2) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 14.dp,
            bottom = if (hasFloatingCartBar) 96.dp else 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Swiggy Instamart Search Pill
        item {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                SwiggySearchBarPill(
                    query = search,
                    onQueryChange = { search = it },
                    placeholder = "Search tomatoes, Ponni rice, or district...",
                    modifier = Modifier.testTag("marketplace_search_input")
                )
            }
        }

        // Swiggy Editorial Monochrome Hero Banner
        item {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                SwiggyEditorialHeroBanner(
                    badge = "DIRECT FROM FARMS",
                    headline = "Fresh Tamil Nadu Harvest",
                    subtitle = "100% farmer price · Whole-kg fair delivery",
                    ctaLabel = if (selectedCategoryKey == "NEARBY") "Showing Nearby" else "Explore Nearby",
                    onCtaClick = {
                        selectedCategoryKey = if (selectedCategoryKey == "NEARBY") "ALL" else "NEARBY"
                    }
                )
            }
        }

        // Swiggy Instamart Category Bubble Carousel
        item {
            SwiggyCategoryBubbleStrip(
                items = categoryBubbles,
                selectedKey = selectedCategoryKey,
                onSelect = { selectedCategoryKey = it }
            )
        }

        // Section Title + Count Pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (selectedCategoryKey) {
                        "ALL" -> "Fresh From Farms"
                        "NEARBY" -> "Near ${customerDistrict.ifBlank { "You" }}"
                        else -> ProductCategory.entries.firstOrNull { it.name == selectedCategoryKey }?.displayNameEn ?: "Produce"
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (productsState is UiState.Success) {
                    VayalxStatusBadge("${filteredProducts.size} items", BadgeTone.NEUTRAL)
                }
            }
        }

        when (productsState) {
            UiState.Loading -> item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    VayalxLoadingState("Loading fresh farm produce...")
                }
            }
            is UiState.Error -> item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    VayalxErrorState(productsState.message)
                }
            }
            is UiState.Success -> {
                if (filteredProducts.isEmpty()) {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            VayalxEmptyState(
                                title = "No Produce Available",
                                description = "Clear filters or check back when farmers add fresh stock.",
                                actionLabel = if (selectedCategoryKey != "ALL" || search.isNotBlank()) "Reset Filters" else null,
                                onAction = if (selectedCategoryKey != "ALL" || search.isNotBlank()) {
                                    { selectedCategoryKey = "ALL"; search = "" }
                                } else null
                            )
                        }
                    }
                } else {
                    items(
                        items = productRows,
                        key = { row -> row.joinToString("_") { it.id } }
                    ) { rowPair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val leftProduct = rowPair[0]
                            ZeptoCustomerProductCard(
                                product = leftProduct,
                                cartQtyKg = cartQtyMap[leftProduct.id] ?: 0,
                                onCardClick = { onInspectProduct(leftProduct) },
                                onIncrementKg = { onIncrementProduct(leftProduct) },
                                onDecrementKg = { onDecrementProduct(leftProduct) },
                                modifier = Modifier.weight(1f)
                            )
                            if (rowPair.size == 2) {
                                val rightProduct = rowPair[1]
                                ZeptoCustomerProductCard(
                                    product = rightProduct,
                                    cartQtyKg = cartQtyMap[rightProduct.id] ?: 0,
                                    onCardClick = { onInspectProduct(rightProduct) },
                                    onIncrementKg = { onIncrementProduct(rightProduct) },
                                    onDecrementKg = { onDecrementProduct(rightProduct) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                // Single product stays neatly on the left side
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductDetailDialog(
    product: Product,
    initialQtyKg: Int,
    reviews: List<ReviewRecord>,
    onDismiss: () -> Unit,
    onAddToCart: (Int) -> Unit,
    onSubmitReview: (Int, String) -> Unit
) {
    var kgInput by remember(product.id, initialQtyKg) { mutableStateOf(initialQtyKg.coerceAtLeast(1).toString()) }
    var kgError by remember { mutableStateOf<String?>(null) }
    var reviewRating by remember { mutableIntStateOf(5) }
    var reviewComment by remember { mutableStateOf("") }
    var reviewError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(product.name, style = MaterialTheme.typography.titleLarge)
                Text("${product.farmerName} · ${product.district}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!product.imageData.isNullOrBlank()) {
                    VayalxAsyncPhoto(
                        base64 = product.imageData,
                        contentDescription = product.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VayalxStatusBadge("${formatInr(product.pricePerKg)} / kg", BadgeTone.VERIFIED)
                    VayalxStatusBadge("Available: ${product.availableKg} kg", BadgeTone.NEUTRAL)
                }
                if (product.description.isNotBlank()) {
                    Text(product.description, style = MaterialTheme.typography.bodyMedium)
                }
                Text("Whole-kilogram quantities only (minimum 1 kg).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = {
                        val cur = kgInput.toIntOrNull() ?: 1
                        if (cur > 1) kgInput = (cur - 1).toString()
                        kgError = null
                    }) { Icon(Icons.Outlined.Remove, contentDescription = "Decrease kg") }

                    VayalxTextField(
                        value = kgInput,
                        onValueChange = { kgInput = it; kgError = null },
                        label = "Quantity (whole kg)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = kgError != null,
                        supportingText = kgError,
                        modifier = Modifier.weight(1f).testTag("whole_kg_input")
                    )

                    IconButton(onClick = {
                        val cur = kgInput.toIntOrNull() ?: 1
                        if (cur < product.availableKg) kgInput = (cur + 1).toString()
                        kgError = null
                    }) { Icon(Icons.Outlined.Add, contentDescription = "Increase kg") }
                }

                VayalxDivider()
                Text("Reviews (${reviews.size})", style = MaterialTheme.typography.titleSmall)
                reviews.take(3).forEach { r ->
                    Text("★${r.rating} · ${r.customerName}: ${r.comment}", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..5).forEach { star ->
                        IconButton(onClick = { reviewRating = star }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = if (star <= reviewRating) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = "$star star",
                                tint = if (star <= reviewRating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
                VayalxTextField(
                    value = reviewComment,
                    onValueChange = { reviewComment = it; reviewError = null },
                    label = "Write a product review",
                    isError = reviewError != null,
                    supportingText = reviewError
                )
                VayalxSecondaryButton(
                    text = "Post Review",
                    onClick = {
                        if (reviewComment.trim().length < 2) {
                            reviewError = "Enter at least 2 characters to post a review."
                        } else {
                            reviewError = null
                            onSubmitReview(reviewRating, reviewComment)
                            reviewComment = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (val result = DeliveryPricingEngine.validateWholeKgInput(kgInput)) {
                        is QuantityValidationResult.Invalid -> kgError = result.reason
                        is QuantityValidationResult.Valid -> {
                            if (result.kg > product.availableKg) {
                                kgError = "Only ${product.availableKg} kg in stock."
                            } else {
                                onAddToCart(result.kg)
                            }
                        }
                    }
                },
                modifier = Modifier.testTag("dialog_add_to_cart_button")
            ) { Text("Add to Cart") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
internal fun CustomerCartCheckoutTab(
    account: UserAccount,
    viewModel: CustomerViewModel,
    cartItems: List<com.example.domain.model.CartItem>,
    cartError: String?,
    snapshot: com.example.domain.engine.CheckoutPricingSnapshot?,
    lastOrderConfirmation: OrderConfirmationSummary?,
    savedAddressText: String,
    busy: Boolean,
    onBrowseMarket: () -> Unit,
    onTrackOrders: () -> Unit
) {
    var deliveryAddress by remember(savedAddressText) { mutableStateOf(savedAddressText) }
    var addressError by remember { mutableStateOf<String?>(null) }
    var confirmedDropCoord by remember { mutableStateOf<GeoPointCoord?>(null) }
    var showDropPinDialog by remember { mutableStateOf(false) }
    var showPaymentGatewayDialog by remember { mutableStateOf(false) }

    val pricingConfig by viewModel.platformPricingConfig.collectAsStateWithLifecycle()

    // Synchronous fallback prevents any blank/empty flash while switching tabs
    val effectiveSnapshot = snapshot ?: remember(cartItems, pricingConfig) {
        if (cartItems.isEmpty()) null
        else runCatching {
            DeliveryPricingEngine.calculateCheckoutSnapshot(cartItems, pricingConfig.clampedFeePercent)
        }.getOrNull()
    }

    if (cartItems.isEmpty()) {
        if (lastOrderConfirmation != null) {
            OrderConfirmationCartView(
                summary = lastOrderConfirmation,
                onTrackOrders = onTrackOrders,
                onContinueShopping = onBrowseMarket
            )
            return
        }
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!cartError.isNullOrBlank()) {
                    VayalxErrorState(cartError)
                }
                VayalxEmptyState(
                    title = "Your Cart Is Empty",
                    description = "Add whole-kilogram produce from one or more Tamil Nadu farmers. Delivery pricing is calculated independently per farmer.",
                    actionLabel = "Browse Produce",
                    onAction = onBrowseMarket
                )
            }
        }
        return
    }

    if (effectiveSnapshot == null) {
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            VayalxErrorState("Unable to calculate cart totals. Please remove invalid items and try again.")
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!cartError.isNullOrBlank()) {
            item {
                VayalxErrorState(cartError)
            }
        }

        item {
            VayalxCard(containerColor = LocalVayalxColors.current.infoBg) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = LocalVayalxColors.current.infoFg)
                    Text(
                        text = "Prepaid UPI Only · Delivery partners do not collect customer payments. VAYALX Platform Fee (${effectiveSnapshot.platformFeePercent}%) is never deducted from the Farmer or Delivery Partner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalVayalxColors.current.infoFg
                    )
                }
            }
        }

        // Per-Farmer Cart Groups with direct -1 / +1 kg controls
        items(effectiveSnapshot.farmerGroups, key = { it.farmerId }) { group ->
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(group.farmerName, style = MaterialTheme.typography.titleMedium)
                        Text(group.district, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    VayalxStatusBadge("${group.totalKg} kg @ ${formatInr(group.appliedRatePerKg)}/kg", BadgeTone.INFO)
                }
                Spacer(Modifier.height(10.dp))
                group.items.forEachIndexed { idx, item ->
                    val itemKey = item.productId.ifBlank { item.id }
                    if (idx > 0) VayalxDivider(Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.productName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${formatInr(item.pricePerKg)}/kg · Total ${formatInr(item.pricePerKg * item.quantityKg)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("cart_dec_$itemKey")
                                        .clickable { viewModel.adjustCartItemQuantity(item, -1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Remove,
                                        contentDescription = "Decrease ${item.productName}",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = "${item.quantityKg}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("cart_inc_$itemKey")
                                        .clickable { viewModel.adjustCartItemQuantity(item, +1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Increase ${item.productName}",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { viewModel.removeFromCart(itemKey) },
                            modifier = Modifier.testTag("cart_remove_$itemKey")
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove ${item.productName}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                VayalxKeyValueRow("Farmer Product Subtotal (100% to Farmer)", formatInr(group.productSubtotal))
                VayalxKeyValueRow("Group Delivery Allocation (${group.totalKg} kg)", formatInr(group.deliveryAllocation))
            }
        }

        // Swiggy Bill Details & Admin Escrow Order Placement
        item {
            VayalxCard {
                Text("Bill Details & Delivery Address", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(10.dp))
                VayalxTextField(
                    value = deliveryAddress,
                    onValueChange = { deliveryAddress = it; addressError = null },
                    label = "Full Delivery Address",
                    placeholder = "Door No, Street, Area, Pin Code",
                    singleLine = false,
                    maxLines = 3,
                    isError = addressError != null,
                    supportingText = addressError,
                    modifier = Modifier.testTag("checkout_address_input")
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Confirmed Delivery Pin (OSM)", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = confirmedDropCoord?.let { TrackingFormatters.formatCoordinates(it) }
                                ?: "Tap below to confirm exact drop location via GPS or Map",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    VayalxStatusBadge(
                        text = if (confirmedDropCoord != null) "PINNED" else "OPTIONAL",
                        tone = if (confirmedDropCoord != null) BadgeTone.VERIFIED else BadgeTone.NEUTRAL
                    )
                }
                Spacer(Modifier.height(8.dp))
                VayalxSecondaryButton(
                    text = if (confirmedDropCoord != null) "Update Delivery Pin (GPS / Map)" else "Confirm Delivery Pin (GPS / Map)",
                    icon = Icons.Outlined.LocationOn,
                    onClick = { showDropPinDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("checkout_confirm_pin_button")
                )
                Spacer(Modifier.height(14.dp))
                VayalxKeyValueRow("Product Subtotal (100% to Farmers)", formatInr(effectiveSnapshot.totalProductSubtotal))
                VayalxKeyValueRow("Delivery Charge (100% to Partners)", formatInr(effectiveSnapshot.totalDeliveryAllocation))
                VayalxKeyValueRow("VAYALX Platform Fee (${effectiveSnapshot.platformFeePercent}%)", formatInr(effectiveSnapshot.platformFeeAmount))
                SwiggyDashedDivider(Modifier.padding(vertical = 8.dp))
                VayalxKeyValueRow("Consolidated Total (UPI Only)", formatInr(effectiveSnapshot.grandTotal), emphasized = true)
                Spacer(Modifier.height(16.dp))

                VayalxPrimaryButton(
                    text = "Pay via UPI · ${formatInr(effectiveSnapshot.grandTotal)}",
                    loading = busy,
                    onClick = {
                        if (deliveryAddress.trim().length < 5) {
                            addressError = "Please enter a complete delivery address (at least 5 characters)."
                        } else {
                            addressError = null
                            showPaymentGatewayDialog = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("place_order_button")
                )
            }
        }
    }

    if (showPaymentGatewayDialog) {
        VayalxPaymentGatewayDialog(
            account = account,
            farmerSubtotal = effectiveSnapshot.totalProductSubtotal,
            deliveryAllocation = effectiveSnapshot.totalDeliveryAllocation,
            platformFeePercent = effectiveSnapshot.platformFeePercent,
            platformFeeAmount = effectiveSnapshot.platformFeeAmount,
            grandTotal = effectiveSnapshot.grandTotal,
            paymentConfig = viewModel.paymentConfig,
            busy = busy,
            onDismiss = { showPaymentGatewayDialog = false },
            onConfirmPayment = { paymentDetails ->
                showPaymentGatewayDialog = false
                viewModel.checkout(
                    account = account,
                    deliveryAddress = deliveryAddress,
                    district = account.district.ifBlank { "Tamil Nadu" },
                    confirmedDeliveryCoord = confirmedDropCoord,
                    paymentDetails = paymentDetails
                )
            }
        )
    }

    if (showDropPinDialog) {
        ConfirmLocationPinDialog(
            title = "Confirm Delivery Location",
            subtitle = "Use your device GPS or tap your exact doorstep on OpenStreetMap",
            districtHint = account.district,
            initialCoord = confirmedDropCoord,
            onDismiss = { showDropPinDialog = false },
            onConfirm = { coord ->
                confirmedDropCoord = coord
                showDropPinDialog = false
            }
        )
    }
}

@Composable
internal fun OrderConfirmationCartView(
    summary: OrderConfirmationSummary,
    onTrackOrders: () -> Unit,
    onContinueShopping: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("order_confirmation_card"),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SwiggyEntranceReveal {
                VayalxCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Order Confirmed",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Order Confirmed", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold))
                            Text(
                                "Order #${summary.orderId.take(8)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        VayalxStatusBadge(
                            text = summary.paymentStatus.labelEn,
                            tone = if (summary.paymentStatus == com.example.domain.model.PaymentStatus.CAPTURED) BadgeTone.VERIFIED else BadgeTone.INFO
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (summary.paymentStatus == com.example.domain.model.PaymentStatus.CAPTURED) {
                            "Your UPI payment is confirmed by the gateway. Settlements are released to the Farmer and Delivery Partner only after delivery confirmation and Administrator approval."
                        } else {
                            "UPI order created and awaiting verified payment gateway confirmation. Do not hand cash to the delivery partner."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(14.dp))
                    SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                    Spacer(Modifier.height(6.dp))
                    VayalxKeyValueRow("Produce Quantity", "${summary.itemCount} items · ${summary.totalKg} kg")
                    VayalxKeyValueRow("Product Subtotal (100% Farmer)", formatInr(summary.farmerSubtotal))
                    VayalxKeyValueRow("Delivery Charge (100% Partner)", formatInr(summary.deliveryAllocation))
                    VayalxKeyValueRow("VAYALX Platform Fee (${summary.platformFeePercent}%)", formatInr(summary.platformFeeAmount))
                    SwiggyDashedDivider(Modifier.padding(vertical = 6.dp))
                    VayalxKeyValueRow("Consolidated Total Paid (UPI)", formatInr(summary.grandTotal), emphasized = true)
                    if (!summary.paymentMethodSummary.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        VayalxKeyValueRow("Payment Method", summary.paymentMethodSummary, monoValue = false)
                    }
                    Spacer(Modifier.height(8.dp))
                    VayalxKeyValueRow("Delivery Address", summary.deliveryAddress, monoValue = false)

                    Spacer(Modifier.height(18.dp))
                    VayalxPrimaryButton(
                        text = "Track Order",
                        onClick = onTrackOrders,
                        modifier = Modifier.fillMaxWidth().testTag("confirmation_track_order_button")
                    )
                    Spacer(Modifier.height(10.dp))
                    VayalxSecondaryButton(
                        text = "Continue Shopping",
                        onClick = onContinueShopping,
                        modifier = Modifier.fillMaxWidth().testTag("confirmation_continue_shopping_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomerOrdersTab(
    ordersState: UiState<List<OrderRecord>>,
    orderGroups: List<FarmerOrderGroup>,
    deliveries: List<DeliveryAssignment>,
    onOpenLiveTracking: (DeliveryAssignment) -> Unit,
    onConfirmReceipt: (OrderRecord) -> Unit,
    onReportProductIssue: (OrderRecord, String) -> Unit,
    onCancelOrder: (OrderRecord, String) -> Unit,
    onRequestRefund: (OrderRecord, String) -> Unit
) {
    var issueOrderTarget by remember { mutableStateOf<OrderRecord?>(null) }

    when (ordersState) {
        UiState.Loading -> VayalxLoadingState("Loading your order history...")
        is UiState.Error -> Box(Modifier.padding(16.dp)) { VayalxErrorState(ordersState.message) }
        is UiState.Success -> {
            val orders = ordersState.data
            if (orders.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    VayalxEmptyState(
                        title = "No Orders Placed Yet",
                        description = "Track your prepaid UPI orders, live delivery progress, and receipt confirmations here."
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(orders, key = { it.id }) { order ->
                        val groups = orderGroups.filter { it.orderId == order.id }
                        val orderDeliveries = deliveries.filter { it.orderId == order.id }
                        val parsedOrderStatus = order.parsedOrderStatus
                        val parsedPaymentStatus = order.parsedPaymentStatus
                        val parsedSettlementStatus = order.parsedSettlementStatus

                        VayalxCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Order #${order.id.take(8)}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                VayalxStatusBadge(
                                    text = parsedOrderStatus.labelEn,
                                    tone = when (parsedOrderStatus) {
                                        OrderStatus.DELIVERED -> BadgeTone.VERIFIED
                                        OrderStatus.CANCELLED, OrderStatus.DISPUTED -> BadgeTone.ERROR
                                        else -> BadgeTone.INFO
                                    }
                                )
                            }
                            if (parsedOrderStatus != OrderStatus.CANCELLED && parsedOrderStatus != OrderStatus.DISPUTED) {
                                val currentStage = remember(parsedOrderStatus, parsedPaymentStatus, orderDeliveries) {
                                    val deliveryStatuses = orderDeliveries.map { it.parsedStatus }
                                    when {
                                        parsedOrderStatus == OrderStatus.DELIVERED || deliveryStatuses.any { it == DeliveryStatus.DELIVERED } -> 4
                                        parsedOrderStatus == OrderStatus.OUT_FOR_DELIVERY || deliveryStatuses.any { it == DeliveryStatus.OUT_FOR_DELIVERY || it == DeliveryStatus.PICKED_UP } -> 3
                                        parsedOrderStatus == OrderStatus.PREPARING || parsedOrderStatus == OrderStatus.AWAITING_PICKUP || deliveryStatuses.any { it == DeliveryStatus.ASSIGNED || it == DeliveryStatus.ACCEPTED || it == DeliveryStatus.REACHED_FARMER } -> 2
                                        parsedPaymentStatus == com.example.domain.model.PaymentStatus.CAPTURED || parsedOrderStatus == OrderStatus.ACCEPTED -> 1
                                        else -> 0
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                SwiggyOrderProgressRail(
                                    stages = listOf("UPI Paid", "Accepted", "Packed", "On Way", "Delivered"),
                                    currentStageIndex = currentStage
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                            VayalxKeyValueRow("Payment Status (UPI)", parsedPaymentStatus.labelEn, monoValue = false)
                            VayalxKeyValueRow("Order Status", parsedOrderStatus.labelEn, monoValue = false)
                            VayalxKeyValueRow("Settlement Status", parsedSettlementStatus.labelEn, monoValue = false)
                            VayalxKeyValueRow("Product Subtotal", formatInr(order.totalProductSubtotal))
                            VayalxKeyValueRow("Delivery Charge", formatInr(order.totalDeliveryAllocation))
                            VayalxKeyValueRow("VAYALX Platform Fee (${order.platformFeePercent}%)", formatInr(order.platformFeeAmount))
                            VayalxKeyValueRow("Consolidated Total", formatInr(order.grandTotal), emphasized = true)

                            if (groups.isNotEmpty()) {
                                SwiggyDashedDivider(Modifier.padding(vertical = 8.dp))
                                Text("Per-Farmer Fulfilment Tracking", style = MaterialTheme.typography.labelLarge)
                                groups.forEach { g ->
                                    val d = orderDeliveries.firstOrNull { it.groupId == g.id }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "• ${g.farmerName} (${g.totalKg} kg): ${g.groupStatus.replace('_', ' ')}" +
                                            if (d != null) " → Delivery: ${d.parsedStatus.labelEn}" else "",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (d != null) {
                                        Spacer(Modifier.height(6.dp))
                                        VayalxPrimaryButton(
                                            text = "Track Live on Map (OSM)",
                                            icon = Icons.Outlined.Map,
                                            onClick = { onOpenLiveTracking(d) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("customer_track_map_${d.id}")
                                        )
                                    }
                                }
                            }

                            // Customer Receipt Confirmation (Step 9 of Controlled Settlement Lifecycle)
                            if (parsedOrderStatus == OrderStatus.DELIVERED && !order.customerReceiptConfirmed) {
                                Spacer(Modifier.height(10.dp))
                                VayalxPrimaryButton(
                                    text = "Confirm Delivery Receipt",
                                    onClick = { onConfirmReceipt(order) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("customer_confirm_receipt_${order.id}")
                                )
                            } else if (order.customerReceiptConfirmed) {
                                Spacer(Modifier.height(8.dp))
                                VayalxStatusBadge("Receipt Confirmed", BadgeTone.VERIFIED)
                            }

                            // Report Product Issue (links complaint + refund review & pauses settlement)
                            if (parsedOrderStatus == OrderStatus.OUT_FOR_DELIVERY || parsedOrderStatus == OrderStatus.DELIVERED) {
                                Spacer(Modifier.height(8.dp))
                                VayalxSecondaryButton(
                                    text = "Report Product Issue / Refund Review",
                                    onClick = { issueOrderTarget = order },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("customer_report_issue_${order.id}")
                                )
                            }

                            if (parsedOrderStatus == OrderStatus.AWAITING_FARMER || parsedOrderStatus == OrderStatus.ACCEPTED) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VayalxSecondaryButton(
                                        text = "Cancel Order",
                                        onClick = { onCancelOrder(order, "Customer requested cancellation") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    VayalxSecondaryButton(
                                        text = "Request Refund",
                                        onClick = { onRequestRefund(order, "Order cancellation refund request") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    issueOrderTarget?.let { target ->
        ProductIssueReportDialog(
            orderId = target.id,
            onDismiss = { issueOrderTarget = null },
            onSubmit = { details ->
                issueOrderTarget = null
                onReportProductIssue(target, details)
            }
        )
    }
}

@Composable
private fun ProductIssueReportDialog(
    orderId: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var details by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report Product Issue") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Order #${orderId.take(8)} · Submitting a product issue pauses settlement release and creates a linked complaint & refund review for VAYALX Administration.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!errorText.isNullOrBlank()) {
                    VayalxErrorState(errorText!!)
                }
                VayalxTextField(
                    value = details,
                    onValueChange = { details = it; errorText = null },
                    label = "Describe the product quality or quantity issue",
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.testTag("product_issue_details_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (details.trim().length < 5) {
                        errorText = "Please describe the product issue (at least 5 characters)."
                    } else {
                        onSubmit(details.trim())
                    }
                },
                modifier = Modifier.testTag("product_issue_submit_button")
            ) { Text("Submit Issue") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CustomerProfileTab(
    account: UserAccount,
    savedAddress: String,
    savedLandmark: String,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
    onSubmitComplaint: (String, String) -> Unit,
    onSignOut: () -> Unit
) {
    var fullName by remember(account.fullName) { mutableStateOf(account.fullName) }
    var phone by remember(account.phone) { mutableStateOf(account.phone) }
    var district by remember(account.district) { mutableStateOf(account.district) }
    var address by remember(savedAddress) { mutableStateOf(savedAddress) }
    var landmark by remember(savedLandmark) { mutableStateOf(savedLandmark) }
    var showComplaint by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            VayalxCard {
                Text(account.fullName.ifBlank { "Customer" }, style = MaterialTheme.typography.titleMedium)
                Text(account.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            VayalxThemeSelectorCard(
                currentTheme = themeMode,
                onSelectTheme = onThemeChange
            )
        }
        item {
            VayalxCard {
                Text("Profile & Address", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = fullName, onValueChange = { fullName = it }, label = "Full Name")
                Spacer(Modifier.height(8.dp))
                VayalxTextField(value = phone, onValueChange = { phone = it }, label = "Mobile Number")
                Spacer(Modifier.height(8.dp))
                VayalxTextField(value = district, onValueChange = { district = it }, label = "District")
                Spacer(Modifier.height(8.dp))
                VayalxTextField(value = address, onValueChange = { address = it }, label = "Delivery Address", singleLine = false, maxLines = 3)
                Spacer(Modifier.height(8.dp))
                VayalxTextField(value = landmark, onValueChange = { landmark = it }, label = "Landmark")
                Spacer(Modifier.height(12.dp))
                VayalxPrimaryButton(
                    text = "Save",
                    onClick = { onSave(fullName, phone, district, address, landmark) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            VayalxSecondaryButton(
                text = "Raise Complaint",
                onClick = { showComplaint = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            VayalxAccountActionSection(
                deleteBusy = deleteMyDataBusy,
                onConfirmDeleteMyData = onDeleteMyData,
                onLogOut = onSignOut,
                logOutTestTag = "customer_sign_out_button"
            )
        }
    }

    if (showComplaint) {
        ComplaintSubmissionDialog(
            onDismiss = { showComplaint = false },
            onSubmit = { s, d -> onSubmitComplaint(s, d); showComplaint = false }
        )
    }
}
