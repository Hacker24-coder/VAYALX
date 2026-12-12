package com.example.ui.farmer

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Agriculture
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.UiState
import com.example.data.local.PhotoEncoder
import com.example.domain.engine.DeliveryPricingEngine
import com.example.domain.engine.QuantityValidationResult
import com.example.domain.model.FarmerGroupStatus
import com.example.domain.model.FarmerOrderGroup
import com.example.domain.model.NotificationItem
import com.example.domain.model.Product
import com.example.domain.model.ProductCategory
import com.example.domain.model.ProductStatus
import com.example.domain.model.SettlementRecord
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.ChartBarPoint
import com.example.ui.components.VayalxBarChart
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxDivider
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxKpiCard
import com.example.ui.components.VayalxLanguageToggle
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxPhotoUploadBox
import com.example.ui.components.VayalxPortalTopBarTitle
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxSectionHeader
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.ZeptoFarmerProductCard
import com.example.ui.components.formatInr
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.VayalxAppThemeMode
import kotlinx.coroutines.launch

private enum class FarmerTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Home", Icons.Outlined.Dashboard),
    PRODUCTS("Products", Icons.Outlined.Inventory2),
    ORDERS("Orders", Icons.Outlined.ReceiptLong),
    MORE("More", Icons.Outlined.Person)
}

