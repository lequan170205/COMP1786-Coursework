package com.expensetracker.admin.domain.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** User-facing domain model for a Project. */
@Parcelize
data class Project(
    val projectId: String,
    val projectCode: String,        // user-entered, REQUIRED
    val projectName: String,
    val projectDescription: String, // REQUIRED
    val startDate: Long,
    val endDate: Long,               // REQUIRED
    val projectManager: String,
    val projectStatus: ProjectStatus,
    val projectBudget: Double,
    val specialRequirements: String? = null,
    val clientDepartment: String? = null,
    val createdAt: Long,           // epoch millis — set once at creation time
    val updatedAt: Long,             // epoch millis — updated on every save
    val lastSyncedAt: Long? = null,
    val isSynced: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
) : Parcelable

/** Project status options. */
enum class ProjectStatus(val displayName: String) {
    ACTIVE("Active"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold");

    companion object {
        fun fromString(value: String): ProjectStatus =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: ACTIVE

        fun fromDisplayName(displayName: String): ProjectStatus =
            entries.find { it.displayName.equals(displayName, ignoreCase = true) } ?: ACTIVE
    }
}
