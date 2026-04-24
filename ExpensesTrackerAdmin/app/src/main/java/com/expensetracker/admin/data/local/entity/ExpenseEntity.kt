package com.expensetracker.admin.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * ExpenseEntity – mirrors the Expense Entity from the database schema requirements.
 * Foreign key links each expense to exactly one project.
 * Optional fields (description, location, receiptImagePath, lat/lng) are nullable.
 */
@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["project_id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.CASCADE // deleting a project cascades to its expenses
        )
    ],
    indices = [Index("project_id")]
)
data class ExpenseEntity(

    @PrimaryKey
    @ColumnInfo(name = "id")
    val expenseId: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "project_id")
    val projectId: String, // FK → projects.project_id

    @ColumnInfo(name = "date_of_expense")
    val dateOfExpense: Long, // epoch millis

    @ColumnInfo(name = "amount")
    val amount: Double,

    @ColumnInfo(name = "currency")
    val currency: String = "USD",

    @ColumnInfo(name = "amount_usd")
    val amountUsd: Double? = null,

    @ColumnInfo(name = "expense_type")
    val expenseType: String, // Travel | Equipment | Materials | Services | SoftwareLicenses | LabourCosts | Utilities | Miscellaneous

    @ColumnInfo(name = "payment_method")
    val paymentMethod: String, // Cash | CreditCard | BankTransfer | Cheque

    @ColumnInfo(name = "claimant")
    val claimant: String,

    @ColumnInfo(name = "payment_status")
    val paymentStatus: String, // Paid | Pending | Reimbursed

    // Optional
    @ColumnInfo(name = "description")
    val description: String? = null,

    // Optional
    @ColumnInfo(name = "location")
    val location: String? = null,

    // Optional – path to receipt image stored in app internal storage
    @ColumnInfo(name = "receipt_image_path")
    val receiptImagePath: String? = null,

    // Optional – GPS latitude
    @ColumnInfo(name = "latitude")
    val latitude: Double? = null,

    // Optional – GPS longitude
    @ColumnInfo(name = "longitude")
    val longitude: Double? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),

    // Sync metadata
    @ColumnInfo(name = "last_synced_at")
    val lastSyncedAt: Long? = null,

    @ColumnInfo(name = "is_synced")
    val isSynced: Boolean = false,

    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,

    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long? = null,

    /** Optimistic Concurrency Control version. Incremented by Supabase on every update.
     *  Used by the sync engine to detect conflicts during push: if the pushed version no
     *  longer matches the cloud row, a conflict occurred and server wins. */
    @ColumnInfo(name = "version")
    val version: Long = 1L,
)
