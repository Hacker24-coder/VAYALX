package com.example.domain.engine

import com.example.domain.model.DeliveryStatus
import com.example.domain.model.FarmerGroupStatus

object DeliveryWorkflowEngine {

    val activePipelineStages: List<DeliveryStatus> = listOf(
        DeliveryStatus.WAITING_FOR_ASSIGNMENT,
        DeliveryStatus.ASSIGNED,
        DeliveryStatus.ACCEPTED,
        DeliveryStatus.REACHED_FARMER,
        DeliveryStatus.PICKED_UP,
        DeliveryStatus.OUT_FOR_DELIVERY,
        DeliveryStatus.DELIVERED
    )

    fun nextPrimaryStatus(current: DeliveryStatus): DeliveryStatus? = when (current) {
        DeliveryStatus.WAITING_FOR_ASSIGNMENT -> DeliveryStatus.ACCEPTED
        DeliveryStatus.ASSIGNED -> DeliveryStatus.ACCEPTED
        DeliveryStatus.ACCEPTED -> DeliveryStatus.REACHED_FARMER
        DeliveryStatus.REACHED_FARMER -> DeliveryStatus.PICKED_UP
        DeliveryStatus.PICKED_UP -> DeliveryStatus.OUT_FOR_DELIVERY
        DeliveryStatus.OUT_FOR_DELIVERY -> DeliveryStatus.DELIVERED
        DeliveryStatus.DELIVERED, DeliveryStatus.FAILED, DeliveryStatus.CANCELLED -> null
    }

    fun canTransition(from: DeliveryStatus, to: DeliveryStatus): Boolean {
        if (from.terminal) return false
        if (to == DeliveryStatus.FAILED || to == DeliveryStatus.CANCELLED) {
            return from != DeliveryStatus.WAITING_FOR_ASSIGNMENT
        }
        return when (from) {
            DeliveryStatus.WAITING_FOR_ASSIGNMENT -> to == DeliveryStatus.ASSIGNED || to == DeliveryStatus.ACCEPTED
            DeliveryStatus.ASSIGNED -> to == DeliveryStatus.ACCEPTED
            DeliveryStatus.ACCEPTED -> to == DeliveryStatus.REACHED_FARMER
            DeliveryStatus.REACHED_FARMER -> to == DeliveryStatus.PICKED_UP
            DeliveryStatus.PICKED_UP -> to == DeliveryStatus.OUT_FOR_DELIVERY
            DeliveryStatus.OUT_FOR_DELIVERY -> to == DeliveryStatus.DELIVERED
            DeliveryStatus.DELIVERED, DeliveryStatus.FAILED, DeliveryStatus.CANCELLED -> false
        }
    }

    fun canFarmerTransition(from: FarmerGroupStatus, to: FarmerGroupStatus): Boolean = when (from) {
        FarmerGroupStatus.PENDING -> to == FarmerGroupStatus.ACCEPTED || to == FarmerGroupStatus.REJECTED
        FarmerGroupStatus.ACCEPTED -> to == FarmerGroupStatus.PREPARING
        FarmerGroupStatus.PREPARING -> to == FarmerGroupStatus.READY_FOR_PICKUP
        else -> false
    }
}
