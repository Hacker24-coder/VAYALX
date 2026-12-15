package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.engine.SettlementEligibilityResult
import com.example.domain.engine.SettlementPolicyEngine
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.OrderRecord
import com.example.domain.model.PaymentStatus
import com.example.domain.model.SettlementReviewRequest
import com.example.domain.model.SettlementStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxSectionHeader
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.formatInr
import com.example.ui.theme.LocalVayalxColors

private enum class SettlementDecisionAction {
    APPROVE,
    REJECT
}

/**
 * Dedicated VAYALX Administrator "Review Settlements" UI section.
 * Displays all 8 mandatory financial audit fields for every order settlement request:
 * 1. Order ID
 * 2. Customer Payment Status
 * 3. Farmer Allocation
 * 4. Delivery Partner Allocation
 * 5. VAYALX Platform Fee
 * 6. Delivery Status (plus Receipt Confirmation state)
 * 7. Refund or Dispute Status
 * 8. Transfer / Settlement Status
 *
 * Strictly enforces recorded admin decision reason and prevents bypassing financial validation.
 */
@Composable
fun AdminReviewSettlementsCardList(
    requests: List<SettlementReviewRequest>,
    orderMap: Map<String, OrderRecord>,
    busyIds: Set<String>,
    onVerifyDelivery: (OrderRecord) -> Unit,
    onApproveRelease: (SettlementReviewRequest, String) -> Unit,
    onRejectRelease: (SettlementReviewRequest, String) -> Unit,
    onSyncTransferStatus: (SettlementReviewRequest) -> Unit
) {
    var pendingDecision by remember { mutableStateOf<Pair<SettlementReviewRequest, SettlementDecisionAction>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_review_settlements_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        VayalxSectionHeader(
            title = "Review Settlements",
            subtitle = "Controlled 3-party release · Verified UPI capture, delivery confirmation & Admin approval required"
        )

        if (requests.isEmpty()) {
            VayalxEmptyState(
                title = "No Settlement Requests Yet",
                description = "Prepaid UPI orders will appear here for Administrator settlement review once placed."
            )
        } else {
            requests.forEach { req ->
                SettlementReviewRequestCard(
                    request = req,
                    linkedOrder = orderMap[req.orderId],
                    isBusy = "settle_req_${req.orderId}" in busyIds ||
                        "settle_sync_${req.orderId}" in busyIds ||
                        "deliv_verify_${req.orderId}" in busyIds,
                    onVerifyDelivery = onVerifyDelivery,
                    onRequestApprove = { pendingDecision = req to SettlementDecisionAction.APPROVE },
                    onRequestReject = { pendingDecision = req to SettlementDecisionAction.REJECT },
                    onSyncTransferStatus = { onSyncTransferStatus(req) }
                )
            }
        }
    }

    pendingDecision?.let { (request, action) ->
        SettlementDecisionReasonDialog(
            request = request,
            action = action,
            onDismiss = { pendingDecision = null },
            onConfirm = { reason ->
                pendingDecision = null
                when (action) {
                    SettlementDecisionAction.APPROVE -> onApproveRelease(request, reason)
                    SettlementDecisionAction.REJECT -> onRejectRelease(request, reason)
                }
            }
        )
    }
}

