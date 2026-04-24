package com.expensetracker.admin.ui.expense

import com.expensetracker.admin.domain.model.ExpenseSortBy
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.domain.model.SortOrder

/**
 * Scoped filter state for expense search within a single project.
 * All fields are optional; a null/default value means "no filter on this dimension".
 */
data class ExpenseFilters(
    val query: String = "",
    val paymentStatus: PaymentStatus? = null,
    val startDate: Long? = null,
    val endDate: Long? = null,
    val amountMin: Double? = null,
    val amountMax: Double? = null,
    val sortBy: ExpenseSortBy = ExpenseSortBy.DATE,
    val sortOrder: SortOrder = SortOrder.DESC,
) {
    /** True when any non-default filter is active (excluding sort if at defaults). */
    val isActive: Boolean
        get() = query.isNotBlank() ||
                paymentStatus != null ||
                startDate != null || endDate != null ||
                amountMin != null || amountMax != null ||
                sortBy != ExpenseSortBy.DATE || sortOrder != SortOrder.DESC
}
