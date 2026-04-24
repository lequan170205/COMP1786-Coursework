package com.expensetracker.admin.domain.model

/**
 * Domain model combining a project with its pre-computed total spent amount.
 * Used by the project list screen to display budget progress bars without extra queries.
 *
 * @param project        The project domain model.
 * @param totalSpentUsd  Total USD spent across all non-deleted expenses. Zero if no expenses yet.
 */
data class ProjectWithSpent(
    val project: Project,
    val totalSpentUsd: Double,
)