@Composable
fun SettlementReviewRequestCard(
    request: SettlementReviewRequest,
    linkedOrder: OrderRecord?,
    isBusy: Boolean,
    onVerifyDelivery: (OrderRecord) -> Unit,
    onRequestApprove: () -> Unit,
    onRequestReject: () -> Unit,
    onSyncTransferStatus: () -> Unit
) {
    val eligibility = remember(request) {
        SettlementPolicyEngine.evaluateApprovalEligibility(request)
    }
    val settlementStatus = request.parsedSettlementStatus
    val paymentStatus = request.parsedPaymentStatus
    val deliveryStatus = request.parsedDeliveryStatus
    val transferStatus = request.parsedTransferStatus

    val statusTone = when (settlementStatus) {
        SettlementStatus.SETTLED -> BadgeTone.VERIFIED
        SettlementStatus.APPROVED,
        SettlementStatus.TRANSFER_INITIATED,
        SettlementStatus.TRANSFER_PENDING,
        SettlementStatus.AWAITING_ADMIN_REVIEW -> BadgeTone.INFO
        SettlementStatus.FAILED,
        SettlementStatus.REVERSED -> BadgeTone.ERROR
        SettlementStatus.NOT_ELIGIBLE -> BadgeTone.NEUTRAL
    }

    VayalxCard(
        modifier = Modifier.testTag("settlement_review_card_${request.orderId}")
    ) {
        // Header: Order ID + Settlement Status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Order #${request.orderId.take(8)}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            VayalxStatusBadge(
                text = settlementStatus.labelEn,
                tone = statusTone
            )
        }

        Spacer(Modifier.height(10.dp))
        SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))

        // Mandatory 8 Audit Fields
        VayalxKeyValueRow(
            label = "Order ID",
            value = request.orderId,
            monoValue = true
        )
        VayalxKeyValueRow(
            label = "Customer Payment Status",
            value = paymentStatus.labelEn,
            monoValue = false
        )
        VayalxKeyValueRow(
            label = "Farmer Allocation (100%)",
            value = formatInr(request.farmerAllocation)
        )
        VayalxKeyValueRow(
            label = "Delivery Partner Allocation",
            value = formatInr(request.deliveryAllocation)
        )
        VayalxKeyValueRow(
            label = "VAYALX Platform Fee (${request.platformFeePercent}%)",
            value = formatInr(request.platformFeeAmount)
        )
        VayalxKeyValueRow(
            label = "Delivery Status",
            value = buildString {
                append(deliveryStatus.labelEn)
                if (deliveryStatus == DeliveryStatus.DELIVERED) {
                    append(if (request.isReceiptVerified) " · Receipt Confirmed" else " · Confirmation Pending")
                }
            },
            monoValue = false
        )
        VayalxKeyValueRow(
            label = "Refund / Dispute Status",
            value = request.refundDisputeStatus.replace('_', ' '),
            monoValue = false
        )
        VayalxKeyValueRow(
            label = "Transfer Status",
            value = transferStatus.labelEn,
            monoValue = false
        )

        if (!request.gatewayTransferId.isNullOrBlank()) {
            VayalxKeyValueRow(
                label = "Route Transfer Ref",
                value = request.gatewayTransferId,
                monoValue = true
            )
        }

        if (!request.decisionReason.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Recorded Decision (${request.reviewedByAdminEmail ?: "Admin"}): ${request.decisionReason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Eligibility Feedback Banner
        if (eligibility is SettlementEligibilityResult.Blocked &&
            settlementStatus != SettlementStatus.SETTLED &&
            settlementStatus != SettlementStatus.REVERSED
        ) {
            Spacer(Modifier.height(10.dp))
            VayalxCard(
                containerColor = LocalVayalxColors.current.infoBg,
                contentPadding = PaddingValues(10.dp)
            ) {
                Text(
                    text = "Release Guard: ${eligibility.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalVayalxColors.current.infoFg
                )
            }
        }

        // Authorised Admin Delivery Verification when delivered but customer hasn't tapped confirm yet
        if (linkedOrder != null &&
            deliveryStatus == DeliveryStatus.DELIVERED &&
            !request.isReceiptVerified &&
            paymentStatus == PaymentStatus.CAPTURED &&
            request.refundDisputeStatus == "NONE"
        ) {
            Spacer(Modifier.height(10.dp))
            VayalxSecondaryButton(
                text = "Authorise & Verify Delivery Completion",
                enabled = !isBusy,
                onClick = { onVerifyDelivery(linkedOrder) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_verify_delivery_${request.orderId}")
            )
        }

        // Primary Approve / Reject Controls
        val alreadyDispatched = settlementStatus.isAlreadyApprovedOrDisbursing || !request.gatewayTransferId.isNullOrBlank()
        val canReject = settlementStatus in setOf(
            SettlementStatus.NOT_ELIGIBLE,
            SettlementStatus.AWAITING_ADMIN_REVIEW,
            SettlementStatus.FAILED
        ) && !alreadyDispatched

        if (eligibility is SettlementEligibilityResult.Eligible || canReject) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VayalxPrimaryButton(
                    text = "Approve Release",
                    loading = isBusy,
                    enabled = !isBusy && eligibility is SettlementEligibilityResult.Eligible,
                    onClick = onRequestApprove,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_approve_settlement_${request.orderId}")
                )
                VayalxSecondaryButton(
                    text = "Reject",
                    enabled = !isBusy && canReject,
                    onClick = onRequestReject,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_reject_settlement_${request.orderId}")
                )
            }
        }

        // Webhook Transfer Sync when transfer is in flight
        if (settlementStatus == SettlementStatus.TRANSFER_INITIATED ||
            settlementStatus == SettlementStatus.TRANSFER_PENDING
        ) {
            Spacer(Modifier.height(10.dp))
            VayalxSecondaryButton(
                text = "Sync Provider Webhook Status",
                enabled = !isBusy,
                onClick = onSyncTransferStatus,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_sync_transfer_${request.orderId}")
            )
        }
    }
}

@Composable
private fun SettlementDecisionReasonDialog(
    request: SettlementReviewRequest,
    action: SettlementDecisionAction,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val title = when (action) {
        SettlementDecisionAction.APPROVE -> "Approve Settlement Release"
        SettlementDecisionAction.REJECT -> "Reject Settlement Request"
    }
    val subtitle = when (action) {
        SettlementDecisionAction.APPROVE ->
            "Order #${request.orderId.take(8)} · Farmer ${formatInr(request.farmerAllocation)}, Partner ${formatInr(request.deliveryAllocation)}, VAYALX Fee ${formatInr(request.platformFeeAmount)}. Enter the audit reason for release."
        SettlementDecisionAction.REJECT ->
            "Order #${request.orderId.take(8)} · Rejecting stops transfers and marks the settlement REVERSED. Enter the mandatory audit reason."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!errorText.isNullOrBlank()) {
                    VayalxErrorState(errorText!!)
                }
                VayalxTextField(
                    value = reason,
                    onValueChange = { reason = it; errorText = null },
                    label = "Recorded Audit Reason (Compulsory)",
                    placeholder = "e.g., Delivery verified and UPI capture reconciled",
                    singleLine = false,
                    maxLines = 3,
                    isError = errorText != null,
                    modifier = Modifier.testTag("settlement_reason_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val err = SettlementPolicyEngine.validateAdminDecisionReason(reason)
                    if (err != null) {
                        errorText = err
                    } else {
                        onConfirm(reason.trim())
                    }
                },
                modifier = Modifier.testTag("settlement_reason_confirm")
            ) {
                Text(if (action == SettlementDecisionAction.APPROVE) "Confirm Release" else "Confirm Rejection")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
