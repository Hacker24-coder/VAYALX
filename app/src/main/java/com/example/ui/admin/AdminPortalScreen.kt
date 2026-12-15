package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.remote.RazorpayPaymentGateway
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.GovernmentScheme
import com.example.domain.model.PRE_AUTHORIZED_ADMIN_EMAILS
import com.example.domain.model.PaymentStatus
import com.example.domain.model.ProductStatus
import com.example.domain.model.SettlementStatus
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.example.domain.model.VerificationStatus
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.components.BadgeTone
import com.example.ui.components.ChartBarPoint
import com.example.ui.components.SwiggyBottomNavBar
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.SwiggyDirectionalTabHost
import com.example.ui.components.SwiggyHeroMetric
import com.example.ui.components.SwiggyInvertedHeroCard
import com.example.ui.components.SwiggyNavDestination
import com.example.ui.components.SwiggyPillOption
import com.example.ui.components.SwiggyPortalHeader
import com.example.ui.components.SwiggySegmentedPillRow
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.VayalxAsyncPhoto
import com.example.ui.components.VayalxBarChart
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxDivider
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxKpiCard
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxSectionHeader
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.VayalxThemeSelectorCard
import com.example.ui.components.formatInr
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.tracking.LiveDeliveryTrackingDialog

private enum class AdminTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("Overview", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    VERIFY("Verify", Icons.Filled.VerifiedUser, Icons.Outlined.VerifiedUser),
    LIBRARY("Library", Icons.AutoMirrored.Filled.LibraryBooks, Icons.AutoMirrored.Outlined.LibraryBooks),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private enum class AdminLibrarySection(val label: String, val icon: ImageVector) {
    SETTLEMENTS("Settlements", Icons.Outlined.Payments),
    OPS("Ops", Icons.AutoMirrored.Outlined.FactCheck),
    LEDGER("Ledger", Icons.Outlined.AccountBalance),
    SCHEMES("Schemes", Icons.Outlined.AccountBalance),
    AUDIT("Audit", Icons.Outlined.History)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPortalScreen(
    account: UserAccount,
    viewModel: AdminViewModel,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busyIds by viewModel.busyIds.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedLibrarySection by remember { mutableStateOf(AdminLibrarySection.SETTLEMENTS) }
    var showSchemeDialog by remember { mutableStateOf(false) }
    var trackedDelivery by remember { mutableStateOf<DeliveryAssignment?>(null) }
    val allDeliveries by viewModel.deliveries.collectAsStateWithLifecycle()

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

    val tabs = AdminTab.entries
    val navDestinations = remember {
        tabs.map { tab ->
            SwiggyNavDestination(
                label = tab.label,
                selectedIcon = tab.selectedIcon,
                unselectedIcon = tab.unselectedIcon,
                testTag = "admin_tab_${tab.name.lowercase()}"
            )
        }
    }
    val libraryOptions = remember {
        AdminLibrarySection.entries.map { sec ->
            SwiggyPillOption(
                value = sec,
                label = sec.label,
                icon = sec.icon,
                testTag = "admin_library_${sec.name.lowercase()}"
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                SwiggyPortalHeader(
                    title = "Command Centre",
                    subtitle = account.email.ifBlank { strings.administrator },
                    leadingTag = "ADMIN",
                    language = language,
                    onLanguageChange = onLanguageChange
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
                                icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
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
                        AdminTab.OVERVIEW -> {
                            val users by viewModel.users.collectAsStateWithLifecycle()
                            val products by viewModel.products.collectAsStateWithLifecycle()
                            val orders by viewModel.orders.collectAsStateWithLifecycle()
                            val deliveries by viewModel.deliveries.collectAsStateWithLifecycle()
                            val payments by viewModel.payments.collectAsStateWithLifecycle()
                            val refunds by viewModel.refunds.collectAsStateWithLifecycle()
                            val settlements by viewModel.settlements.collectAsStateWithLifecycle()
                            val settlementRequests by viewModel.settlementRequests.collectAsStateWithLifecycle()
                            val complaints by viewModel.complaints.collectAsStateWithLifecycle()
                            val schemes by viewModel.schemes.collectAsStateWithLifecycle()
                            val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()

                            val farmerCount = remember(users) { users.count { it.parsedRole == UserRole.FARMER } }
                            val customerCount = remember(users) { users.count { it.parsedRole == UserRole.CUSTOMER } }
                            val partnerCount = remember(users) { users.count { it.parsedRole == UserRole.DELIVERY_PARTNER } }
                            val verifiedCount = remember(users) { users.count { it.parsedVerification == VerificationStatus.VERIFIED } }
                            val pendingCount = remember(users) { users.count { it.parsedVerification == VerificationStatus.PENDING } }
                            val activeDeliveries = remember(deliveries) { deliveries.count { !it.parsedStatus.terminal } }
                            val awaitingReviewCount = remember(settlementRequests) {
                                settlementRequests.count { it.parsedSettlementStatus == SettlementStatus.AWAITING_ADMIN_REVIEW }
                            }
                            val pendingPaymentsCount = remember(payments) {
                                payments.count { it.parsedStatus == PaymentStatus.CREATED || it.parsedStatus == PaymentStatus.PENDING }
                            }
                            val gmvInr = remember(orders) { orders.sumOf { it.grandTotal } }
                            val openComplaintsCount = remember(complaints) { complaints.count { it.status != "RESOLVED" } }
                            val pendingRefundsCount = remember(refunds) { refunds.count { it.status == "REQUESTED" } }

                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    SwiggyInvertedHeroCard(
                                        eyebrow = "PLATFORM GMV (UPI ONLY)",
                                        headline = formatInr(gmvInr),
                                        subtitle = "${orders.size} total orders · $awaitingReviewCount settlements awaiting review",
                                        metrics = listOf(
                                            SwiggyHeroMetric("Farmers", "$farmerCount"),
                                            SwiggyHeroMetric("Buyers", "$customerCount"),
                                            SwiggyHeroMetric("Drivers", "$partnerCount"),
                                            SwiggyHeroMetric("Trips", "$activeDeliveries")
                                        )
                                    )
                                }
                                item {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        VayalxKpiCard(
                                            label = "Review Queue",
                                            value = "$awaitingReviewCount",
                                            subtitle = "Pending UPI: $pendingPaymentsCount",
                                            modifier = Modifier.weight(1f)
                                        )
                                        VayalxKpiCard(
                                            label = "Pending Verify",
                                            value = "$pendingCount",
                                            subtitle = "Verified: $verifiedCount",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                item {
                                    VayalxPrimaryButton(
                                        text = "Open Review Settlements ($awaitingReviewCount Ready)",
                                        onClick = {
                                            selectedLibrarySection = AdminLibrarySection.SETTLEMENTS
                                            selectedTab = AdminTab.LIBRARY.ordinal
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_open_review_settlements_button")
                                    )
                                }
                                item {
                                    VayalxBarChart(
                                        title = "Ecosystem Distribution",
                                        points = listOf(
                                            ChartBarPoint("Farmers", farmerCount.toFloat()),
                                            ChartBarPoint("Buyers", customerCount.toFloat()),
                                            ChartBarPoint("Drivers", partnerCount.toFloat()),
                                            ChartBarPoint("SKUs", products.size.toFloat()),
                                            ChartBarPoint("Orders", orders.size.toFloat())
                                        )
                                    )
                                }
                                item {
                                    VayalxCard {
                                        Text("Executive Report Summary", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(10.dp))
                                        VayalxKeyValueRow("Total Transactions", "${payments.size}")
                                        VayalxDivider()
                                        VayalxKeyValueRow("Open Complaints", "$openComplaintsCount")
                                        VayalxDivider()
                                        VayalxKeyValueRow("Pending Refunds", "$pendingRefundsCount")
                                        VayalxDivider()
                                        VayalxKeyValueRow("Published Gov Schemes", "${schemes.size}")
                                        VayalxDivider()
                                        VayalxKeyValueRow("Audit Log Entries", "${auditLogs.size}")
                                    }
                                }
                            }
                        }

                        AdminTab.VERIFY -> {
                            val users by viewModel.users.collectAsStateWithLifecycle()
                            var roleFilter by remember { mutableStateOf("ALL") }
                            val filtered = remember(users, roleFilter) {
                                users.filter { roleFilter == "ALL" || it.role == roleFilter }
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    VayalxSectionHeader(title = "Verify Users")
                                    Spacer(Modifier.height(6.dp))
                                    val roleOptions = remember {
                                        listOf("ALL", "FARMER", "CUSTOMER", "DELIVERY_PARTNER", "ADMIN").map { r ->
                                            SwiggyPillOption(value = r, label = r.replace('_', ' '))
                                        }
                                    }
                                    SwiggySegmentedPillRow(
                                        options = roleOptions,
                                        selected = roleFilter,
                                        onSelect = { roleFilter = it },
                                        contentPadding = PaddingValues(vertical = 6.dp)
                                    )
                                }
                                if (filtered.isEmpty()) {
                                    item {
                                        VayalxEmptyState(
                                            title = "No Accounts Found",
                                            description = "Registered VAYALX accounts matching this filter will appear here."
                                        )
                                    }
                                } else {
                                    items(filtered, key = { it.userId }) { u ->
                                        VayalxCard {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = u.fullName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${u.role} (LOCKED) · ${u.district}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = u.email,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                VayalxStatusBadge(
                                                    text = u.verificationStatus,
                                                    tone = when (u.parsedVerification) {
                                                        VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                                                        VerificationStatus.PENDING -> BadgeTone.PENDING
                                                        VerificationStatus.REJECTED -> BadgeTone.ERROR
                                                    }
                                                )
                                            }
                                            if (u.parsedRole == UserRole.FARMER && !u.landPhotoData.isNullOrBlank()) {
                                                Spacer(Modifier.height(14.dp))
                                                Text(
                                                    text = "Land Verification Photo",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.height(6.dp))
                                                VayalxAsyncPhoto(
                                                    base64 = u.landPhotoData,
                                                    contentDescription = "${u.fullName} land photo",
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(140.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                )
                                            }
                                            if (u.parsedRole == UserRole.FARMER || u.parsedRole == UserRole.DELIVERY_PARTNER) {
                                                val roleLabel = if (u.parsedRole == UserRole.FARMER) "Farmer" else "Delivery Partner"
                                                Spacer(Modifier.height(14.dp))
                                                VayalxDivider()
                                                Spacer(Modifier.height(10.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("$roleLabel Payout Bank Account", style = MaterialTheme.typography.labelLarge)
                                                    val bankTone = when (u.parsedBankVerification) {
                                                        VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                                                        VerificationStatus.PENDING -> BadgeTone.PENDING
                                                        VerificationStatus.REJECTED -> BadgeTone.ERROR
                                                    }
                                                    VayalxStatusBadge(
                                                        text = if (u.hasBankDetails) u.parsedBankVerification.name else "NOT SUBMITTED",
                                                        tone = if (u.hasBankDetails) bankTone else BadgeTone.ERROR
                                                    )
                                                }
                                                if (u.hasBankDetails) {
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("Holder: ${u.bankAccountHolderName}", style = MaterialTheme.typography.bodySmall)
                                                    Text("Bank: ${u.bankName} · IFSC: ${u.bankIfscCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text("A/C No: ${u.maskedBankAccount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    if (!u.bankUpiId.isNullOrBlank()) {
                                                        Text("UPI ID: ${u.bankUpiId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    Spacer(Modifier.height(10.dp))
                                                    val bankBusy = "bank_${u.userId}" in busyIds
                                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        VayalxPrimaryButton(
                                                            text = "Verify Bank",
                                                            loading = bankBusy,
                                                            enabled = !bankBusy && u.parsedBankVerification != VerificationStatus.VERIFIED,
                                                            onClick = { viewModel.updateBankVerification(u, VerificationStatus.VERIFIED) },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxSecondaryButton(
                                                            text = "Reject Bank",
                                                            enabled = !bankBusy && u.parsedBankVerification != VerificationStatus.REJECTED,
                                                            onClick = { viewModel.updateBankVerification(u, VerificationStatus.REJECTED) },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                } else {
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        "$roleLabel has not submitted payout bank account details yet.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (u.parsedRole == UserRole.DELIVERY_PARTNER && (!u.licensePhotoData.isNullOrBlank() || !u.vehiclePhotoData.isNullOrBlank())) {
                                                Spacer(Modifier.height(14.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    if (!u.licensePhotoData.isNullOrBlank()) {
                                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Text("Driving License", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            VayalxAsyncPhoto(
                                                                base64 = u.licensePhotoData,
                                                                contentDescription = "${u.fullName} driving license",
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(110.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                            )
                                                        }
                                                    }
                                                    if (!u.vehiclePhotoData.isNullOrBlank()) {
                                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Text("Delivery Vehicle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                            VayalxAsyncPhoto(
                                                                base64 = u.vehiclePhotoData,
                                                                contentDescription = "${u.fullName} delivery vehicle",
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(110.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (u.parsedRole == UserRole.FARMER || u.parsedRole == UserRole.DELIVERY_PARTNER) {
                                                val verifyBusy = "verify_${u.userId}" in busyIds
                                                Spacer(Modifier.height(16.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    VayalxPrimaryButton(
                                                        text = "Verify Account",
                                                        loading = verifyBusy,
                                                        enabled = !verifyBusy && u.parsedVerification != VerificationStatus.VERIFIED,
                                                        onClick = { viewModel.updateVerification(u, VerificationStatus.VERIFIED) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    VayalxSecondaryButton(
                                                        text = "Reject",
                                                        enabled = !verifyBusy && u.parsedVerification != VerificationStatus.REJECTED,
                                                        onClick = { viewModel.updateVerification(u, VerificationStatus.REJECTED) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AdminTab.LIBRARY -> {
                            val users by viewModel.users.collectAsStateWithLifecycle()
                            val products by viewModel.products.collectAsStateWithLifecycle()
                            val orders by viewModel.orders.collectAsStateWithLifecycle()
                            val complaints by viewModel.complaints.collectAsStateWithLifecycle()
                            val deliveries by viewModel.deliveries.collectAsStateWithLifecycle()
                            val settlements by viewModel.settlements.collectAsStateWithLifecycle()
                            val settlementRequests by viewModel.settlementRequests.collectAsStateWithLifecycle()
                            val refunds by viewModel.refunds.collectAsStateWithLifecycle()
                            val payments by viewModel.payments.collectAsStateWithLifecycle()
                            val schemes by viewModel.schemes.collectAsStateWithLifecycle()
                            val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
                            val orderMap = remember(orders) { orders.associateBy { it.id } }
                            val userMap = remember(users) { users.associateBy { it.userId } }
                            val sortedAuditLogs = remember(auditLogs) {
                                auditLogs.sortedByDescending { it.createdAt?.seconds ?: 0L }
                            }

                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    VayalxSectionHeader(title = "Operations & Finance")
                                    Spacer(Modifier.height(6.dp))
                                    SwiggySegmentedPillRow(
                                        options = libraryOptions,
                                        selected = selectedLibrarySection,
                                        onSelect = { selectedLibrarySection = it },
                                        contentPadding = PaddingValues(vertical = 6.dp)
                                    )
                                }

                                when (selectedLibrarySection) {
                                    AdminLibrarySection.SETTLEMENTS -> {
                                        item {
                                            AdminReviewSettlementsCardList(
                                                requests = settlementRequests,
                                                orderMap = orderMap,
                                                busyIds = busyIds,
                                                onVerifyDelivery = { order -> viewModel.verifyDeliveryCompletion(order) },
                                                onApproveRelease = { req, reason -> viewModel.approveSettlementRelease(req, reason) },
                                                onRejectRelease = { req, reason -> viewModel.rejectSettlementRelease(req, reason) },
                                                onSyncTransferStatus = { req -> viewModel.syncSettlementTransferStatus(req) }
                                            )
                                        }
                                    }

                                    AdminLibrarySection.OPS -> {
                                        item {
                                            VayalxSectionHeader("Product Moderation", subtitle = "${products.size} catalog listings")
                                        }
                                        if (products.isEmpty()) {
                                            item {
                                                VayalxEmptyState("No Products Yet", "Farmer produce listings will appear here for moderation.")
                                            }
                                        } else {
                                            items(products, key = { it.id }) { p ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        verticalAlignment = Alignment.Top
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Text(
                                                                "${p.name} · ${formatInr(p.pricePerKg)}/kg",
                                                                style = MaterialTheme.typography.titleSmall,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                "${p.farmerName} · ${p.district} · ${p.availableKg} kg",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        VayalxStatusBadge(
                                                            p.status,
                                                            if (p.parsedStatus == ProductStatus.ACTIVE) BadgeTone.VERIFIED else BadgeTone.ERROR
                                                        )
                                                    }
                                                    val prodBusy = "prod_${p.id}" in busyIds
                                                    Spacer(Modifier.height(12.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        VayalxSecondaryButton(
                                                            text = if (p.featured) "Unfeature" else "Feature",
                                                            enabled = !prodBusy,
                                                            onClick = { viewModel.moderateProduct(p, p.parsedStatus, !p.featured) },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxSecondaryButton(
                                                            text = if (p.parsedStatus == ProductStatus.ACTIVE) "Hide" else "Approve",
                                                            enabled = !prodBusy,
                                                            onClick = {
                                                                val next = if (p.parsedStatus == ProductStatus.ACTIVE) ProductStatus.MODERATED else ProductStatus.ACTIVE
                                                                viewModel.moderateProduct(p, next, p.featured)
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        item {
                                            Spacer(Modifier.height(6.dp))
                                            VayalxSectionHeader("Complaints & Support", subtitle = "${complaints.size} tickets")
                                        }
                                        if (complaints.isEmpty()) {
                                            item {
                                                VayalxEmptyState("No Complaints", "User-submitted complaints will appear here.", icon = Icons.Outlined.SupportAgent)
                                            }
                                        } else {
                                            items(complaints, key = { it.id }) { c ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            c.subject,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxStatusBadge(c.status, if (c.status == "RESOLVED") BadgeTone.VERIFIED else BadgeTone.PENDING)
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    Text("${c.reporterRole}: ${c.details}", style = MaterialTheme.typography.bodySmall)
                                                    if (c.status != "RESOLVED") {
                                                        val compBusy = "comp_${c.id}" in busyIds
                                                        Spacer(Modifier.height(12.dp))
                                                        VayalxPrimaryButton(
                                                            text = "Mark Resolved",
                                                            loading = compBusy,
                                                            enabled = !compBusy,
                                                            onClick = { viewModel.resolveComplaint(c, "RESOLVED", "Resolved by VAYALX Administration") },
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        item {
                                            Spacer(Modifier.height(6.dp))
                                            VayalxSectionHeader("Delivery Monitoring", subtitle = "${deliveries.size} assignments")
                                        }
                                        if (deliveries.isEmpty()) {
                                            item { VayalxEmptyState("No Active Deliveries", "Farm pickup & drop assignments will appear here.") }
                                        } else {
                                            items(deliveries.take(15), key = { it.id }) { d ->
                                                VayalxCard {
                                                    VayalxKeyValueRow("Job #${d.id.take(8)} (${d.pickupDistrict})", d.parsedStatus.labelEn, monoValue = false)
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        "Farmer: ${d.farmerName} · Partner: ${d.assignedPartnerName.ifBlank { "Unassigned" }} · Fee: ${formatInr(d.deliveryAllocation)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Spacer(Modifier.height(10.dp))
                                                    VayalxSecondaryButton(
                                                        text = "Inspect Live Map (OSM)",
                                                        icon = Icons.Outlined.Map,
                                                        onClick = { trackedDelivery = d },
                                                        modifier = Modifier.fillMaxWidth().testTag("admin_track_delivery_${d.id}")
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    AdminLibrarySection.LEDGER -> {
                                        item {
                                            VayalxSectionHeader(
                                                title = "Customer UPI Gateway Payments",
                                                subtitle = "Gateway-verified UPI captures only. Settlements are released exclusively from Review Settlements."
                                            )
                                        }
                                        if (payments.isEmpty()) {
                                            item {
                                                VayalxEmptyState(
                                                    title = "No UPI Payments Yet",
                                                    description = "Incoming prepaid UPI gateway records will appear here."
                                                )
                                            }
                                        } else {
                                            items(payments, key = { it.id }) { pay ->
                                                val linkedOrder = orderMap[pay.orderId]
                                                val payStatus = pay.parsedStatus
                                                val awaitingGateway = payStatus == PaymentStatus.CREATED || payStatus == PaymentStatus.PENDING
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "Order #${pay.orderId.take(8)} · ${formatInr(pay.amount)}",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxStatusBadge(
                                                            text = payStatus.labelEn,
                                                            tone = when (payStatus) {
                                                                PaymentStatus.CAPTURED -> BadgeTone.VERIFIED
                                                                PaymentStatus.FAILED,
                                                                PaymentStatus.REFUNDED,
                                                                PaymentStatus.PARTIALLY_REFUNDED -> BadgeTone.ERROR
                                                                else -> BadgeTone.PENDING
                                                            }
                                                        )
                                                    }
                                                    if (linkedOrder != null) {
                                                        val orderDeliveries = deliveries.filter { it.orderId == linkedOrder.id }
                                                        val farmerRecipients = orderDeliveries.mapNotNull { userMap[it.farmerId] }.distinctBy { it.userId }
                                                        val partnerRecipients = orderDeliveries.mapNotNull { d -> d.assignedPartnerId?.let { userMap[it] } }.distinctBy { it.userId }
                                                        Spacer(Modifier.height(10.dp))
                                                        SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                                                        VayalxKeyValueRow("Farmer Allocation (100%)", formatInr(linkedOrder.totalProductSubtotal))
                                                        VayalxKeyValueRow("Delivery Allocation (100%)", formatInr(linkedOrder.totalDeliveryAllocation))
                                                        VayalxKeyValueRow("VAYALX Platform Fee (${linkedOrder.platformFeePercent}%)", formatInr(linkedOrder.platformFeeAmount))
                                                        if (!pay.payerInstrumentSummary.isNullOrBlank() || !pay.paymentMethod.isNullOrBlank()) {
                                                            VayalxKeyValueRow(
                                                                label = "UPI Instrument",
                                                                value = pay.payerInstrumentSummary ?: pay.paymentMethod.orEmpty(),
                                                                monoValue = false
                                                            )
                                                        }
                                                        if (!pay.billingPhone.isNullOrBlank() || !pay.billingEmail.isNullOrBlank()) {
                                                            VayalxKeyValueRow(
                                                                label = "Billing Contact",
                                                                value = listOfNotNull(pay.billingPhone, pay.billingEmail).joinToString(" · "),
                                                                monoValue = false
                                                            )
                                                        }
                                                        if (!pay.gatewayOrderId.isNullOrBlank()) {
                                                            VayalxKeyValueRow("Gateway Order Ref", pay.gatewayOrderId)
                                                        }
                                                        if (farmerRecipients.isNotEmpty()) {
                                                            val summary = farmerRecipients.joinToString { f ->
                                                                "${f.fullName.take(16)} (${if (f.hasBankDetails) f.parsedBankVerification.name else "NO BANK"})"
                                                            }
                                                            VayalxKeyValueRow("Farmer Bank", summary, monoValue = false)
                                                        }
                                                        if (partnerRecipients.isNotEmpty()) {
                                                            val summary = partnerRecipients.joinToString { p ->
                                                                "${p.fullName.take(16)} (${if (p.hasBankDetails) p.parsedBankVerification.name else "NO BANK"})"
                                                            }
                                                            VayalxKeyValueRow("Partner Bank", summary, monoValue = false)
                                                        }
                                                    }
                                                    if (!pay.verificationNote.isNullOrBlank()) {
                                                        Spacer(Modifier.height(6.dp))
                                                        Text(
                                                            pay.verificationNote,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    if (awaitingGateway) {
                                                        val payBusy = "pay_${pay.id}" in busyIds
                                                        Spacer(Modifier.height(14.dp))
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            VayalxPrimaryButton(
                                                                text = "Sync Gateway",
                                                                loading = payBusy,
                                                                enabled = !payBusy,
                                                                onClick = { viewModel.syncPaymentGatewayStatus(pay) },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            VayalxSecondaryButton(
                                                                text = "Mark Failed",
                                                                enabled = !payBusy,
                                                                onClick = { viewModel.rejectPayment(pay) },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        item {
                                            Spacer(Modifier.height(6.dp))
                                            VayalxSectionHeader("Party Settlement Transfers", subtitle = "Webhook-verified Farmer, Delivery Partner & Platform Fee ledger")
                                        }
                                        if (settlements.isEmpty()) {
                                            item { VayalxEmptyState("No Transfers Yet", "Transfers appear here once an Administrator approves a settlement in Review Settlements.") }
                                        } else {
                                            items(settlements, key = { it.id }) { s ->
                                                val sStatus = s.parsedStatus
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "${s.recipientRole} · ${formatInr(s.amount)}",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxStatusBadge(
                                                            text = sStatus.labelEn,
                                                            tone = when (sStatus) {
                                                                SettlementStatus.SETTLED -> BadgeTone.VERIFIED
                                                                SettlementStatus.FAILED, SettlementStatus.REVERSED -> BadgeTone.ERROR
                                                                else -> BadgeTone.PENDING
                                                            }
                                                        )
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(
                                                        "Order #${s.orderId.take(8)} · ${s.referenceNote ?: ""}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        item {
                                            Spacer(Modifier.height(6.dp))
                                            VayalxSectionHeader("Refund Requests", subtitle = "${refunds.size} records")
                                        }
                                        if (refunds.isEmpty()) {
                                            item { VayalxEmptyState("No Refund Requests", "Customer refund requests will appear here.") }
                                        } else {
                                            items(refunds, key = { it.id }) { r ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "Order #${r.orderId.take(8)} · ${formatInr(r.amount)}",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VayalxStatusBadge(r.status, if (r.status == "PROCESSED") BadgeTone.VERIFIED else BadgeTone.PENDING)
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(r.reason, style = MaterialTheme.typography.bodySmall)
                                                    if (r.status == "REQUESTED") {
                                                        val refundBusy = "refund_${r.id}" in busyIds
                                                        Spacer(Modifier.height(12.dp))
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            VayalxPrimaryButton(
                                                                text = "Approve",
                                                                loading = refundBusy,
                                                                enabled = !refundBusy,
                                                                onClick = { viewModel.updateRefund(r, "PROCESSED") },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            VayalxSecondaryButton(
                                                                text = "Reject",
                                                                enabled = !refundBusy,
                                                                onClick = { viewModel.updateRefund(r, "REJECTED") },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    AdminLibrarySection.SCHEMES -> {
                                        item {
                                            VayalxSectionHeader(
                                                title = strings.schemesHeader,
                                                subtitle = "Verified Central & Tamil Nadu schemes (.gov.in sources only)"
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            val seedBusy = "seed_schemes" in busyIds
                                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                VayalxPrimaryButton(
                                                    text = "Publish Catalog",
                                                    loading = seedBusy,
                                                    enabled = !seedBusy,
                                                    onClick = { viewModel.seedOfficialSchemes() },
                                                    modifier = Modifier.weight(1f)
                                                )
                                                VayalxSecondaryButton(
                                                    text = "Add Scheme",
                                                    onClick = { showSchemeDialog = true },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        if (schemes.isEmpty()) {
                                            item {
                                                VayalxEmptyState(
                                                    title = "No Schemes Published Yet",
                                                    description = "Tap Publish Catalog to load verified Central and Tamil Nadu farmer schemes."
                                                )
                                            }
                                        } else {
                                            items(schemes, key = { it.id }) { sc ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        VayalxStatusBadge(sc.level, BadgeTone.INFO)
                                                        Text("Verified ${sc.lastVerifiedDate}", style = MaterialTheme.typography.labelSmall)
                                                    }
                                                    Spacer(Modifier.height(10.dp))
                                                    Text(sc.nameEn, style = MaterialTheme.typography.titleSmall)
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(sc.nameTa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(sc.officialWebsite, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }

                                    AdminLibrarySection.AUDIT -> {
                                        item {
                                            VayalxSectionHeader(
                                                title = "Immutable Audit Trail",
                                                subtitle = "Every administrative governance action is permanently logged."
                                            )
                                        }
                                        if (auditLogs.isEmpty()) {
                                            item {
                                                VayalxEmptyState("No Audit Logs Yet", "Administrative actions will appear here immutably.")
                                            }
                                        } else {
                                            items(sortedAuditLogs, key = { it.id }) { log ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        VayalxStatusBadge(log.action, BadgeTone.NEUTRAL)
                                                        Spacer(Modifier.weight(1f))
                                                        Text(log.targetCollection, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("By ${log.actorEmail}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AdminTab.SETTINGS -> {
                            val paymentStatus = remember { RazorpayPaymentGateway().checkConfiguration() }
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    VayalxSectionHeader(title = "Settings")
                                }

                                // 1. Active Admin Profile
                                item {
                                    VayalxCard {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                color = Color.White,
                                                shape = CircleShape,
                                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Image(
                                                    painter = painterResource(id = R.drawable.vayalx_logo_small),
                                                    contentDescription = "Admin avatar",
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(CircleShape)
                                                        .padding(3.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = account.fullName.ifBlank { "Administrator" },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = account.email,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            VayalxStatusBadge("ADMIN", BadgeTone.VERIFIED)
                                        }
                                    }
                                }

                                // 2. White / Black Theme Toggle
                                item {
                                    VayalxThemeSelectorCard(
                                        currentTheme = themeMode,
                                        onSelectTheme = onThemeChange
                                    )
                                }

                                // 3. Language Toggle
                                item {
                                    VayalxCard {
                                        Text("Language", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            FilterChip(
                                                selected = language == AppLanguage.ENGLISH,
                                                onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                                                label = { Text("English") },
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilterChip(
                                                selected = language == AppLanguage.TAMIL,
                                                onClick = { onLanguageChange(AppLanguage.TAMIL) },
                                                label = { Text("தமிழ்") },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // 4. Authorized Admin Roster
                                item {
                                    VayalxCard {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.AdminPanelSettings,
                                                contentDescription = "Admins",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text("Authorized Admins", style = MaterialTheme.typography.titleMedium)
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        PRE_AUTHORIZED_ADMIN_EMAILS.forEachIndexed { idx, email ->
                                            Text(
                                                text = email,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(vertical = 6.dp)
                                            )
                                            if (idx < PRE_AUTHORIZED_ADMIN_EMAILS.lastIndex) {
                                                VayalxDivider()
                                            }
                                        }
                                    }
                                }

                                // 5. VAYALX Platform Fee (1.0%–3.0%) & UPI Gateway Status
                                item {
                                    val pricingConfig by viewModel.pricingConfig.collectAsStateWithLifecycle()
                                    val feeOptions = remember { listOf(1.0, 1.5, 2.0, 2.5, 3.0) }
                                    val feeBusy = "platform_fee" in busyIds
                                    VayalxCard {
                                        Text("VAYALX Platform Fee (1% – 3%)", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Added to customer checkout on top of product subtotal. Never deducted from Farmer or Delivery Partner earnings.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(feeOptions) { rate ->
                                                FilterChip(
                                                    selected = pricingConfig.clampedFeePercent == rate,
                                                    enabled = !feeBusy,
                                                    onClick = { viewModel.updatePlatformFeePercent(rate) },
                                                    label = { Text("$rate%") },
                                                    modifier = Modifier.testTag("admin_fee_chip_${rate.toString().replace('.', '_')}")
                                                )
                                            }
                                        }
                                    }
                                }

                                item {
                                    VayalxCard {
                                        Text("UPI-Only Payment Gateway & Route", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(8.dp))
                                        VayalxKeyValueRow(
                                            label = "Payment Policy",
                                            value = "Prepaid UPI Only",
                                            monoValue = false
                                        )
                                        VayalxKeyValueRow(
                                            label = "Razorpay Key ID",
                                            value = if (paymentStatus.keyIdConfigured) "Configured" else "Not Set",
                                            monoValue = false
                                        )
                                        VayalxKeyValueRow(
                                            label = "Route Settlement Backend",
                                            value = if (paymentStatus.backendUrlConfigured) "Connected" else "Not Connected",
                                            monoValue = false
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = if (paymentStatus.isFullyConfigured) {
                                                "Live Razorpay UPI gateway and Route webhook settlement backend are connected."
                                            } else {
                                                "Configure ${paymentStatus.missingItemsDescription} in AI Studio Secrets for live UPI capture verification and Razorpay Route transfer webhooks."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        val seedBusy = "seed_schemes" in busyIds
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            VayalxSecondaryButton(
                                                text = "Sync Schemes",
                                                enabled = !seedBusy,
                                                onClick = { viewModel.seedOfficialSchemes() },
                                                modifier = Modifier.weight(1f)
                                            )
                                            VayalxSecondaryButton(
                                                text = "Add Scheme",
                                                onClick = { showSchemeDialog = true },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // 6. Delete My Data + Log Out directly below
                                item {
                                    VayalxAccountActionSection(
                                        deleteBusy = deleteMyDataBusy,
                                        onConfirmDeleteMyData = onDeleteMyData,
                                        onLogOut = onSignOut,
                                        logOutTestTag = "admin_sign_out_button"
                                    )
                                    Spacer(Modifier.height(12.dp))
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    if (showSchemeDialog) {
        AddOfficialSchemeDialog(
            onDismiss = { showSchemeDialog = false },
            onSave = { scheme ->
                viewModel.saveScheme(scheme)
                showSchemeDialog = false
            }
        )
    }

    trackedDelivery?.let { selected ->
        val latest = allDeliveries.firstOrNull { it.id == selected.id } ?: selected
        LiveDeliveryTrackingDialog(
            assignment = latest,
            isDeliveryPartnerControls = false,
            onDismiss = { trackedDelivery = null }
        )
    }
}

@Composable
private fun AddOfficialSchemeDialog(
    onDismiss: () -> Unit,
    onSave: (GovernmentScheme) -> Unit
) {
    var nameEn by remember { mutableStateOf("") }
    var nameTa by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("TAMIL_NADU") }
    var desc by remember { mutableStateOf("") }
    var eligibility by remember { mutableStateOf("") }
    var benefits by remember { mutableStateOf("") }
    var docs by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var dept by remember { mutableStateOf("") }
    var verifiedDate by remember { mutableStateOf("2026-12-11") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Official Government Scheme") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!errorText.isNullOrBlank()) {
                    VayalxErrorState(errorText!!)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = level == "TAMIL_NADU", onClick = { level = "TAMIL_NADU" }, label = { Text("Tamil Nadu") })
                    FilterChip(selected = level == "CENTRAL", onClick = { level = "CENTRAL" }, label = { Text("Central") })
                }
                VayalxTextField(nameEn, { nameEn = it; errorText = null }, "Scheme Name (English)")
                VayalxTextField(nameTa, { nameTa = it }, "Scheme Name (Tamil)")
                VayalxTextField(desc, { desc = it; errorText = null }, "Official Description", singleLine = false, maxLines = 3)
                VayalxTextField(eligibility, { eligibility = it }, "Eligibility")
                VayalxTextField(benefits, { benefits = it }, "Benefits")
                VayalxTextField(docs, { docs = it }, "Required Documents")
                VayalxTextField(instructions, { instructions = it }, "Application Instructions")
                VayalxTextField(url, { url = it; errorText = null }, "Official Website (https://...gov.in)")
                VayalxTextField(dept, { dept = it }, "Source Department")
                VayalxTextField(verifiedDate, { verifiedDate = it }, "Last Verified Date (YYYY-MM-DD)")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val trimmedName = nameEn.trim()
                val trimmedDesc = desc.trim()
                val trimmedUrl = url.trim()
                when {
                    trimmedName.length < 3 -> errorText = "Enter scheme name in English (at least 3 characters)."
                    trimmedDesc.length < 10 -> errorText = "Enter an official description (at least 10 characters)."
                    !trimmedUrl.startsWith("https://") || trimmedUrl.length <= 10 ->
                        errorText = "Enter a valid official HTTPS website URL."
                    else -> onSave(
                        GovernmentScheme(
                            nameEn = trimmedName,
                            nameTa = nameTa.trim().ifBlank { trimmedName },
                            level = level,
                            description = trimmedDesc,
                            eligibility = eligibility.trim().ifBlank { "Refer official government notification" },
                            benefits = benefits.trim().ifBlank { "Refer official portal" },
                            requiredDocuments = docs.trim().ifBlank { "Aadhaar, Land records, Bank passbook" },
                            applicationInstructions = instructions.trim().ifBlank { "Apply via official portal" },
                            officialWebsite = trimmedUrl,
                            sourceDepartment = dept.trim().ifBlank { "Government Department" },
                            lastVerifiedDate = verifiedDate.trim().ifBlank { "2026-12-11" }
                        )
                    )
                }
            }) { Text("Publish") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