private enum class FarmerMoreSection(val label: String, val icon: ImageVector) {
    WEATHER("Weather", Icons.Outlined.Cloud),
    SCHEMES("Schemes", Icons.Outlined.AccountBalance),
    PROFILE("Profile & Bank", Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmerPortalScreen(
    account: UserAccount,
    viewModel: FarmerViewModel,
    notifications: List<NotificationItem>,
    onMarkNotificationRead: (String) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    onUploadLandPhoto: (String) -> Unit,
    onSubmitBankDetails: (holderName: String, bankName: String, accountNumber: String, ifscCode: String) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val ordersState by viewModel.ordersState.collectAsStateWithLifecycle()
    val settlements by viewModel.settlementsState.collectAsStateWithLifecycle()
    val busyGroupIds by viewModel.busyGroupIds.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedMoreSection by remember { mutableStateOf(FarmerMoreSection.PROFILE) }
    var showProductDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var showNotificationsSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMessage) {
        if (!actionMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(actionMessage!!)
            viewModel.clearMessage()
        }
    }

    val unreadCount = remember(notifications) { notifications.count { !it.read } }
    val tabs = FarmerTab.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        VayalxPortalTopBarTitle(
                            displayName = account.fullName.ifBlank { strings.farmer }
                        )
                    },
                    actions = {
                        VayalxLanguageToggle(currentLanguage = language, onToggle = onLanguageChange)
                        IconButton(
                            onClick = { showNotificationsSheet = true },
                            modifier = Modifier.testTag("farmer_notifications_button")
                        ) {
                            BadgedBox(badge = { if (unreadCount > 0) Badge { Text("$unreadCount") } }) {
                                Icon(Icons.Outlined.Notifications, contentDescription = strings.notificationsTitle)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            floatingActionButton = {
                if (tabs[selectedTab] == FarmerTab.PRODUCTS) {
                    FloatingActionButton(
                        onClick = { editingProduct = null; showProductDialog = true },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.testTag("farmer_add_product_fab")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Product")
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("farmer_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { index, tab ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (tabs[selectedTab]) {
                        FarmerTab.DASHBOARD -> FarmerDashboardTab(
                            account = account,
                            productsState = productsState,
                            ordersState = ordersState,
                            settlements = settlements,
                            onUploadLandPhoto = onUploadLandPhoto,
                            onPhotoError = { viewModel.postActionMessage(it) },
                            onNavigateTab = { selectedTab = it.ordinal },
                            onOpenMoreSection = { section ->
                                selectedMoreSection = section
                                selectedTab = FarmerTab.MORE.ordinal
                            }
                        )

                        FarmerTab.PRODUCTS -> FarmerProductsTab(
                            productsState = productsState,
                            onAdd = { editingProduct = null; showProductDialog = true },
                            onEdit = { editingProduct = it; showProductDialog = true },
                            onDelete = { viewModel.deleteProduct(it.id) }
                        )

                        FarmerTab.ORDERS -> FarmerOrdersTab(
                            ordersState = ordersState,
                            busyGroupIds = busyGroupIds,
                            onAdvanceStatus = { group, next -> viewModel.updateOrderStatus(group, next) }
                        )

                        FarmerTab.MORE -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(FarmerMoreSection.entries) { section ->
                                        FilterChip(
                                            selected = selectedMoreSection == section,
                                            onClick = { selectedMoreSection = section },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = section.icon,
                                                    contentDescription = section.label,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            label = { Text(section.label) },
                                            modifier = Modifier.testTag("farmer_more_${section.name.lowercase()}")
                                        )
                                    }
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (selectedMoreSection) {
                                        FarmerMoreSection.WEATHER -> FarmerWeatherTab(
                                            viewModel = viewModel,
                                            language = language
                                        )

                                        FarmerMoreSection.SCHEMES -> FarmerSchemesTab(
                                            account = account,
                                            viewModel = viewModel,
                                            language = language
                                        )

                                        FarmerMoreSection.PROFILE -> FarmerProfileEarningsTab(
                                            account = account,
                                            viewModel = viewModel,
                                            settlements = settlements,
                                            themeMode = themeMode,
                                            onThemeChange = onThemeChange,
                                            onUploadLandPhoto = onUploadLandPhoto,
                                            onSubmitBankDetails = onSubmitBankDetails,
                                            deleteMyDataBusy = deleteMyDataBusy,
                                            onDeleteMyData = onDeleteMyData,
                                            onSignOut = onSignOut
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProductDialog) {
        FarmerProductEditorDialog(
            account = account,
            existing = editingProduct,
            onDismiss = { showProductDialog = false },
            onSave = { name, cat, price, stock, desc, dist, seasonal, img, status ->
                viewModel.saveProduct(
                    existingId = editingProduct?.id,
                    account = account,
                    name = name,
                    category = cat,
                    pricePerKg = price,
                    availableKg = stock,
                    description = desc,
                    district = dist,
                    seasonal = seasonal,
                    imageData = img,
                    status = status
                )
                showProductDialog = false
            }
        )
    }

    if (showNotificationsSheet) {
        NotificationsDialog(
            notifications = notifications,
            onMarkRead = onMarkNotificationRead,
            onDismiss = { showNotificationsSheet = false }
        )
    }
}

@Composable
private fun FarmerDashboardTab(
    account: UserAccount,
    productsState: UiState<List<Product>>,
    ordersState: UiState<List<FarmerOrderGroup>>,
    settlements: List<SettlementRecord>,
    onUploadLandPhoto: (String) -> Unit,
    onPhotoError: (String) -> Unit,
    onNavigateTab: (FarmerTab) -> Unit,
    onOpenMoreSection: (FarmerMoreSection) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val products = (productsState as? UiState.Success)?.data ?: emptyList()
    val orders = (ordersState as? UiState.Success)?.data ?: emptyList()

    val validOrders = remember(orders) {
        orders.filter { it.parsedStatus != FarmerGroupStatus.REJECTED && it.parsedStatus != FarmerGroupStatus.CANCELLED }
    }
    val totalSalesInr = remember(validOrders) { validOrders.sumOf { it.productSubtotal } }
    val activeOrderCount = remember(orders) {
        orders.count { it.parsedStatus in listOf(FarmerGroupStatus.PENDING, FarmerGroupStatus.ACCEPTED, FarmerGroupStatus.PREPARING, FarmerGroupStatus.READY_FOR_PICKUP, FarmerGroupStatus.PICKED_UP) }
    }
    val completedOrderCount = remember(orders) { orders.count { it.parsedStatus == FarmerGroupStatus.COMPLETED } }
    val pendingPayout = remember(settlements) { settlements.filter { it.status == "PENDING" }.sumOf { it.amount } }
    val completedPayout = remember(settlements) { settlements.filter { it.status == "COMPLETED" }.sumOf { it.amount } }
    val totalStockKg = remember(products) { products.filter { it.parsedStatus == ProductStatus.ACTIVE }.sumOf { it.availableKg } }

    val landPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { encoded -> onUploadLandPhoto(encoded) }
                    .onFailure { err -> onPhotoError(err.message ?: "Could not process land photo.") }
            }
        }
    }

    val chartPoints = remember(validOrders) {
        if (validOrders.isEmpty()) {
            listOf(
                ChartBarPoint("W1", 0f),
                ChartBarPoint("W2", 0f),
                ChartBarPoint("W3", 0f),
                ChartBarPoint("Now", 0f)
            )
        } else {
            validOrders.takeLast(6).mapIndexed { idx, g ->
                ChartBarPoint("#${idx + 1}", g.productSubtotal.toFloat())
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Account & Land Verification", style = MaterialTheme.typography.titleMedium)
                    val tone = when (account.parsedVerification) {
                        VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                        VerificationStatus.PENDING -> BadgeTone.PENDING
                        VerificationStatus.REJECTED -> BadgeTone.ERROR
                    }
                    VayalxStatusBadge(text = account.verificationStatus, tone = tone)
                }
                Spacer(Modifier.height(14.dp))
                VayalxPhotoUploadBox(
                    title = "Land Verification Photo",
                    subtitle = if (account.landPhotoData.isNullOrBlank())
                        "Upload your farm land or land document photo for admin verification"
                    else
                        "Land verification photo uploaded · Tap to update",
                    imageData = account.landPhotoData,
                    onPickPhoto = {
                        landPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    testTag = "dashboard_land_photo_upload"
                )
            }
        }

        item {
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Bank Account Verification", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (account.hasBankDetails)
                                "${account.bankName} · A/C ${account.bankAccountNumber} · ${account.bankIfscCode}"
                            else
                                "Bank details required for Admin verification & payout releases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val bankTone = when (account.parsedBankVerification) {
                        VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                        VerificationStatus.PENDING -> BadgeTone.PENDING
                        VerificationStatus.REJECTED -> BadgeTone.ERROR
                    }
                    VayalxStatusBadge(
                        text = if (account.hasBankDetails) account.parsedBankVerification.name else "MISSING",
                        tone = if (account.hasBankDetails) bankTone else BadgeTone.ERROR
                    )
                }
                Spacer(Modifier.height(12.dp))
                VayalxSecondaryButton(
                    text = if (account.hasBankDetails) "Update Bank Details" else "Submit Bank Details",
                    onClick = { onOpenMoreSection(FarmerMoreSection.PROFILE) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VayalxKpiCard(
                    label = "Total Sales",
                    value = formatInr(totalSalesInr),
                    subtitle = "${validOrders.size} valid orders",
                    icon = Icons.Outlined.Agriculture,
                    modifier = Modifier.weight(1f)
                )
                VayalxKpiCard(
                    label = "Admin Split Paid",
                    value = formatInr(completedPayout),
                    subtitle = "Pending: ${formatInr(pendingPayout)}",
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VayalxKpiCard(
                    label = "Active Orders",
                    value = "$activeOrderCount",
                    subtitle = "$completedOrderCount completed",
                    modifier = Modifier.weight(1f)
                )
                VayalxKpiCard(
                    label = "Live Inventory",
                    value = "$totalStockKg kg",
                    subtitle = "${products.size} SKUs listed",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            VayalxBarChart(
                title = "Farmer Sales Trend (₹)",
                points = chartPoints
            )
        }

        item {
            VayalxSectionHeader(title = "Quick Farm Actions")
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VayalxPrimaryButton(
                    text = "Manage Products",
                    onClick = { onNavigateTab(FarmerTab.PRODUCTS) },
                    modifier = Modifier.weight(1f)
                )
                VayalxSecondaryButton(
                    text = "Weather & Crops",
                    onClick = { onOpenMoreSection(FarmerMoreSection.WEATHER) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FarmerProductsTab(
    productsState: UiState<List<Product>>,
    onAdd: () -> Unit,
    onEdit: (Product) -> Unit,
    onDelete: (Product) -> Unit
) {
    when (productsState) {
        UiState.Loading -> VayalxLoadingState("Loading your farm catalog...")
        is UiState.Error -> Box(Modifier.padding(16.dp)) { VayalxErrorState(productsState.message) }
        is UiState.Success -> {
            val products = productsState.data
            if (products.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    VayalxEmptyState(
                        title = "No Produce Listed Yet",
                        description = "Add your fresh vegetables, fruits, grains, pulses, spices, or greens with ₹/kg pricing and whole-kg stock.",
                        actionLabel = "Add First Product",
                        onAction = onAdd
                    )
                }
            } else {
                val productRows = remember(products) { products.chunked(2) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = productRows,
                        key = { row -> row.joinToString("_") { it.id } }
                    ) { rowPair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val leftProduct = rowPair[0]
                            ZeptoFarmerProductCard(
                                product = leftProduct,
                                onEdit = { onEdit(leftProduct) },
                                onDelete = { onDelete(leftProduct) },
                                modifier = Modifier.weight(1f)
                            )
                            if (rowPair.size == 2) {
                                val rightProduct = rowPair[1]
                                ZeptoFarmerProductCard(
                                    product = rightProduct,
                                    onEdit = { onEdit(rightProduct) },
                                    onDelete = { onDelete(rightProduct) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                // Single product stays cleanly on the left side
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
private fun FarmerOrdersTab(
    ordersState: UiState<List<FarmerOrderGroup>>,
    busyGroupIds: Set<String>,
    onAdvanceStatus: (FarmerOrderGroup, FarmerGroupStatus) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    when (ordersState) {
        UiState.Loading -> VayalxLoadingState("Loading incoming farmer orders...")
        is UiState.Error -> Box(Modifier.padding(16.dp)) { VayalxErrorState(ordersState.message) }
        is UiState.Success -> {
            val filtered = ordersState.data.filter {
                when (filter) {
                    "PENDING" -> it.parsedStatus == FarmerGroupStatus.PENDING
                    "ACTIVE" -> it.parsedStatus in listOf(FarmerGroupStatus.ACCEPTED, FarmerGroupStatus.PREPARING, FarmerGroupStatus.READY_FOR_PICKUP, FarmerGroupStatus.PICKED_UP)
                    "COMPLETED" -> it.parsedStatus == FarmerGroupStatus.COMPLETED
                    else -> true
                }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL", "PENDING", "ACTIVE", "COMPLETED").forEach { key ->
                        item {
                            FilterChip(
                                selected = filter == key,
                                onClick = { filter = key },
                                label = { Text(key) }
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        VayalxEmptyState(
                            title = "No Orders in This View",
                            description = "Customer orders for your produce will appear here in real time."
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filtered, key = { it.id }) { group ->
                            VayalxCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Order #${group.orderId.take(8)}", style = MaterialTheme.typography.titleMedium)
                                    VayalxStatusBadge(
                                        text = group.groupStatus.replace('_', ' '),
                                        tone = when (group.parsedStatus) {
                                            FarmerGroupStatus.COMPLETED -> BadgeTone.VERIFIED
                                            FarmerGroupStatus.REJECTED, FarmerGroupStatus.CANCELLED -> BadgeTone.ERROR
                                            FarmerGroupStatus.PENDING -> BadgeTone.PENDING
                                            else -> BadgeTone.INFO
                                        }
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(group.itemsSummary, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(8.dp))
                                VayalxKeyValueRow("Quantity", "${group.totalKg} kg")
                                VayalxKeyValueRow("Your 100% Product Earnings", formatInr(group.productSubtotal), emphasized = true)
                                VayalxKeyValueRow("Separate Delivery Allocation", formatInr(group.deliveryAllocation))
                                Spacer(Modifier.height(10.dp))
                                val isBusy = group.id in busyGroupIds
                                when (group.parsedStatus) {
                                    FarmerGroupStatus.PENDING -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            VayalxPrimaryButton(
                                                text = "Accept Order",
                                                loading = isBusy,
                                                enabled = !isBusy,
                                                onClick = { onAdvanceStatus(group, FarmerGroupStatus.ACCEPTED) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            VayalxSecondaryButton(
                                                text = "Reject",
                                                enabled = !isBusy,
                                                onClick = { onAdvanceStatus(group, FarmerGroupStatus.REJECTED) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    FarmerGroupStatus.ACCEPTED -> {
                                        VayalxPrimaryButton(
                                            text = "Start Preparing Produce",
                                            loading = isBusy,
                                            enabled = !isBusy,
                                            onClick = { onAdvanceStatus(group, FarmerGroupStatus.PREPARING) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    FarmerGroupStatus.PREPARING -> {
                                        VayalxPrimaryButton(
                                            text = "Mark Ready for Delivery Pickup",
                                            loading = isBusy,
                                            enabled = !isBusy,
                                            onClick = { onAdvanceStatus(group, FarmerGroupStatus.READY_FOR_PICKUP) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FarmerProductEditorDialog(
    account: UserAccount,
    existing: Product?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        category: ProductCategory,
        pricePerKg: Double,
        availableKg: Int,
        description: String,
        district: String,
        seasonal: Boolean,
        imageData: String?,
        status: ProductStatus
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(existing?.parsedCategory ?: ProductCategory.VEGETABLES) }
    var priceText by remember { mutableStateOf(existing?.pricePerKg?.toString() ?: "") }
    var stockText by remember { mutableStateOf(existing?.availableKg?.toString() ?: "10") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var district by remember { mutableStateOf(existing?.district ?: account.district) }
    var seasonal by remember { mutableStateOf(existing?.seasonal ?: false) }
    var active by remember { mutableStateOf((existing?.parsedStatus ?: ProductStatus.ACTIVE) == ProductStatus.ACTIVE) }
    var imageData by remember { mutableStateOf(existing?.imageData) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { imageData = it; errorText = null }
                    .onFailure { errorText = it.message ?: "Could not process photo" }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Produce Listing" else "Edit Produce Listing") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!errorText.isNullOrBlank()) {
                    VayalxErrorState(errorText!!)
                }
                VayalxPhotoUploadBox(
                    title = "Vegetable / Produce Photo (Required)",
                    subtitle = "Upload a clear photo so buyers can see the produce before purchasing",
                    imageData = imageData,
                    onPickPhoto = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    testTag = "farmer_produce_photo_upload"
                )
                VayalxTextField(value = name, onValueChange = { name = it }, label = "Produce Name", placeholder = "e.g., Country Tomatoes")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ProductCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.displayNameEn) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VayalxTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = "Price ₹/kg",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    VayalxTextField(
                        value = stockText,
                        onValueChange = { stockText = it },
                        label = "Stock (kg)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                VayalxTextField(value = district, onValueChange = { district = it }, label = "Farm Location / District")
                VayalxTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = "Description",
                    singleLine = false,
                    maxLines = 3
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Seasonal Harvest", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = seasonal, onCheckedChange = { seasonal = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Listing Active", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val price = priceText.trim().toDoubleOrNull()
                val stockVal = DeliveryPricingEngine.validateWholeKgInput(stockText.ifBlank { "0" })
                val parsedStock = if (stockText.trim() == "0") 0 else (stockVal as? QuantityValidationResult.Valid)?.kg
                when {
                    imageData.isNullOrBlank() -> errorText = "Please upload a photo of the vegetable/produce so buyers can see it."
                    name.trim().length < 2 -> errorText = "Enter product name (at least 2 characters)."
                    price == null || price <= 0.0 -> errorText = "Enter a valid price per kg (> ₹0)."
                    parsedStock == null -> errorText = "Available stock must be a whole kilogram integer."
                    district.trim().length < 2 -> errorText = "Enter farm district."
                    else -> onSave(
                        name,
                        category,
                        price,
                        parsedStock,
                        description,
                        district,
                        seasonal,
                        imageData,
                        if (active) ProductStatus.ACTIVE else ProductStatus.INACTIVE
                    )
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun NotificationsDialog(
    notifications: List<NotificationItem>,
    onMarkRead: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notifications") },
        text = {
            if (notifications.isEmpty()) {
                Text("No role notifications yet.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notifications.take(20).forEach { item ->
                        VayalxCard(
                            containerColor = if (item.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                            contentPadding = PaddingValues(12.dp),
                            onClick = { if (!item.read) onMarkRead(item.id) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                                VayalxStatusBadge(item.category, BadgeTone.INFO)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
