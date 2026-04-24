package com.expensetracker.admin.domain.model

/**
 * Represents each input field in the expense form.
 * Used as a stable key for per-field touch tracking and validation errors.
 */
enum class ExpenseFormField {
    DATE_OF_EXPENSE,
    AMOUNT,
    EXPENSE_TYPE,
    PAYMENT_METHOD,
    CLAIMANT,
    PAYMENT_STATUS,
}
