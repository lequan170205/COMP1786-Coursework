package com.expensetracker.admin.domain.model

import com.expensetracker.admin.data.local.entity.ExpenseEntity

/** Maps between the database entity and the domain model. */
object ExpenseMapper {

    fun ExpenseEntity.toDomain(): Expense = Expense(
        expenseId = expenseId,
        projectId = projectId,
        dateOfExpense = dateOfExpense,
        amount = amount,
        currency = currency,
        amountUsd = amountUsd,
        expenseType = ExpenseType.fromString(expenseType),
        paymentMethod = PaymentMethod.fromString(paymentMethod),
        claimant = claimant,
        paymentStatus = PaymentStatus.fromString(paymentStatus),
        description = description,
        location = location,
        receiptImagePath = receiptImagePath,
        latitude = latitude,
        longitude = longitude,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastSyncedAt = lastSyncedAt,
        isSynced = isSynced,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
        version = version,
    )

    fun Expense.toEntity(): ExpenseEntity = ExpenseEntity(
        expenseId = expenseId,
        projectId = projectId,
        dateOfExpense = dateOfExpense,
        amount = amount,
        currency = currency,
        amountUsd = amountUsd,
        expenseType = expenseType.name,
        paymentMethod = paymentMethod.name,
        claimant = claimant,
        paymentStatus = paymentStatus.name,
        description = description,
        location = location,
        receiptImagePath = receiptImagePath,
        latitude = latitude,
        longitude = longitude,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastSyncedAt = lastSyncedAt,
        isSynced = isSynced,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
        version = version,
    )
}
