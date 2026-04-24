package com.expensetracker.admin.domain.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** User-facing domain model for an Expense. */
@Parcelize
data class Expense(
    val expenseId: String,
    val projectId: String,
    val dateOfExpense: Long,
    val amount: Double,
    val currency: String = "USD",
    val amountUsd: Double? = null,
    val expenseType: ExpenseType,
    val paymentMethod: PaymentMethod,
    val claimant: String,
    val paymentStatus: PaymentStatus,
    val description: String? = null,
    val location: String? = null,
    val receiptImagePath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long? = null,
    val isSynced: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    /** OCC version — incremented locally after a successful push, read back from cloud
     *  after a pull to stay in sync. Defaults to 1 for brand-new local records. */
    val version: Long = 1L,
) : Parcelable

/** Type of expense. */
enum class ExpenseType(val displayName: String, val iconName: String) {
    TRAVEL("Travel", "airplane"),
    EQUIPMENT("Equipment", "wrench"),
    MATERIALS("Materials", "package-variant"),
    SERVICES("Services", "account-group"),
    SOFTWARE_LICENSES("Software / Licenses", "application"),
    LABOUR_COSTS("Labour Costs", "hammer"),
    UTILITIES("Utilities", "lightning-bolt"),
    MISCELLANEOUS("Miscellaneous", "dots-horizontal");

    companion object {
        fun fromString(value: String): ExpenseType =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: MISCELLANEOUS
    }
}

/** Payment method. */
enum class PaymentMethod(val displayName: String) {
    CASH("Cash"),
    CREDIT_CARD("Credit Card"),
    BANK_TRANSFER("Bank Transfer"),
    CHEQUE("Cheque");

    companion object {
        fun fromString(value: String): PaymentMethod =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: CASH
    }
}

/** Payment status. */
enum class PaymentStatus(val displayName: String) {
    PAID("Paid"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    REIMBURSED("Reimbursed");

    companion object {
        fun fromString(value: String): PaymentStatus =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: PENDING
    }
}
