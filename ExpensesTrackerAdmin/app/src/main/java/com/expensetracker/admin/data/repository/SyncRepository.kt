package com.expensetracker.admin.data.repository

import android.content.Context
import android.util.Log
import com.expensetracker.admin.data.local.dao.ExpenseDao
import com.expensetracker.admin.data.local.dao.ProjectDao
import com.expensetracker.admin.data.local.entity.ExpenseEntity
import com.expensetracker.admin.data.local.entity.ProjectEntity
import com.expensetracker.admin.domain.model.Expense
import com.expensetracker.admin.domain.model.ExpenseMapper.toDomain
import com.expensetracker.admin.domain.model.ExpenseMapper.toEntity
import com.expensetracker.admin.domain.model.ExpenseType
import com.expensetracker.admin.domain.model.PaymentMethod
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectMapper.toDomain
import com.expensetracker.admin.domain.model.ProjectMapper.toEntity
import com.expensetracker.admin.domain.model.SyncProgress
import com.expensetracker.admin.util.NetworkMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

/**
 * Maps the Room Project entity to the Supabase REST row shape.
 * Column names match the SQL schema (snake_case).
 */
@Serializable
@Suppress("PropertyName")
internal data class SupabaseProjectRow(
    val id: String,
    val project_code: String,
    val project_name: String,
    val project_description: String,
    val start_date: Long,
    val end_date: Long,
    val project_manager: String,
    val project_status: String,
    val project_budget: Double,
    val special_requirements: String?,
    val client_department: String?,
    val created_at: Long,
    val updated_at: Long,
    val is_deleted: Boolean = false,
    val deleted_at: Long? = null,
)

/**
 * Maps the Room Expense entity to the Supabase REST row shape.
 */
@Serializable
@Suppress("PropertyName")
internal data class SupabaseExpenseRow(
    // Required – expense UUID (must be present or the row is invalid)
    val id: String,
    // Required – FK to the parent project
    val project_id: String,
    // Required – date of expense as epoch millis
    val date_of_expense: Long,
    // Required – monetary amount
    val amount: Double,
    // Optional – currency code. Default "USD" only applies if the cloud column is absent.
    val currency: String = "USD",
    // Optional – USD-converted amount written by the User App. Defaults to amount
    // (i.e. treat as USD) if the cloud column is absent or null.
    val amount_usd: Double? = null,
    // Required – expense category. Falls back to MISCELLANEOUS if null/absent.
    val expense_type: String? = null,
    // Required – payment method. Falls back to CASH if null/absent.
    val payment_method: String? = null,
    // Required – claimant name. Falls back to "Unknown" if null/absent.
    val claimant: String? = null,
    // Required – payment status. Falls back to PENDING if null/absent.
    val payment_status: String? = null,
    // Optional
    val description: String? = null,
    // Optional
    val location: String? = null,
    // Optional – Supabase Storage URL or null
    val receipt_image_path: String? = null,
    // Optional
    val latitude: Double? = null,
    // Optional
    val longitude: Double? = null,
    // Required – created timestamp as epoch millis
    val created_at: Long,
    // Required – updated timestamp as epoch millis
    val updated_at: Long,
    // Optional – defaults to false so rows without this column never crash the query
    val is_deleted: Boolean = false,
    // Optional – Unix ms timestamp when the expense was soft-deleted
    val deleted_at: Long? = null,
    // Optional – OCC version. Incremented by Supabase on every update. New rows default to 1.
    val version: Long = 1L,
)

