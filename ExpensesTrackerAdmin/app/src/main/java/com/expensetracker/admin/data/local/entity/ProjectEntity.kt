package com.expensetracker.admin.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * ProjectEntity – mirrors the Project Entity from the database schema requirements.
 * All required fields are non-nullable; optional fields are nullable.
 * projectDescription and endDate are REQUIRED (per approved plan).
 */
@Entity(tableName = "projects")
data class ProjectEntity(

    @PrimaryKey
    @ColumnInfo(name = "project_id")
    val projectId: String = UUID.randomUUID().toString(),

    // User-entered alphanumeric code (REQUIRED per specification)
    @ColumnInfo(name = "project_code")
    val projectCode: String,

    @ColumnInfo(name = "project_name")
    val projectName: String,

    // REQUIRED field
    @ColumnInfo(name = "project_description")
    val projectDescription: String,

    @ColumnInfo(name = "start_date")
    val startDate: Long, // epoch millis

    // REQUIRED field
    @ColumnInfo(name = "end_date")
    val endDate: Long, // epoch millis

    @ColumnInfo(name = "project_manager")
    val projectManager: String,

    @ColumnInfo(name = "project_status")
    val projectStatus: String, // Active | Completed | On Hold

    @ColumnInfo(name = "project_budget")
    val projectBudget: Double,

    // Optional
    @ColumnInfo(name = "special_requirements")
    val specialRequirements: String? = null,

    // Optional
    @ColumnInfo(name = "client_department")
    val clientDepartment: String? = null,

    // Audit timestamps (epoch millis)
    @ColumnInfo(name = "created_at")
    val createdAt: Long, // REQUIRED — must be set at insert time

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long, // REQUIRED — updated on every save

    // Sync metadata
    @ColumnInfo(name = "last_synced_at")
    val lastSyncedAt: Long? = null,

    @ColumnInfo(name = "is_synced")
    val isSynced: Boolean = false,

    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,

    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long? = null,
)
