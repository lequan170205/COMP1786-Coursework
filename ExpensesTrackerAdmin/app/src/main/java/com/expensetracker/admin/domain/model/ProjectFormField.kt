package com.expensetracker.admin.domain.model

/**
 * Represents each input field in the project form.
 * Used as a stable key for per-field touch tracking and validation errors.
 */
enum class ProjectFormField {
    PROJECT_CODE,
    PROJECT_NAME,
    DESCRIPTION,
    START_DATE,
    END_DATE,
    MANAGER,
    BUDGET,
}
