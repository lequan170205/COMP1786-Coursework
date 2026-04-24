package com.expensetracker.admin.ui.sync

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ExpenseRepository
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.data.repository.SyncRepository
import com.expensetracker.admin.domain.model.SyncProgress
import com.expensetracker.admin.domain.model.SyncState
import com.expensetracker.admin.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val syncRepository: SyncRepository,
    private val projectRepository: ProjectRepository,
    private val expenseRepository: ExpenseRepository,
    private val networkMonitor: NetworkMonitor,
    @ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    private data class SyncSessionSummary(
        val pushedProjectCount: Int = 0,
        val pushedExpenseCount: Int = 0,
        val pulledProjectCount: Int = 0,
        val pulledExpenseCount: Int = 0,
        val pushedDeletedProjects: Int = 0,
        val pushedDeletedExpenses: Int = 0,
    )

    companion object {
        private const val PREFS_NAME = "sync_prefs"
        private const val KEY_LAST_SYNCED_AT = "last_synced_at"
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
    }

    /** The raw sync state emitted from the repository. */
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    /**
     * One-shot events for OCC conflicts. Emitted at the end of the push phase when
     * conflicts are detected. The Fragment shows the blocking AlertDialog and calls
     * back into this ViewModel with the chosen resolution.
     */
    private val _conflictEvent = MutableSharedFlow<SyncProgress.ConflictDetected>(
        replay = 0,
        extraBufferCapacity = 1,
    )
    val conflictEvent = _conflictEvent.asSharedFlow()

    /**
     * Derived, stable StateFlow for the UI to observe.
     * True only when an actual sync operation is in flight.
     */
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    /** Millis of the last successful sync, or -1 if never synced. */
    private val _lastSyncedAt = MutableStateFlow(prefs.getLong(KEY_LAST_SYNCED_AT, -1L))
    val lastSyncedAt: StateFlow<Long> = _lastSyncedAt.asStateFlow()

    private var pendingConflictSummary = SyncSessionSummary()

    // ─── Reactive counts (Room auto-updates on DB changes) ───────────────
    val unsyncedProjectCount: StateFlow<Int> = projectRepository.getUnsyncedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val unsyncedExpenseCount: StateFlow<Int> = expenseRepository.observeUnsyncedExpenseCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val unsyncedTotal: StateFlow<Int> = combine(
        unsyncedProjectCount,
        unsyncedExpenseCount,
    ) { p, e -> p + e }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val isNetworkAvailable: StateFlow<Boolean> = networkMonitor.isOnline
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = networkMonitor.isNetworkAvailable(),
        )

    /**
     * Whether the button should be enabled.
     * Combines network availability and syncing state reactively.
     */
    val isButtonEnabled: StateFlow<Boolean> = combine(
        isNetworkAvailable,
        _isSyncing,
    ) { online, syncing -> online && !syncing }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            networkMonitor.isNetworkAvailable(),
        )

    // ─── Sync pipeline ─────────────────────────────────────────────────

    fun syncAll() {
        if (_isSyncing.value) return

        _isSyncing.value = true
        pendingConflictSummary = SyncSessionSummary()

        // Show loading state immediately — BEFORE launching the coroutine.
        // Without this, the button stays in idle state for ~100ms while the Flow
        // starts up on Dispatchers.IO, making the button feel unresponsive.
        _syncState.value = SyncState.InProgress(
            label = SyncState.InProgress.Label.PUSHING_PROJECTS,
            message = "Preparing sync...",
            percent = 0,
        )

        viewModelScope.launch {
            runCatching {
                syncRepository.syncAllProjects().collect { progress ->
                    when (progress) {
                        is SyncProgress.ConflictDetected -> {
                            // Halt: do NOT continue the Flow. Show the blocking dialog.
                            // Emit as one-shot event AND update the primary state so the Fragment's
                            // syncState collector fires and can show the dialog immediately.
                            pendingConflictSummary = pendingConflictSummary.copy(
                                pushedProjectCount = progress.pushedProjectCount,
                                pushedExpenseCount = progress.pushedExpenseCount,
                            )
                            _conflictEvent.tryEmit(progress)
                            _syncState.value = SyncState.ConflictDialog(progress.conflictedIds)
                            // Flow is paused here. Execution resumes inside onConflictResolved().
                            return@collect
                        }

                        is SyncProgress.NoNetwork -> {
                            _syncState.value = SyncState.Error(
                                "No internet connection. Please check your network and try again.",
                            )
                        }

                        is SyncProgress.SyncingProject -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PUSHING_PROJECTS,
                                message = "Uploading project ${progress.current}/${progress.total}: ${progress.project.projectCode}",
                                percent = ((progress.current * 25L) / maxOf(progress.total, 1)).toInt(),
                            )
                        }

                        is SyncProgress.PullingProject -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PULLING_PROJECTS,
                                message = "Restoring project ${progress.current}/${progress.total}: ${progress.project.projectName}",
                                percent = 25 + ((progress.current * 25L) / maxOf(progress.total, 1)).toInt(),
                            )
                        }

                        is SyncProgress.SyncingExpense -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PUSHING_EXPENSES,
                                message = "Uploading expense ${progress.current}/${progress.total}",
                                percent = 50,
                            )
                        }

                        is SyncProgress.UploadingReceipt -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PUSHING_RECEIPTS,
                                message = "Uploading receipt for ${progress.expenseId.take(8)}…",
                                percent = 65,
                            )
                        }

                        is SyncProgress.PullingExpense -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PULLING_EXPENSES,
                                message = "Receiving expense ${progress.current}/${progress.total} from server",
                                percent = 65 + ((progress.current * 35L) / maxOf(progress.total, 1)).toInt(),
                            )
                        }

                        is SyncProgress.PullingReceipt -> {
                            _syncState.value = SyncState.InProgress(
                                label = SyncState.InProgress.Label.PULLING_RECEIPTS,
                                message = "Downloading receipt for ${progress.expenseId.take(8)}…",
                                percent = 95,
                            )
                        }

                        is SyncProgress.Success -> {
                            val now = System.currentTimeMillis()
                            saveLastSynced(now)
                            _lastSyncedAt.value = now
                            pendingConflictSummary = SyncSessionSummary()
                            _syncState.value = SyncState.Success(
                                pushedProjectCount = progress.pushedProjectCount,
                                pushedExpenseCount = progress.pushedExpenseCount,
                                pulledProjectCount = progress.pulledProjectCount,
                                pulledExpenseCount = progress.pulledExpenseCount,
                                pushedDeletedProjects = progress.pushedDeletedProjects,
                                pushedDeletedExpenses = progress.pushedDeletedExpenses,
                                conflictedExpenseIds = progress.conflictedExpenseIds,
                            )
                        }

                        is SyncProgress.Error -> {
                            _syncState.value = SyncState.Error(progress.message)
                        }
                    }
                }
            }.onFailure { e ->
                if (_syncState.value !is SyncState.Error) {
                    _syncState.value = SyncState.Error("Sync failed: ${e.message ?: "Unknown error"}")
                }
            }.also {
                _isSyncing.value = false
            }
        }
    }

    /**
     * Called by SyncFragment after the Admin resolves the conflict dialog.
     *
     * @param conflictedIds IDs that were in the ConflictDialog state.
     * @param keepLocal   True = Admin chose to keep the local version (force-push then pull).
     *                    False = Admin chose to accept the server version (discard local, pull).
     */
    fun onConflictResolved(conflictedIds: List<String>, keepLocal: Boolean) {
        // Guard: allow only when state is ConflictDialog (from the blocking dialog flow)
        // or InProgress (idempotent re-entry during normal sync — harmless extra launch).
        // Without ConflictDialog here, the dialog resolution is silently dropped.
        if (_syncState.value !is SyncState.InProgress &&
            _syncState.value !is SyncState.ConflictDialog) return

        viewModelScope.launch {
            var sessionSummary = pendingConflictSummary

            if (keepLocal) {
                // ── Keep local version — force-push the conflicted records ──────────
                val total = conflictedIds.size
                conflictedIds.forEachIndexed { index, id ->
                    _syncState.value = SyncState.InProgress(
                        label = SyncState.InProgress.Label.PUSHING_EXPENSES,
                        message = "Force-pushing conflicted expense ${index + 1}/$total…",
                        percent = 50,
                    )
                }

                val (pushed, failed) = syncRepository.forcePushConflicts(
                    expenseIds = conflictedIds,
                    onExpense = { current, total, expenseId ->
                        _syncState.value = SyncState.InProgress(
                            label = SyncState.InProgress.Label.PUSHING_EXPENSES,
                            message = "Force-pushing conflicted expense $current/$total: ${expenseId.take(8)}…",
                            percent = 50,
                        )
                    },
                    onReceipt = { expenseId ->
                        _syncState.value = SyncState.InProgress(
                            label = SyncState.InProgress.Label.PUSHING_RECEIPTS,
                            message = "Uploading receipt for ${expenseId.take(8)}…",
                            percent = 65,
                        )
                    },
                )

                if (failed > 0) {
                    _syncState.value = SyncState.Error(
                        "Failed to force-push $failed of ${conflictedIds.size} conflicted expense(s).",
                    )
                    _isSyncing.value = false
                    return@launch
                }

                sessionSummary = sessionSummary.copy(
                    pushedExpenseCount = sessionSummary.pushedExpenseCount + pushed,
                )

                // Fall through to pull phase
            }

            // ── Accept server version (or after successful force-push) — pull ──────
            // FIX: Pass conflicted IDs so pullAfterConflict can reset isSynced=true
            // before pulling. Without this, the pending-edit guard skips the conflicted
            // rows, leaving the stale record in Room → infinite conflict loop.
            val resumeResult = syncRepository.pullAfterConflict(
                conflictedExpenseIds = conflictedIds,
                onProject = { current, total, project ->
                    _syncState.value = SyncState.InProgress(
                        label = SyncState.InProgress.Label.PULLING_PROJECTS,
                        message = "Restoring project $current/$total: ${project.projectName}",
                        percent = 25 + ((current * 25L) / maxOf(total, 1)).toInt(),
                    )
                },
                onExpense = { current, total, expense ->
                    _syncState.value = SyncState.InProgress(
                        label = SyncState.InProgress.Label.PULLING_EXPENSES,
                        message = "Receiving expense $current/$total from server",
                        percent = 65 + ((current * 35L) / maxOf(total, 1)).toInt(),
                    )
                },
                onReceipt = { expenseId ->
                    _syncState.value = SyncState.InProgress(
                        label = SyncState.InProgress.Label.PULLING_RECEIPTS,
                        message = "Downloading receipt for ${expenseId.take(8)}…",
                        percent = 95,
                    )
                },
            )

            sessionSummary = sessionSummary.copy(
                pulledProjectCount = resumeResult.pulledProjectCount,
                pulledExpenseCount = resumeResult.pulledExpenseCount,
                pushedDeletedProjects = resumeResult.pushedDeletedProjects,
                pushedDeletedExpenses = resumeResult.pushedDeletedExpenses,
            )

            // Emit final Success
            val now = System.currentTimeMillis()
            saveLastSynced(now)
            _lastSyncedAt.value = now
            pendingConflictSummary = SyncSessionSummary()
            _syncState.value = SyncState.Success(
                pushedProjectCount = sessionSummary.pushedProjectCount,
                pushedExpenseCount = sessionSummary.pushedExpenseCount,
                pulledProjectCount = sessionSummary.pulledProjectCount,
                pulledExpenseCount = sessionSummary.pulledExpenseCount,
                pushedDeletedProjects = sessionSummary.pushedDeletedProjects,
                pushedDeletedExpenses = sessionSummary.pushedDeletedExpenses,
                conflictedExpenseIds = conflictedIds,
            )
            _isSyncing.value = false
        }
    }

    /** Called by the Retry button to start a new sync session. */
    fun resetState() {
        pendingConflictSummary = SyncSessionSummary()
        _syncState.value = SyncState.Idle
    }

    private fun saveLastSynced(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SYNCED_AT, timestamp).apply()
    }
}