@Singleton
class SyncRepository @Inject constructor(
    private val projectDao: ProjectDao,
    private val expenseDao: ExpenseDao,
    private val projectRepository: ProjectRepository,
    private val expenseRepository: ExpenseRepository,
    private val networkMonitor: NetworkMonitor,
    private val supabaseClient: SupabaseClient,
    private val storage: Storage,
    @ApplicationContext private val context: Context,
) {
    /**
     * All Supabase Postgrest calls use this accessor.
     *
     * Auth strategy: the SupabaseClient is initialized with the publishable anon key, then
     * the Auth plugin attaches the signed-in admin user's JWT to Postgrest and Storage requests.
     * Access is granted by RLS policies that trust the admin role claim in the JWT.
     *
     * Pushes (INSERT/UPDATE) use OCC (version field) to avoid overwriting concurrent
     * User App edits. Pulls succeed for admin users because RLS explicitly allows them.
     */
    private val postgrest get() = supabaseClient.pluginManager.getPlugin(Postgrest)

    companion object {
        private const val CHUNK_SIZE = 50
        private const val TAG = "SyncRepository"
    }

    /**
     * Full bidirectional sync:
     *   Step 1 — Push all unsynced projects → Supabase.
     *   Step 2 — Push all unsynced expenses → Supabase.
     *   Step 3 — Push soft-deleted items to Supabase (sets is_deleted=true).
     *   Step 4 — Pull new/edited expenses from Supabase (user app → admin app).
     *
     * Push failures abort the entire operation. Pull failures are non-critical —
     * they are logged but do not abort.
     */
    fun syncAllProjects(): Flow<SyncProgress> = flow {
        if (!networkMonitor.isNetworkAvailable()) {
            emit(SyncProgress.NoNetwork)
            return@flow
        }

        // ── Step 1: Push unsynced projects (chunked by 50) ──────────
        val unsyncedProjects = projectRepository.getUnsyncedProjects()
        val totalProjects = unsyncedProjects.size
        var projectIndex = 0
        var pushedProjectCount = 0

        unsyncedProjects.chunked(CHUNK_SIZE).forEach { chunk ->
            chunk.forEach { project ->
                projectIndex++
                val projectRow = project.toSupabaseRow()
                val uploadResult = uploadProjectRow(projectRow)
                if (uploadResult.isFailure) {
                    emit(SyncProgress.Error(
                        "Failed to sync project ${project.projectCode}: " +
                            uploadResult.exceptionOrNull()?.message
                    ))
                    return@flow
                }
                projectRepository.markAsSynced(project.projectId, System.currentTimeMillis())
                pushedProjectCount++
                emit(SyncProgress.SyncingProject(project, projectIndex, totalProjects))
            }
        }

        // ── Step 2: Push unsynced expenses (chunked by 50) with OCC ────
        // Uses .eq("version", localVersion) as the OCC filter. If the User App has
        // already incremented the cloud version, Supabase silently updates 0 rows and
        // the conflict is detected via the RETURNING payload — Server Wins.

        // ── Phase 1: Media Upload (receipt images) ─────────────────────────────────
        // Enforces STRICT ordering: upload file to Storage FIRST, get HTTP URL, then push DB.
        // If upload fails we MUST NOT push the DB row — pushing a raw local file path
        // to Supabase would permanently break the cloud record (no recovery).
        val unsyncedExpenses = expenseRepository.getAllUnsyncedExpenses()
        val totalExpenses = unsyncedExpenses.size
        var expenseIndex = 0
        var pushedExpenseCount = 0
        val conflictedIds = mutableListOf<String>()

        unsyncedExpenses.chunked(CHUNK_SIZE).forEach { chunk ->
            for (expense in chunk) {
                expenseIndex++
                emit(SyncProgress.SyncingExpense(expense, expenseIndex, totalExpenses))

                // ── Phase 1a: Upload receipt to Supabase Storage ──────────────────────
                // Upload if receiptImagePath is a local file. Skip if null/blank or already a cloud path
                // (relative storage path — either uploaded in a previous sync or from the User App).
                var uploadFailed = false
                // Upload local files only (not null/blank and not already a cloud path).
                // Cloud URLs (already uploaded in a previous sync) skip upload — nothing to do.
                val hasLocalReceipt = !expense.receiptImagePath.isNullOrBlank() && !isCloudReceiptPath(expense.receiptImagePath)

                val uploadedReceiptUrl: String? = if (hasLocalReceipt) {
                    val receiptPath = expense.receiptImagePath!! // Safe here because hasLocalReceipt already ruled out null/blank.
                    emit(SyncProgress.UploadingReceipt(receiptPath, expense.expenseId))
                    val url = uploadReceiptImage(expense)
                    if (url == null) {
                        Log.e(TAG, "RECEIPT UPLOAD FAILED for ${expense.expenseId}. " +
                            "Skipping DB push — will retry on next sync.")
                        uploadFailed = true
                    }
                    url
                } else {
                    // No local file to upload, or the path already points to cloud storage.
                    null
                }

                // ── Phase 1b: DB Push (only if upload succeeded or no receipt needed) ─────
                if (uploadFailed) {
                    // Upload failed — do NOT push to DB. Expense stays unsynced locally.
                    // Next sync round will retry the upload.
                    continue  // skip to next expense in chunk
                }

                // ── Phase 2: OCC Database Push ──────────────────────────────────────
                val expenseRow = expense.toSupabaseRow(uploadedReceiptUrl)
                val pushResult = pushExpenseRowWithOCC(expenseRow)

                when (pushResult) {
                    is PushResult.Success -> {
                        // Supabase incremented version; write the new version back locally
                        expenseDao.updateVersionAfterPush(
                            expenseId = expense.expenseId,
                            version = pushResult.newVersion,
                            syncedAt = System.currentTimeMillis(),
                        )
                        pushedExpenseCount++
                        // ── Phase 3 & 4: URL Resolution + Local Cleanup ───────────────
                        // Only run if a file was actually uploaded and a relative path was obtained.
                        if (uploadedReceiptUrl != null) {
                            val localPath = expense.receiptImagePath
                            if (!localPath.isNullOrBlank() && !isCloudReceiptPath(localPath)) {
                                deleteLocalReceiptFile(localPath)
                            }
                            // Update only the receipt path so the synced/version metadata above is preserved.
                            expenseDao.updateReceiptPath(expense.expenseId, uploadedReceiptUrl)
                            Log.d(TAG, "Receipt sync complete for ${expense.expenseId}: " +
                                "file deleted locally, Room updated with storage path")
                        }
                    }
                    is PushResult.Conflict -> {
                        // Version mismatch — User App updated the cloud row first. Server Wins.
                        // Do NOT mark as synced; local changes are discarded.
                        conflictedIds.add(expense.expenseId)
                        Log.w(TAG, "OCC conflict for expense ${expense.expenseId}: " +
                            "cloud version already incremented by User App. " +
                            "Discarding local changes (Server Wins).")
                    }
                    is PushResult.Error -> {
                        // Network or schema error — log and continue; non-critical.
                        Log.e(TAG, "Failed to push expense ${expense.expenseId}: ${pushResult.message}")
                    }
                }
            }
        }

        // ── HALT on conflict — do NOT proceed to pull ──────────────────
        // The ViewModel receives ConflictDetected, shows the blocking dialog,
        // and resumes by calling pullAfterConflict(). This prevents the sync
        // from silently overwriting the Admin's local edits without consent.
        if (conflictedIds.isNotEmpty()) {
            Log.w(TAG, "Halting sync: ${conflictedIds.size} OCC conflict(s) detected. " +
                "Emitting ConflictDetected. UI will show blocking dialog.")
            emit(
                SyncProgress.ConflictDetected(
                    conflictedIds = conflictedIds,
                    pushedProjectCount = pushedProjectCount,
                    pushedExpenseCount = pushedExpenseCount,
                ),
            )
            return@flow  // ← HALT: pull phase will run after user resolves the dialog
        }

        // ── Step 3: Push soft-deleted items to Supabase ──────────────
        // Fetch items that need to be soft-deleted on Supabase BEFORE pushing,
        // so the count reflects items that existed before this sync round.
        val softDeletedProjects = projectRepository.getSoftDeletedProjects()
        val softDeletedExpenses = expenseRepository.getSoftDeletedExpenses()

        // Push counts tracked separately so the Success event accurately reports
        // what was inserted/updated vs what was deleted — never conflate the two.
        val pushedDeletedProjects = syncSoftDeletedProjects(softDeletedProjects)
        val pushedDeletedExpenses = syncSoftDeletedExpenses(softDeletedExpenses)

        // ── Step 4: Pull projects from Supabase ─────────────────────
        // Crucial: projects MUST exist locally before expenses are pulled, because expenses
        // have a foreign-key dependency on projects. This restores state on fresh installs
        // where the local DB is empty and every cloud project is an INSERT.
        val (pulledProjectCount, _) = pullProjectsFromSupabase(
            onProject = { current, total, project ->
                emit(SyncProgress.PullingProject(project, current, total))
            },
        )

        // ── Step 5: Pull expenses from Supabase ──────────────────────
        val (pulledExpenseCount, _) = pullExpensesFromSupabase(
            onExpense = { current, total, expense ->
                emit(SyncProgress.PullingExpense(expense, current, total))
            },
            onReceipt = { expenseId ->
                emit(SyncProgress.PullingReceipt(expenseId))
            },
        )

        emit(SyncProgress.Success(
            pushedProjectCount = pushedProjectCount,
            pushedExpenseCount = pushedExpenseCount,
            pulledProjectCount = pulledProjectCount,
            pulledExpenseCount = pulledExpenseCount,
            pushedDeletedProjects = pushedDeletedProjects,
            pushedDeletedExpenses = pushedDeletedExpenses,
            conflictedExpenseIds = conflictedIds,
        ))
    }.flowOn(Dispatchers.IO)

    // ─── Push helpers ────────────────────────────────────────────────

    private suspend fun uploadProjectRow(row: SupabaseProjectRow): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                postgrest["projects"].upsert(row)
                Unit
            }
        }

    private suspend fun uploadExpenseRow(row: SupabaseExpenseRow): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                postgrest["expenses"].upsert(row)
                Unit
            }
        }

    /**
     * Result of a version-aware expense push attempt.
     * Distinguishes between a clean success, an OCC conflict, and a non-conflict error.
     */
    private sealed class PushResult {
        /** Supabase accepted the row. Contains the incremented version assigned by the DB. */
        data class Success(val newVersion: Long) : PushResult()
        /** OCC filter matched 0 rows — the User App already updated the cloud row.
         *  Server Wins: local changes are discarded, no re-push attempted. */
        data object Conflict : PushResult()
        /** A real error occurred (network, schema, etc.). Not a conflict. */
        data class Error(val message: String) : PushResult()
    }

    data class ConflictResumeResult(
        val pulledProjectCount: Int,
        val pulledExpenseCount: Int,
        val pushedDeletedProjects: Int,
        val pushedDeletedExpenses: Int,
    )

    /**
     * Pushes a single expense row with Optimistic Concurrency Control using an atomic
     * update-then-insert-or-confirm pattern compatible with supabase-kt's Postgrest API.
     *
     * Step 1 — Atomic UPDATE: attempt to update the row WHERE id = :id AND version = :localVersion.
     *           Supabase natively handles the strict numeric equality. If the cloud version matches,
     *           the update succeeds and RETURNING gives us the incremented row.
     *           If the cloud version has moved on (User App beat us), Supabase updates 0 rows.
     *
     * Step 2 — Evaluate result:
     *           - updateResult is NOT empty → Success. Return the cloud's incremented version.
     *           - updateResult IS empty    → the version filter missed. Determine why below.
     *
     * Step 3 — Check if the ID even exists on the cloud:
     *           - It doesn't     → brand-new offline record never pushed before. INSERT it.
     *           - It does        → version mismatch means a TRUE CONFLICT. Server Wins.
     *
     * Requires Supabase DB trigger on the expenses table to increment `version`
     * on every INSERT or UPDATE, e.g.:
     *   CREATE TRIGGER expenses_version_bump
     *     BEFORE INSERT OR UPDATE ON expenses
     *     FOR EACH ROW EXECUTE FUNCTION bump_version();
     *   CREATE OR REPLACE FUNCTION bump_version() RETURNS trigger AS $$
     *   BEGIN NEW.version := COALESCE(OLD.version, 0) + 1; RETURN NEW; END;
     *   $$ LANGUAGE plpgsql;
     */
    private suspend fun pushExpenseRowWithOCC(row: SupabaseExpenseRow): PushResult =
        withContext(Dispatchers.IO) {
            try {
                // ── Step 1: Atomic UPDATE with strict OCC filter ─────────────────────
                // Supabase updates 0 rows if version != localVersion (conflict).
                // We set updated_at=now explicitly so the DB trigger's version bump also
                // advances updated_at — this is what the pull-phase timestamp check relies on.
                Log.d(TAG, "┌─ pushExpenseRowWithOCC: ${row.id}")
                Log.d(TAG, "│  local: version=${row.version}, updated_at=${row.updated_at}")

                val updatedRows: List<SupabaseExpenseRow> = try {
                    postgrest["expenses"]
                        .update({
                            set("project_id", row.project_id)
                            set("date_of_expense", row.date_of_expense)
                            set("amount", row.amount)
                            set("currency", row.currency)
                            set("amount_usd", row.amount_usd)
                            set("expense_type", row.expense_type)
                            set("payment_method", row.payment_method)
                            set("claimant", row.claimant)
                            set("payment_status", row.payment_status)
                            set("description", row.description)
                            set("location", row.location)
                            set("receipt_image_path", row.receipt_image_path)
                            set("latitude", row.latitude)
                            set("longitude", row.longitude)
                            set("updated_at", System.currentTimeMillis())  // advance updated_at so pull detects it
                            set("is_deleted", row.is_deleted)
                            set("deleted_at", row.deleted_at)
                            // version is NOT set here — let the DB trigger increment it
                        }) {
                            filter { eq("id", row.id) }
                            filter { eq("version", row.version) }
                            select()  // sets returning=Representation so RETURNING rows are included
                        }
                        .decodeList<SupabaseExpenseRow>()
                } catch (e: Exception) {
                    Log.e(TAG, "│  ✗ EXCEPTION during update call: ${e::class.simpleName}: ${e.message}")
                    Log.e(TAG, "│  ↳ Supabase HTTP call threw before we could inspect the result. Treating as error.", e)
                    throw e  // re-throw so the outer catch fires
                }

                Log.d(TAG, "│  update() returned ${updatedRows.size} row(s)")

                // ── Step 2: Update succeeded → Success ─────────────────────────────────
                if (updatedRows.isNotEmpty()) {
                    val newVersion = updatedRows.first().version
                    val newUpdatedAt = updatedRows.first().updated_at
                    Log.d(TAG, "│  ✓ UPDATE accepted. new version=$newVersion, new updated_at=$newUpdatedAt")
                    Log.d(TAG, "└─ → PushResult.Success($newVersion)")
                    return@withContext PushResult.Success(newVersion)
                }

                // ── Step 3: Update missed (0 rows) — determine why ───────────────────
                // Either (a) ID doesn't exist yet (new offline record) or (b) version mismatch (conflict).
                Log.d(TAG, "│  update() hit 0 rows. Fetching to disambiguate...")

                val cloudRows: List<SupabaseExpenseRow> = try {
                    postgrest["expenses"]
                        .select {
                            filter { eq("id", row.id) }
                        }
                        .decodeList<SupabaseExpenseRow>()
                } catch (e: Exception) {
                    Log.e(TAG, "│  ✗ EXCEPTION during conflict-check select: ${e::class.simpleName}: ${e.message}")
                    Log.e(TAG, "│  ↳ Could not fetch cloud row. Treating as error.", e)
                    throw e
                }

                Log.d(TAG, "│  conflict-check select() returned ${cloudRows.size} row(s)")

                if (cloudRows.isNullOrEmpty()) {
                    // Case A: ID doesn't exist on cloud — brand-new offline record. INSERT it.
                    Log.d(TAG, "│  → ID not found on cloud: inserting as new record")

                    val insertedRows: List<SupabaseExpenseRow> = try {
                        postgrest["expenses"]
                            .insert(row) { select() }
                            .decodeList<SupabaseExpenseRow>()
                    } catch (e: Exception) {
                        Log.e(TAG, "│  ✗ EXCEPTION during insert: ${e::class.simpleName}: ${e.message}")
                        Log.e(TAG, "│  ↳ Insert call threw. Treating as error.", e)
                        throw e
                    }

                    val insertedVersion = insertedRows.firstOrNull()?.version
                    Log.d(TAG, "│  insert() returned ${insertedRows.size} row(s), version=$insertedVersion")
                    Log.d(TAG, "└─ → PushResult.Success(${insertedVersion ?: 1L})")
                    return@withContext PushResult.Success(insertedVersion ?: 1L)
                }

                // Case B: ID exists on cloud but version mismatched → TRUE CONFLICT. Server Wins.
                val cloudVersion = cloudRows.first().version
                val cloudUpdatedAt = cloudRows.first().updated_at
                Log.w(TAG, "│  ✗ TRUE CONFLICT: cloud version=$cloudVersion (updated_at=$cloudUpdatedAt), " +
                    "local version=${row.version} (updated_at=${row.updated_at})")
                Log.w(TAG, "│  ↳ The User App edited this record after our last sync. Server Wins.")
                Log.d(TAG, "└─ → PushResult.Conflict")
                return@withContext PushResult.Conflict

            } catch (e: Exception) {
                Log.e(TAG, "│  ✗ UNHANDLED EXCEPTION in pushExpenseRowWithOCC(${row.id}): " +
                    "${e::class.simpleName}: ${e.message}", e)
                Log.d(TAG, "└─ → PushResult.Error(...)")
                return@withContext PushResult.Error(e.message ?: "Unknown error")
            }
        }

    /**
     * Force-pushes a list of expense IDs that the Admin resolved to keep locally.
     * Called ONLY from the ViewModel after the Admin chooses to keep the local version in the
     * conflict dialog.
     *
     * Strategy: fetch the latest cloud row, advance local version to (cloudVersion + 1),
     * then push with that bumped version so the DB trigger increments to (cloudVersion + 2)
     * — this guarantees the Admin's row overtakes whatever the User App wrote.
     *
     * @param expenseIds Expense IDs to force-push.
     * @param onExpense Called per expense for progress UI.
     * @param onReceipt Called per receipt download for progress UI.
     * @return Pair(pushed count, failed count).
     */
    suspend fun forcePushConflicts(
        expenseIds: List<String>,
        onExpense: suspend (current: Int, total: Int, expenseId: String) -> Unit,
        onReceipt: suspend (expenseId: String) -> Unit,
    ): Pair<Int, Int> {
        var pushed = 0
        var failed = 0
        val total = expenseIds.size

        // Using plain for-loop (not forEach/forEachIndexed) so 'continue' works naturally.
        // Wrapping body in run{} is NOT needed since there are no lambdas in this loop body.
        for (idx in expenseIds.indices) {
            val expenseId = expenseIds[idx]
            onExpense(idx + 1, total, expenseId)
            try {
                // 1. Fetch the latest cloud row
                val cloudRows = postgrest["expenses"]
                    .select { filter { eq("id", expenseId) } }
                    .decodeList<SupabaseExpenseRow>()

                if (cloudRows.isNullOrEmpty()) {
                    Log.w(TAG, "forcePushConflicts: ${'$'}{expenseId} not found on cloud - skipping")
                    failed++
                    continue
                }
                val cloudRow = cloudRows.first()

                // 2. Read the expense from local Room
                val local = expenseDao.getExpenseById(expenseId)
                if (local == null) {
                    Log.w(TAG, "forcePushConflicts: ${'$'}{expenseId} not found locally - skipping")
                    failed++
                    continue
                }

                // 3. Bump local version to (cloudVersion + 1) so our push overtakes the User App
                val bumpedVersion = cloudRow.version + 1
                Log.d(TAG, "forcePushConflicts: bumping ${'$'}{expenseId} localVersion=${'$'}{local.version} -> ${'$'}{bumpedVersion} (cloudVersion=${'$'}{cloudRow.version})")

                // 4. Update local Room so the next regular sync sees the correct version
                expenseDao.updateVersionAfterPush(expenseId, bumpedVersion, System.currentTimeMillis())

                // 5. Re-fetch with the bumped version to build the row
                val bumpedLocal = expenseDao.getExpenseById(expenseId)!!

                // 6. Phase 1: Upload receipt to Supabase Storage (strict ordering)
                // Upload local files only. Cloud URLs skip upload.
                var uploadedReceiptUrl: String? = null
                var uploadFailed = false
                if (!isCloudReceiptPath(bumpedLocal.receiptImagePath)) {
                    val url = uploadReceiptImage(bumpedLocal.toDomain())
                    if (url == null) {
                        Log.e(TAG, "forcePushConflicts: RECEIPT UPLOAD FAILED for ${'$'}{expenseId}. Skipping force-push.")
                        uploadFailed = true
                    } else {
                        uploadedReceiptUrl = url
                        onReceipt(expenseId)
                    }
                } else if (!bumpedLocal.receiptImagePath.isNullOrBlank()) {
                    // Cloud URL — already uploaded, just trigger receipt progress indicator
                    onReceipt(expenseId)
                }

                // 7. Phase 2: DB Push (only if upload succeeded or no receipt needed)
                if (uploadFailed) {
                    failed++
                    continue  // skip to next expenseId
                }

                // 8. Build and force-push the row
                val row = bumpedLocal.toDomain().toSupabaseRow(uploadedReceiptUrl)
                val forceRow = SupabaseExpenseRow(
                    id = row.id,
                    project_id = row.project_id,
                    date_of_expense = row.date_of_expense,
                    amount = row.amount,
                    currency = row.currency,
                    amount_usd = row.amount_usd,
                    expense_type = row.expense_type,
                    payment_method = row.payment_method,
                    claimant = row.claimant,
                    payment_status = row.payment_status,
                    description = row.description,
                    location = row.location,
                    receipt_image_path = row.receipt_image_path,
                    latitude = row.latitude,
                    longitude = row.longitude,
                    created_at = row.created_at,
                    updated_at = System.currentTimeMillis(),
                    is_deleted = row.is_deleted,
                    deleted_at = row.deleted_at,
                    // Bypass OCC: bump to cloudVersion+1, DB trigger increments to cloudVersion+2.
                    // Using id-only filter - no version constraint.
                    version = bumpedVersion,
                )
                postgrest["expenses"]
                    .update({
                        set("project_id", forceRow.project_id)
                        set("date_of_expense", forceRow.date_of_expense)
                        set("amount", forceRow.amount)
                        set("currency", forceRow.currency)
                        set("amount_usd", forceRow.amount_usd)
                        set("expense_type", forceRow.expense_type)
                        set("payment_method", forceRow.payment_method)
                        set("claimant", forceRow.claimant)
                        set("payment_status", forceRow.payment_status)
                        set("description", forceRow.description)
                        set("location", forceRow.location)
                        set("receipt_image_path", forceRow.receipt_image_path)
                        set("latitude", forceRow.latitude)
                        set("longitude", forceRow.longitude)
                        set("updated_at", forceRow.updated_at)
                        set("is_deleted", forceRow.is_deleted)
                        set("deleted_at", forceRow.deleted_at)
                        set("version", forceRow.version)
                    }) {
                        // Bypass OCC: match on id ONLY - no version filter
                        filter { eq("id", forceRow.id) }
                        select()
                    }
                    .decodeList<SupabaseExpenseRow>()

                Log.d(TAG, "forcePushConflicts: ${'$'}{expenseId} force-pushed successfully")
                pushed++

                // Phase 3 & 4: URL Resolution + Local Cleanup
                if (uploadedReceiptUrl != null) {
                    val localPath = bumpedLocal.receiptImagePath
                    if (!localPath.isNullOrBlank() && !isCloudReceiptPath(localPath)) {
                        deleteLocalReceiptFile(localPath)
                    }
                    expenseDao.updateReceiptPath(expenseId, uploadedReceiptUrl)
                    Log.d(TAG, "forcePushConflicts: cleanup complete for ${'$'}{expenseId}")
                }

            } catch (e: Exception) {
                Log.e(TAG, "forcePushConflicts: ${'$'}{expenseId} failed: ${'$'}{e::class.simpleName}: ${'$'}{e.message}", e)
                failed++
            }
        }

        Log.d(TAG, "forcePushConflicts complete: pushed=${'$'}pushed failed=${'$'}failed")
        return Pair(pushed, failed)
    }

    /**
     * Pull phase run after the Admin resolves the conflict dialog.
     * Called by the ViewModel after either:
     *   (a) Admin accepts the server version → normal pull overwrites local conflicted records
     *   (b) Admin keeps the local version → force-push already ran; pull cleans up any remaining drift
     *
     * Emits its own PullingProject / PullingExpense / PullingReceipt events
     * so the ViewModel receives a unified stream without needing a separate collector.
     */
    /**
     * Pull phase run after the Admin resolves the conflict dialog.
     * Called by the ViewModel after either:
     *   (a) Admin accepts the server version → normal pull overwrites local conflicted records
     *   (b) Admin keeps the local version → force-push already ran; pull cleans up any remaining drift
     *
     * @param conflictedExpenseIds IDs of expenses that were in OCC conflict. These have
     *                            isSynced=false from the original conflict. We MUST reset
     *                            isSynced=true and lastSyncedAt=0L BEFORE pulling so the
     *                            pending-edit guard in pullExpensesFromSupabase does not skip
     *                            the pull — otherwise the stale conflicted row stays in Room
     *                            and the same conflict fires on the next sync (infinite loop).
     * @param onProject Progress callback for project pull.
     * @param onExpense Progress callback for expense pull.
     * @param onReceipt Progress callback for receipt download.
     * @return Counts for the resumed sync session after conflict resolution.
     */
    suspend fun pullAfterConflict(
        conflictedExpenseIds: List<String>,
        onProject: suspend (current: Int, total: Int, project: Project) -> Unit,
        onExpense: suspend (current: Int, total: Int, expense: Expense) -> Unit,
        onReceipt: suspend (expenseId: String) -> Unit,
    ): ConflictResumeResult {
        // ── FIX: Reset isSynced=true BEFORE pulling ────────────────────────────
        // When the Admin accepts the server version, conflicted rows have isSynced=false
        // (set during the original OCC conflict detection). The pending-edit guard
        // (!local.isSynced) in pullExpensesFromSupabase would skip those rows entirely,
        // leaving the stale conflicted record in Room → same conflict on every subsequent
        // sync (infinite loop).
        //
        // By setting isSynced=true and lastSyncedAt=0L:
        //   - The pending-edit guard is bypassed (local.isSynced == true).
        //   - The cloud's updated_at (always ≥ 1ms epoch) compares as strictly newer
        //     than 0, so the timestamp guard (cloudMs > 0) correctly overwrites
        //     the local row with the server state.
        //
        // Using 0L is intentional — NOT System.currentTimeMillis(). If we used "now",
        // the local lastSyncedAt would be ≥ cloud.updated_at in fast-clocked environments,
        // making the cloud appear NOT newer, and the pull would skip the overwrite.
        if (conflictedExpenseIds.isNotEmpty()) {
            expenseDao.markSynced(conflictedExpenseIds, syncedAt = 0L)
            Log.d(TAG, "pullAfterConflict: reset isSynced=true, lastSyncedAt=0L " +
                "for ${conflictedExpenseIds.size} conflicted expenses before pulling server state")
        }

        // Push soft-deleted items that may have accumulated while the sync was paused
        val softDeletedProjects = projectRepository.getSoftDeletedProjects()
        val softDeletedExpenses = expenseRepository.getSoftDeletedExpenses()
        val pushedDeletedProjects = syncSoftDeletedProjects(softDeletedProjects)
        val pushedDeletedExpenses = syncSoftDeletedExpenses(softDeletedExpenses)

        val (pulledProjectCount, _) = pullProjectsFromSupabase(onProject)
        val (pulledExpenseCount, _) = pullExpensesFromSupabase(onExpense, onReceipt)
        return ConflictResumeResult(
            pulledProjectCount = pulledProjectCount,
            pulledExpenseCount = pulledExpenseCount,
            pushedDeletedProjects = pushedDeletedProjects,
            pushedDeletedExpenses = pushedDeletedExpenses,
        )
    }

    /**
     * Normalizes legacy/public receipt references to the Storage object key stored in the bucket.
     *
     * Supported inputs:
     *   1. `expense-id/receipt.jpg`                         → unchanged
     *   2. `receipts/expense-id/receipt.jpg`               → strips leading bucket folder
     *   3. `uuid_receipt.jpg`                              → unchanged (legacy admin format)
     *   4. `https://.../storage/v1/object/public/...`      → extracts object key
     */
    private fun normalizeReceiptObjectPath(path: String?): String? {
        if (path.isNullOrBlank()) return null

        val withoutQuery = path.substringBefore("?")
        val publicPrefix = "/storage/v1/object/public/receipts/"
        val authPrefix = "/storage/v1/object/authenticated/receipts/"
        val signedPrefix = "/storage/v1/object/sign/receipts/"

        return when {
            withoutQuery.contains(publicPrefix) ->
                withoutQuery.substringAfter(publicPrefix)
            withoutQuery.contains(authPrefix) ->
                withoutQuery.substringAfter(authPrefix)
            withoutQuery.contains(signedPrefix) ->
                withoutQuery.substringAfter(signedPrefix)
            withoutQuery.startsWith("receipts/") ->
                withoutQuery.removePrefix("receipts/")
            else -> withoutQuery
        }
    }

    /**
     * Returns true if `path` is a cloud-hosted receipt that needs downloading.
     * Handles three formats from Supabase:
     *   1. Full HTTP URL  (e.g. "https://...")           — old User App format
     *   2. Relative path (e.g. "receipts/abc123.jpg")  — new User App format
     *
     * Returns false for:
     *   - null / blank
     *   - Local file paths (/data/..., file://..., content://...)
     */
    private fun isCloudReceiptPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        // Local file paths — no download needed
        if (path.startsWith("/data/") || path.startsWith("file://") ||
            path.startsWith("content://")) return false
        // Cloud-hosted (HTTP URL or relative path) — needs download
        return true
    }

    private suspend fun uploadReceiptImage(expense: Expense): String? =
        withContext(Dispatchers.IO) {
            val rawPath = expense.receiptImagePath ?: return@withContext null
            // Strip Android's "file://" URI prefix if present, leaving the absolute path.
            // java.io.File() cannot read a path that still has the "file:/" prefix.
            val localPath = rawPath
                .removePrefix("file://")
                .removePrefix("file:///")  // triple-slash from Uri.toString() on absolute path
            try {
                val fileName = "${expense.expenseId}/receipt.jpg"
                val bytes = java.io.File(localPath).readBytes()
                val bucket = storage["receipts"]
                // upsert=true: safe to retry — if the file already exists from a previous
                // failed attempt, this overwrites it idempotently rather than failing with
                // "resource already exists".
                bucket.upload(fileName, bytes, upsert = true)
                Log.d(TAG, "uploadReceiptImage: uploaded ${localPath} → ${fileName}")
                return@withContext fileName
            } catch (e: Exception) {
                Log.e(TAG, "uploadReceiptImage: failed to upload ${localPath}: ${e::class.simpleName}: ${e.message}", e)
                null
            }
        }

    /**
     * Deletes a locally-captured receipt image file from internal storage.
     * Called ONLY after a successful sync (push + pull both confirmed) to reclaim disk space.
     * Safe to call even if the file has already been deleted or doesn't exist —
     * `delete()` returns false in that case with no exception.
     *
     * @param localPath The absolute path to the local file (e.g. filesDir/receipts/uuid.jpg).
     * @return true if the file was deleted, false if it didn't exist or couldn't be deleted.
     */
    private fun deleteLocalReceiptFile(localPath: String): Boolean {
        // Guard: only delete actual local files. A cloud URL would fail File().delete() silently.
        if (localPath.isBlank() || isCloudReceiptPath(localPath)) return false
        return try {
            val deleted = java.io.File(localPath).delete()
            if (deleted) {
                Log.d(TAG, "deleteLocalReceiptFile: deleted $localPath")
            } else {
                Log.w(TAG, "deleteLocalReceiptFile: file not found or locked: $localPath")
            }
            deleted
        } catch (e: Exception) {
            Log.e(TAG, "deleteLocalReceiptFile: failed to delete $localPath: ${e.message}", e)
            false
        }
    }

    /**
     * Push soft-deleted projects to Supabase so the user app sees them as deleted.
     * Uses upsert with is_deleted=true. Returns the count of successfully pushed deletions.
     *
     * @param projects Pre-fetched list of soft-deleted projects from getSoftDeletedProjects().
     *                Passing the list in (rather than fetching inside) allows the caller to
     *                report accurate counts in the SyncProgress.Success event.
     */
    private suspend fun syncSoftDeletedProjects(projects: List<Project>): Int {
        var pushed = 0
        projects.forEach { project ->
            val row = project.toSupabaseRow()
            val result = runCatching {
                postgrest["projects"].upsert(row)
            }
            if (result.isSuccess) {
                // Mark as synced so we don't push again on the next sync
                projectRepository.markAsSynced(project.projectId, System.currentTimeMillis())
                pushed++
                Log.d(TAG, "Soft-deleted project ${project.projectId} on Supabase")
            } else {
                Log.e(TAG, "Failed to soft-delete project ${project.projectId} on Supabase: ${result.exceptionOrNull()?.message}")
            }
        }
        Log.d(TAG, "syncSoftDeletedProjects: fetched=${projects.size} pushed=$pushed failed=${projects.size - pushed}")
        return pushed
    }

    /**
     * Push soft-deleted expenses to Supabase so the user app sees them as deleted.
     * Returns the count of successfully pushed deletions.
     *
     * STRICT 2-STEP ORDERING (same as regular expense push):
     *   Phase 1 — Media Upload: If receiptImagePath is a local file (starts with "file://" or "/"),
     *             upload it to Supabase Storage first to get the public HTTP URL.
     *             If upload fails, SKIP the DB push — the expense stays unsynced locally.
     *   Phase 2 — DB Push: Only after a successful upload (or no receipt at all) does the
     *             upsert run. The receipt_image_path written to Supabase is ALWAYS a cloud URL.
     *
     * @param expenses Pre-fetched list of soft-deleted expenses from getSoftDeletedExpenses().
     */
    private suspend fun syncSoftDeletedExpenses(expenses: List<Expense>): Int {
        var pushed = 0
        val now = System.currentTimeMillis()
        // Using explicit index-based for-loop (not forEach) so 'continue' works naturally.
        // forEach is inline — return@forEach exits the entire function, not just this iteration.
        for (idx in expenses.indices) {
            val expense = expenses[idx]

            // ── Phase 1: Receipt Upload (best-effort) ──────────────────────────────────
            // Attempt to upload local receipt files. Unlike the regular sync path where a failed
            // receipt upload blocks the DB push entirely, soft-deletes should ALWAYS push to
            // Supabase — a missing local file is a local cleanup concern and must not prevent
            // the deletion from reaching the cloud. If upload succeeds, use the cloud URL;
            // if it fails or there is no local file, fall back to whatever receipt path exists
            // (cloud URL from a previous sync, or null).
            val uploadedReceiptUrl: String? = if (!isCloudReceiptPath(expense.receiptImagePath)) {
                val url = uploadReceiptImage(expense)
                if (url != null) {
                    Log.d(TAG, "syncSoftDeletedExpenses: receipt uploaded for ${expense.expenseId} → $url")
                } else if (!expense.receiptImagePath.isNullOrBlank()) {
                    Log.w(TAG, "syncSoftDeletedExpenses: local receipt file not found or upload failed " +
                        "for ${expense.expenseId} (path=${expense.receiptImagePath}). " +
                        "Pushing deletion without receipt URL — local file may be orphaned.")
                }
                url  // null if upload failed or no local file
            } else {
                // Cloud URL — already uploaded, nothing to do
                null
            }

            // ── Phase 2: Database Push ──────────────────────────────────────────────
            // Always push the deletion row. A missing local receipt file must not block
            // the deletion from reaching Supabase.
            val row = expense.toSupabaseRow(uploadedReceiptUrl)
            val result = runCatching {
                postgrest["expenses"].upsert(row)
            }
            if (result.isSuccess) {
                expenseRepository.markExpenseAsSynced(expense.expenseId, now)
                pushed++
                Log.d(TAG, "Soft-deleted expense ${expense.expenseId} on Supabase")

                // ── Phase 3 & 4: Cleanup ──────────────────────────────────────────
                // Only applicable when a local receipt was actually uploaded.
                if (uploadedReceiptUrl != null) {
                    val localPath = expense.receiptImagePath
                    if (!localPath.isNullOrBlank() && !isCloudReceiptPath(localPath)) {
                        deleteLocalReceiptFile(localPath)
                    }
                    // Update only the receipt path so synced flags remain intact.
                    expenseDao.updateReceiptPath(expense.expenseId, uploadedReceiptUrl)
                    Log.d(TAG, "syncSoftDeletedExpenses: local receipt cleaned up for ${expense.expenseId}")
                }
            } else {
                Log.e(TAG, "Failed to soft-delete expense ${expense.expenseId} on Supabase: ${result.exceptionOrNull()?.message}")
            }
        }
        Log.d(TAG, "syncSoftDeletedExpenses: fetched=${expenses.size} pushed=$pushed failed=${expenses.size - pushed}")
        return pushed
    }

    // ─── Pull from Supabase ─────────────────────────────────────────

    /**
     * Pulls all non-deleted projects from Supabase.
     *
     * Sync order: MUST be called AFTER pushing local changes and BEFORE pulling expenses,
     * because expenses have a FK dependency on projects. On a fresh install (empty local DB),
     * every cloud project is a genuine INSERT.
     *
     * Conflict resolution (mirrors pullExpensesFromSupabase):
     *   - local == null           → INSERT (new project)
     *   - cloud.updated_at newer  → UPDATE (pull in changes)
     *   - cloud NOT newer         → SKIP  (already up to date)
     *
     * @param onProject Called for every processed project to update the UI progress bar.
     * @return Pair(insertedOrUpdated count, total fetched count) for logging.
     */
    private suspend fun pullProjectsFromSupabase(
        onProject: suspend (current: Int, total: Int, project: Project) -> Unit,
    ): Pair<Int, Int> {
        // FIX Bug 2: Do NOT filter out is_deleted=true rows.
        // The Admin Sync Engine MUST pull soft-deleted rows from the cloud so it can
        // apply the deletion locally. The User App marks deleted rows with updated_at
        // set to the deletion timestamp, so they will appear in this ordered query
        // and be processed below.
        val rows: List<SupabaseProjectRow> = try {
            postgrest["projects"]
                .select {
                    order("updated_at", Order.ASCENDING)
                }
                .decodeList<SupabaseProjectRow>()
                .also { Log.d(TAG, "pullProjectsFromSupabase: fetched ${it.size} rows from cloud") }
        } catch (e: Exception) {
            Log.e(TAG, "pullProjectsFromSupabase: network fetch failed", e)
            return Pair(0, 0)
        }

        val now = System.currentTimeMillis()
        val total = rows.size
        var insertedOrUpdated = 0
        var skipped = 0

        // Using explicit index-based for-loop (not forEachIndexed) so 'continue'
        // works naturally — forEachIndexed is an inline lambda where continue is illegal.
        for (idx in rows.indices) {
            val row = rows[idx]
            try {
                // FIX Bug 2b: Inbound soft-delete — if the remote row is flagged deleted,
                // mirror that state into the local Room entity so it disappears from the UI.
                if (row.is_deleted == true) {
                    val local = projectDao.getProjectById(row.id)
                    if (local != null && !local.isDeleted) {
                        // Mark it locally soft-deleted using the cloud's updated_at as the
                        // deletion timestamp, so future syncs correctly skip re-applying it.
                        projectDao.softDeleteProject(row.id, row.updated_at)
                        Log.d(TAG, "Applied remote soft-delete for project ${row.id} (cloudUpdated=${row.updated_at})")
                        insertedOrUpdated++
                        onProject(idx + 1, total, local.toDomain().copy(isDeleted = true))
                        continue
                    }
                    // Already deleted locally (or doesn't exist) — nothing to do.
                    skipped++
                    val deletedProject = local?.toDomain()?.copy(isDeleted = true)
                    if (deletedProject != null) {
                        onProject(idx + 1, total, deletedProject)
                    }
                    continue
                }

                val local = projectDao.getProjectById(row.id)

                // ── Case 1: New project ───────────────────────────────────────────
                if (local == null) {
                    // Clock-skew defense: ensure local lastSyncedAt is never behind cloud updated_at.
                    val safeSyncedAt = maxOf(now, row.updated_at)
                    val entity = row.toEntity().copy(
                        isSynced = true,
                        lastSyncedAt = safeSyncedAt,
                    )
                    projectDao.insert(entity)
                    insertedOrUpdated++
                    Log.d(TAG, "Inserted project ${row.id} from cloud (safeSyncedAt=$safeSyncedAt, cloudUpdated=${row.updated_at}, localNow=$now)")
                    onProject(idx + 1, total, entity.toDomain())
                    continue
                }

                // ── Case 2: Existing project — timestamp check ─────────────────────
                // FIX Bug 3: Compare at FULL millisecond precision.
                // The User App writes Unix milliseconds as BigInt. Truncating to seconds with /1000
                // silently discards sub-second differences, causing inserts made within the same
                // second as the Admin's lastSyncTime to be incorrectly skipped.
                // Using full millisecond comparison ensures exact cloud.updated_at vs
                // local.lastSyncedAt comparison, with clock-skew handled by maxOf() below.
                val cloudMs = row.updated_at
                val localMs = local.lastSyncedAt ?: 0L
                val isNewer = cloudMs > localMs

                if (!isNewer) {
                    Log.d(TAG, "Skipping project ${row.id}: cloud not newer (cloudMs=$cloudMs <= localMs=$localMs)")
                    skipped++
                    onProject(idx + 1, total, local.toDomain())
                    continue
                }

                // ── Case 3: Cloud is newer ──────────────────────────────────────
                val safeSyncedAt = maxOf(now, row.updated_at)
                val entity = row.toEntity().copy(
                    isSynced = true,
                    lastSyncedAt = safeSyncedAt,
                )
                projectDao.update(entity)
                insertedOrUpdated++
                Log.d(TAG, "Updated project ${row.id} from cloud (cloudMs=$cloudMs > localMs=$localMs, safeSyncedAt=$safeSyncedAt, cloudUpdated=${row.updated_at}, localNow=$now)")
                onProject(idx + 1, total, entity.toDomain())

            } catch (e: Exception) {
                Log.e(TAG, "Failed to process project ${row.id}: ${e.message}", e)
            }
        }

        Log.d(TAG, "Pull projects complete: insertedOrUpdated=$insertedOrUpdated skipped=$skipped totalFetched=$total")
        return Pair(insertedOrUpdated, total)
    }

    /**
     * Fetches all non-deleted expenses from Supabase, ordered by updated_at.
     *
     * For each row:
     *   - If the parent project doesn't exist locally → SKIP (FK orphan guard).
     *     Does NOT count toward the returned pull count.
     *   - If it exists locally and the admin edited it after last sync → SKIP (admin wins).
     *     Does NOT count toward the returned pull count.
     *   - If it doesn't exist locally → INSERT → counts.
     *   - If it exists locally and Supabase is newer → UPDATE → counts.
     *
     * Receipts: after inserting/updating, if the row has a Supabase Storage HTTP URL
     * for its receipt, it is downloaded and the local file path is written back into
     * the entity and updated in the DB.
     *
     * @param onExpense Called for each row to update the UI progress bar
     *                  (regardless of whether it was skipped or written).
     * @param onReceipt Called before each receipt download so the UI can show activity.
     * @return Pair(insertedOrUpdated count, totalFetched count). Skipped orphans, admin-wins,
     *         and failed rows do NOT contribute to the insertedOrUpdated count.
     */
    private suspend fun pullExpensesFromSupabase(
        onExpense: suspend (current: Int, total: Int, expense: Expense) -> Unit,
        onReceipt: suspend (expenseId: String) -> Unit,
    ): Pair<Int, Int> {
        // FIX Bug 2: Do NOT filter out is_deleted=true rows.
        // The Admin Sync Engine MUST pull soft-deleted rows from the cloud so it can
        // apply the deletion locally. The User App marks deleted rows with updated_at
        // set to the deletion timestamp, so they will appear in this ordered query
        // and be processed below.
        val rows: List<SupabaseExpenseRow> = try {
            postgrest["expenses"]
                .select {
                    order("updated_at", Order.ASCENDING)
                }
                .decodeList<SupabaseExpenseRow>()
                .also { Log.d(TAG, "pullExpensesFromSupabase: fetched ${it.size} rows from cloud") }
        } catch (e: Exception) {
            Log.e(TAG, "pullExpensesFromSupabase: network fetch failed", e)
            // Non-critical — sync continues with pulledExpenseCount = 0
            return Pair(0, 0)
        }

        val now = System.currentTimeMillis()
        val total = rows.size
        var skippedOrphans = 0
        var skippedAdminWins = 0
        var inserted = 0
        var updated = 0
        var failedInserts = 0

        // Using explicit index-based for-loop (not forEachIndexed) so 'continue'
        // works naturally — forEachIndexed is an inline lambda where continue is illegal.
        for (idx in rows.indices) {
            val row = rows[idx]
            try {
                // ── FK orphan guard — skip if parent project doesn't exist ─────────
                val projectExists = projectDao.getProjectById(row.project_id) != null
                if (!projectExists) {
                    Log.w(TAG, "Skipping expense ${row.id}: no local project ${row.project_id}")
                    skippedOrphans++
                    onExpense(idx + 1, total, row.toEntity().toDomain())
                    continue
                }

                // FIX Bug 2b: Inbound soft-delete — if the remote row is flagged deleted,
                // mirror that state into the local Room entity so it disappears from the UI.
                // This block must come before the local lookup so we handle both
                // (a) rows that exist locally and need to be marked deleted, and
                // (b) rows that don't exist locally but were deleted remotely (no-op, skip).
                if (row.is_deleted == true) {
                    val local = expenseDao.getExpenseById(row.id)
                    if (local != null && !local.isDeleted) {
                        // Mark it locally soft-deleted using the cloud's updated_at as the
                        // deletion timestamp, so future syncs correctly skip re-applying it.
                        expenseDao.softDeleteExpense(row.id, row.updated_at)
                        Log.d(TAG, "Applied remote soft-delete for expense ${row.id} (cloudUpdated=${row.updated_at})")
                        inserted++ // Counts toward pulledExpenseCount even though it's a deletion
                        onExpense(idx + 1, total, local.toDomain().copy(isDeleted = true))
                        continue
                    }
                    // Already deleted locally (or doesn't exist) — nothing to do.
                    skippedAdminWins++
                    val deletedExpense = local?.toDomain()?.copy(isDeleted = true)
                    if (deletedExpense != null) {
                        onExpense(idx + 1, total, deletedExpense)
                    }
                    continue
                }

                val local = expenseDao.getExpenseById(row.id)

                // ── GUARD: Local pending edit always wins ─────────────────────────
                // If the Admin has made local changes (isSynced=false) and hasn't yet
                // pushed them to Supabase, the cloud row is STALE. We MUST NOT overwrite
                // the local pending edit — it would silently discard the Admin's work.
                // The only exception: soft-deleted rows where the Admin hasn't synced yet
                // are handled above in the is_deleted block.
                if (local != null && !local.isSynced) {
                    Log.d(TAG, "SKIP — expense ${row.id} has unsynced local edits " +
                        "(isSynced=false). Local pending edit always wins. " +
                        "Cloud row will be re-evaluated on next sync after local is pushed.")
                    skippedAdminWins++
                    onExpense(idx + 1, total, local.toDomain())
                    continue
                }

                // ── Case 1: New expense — not in local DB at all ──────────────────
                // No conflict is possible. Always insert.
                // Clock-skew defense: ensure local lastSyncedAt is never behind cloud updated_at.
                if (local == null) {
                    val safeSyncedAt = maxOf(now, row.updated_at)
                    var entity = row.toEntity().copy(
                        isSynced = true,
                        lastSyncedAt = safeSyncedAt,
                    )

                    if (isCloudReceiptPath(row.receipt_image_path)) {
                        onReceipt(row.id)
                        val localPath = downloadReceiptImage(row.id, row.receipt_image_path)
                        if (localPath != null) {
                            entity = entity.copy(receiptImagePath = localPath)
                        }
                    }

                    expenseDao.insert(entity)
                    inserted++
                    Log.d(TAG, "Inserted expense ${row.id} from cloud (safeSyncedAt=$safeSyncedAt, cloudUpdated=${row.updated_at}, localNow=$now)")
                    onExpense(idx + 1, total, entity.toDomain())
                    continue
                }

                // ── Case 2: Existing expense — check if cloud is newer ─────────────
                //
                // FIX Bug 3: Compare at FULL millisecond precision.
                // The User App writes Unix milliseconds as BigInt. Truncating to seconds with /1000
                // silently discards sub-second differences, causing inserts made within the same
                // second as the Admin's lastSyncTime to be incorrectly skipped.
                // Using full millisecond comparison ensures exact cloud.updated_at vs
                // local.lastSyncedAt comparison, with clock-skew handled by maxOf() below.
                //
                // ADDITIONAL GUARD — version divergence detection:
                // Even if updated_at hasn't moved, the cloud's version may have advanced
                // (e.g. a failed push that we incorrectly treated as a conflict, or a concurrent
                // edit that Supabase accepted). If cloudVersion > localVersion we must pull
                // regardless of timestamps to ensure the Admin's local state is correct.
                val cloudMs = row.updated_at
                val localMs = local.lastSyncedAt ?: 0L
                val cloudVersion = row.version
                val localVersion = local.version
                val isNewerOnCloud = cloudMs > localMs
                val isAheadOnCloud  = cloudVersion > localVersion

                if (!isNewerOnCloud && !isAheadOnCloud) {
                    Log.d(TAG, "Skipping expense ${row.id}: cloud not newer " +
                        "(cloudMs=$cloudMs <= localMs=$localMs, cloudVersion=$cloudVersion <= localVersion=$localVersion, " +
                        "raw cloud updated_at=${row.updated_at}, local lastSyncedAt=${local.lastSyncedAt})")
                    skippedAdminWins++
                    onExpense(idx + 1, total, local.toDomain())
                    continue
                }

                // Either timestamp moved forward OR version advanced — pull it in.
                val reason = when {
                    isAheadOnCloud && isNewerOnCloud -> "version + timestamp advanced"
                    isAheadOnCloud                  -> "version advanced (timestamp unchanged — possible stale local)"
                    else                             -> "timestamp advanced"
                }
                Log.d(TAG, "Pulling expense ${row.id}: cloud newer ($reason) " +
                    "(cloudMs=$cloudMs > localMs=$localMs, cloudVersion=$cloudVersion > localVersion=$localVersion)")

                // ── Case 3: Cloud is newer — update local record ──────────────────
                val safeSyncedAt = maxOf(now, row.updated_at)
                var entity = row.toEntity().copy(
                    isSynced = true,
                    lastSyncedAt = safeSyncedAt,
                )

                if (isCloudReceiptPath(row.receipt_image_path)) {
                    onReceipt(row.id)
                    val localPath = downloadReceiptImage(row.id, row.receipt_image_path)
                    if (localPath != null) {
                        entity = entity.copy(receiptImagePath = localPath)
                    }
                }

                expenseDao.update(entity)
                updated++
                Log.d(TAG, "Updated expense ${row.id}: cloudMs=$cloudMs > localMs=$localMs (raw cloud=${row.updated_at}, raw local.lastSynced=${local.lastSyncedAt}, safeSyncedAt=$safeSyncedAt, localNow=$now)")
                onExpense(idx + 1, total, entity.toDomain())

            } catch (e: Exception) {
                Log.e(TAG, "Failed to process expense ${row.id}: ${e.message}", e)
                failedInserts++
                // Continue to next expense — individual failures are non-critical
            }
        }

        Log.d(TAG, "Pull expenses complete: insertedOrUpdated=$inserted skipped(orphan)=$skippedOrphans skipped(upToDate)=$skippedAdminWins failed=$failedInserts totalFetched=$total")
        return Pair(inserted + updated, total)
    }

    /**
     * Downloads a receipt image from the private `receipts` bucket and saves it to the app's
     * internal filesDir/receipts/ directory.
     *
     * Only downloads if the file doesn't already exist locally.
     * Returns the absolute local file path on success, null on failure.
     */
    private suspend fun downloadReceiptImage(expenseId: String, cloudPath: String?): String? =
        withContext(Dispatchers.IO) {
            try {
                val normalizedPath = normalizeReceiptObjectPath(cloudPath) ?: return@withContext null
                val receiptsDir = File(context.filesDir, "receipts")
                receiptsDir.mkdirs()
                val localFile = File(receiptsDir, "${expenseId}_receipt.jpg")

                if (localFile.exists()) {
                    Log.d(TAG, "Receipt already cached: ${localFile.absolutePath}")
                    return@withContext localFile.absolutePath
                }

                val bytes = storage["receipts"].downloadAuthenticated(normalizedPath)
                localFile.writeBytes(bytes)

                Log.d(TAG, "Receipt downloaded: ${localFile.absolutePath}")
                localFile.absolutePath
            } catch (e: Exception) {
                Log.e(TAG, "Receipt download failed for $cloudPath: ${e.message}", e)
                null
            }
        }

    // ─── Entity → Supabase row mappers ───────────────────────────────

    /** Supabase row → Room entity (for pull). */
    private fun SupabaseProjectRow.toEntity(): ProjectEntity = ProjectEntity(
        projectId = id,
        projectCode = project_code,
        projectName = project_name,
        projectDescription = project_description,
        startDate = start_date,
        endDate = end_date,
        projectManager = project_manager,
        projectStatus = project_status,
        projectBudget = project_budget,
        specialRequirements = special_requirements,
        clientDepartment = client_department,
        createdAt = created_at,
        updatedAt = updated_at,
        // FIX: isSynced=true — data is coming FROM the server, it is by definition synced.
        // Hardcoding false was causing every pulled row to be immediately re-dirtyed,
        // triggering an infinite conflict loop where the sync engine kept trying to
        // push back the freshly pulled server data.
        isSynced = true,
        lastSyncedAt = updated_at,
        isDeleted = is_deleted,
        deletedAt = deleted_at,
    )

    /** Room entity → domain model (for UI progress events). */
    private fun ProjectEntity.toDomain(): Project = Project(
        projectId = projectId,
        projectCode = projectCode,
        projectName = projectName,
        projectDescription = projectDescription,
        startDate = startDate,
        endDate = endDate,
        projectManager = projectManager,
        projectStatus = com.expensetracker.admin.domain.model.ProjectStatus.fromString(projectStatus),
        projectBudget = projectBudget,
        specialRequirements = specialRequirements,
        clientDepartment = clientDepartment,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastSyncedAt = lastSyncedAt,
        isSynced = isSynced,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
    )

    private fun Project.toSupabaseRow() = SupabaseProjectRow(
        id = projectId,
        project_code = projectCode,
        project_name = projectName,
        project_description = projectDescription,
        start_date = startDate,
        end_date = endDate,
        project_manager = projectManager,
        project_status = projectStatus.name,
        project_budget = projectBudget,
        special_requirements = specialRequirements,
        client_department = clientDepartment,
        created_at = createdAt,
        updated_at = updatedAt,
        is_deleted = isDeleted,
        deleted_at = deletedAt,
    )

    private fun Expense.toSupabaseRow(uploadedReceiptUrl: String?) = SupabaseExpenseRow(
        id = expenseId,
        project_id = projectId,
        date_of_expense = dateOfExpense,
        amount = amount,
        currency = currency,
        expense_type = expenseType.name,
        payment_method = paymentMethod.name,
        claimant = claimant,
        payment_status = paymentStatus.name,
        description = description,
        location = location,
        receipt_image_path = uploadedReceiptUrl ?: receiptImagePath,
        latitude = latitude,
        longitude = longitude,
        created_at = createdAt,
        updated_at = updatedAt,
        is_deleted = isDeleted,
        deleted_at = deletedAt,
        version = version,
    )

    // ─── Supabase row → Entity mappers (used during pull) ───────────

    /**
     * Maps a Supabase row to a Room entity.
     *
     * All fallbacks use safe Elvis operators so this method NEVER throws —
     * even if the User App sent malformed or incomplete data.
     */
    private fun SupabaseExpenseRow.toEntity(): ExpenseEntity = ExpenseEntity(
        expenseId = id,
        projectId = project_id,
        dateOfExpense = date_of_expense,
        amount = amount,
        currency = currency,
        amountUsd = amount_usd ?: amount, // Use cloud amount_usd if present, else fall back to amount (treat as USD)
        // Safe: missing/null expense_type defaults to "MISCELLANEOUS" (the catch-all enum value)
        expenseType = expense_type ?: "MISCELLANEOUS",
        // Safe: missing/null payment_method defaults to "CASH"
        paymentMethod = payment_method ?: "CASH",
        // Safe: missing/null claimant defaults to "Unknown"
        claimant = claimant ?: "Unknown",
        // Safe: missing/null payment_status defaults to "PENDING"
        paymentStatus = payment_status ?: "PENDING",
        description = description,
        location = location,
        receiptImagePath = receipt_image_path,
        latitude = latitude,
        longitude = longitude,
        createdAt = created_at,
        updatedAt = updated_at,
        // FIX: isSynced=true — data is coming FROM the server, it is by definition synced.
        // Hardcoding false was causing every pulled row to be immediately re-dirtyed,
        // triggering an infinite conflict loop where the sync engine kept trying to
        // push back the freshly pulled server data.
        isSynced = true,
        lastSyncedAt = updated_at,
        isDeleted = is_deleted,
        deletedAt = deleted_at,
        version = version,
    )
}
