package com.expensetracker.admin.ui.sync

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentSyncBinding
import com.expensetracker.admin.domain.model.SyncState
import com.expensetracker.admin.util.DateUtils
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@AndroidEntryPoint
class SyncFragment : Fragment() {

    private var _b: FragmentSyncBinding? = null
    private val b get() = _b!!

    private val viewModel: SyncViewModel by viewModels()

    /**
     * Tracks whether the currently-visible Success state has already been surfaced
     * as a snackbar. Prevents duplicate snackbars when the Fragment is recreated
     * (e.g. rotation) and the StateFlow replays the last emitted value.
     */
    private var snackbarShownForSession: String? = null

    /**
     * Tracks conflict IDs already surfaced as a dialog this session.
     * Prevents re-showing the dialog if the sync completes and the
     * StateFlow replays the same ConflictDialog state (e.g. Fragment recreated).
     */
    private var conflictDialogShownForSession: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentSyncBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolbar()
        setupButtons()
        observeViewModel()
    }

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    private fun setupButtons() {
        b.btnSync.setOnClickListener { viewModel.syncAll() }
        b.btnRetry.setOnClickListener {
            viewModel.resetState()
            viewModel.syncAll()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // ── Button enabled state ─────────────────────────────────────
                launch {
                    viewModel.isButtonEnabled.collectLatest { enabled ->
                        b.btnSync.isEnabled = enabled
                        b.btnRetry.isEnabled = enabled
                    }
                }

                // ── Sync phase + progress bar ────────────────────────────
                launch {
                    viewModel.syncState.collectLatest { state ->
                        when (state) {
                            is SyncState.Idle -> showIdle()
                            is SyncState.InProgress -> showProgress(state)
                            is SyncState.Success -> {
                                showSuccess(
                                    pushedProjects = state.pushedProjectCount,
                                    pushedExpenses = state.pushedExpenseCount,
                                    pulledProjects = state.pulledProjectCount,
                                    pulledExpenses = state.pulledExpenseCount,
                                    pushedDeletedProjects = state.pushedDeletedProjects,
                                    pushedDeletedExpenses = state.pushedDeletedExpenses,
                                )
                                showResultSnackbar(state)
                            }
                            is SyncState.Error -> {
                                showError(state.message)
                                showErrorSnackbar(state.message)
                            }
                            is SyncState.ConflictDialog -> {
                                // Halt progress display; the blocking dialog handles the UX
                                b.layoutProgress.isVisible = false
                                showConflictDialog(state.conflictedIds)
                            }
                        }
                    }
                }

                // ── Last synced timestamp ───────────────────────────────
                launch {
                    viewModel.lastSyncedAt.collectLatest { millis ->
                        if (millis > 0) {
                            b.tvLastSynced.text = getString(
                                R.string.synced_at,
                                DateUtils.formatDateTime(millis),
                            )
                            b.tvLastSynced.isVisible = true
                        } else {
                            b.tvLastSynced.text = getString(R.string.not_synced)
                            b.tvLastSynced.isVisible = true
                        }
                    }
                }

                // ── Network status + pending count ─────────────────────
                launch {
                    combine(
                        viewModel.isNetworkAvailable,
                        viewModel.unsyncedProjectCount,
                        viewModel.unsyncedExpenseCount,
                        viewModel.syncState,
                    ) { online, projects, expenses, syncState ->
                        Quadruple(
                            online = online,
                            projects = projects,
                            expenses = expenses,
                            isSyncing = syncState is SyncState.InProgress,
                        )
                    }.collectLatest { state ->
                        val online = state.online
                        val projects = state.projects
                        val expenses = state.expenses
                        val isSyncing = state.isSyncing
                        updateNetworkIndicator(online)
                        b.tvUnsyncedCount.text = when {
                            isSyncing && projects == 0 && expenses == 0 ->
                                getString(R.string.sync_checking_server_updates)
                            projects > 0 && expenses > 0 ->
                                getString(R.string.items_pending_upload, projects, expenses)
                            projects > 0 -> getString(R.string.projects_only_pending, projects)
                            expenses > 0 -> getString(R.string.expenses_only_pending, expenses)
                            online -> getString(R.string.ready_to_sync)
                            else -> getString(R.string.sync_wait_for_connection)
                        }
                    }
                }
            }
        }
    }

    private fun updateNetworkIndicator(online: Boolean) {
        val dotColor = if (online) R.color.status_active else R.color.error
        val label = if (online) "Connected" else "No internet connection"

        val drawable = b.viewNetworkDot.background as? android.graphics.drawable.GradientDrawable
            ?: android.graphics.drawable.GradientDrawable().also {
                b.viewNetworkDot.background = it
            }
        drawable.setColor(ContextCompat.getColor(requireContext(), dotColor))
        b.tvNetworkStatus.text = label
    }

    /**
     * Shows the blocking conflict resolution dialog.
     * The dialog is NOT dismissible by tapping outside — the Admin MUST choose one of
     * the two actions before the sync can continue.
     *
     * Guard: uses a session sentinel to prevent re-showing the same dialog if the
     * Fragment is recreated (e.g. rotation) and StateFlow replays ConflictDialog.
     */
    private fun showConflictDialog(conflictedIds: List<String>) {
        val sessionKey = conflictedIds.sorted().joinToString(",")
        if (sessionKey == conflictDialogShownForSession) return
        conflictDialogShownForSession = sessionKey

        b.layoutProgress.isVisible = false
        b.cardResult.isVisible = false
        b.btnRetry.isVisible = false
        b.btnSync.isLoading = false
        b.btnSync.text = getString(R.string.sync_all)

        val count = conflictedIds.size
        val message = getString(R.string.conflict_dialog_message, count)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.conflict_dialog_title)
            .setMessage(message)
            .setCancelable(false)  // Admin MUST choose — no escaping this dialog
            .setPositiveButton(R.string.conflict_dialog_force_push) { dialog, _ ->
                dialog.dismiss()
                conflictDialogShownForSession = null
                viewModel.onConflictResolved(conflictedIds, keepLocal = true)
            }
            .setNegativeButton(R.string.conflict_dialog_accept_server) { dialog, _ ->
                dialog.dismiss()
                conflictDialogShownForSession = null
                // Accept server version: discard local changes, pull cloud data
                viewModel.onConflictResolved(conflictedIds, keepLocal = false)
            }
            .show()
    }

    // ── State UI methods ───────────────────────────────────────────────

    private fun showIdle() {
        snackbarShownForSession = null
        b.layoutProgress.isVisible = false
        b.cardResult.isVisible = false
        b.btnRetry.isVisible = false
        b.btnSync.isLoading = false
        b.btnSync.text = getString(R.string.sync_all)
    }

    private fun showProgress(state: SyncState.InProgress) {
        snackbarShownForSession = null
        b.cardResult.isVisible = false

        b.layoutProgress.isVisible = true
        b.btnRetry.isVisible = false
        b.btnSync.isLoading = true
        b.btnSync.text = getString(R.string.sync_in_progress)
        b.progressIndicator.setProgressCompat(0, false)
        b.progressIndicator.setProgressCompat(state.percent, true)

        val labelText = when (state.label) {
            SyncState.InProgress.Label.PUSHING_PROJECTS -> getString(R.string.sync_phase_pushing_projects)
            SyncState.InProgress.Label.PULLING_PROJECTS -> getString(R.string.sync_phase_pulling_projects)
            SyncState.InProgress.Label.PUSHING_EXPENSES -> getString(R.string.sync_phase_pushing_expenses)
            SyncState.InProgress.Label.PUSHING_RECEIPTS -> getString(R.string.sync_phase_pushing_receipts)
            SyncState.InProgress.Label.PULLING_EXPENSES -> getString(R.string.sync_phase_pulling_expenses)
            SyncState.InProgress.Label.PULLING_RECEIPTS -> getString(R.string.sync_phase_pulling_receipts)
        }
        b.tvSyncPhase.text = labelText
        b.tvProgressMessage.text = state.message
    }

    private fun showSuccess(
        pushedProjects: Int,
        pushedExpenses: Int,
        pulledProjects: Int,
        pulledExpenses: Int,
        pushedDeletedProjects: Int,
        pushedDeletedExpenses: Int,
    ) {
        b.layoutProgress.isVisible = false
        b.cardResult.isVisible = true
        b.btnRetry.isVisible = false
        b.btnSync.isLoading = false
        b.btnSync.text = getString(R.string.sync_all)

        b.cardResult.setCardBackgroundColor(
            ContextCompat.getColor(requireContext(), R.color.surface),
        )
        b.ivResultIcon.setImageResource(R.drawable.ic_check_circle)
        b.ivResultIcon.setColorFilter(
            ContextCompat.getColor(requireContext(), R.color.status_active),
        )

        val totalPushed = pushedProjects + pushedExpenses
        val totalPulled = pulledProjects + pulledExpenses
        val totalDeleted = pushedDeletedProjects + pushedDeletedExpenses
        val hasAnyWorkDone = totalPushed > 0 || totalPulled > 0 || totalDeleted > 0

        if (!hasAnyWorkDone) {
            // Nothing at all changed — truly up to date
            b.tvResultTitle.text = getString(R.string.sync_up_to_date)
            b.tvResultMessage.text = getString(R.string.sync_up_to_date)
        } else {
            b.tvResultTitle.text = getString(R.string.sync_success)

            val parts = mutableListOf<String>()
            if (pushedProjects > 0) parts.add("$pushedProjects project(s) pushed")
            if (pushedExpenses > 0) parts.add("$pushedExpenses expense(s) pushed")
            if (pushedDeletedProjects > 0) parts.add("$pushedDeletedProjects project(s) removed from cloud")
            if (pushedDeletedExpenses > 0) parts.add("$pushedDeletedExpenses expense(s) removed from cloud")
            if (pulledProjects > 0) parts.add("$pulledProjects project(s) pulled")
            if (pulledExpenses > 0) parts.add("$pulledExpenses expense(s) pulled")
            b.tvResultMessage.text = parts.joinToString(" · ")
        }
    }

    private fun showError(message: String) {
        b.layoutProgress.isVisible = false
        b.cardResult.isVisible = true
        b.btnRetry.isVisible = true
        b.btnSync.isLoading = false
        b.btnSync.text = getString(R.string.sync_all)

        b.ivResultIcon.setImageResource(R.drawable.ic_warning)
        b.ivResultIcon.setColorFilter(
            ContextCompat.getColor(requireContext(), R.color.error),
        )
        b.tvResultTitle.text = getString(R.string.sync_failed)
        b.tvResultMessage.text = message
    }

    private fun showResultSnackbar(state: SyncState.Success) {
        val totalPulled = state.pulledProjectCount + state.pulledExpenseCount
        val totalDeleted = state.pushedDeletedProjects + state.pushedDeletedExpenses
        val totalPushed = state.pushedProjectCount + state.pushedExpenseCount
        val sessionKey = "${state.pushedProjectCount}:${state.pushedExpenseCount}:" +
            "${state.pulledProjectCount}:${state.pulledExpenseCount}:" +
            "${state.pushedDeletedProjects}:${state.pushedDeletedExpenses}"
        if (sessionKey == snackbarShownForSession) return
        snackbarShownForSession = sessionKey

        val hasChanges = totalPushed > 0 || totalPulled > 0 || totalDeleted > 0
        val snackText = if (hasChanges) {
            val totalMoved = totalPushed + totalPulled + totalDeleted
            getString(R.string.sync_snackbar_changes, totalMoved)
        } else {
            getString(R.string.sync_snackbar_up_to_date)
        }
        Snackbar.make(b.root, snackText, Snackbar.LENGTH_LONG).show()
    }

    private fun showErrorSnackbar(message: String) {
        Snackbar.make(b.root, message, Snackbar.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    private data class Quadruple(
        val online: Boolean,
        val projects: Int,
        val expenses: Int,
        val isSyncing: Boolean,
    )
}
