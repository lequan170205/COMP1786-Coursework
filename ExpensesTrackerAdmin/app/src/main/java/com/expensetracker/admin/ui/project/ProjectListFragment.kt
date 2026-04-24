package com.expensetracker.admin.ui.project

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentProjectListBinding
import com.expensetracker.admin.domain.model.ProjectStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ProjectListFragment : Fragment() {

    private var _b: FragmentProjectListBinding? = null
    private val b get() = _b!!

    private val viewModel: ProjectListViewModel by viewModels()

    private val adapter = ProjectAdapter(
        onItemClick = { project ->
            val action = ProjectListFragmentDirections
                .actionProjectListToProjectDetail(projectId = project.projectId)
            findNavController().navigate(action)
        },
        onDeleteClick = { project -> viewModel.enterSelectionMode(project.projectId) },
        onSelectionToggle = { project -> viewModel.toggleSelection(project.projectId) },
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentProjectListBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupFab()
        setupSwipeRefresh()
        setupToolbarMenu()
        setupSelectionBar()
        setupFilterChips()
        observeViewModel()
    }

    private fun setupRecyclerView() {
        b.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        b.recyclerView.adapter = adapter
    }

    private fun setupFilterChips() {
        b.chipAll.setOnClickListener { viewModel.setQuickFilter(null) }
        b.chipActive.setOnClickListener { viewModel.setQuickFilter(ProjectStatus.ACTIVE) }
        b.chipCompleted.setOnClickListener { viewModel.setQuickFilter(ProjectStatus.COMPLETED) }
        b.chipOnHold.setOnClickListener { viewModel.setQuickFilter(ProjectStatus.ON_HOLD) }
    }

    private fun setupFab() {
        b.fabAdd.setOnClickListener {
            if (!viewModel.isSelectionMode.value) {
                val action = ProjectListFragmentDirections.actionProjectListToProjectForm()
                findNavController().navigate(action)
            }
        }
    }

    private fun setupSwipeRefresh() {
        b.swipeRefresh.setColorSchemeResources(R.color.primary)
        b.swipeRefresh.setOnRefreshListener {
            viewModel.refreshProjects()
        }
    }

    /**
     * Sets up the persistent overflow menu (three-dot icon) on the toolbar.
     * Only shown when NOT in selection mode.
     */
    private fun setupToolbarMenu() {
        b.toolbar.inflateMenu(R.menu.menu_project_list)
        b.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_sign_out -> {
                    signOut()
                    true
                }
                R.id.action_reset_database -> {
                    showResetDatabaseDialog()
                    true
                }
                else -> false
            }
        }
    }

    /**
     * Wires up the floating selection bar: Cancel button exits selection mode,
     * Delete button shows the confirmation dialog.
     */
    private fun setupSelectionBar() {
        val bar = b.selectionBar.root

        bar.findViewById<View>(R.id.btnCancel).setOnClickListener {
            viewModel.exitSelectionMode()
        }

        bar.findViewById<View>(R.id.btnDelete).setOnClickListener {
            showBatchDeleteDialog()
        }
    }

    private fun signOut() {
        com.expensetracker.admin.ui.widget.ConfirmationBottomSheet.show(
            fragment = this,
            title = getString(R.string.sign_out_title),
            message = getString(R.string.sign_out_message),
            iconRes = R.drawable.ic_logout,
            iconCircleColor = R.color.text_primary,
            confirmText = getString(R.string.sign_out),
            confirmColor = R.color.text_primary,
            dangerous = false,
        ) {
            viewLifecycleOwner.lifecycleScope.launch {
                com.expensetracker.admin.data.auth.AuthManager.signOut()
            }
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {

                // ── Dashboard stats ─────────────────────────────────────
                launch {
                    combine(
                        viewModel.projectCount,
                        viewModel.totalBudget,
                        viewModel.totalSpent,
                    ) { count, budget, spent -> Triple(count, budget, spent) }
                        .collectLatest { (count, budget, spent) ->
                            b.tvProjectCount.text = resources.getQuantityString(
                                R.plurals.projects_count_plural, count, count
                            )
                            b.tvTotalBudget.text = CurrencyUtils.format(budget, "USD")
                            b.tvTotalSpent.text = CurrencyUtils.format(spent, "USD")
                            b.tvRecordCount.text = count.toString()
                        }
                }

                // ── Quick filter chips ─────────────────────────────────
                launch {
                    viewModel.quickFilter.collectLatest { filter ->
                        b.chipAll.isChecked = filter == null
                        b.chipActive.isChecked = filter == ProjectStatus.ACTIVE
                        b.chipCompleted.isChecked = filter == ProjectStatus.COMPLETED
                        b.chipOnHold.isChecked = filter == ProjectStatus.ON_HOLD
                    }
                }

                // ── Filtered project list ─────────────────────────────
                launch {
                    viewModel.filteredProjects.collectLatest { projects ->
                        adapter.submitList(projects)
                        b.emptyState.isVisible = projects.isEmpty()
                        b.recyclerView.isVisible = projects.isNotEmpty()
                    }
                }

                // ── Selection mode ──────────────────────────────────────
                launch {
                    combine(
                        viewModel.isSelectionMode,
                        viewModel.selectedIds,
                        viewModel.selectedCount,
                    ) { selMode, ids, count -> Triple(selMode, ids, count) }
                        .collectLatest { (selMode, ids, count) ->
                            adapter.selectionMode = selMode
                            adapter.selectedIds = ids
                            updateSelectionUI(selMode, count)
                        }
                }

                // ── Single delete success ──────────────────────────────
                launch {
                    viewModel.deleteSuccess.collectLatest { success ->
                        if (success) {
                            Snackbar.make(b.root, R.string.project_deleted, Snackbar.LENGTH_SHORT).show()
                            viewModel.resetDeleteSuccess()
                        }
                    }
                }

                // ── Batch delete success ──────────────────────────────
                launch {
                    viewModel.batchDeleteSuccess.collectLatest { success ->
                        if (success) {
                            showUndoSnackbar()
                            viewModel.resetBatchDeleteSuccess()
                        }
                    }
                }

                // ── Loading state ───────────────────────────────────
                launch {
                    viewModel.isLoading.collectLatest { loading ->
                        b.swipeRefresh.isRefreshing = loading
                    }
                }

                // ── Reset Database result ───────────────────────────
                launch {
                    viewModel.resetSuccess.collectLatest { success ->
                        if (success) {
                            Snackbar.make(b.root, R.string.database_reset_success, Snackbar.LENGTH_SHORT).show()
                        } else {
                            Snackbar.make(b.root, R.string.database_reset_failed, Snackbar.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun showResetDatabaseDialog() {
        com.expensetracker.admin.ui.widget.ConfirmationBottomSheet.show(
            fragment = this,
            title = getString(R.string.reset_database_title),
            message = getString(R.string.reset_database_message),
            iconRes = R.drawable.ic_warning_dialog,
            iconCircleColor = R.color.error,
            confirmText = getString(R.string.reset_database),
            confirmColor = R.color.error,
            dangerous = true,
        ) {
            viewModel.resetDatabase()
        }
    }

    /**
     * Shows/hides the floating selection bar and updates the count text.
     * The toolbar stays clean (no title manipulation) in selection mode.
     */
    private fun updateSelectionUI(isSelectionMode: Boolean, count: Int) {
        val bar = b.selectionBar.root
        bar.isVisible = isSelectionMode

        if (isSelectionMode) {
            bar.findViewById<TextView>(R.id.tvSelectedCount).text =
                resources.getQuantityString(R.plurals.selected_count, count, count)
            b.fabAdd.isVisible = false
        } else {
            b.fabAdd.isVisible = true
        }
    }

    private fun showBatchDeleteDialog() {
        val count = viewModel.selectedCount.value
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.confirm_batch_delete_projects_title)
            .setMessage(resources.getQuantityString(
                R.plurals.confirm_batch_delete_projects_message, count, count
            ))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                viewModel.deleteSelectedProjects()
            }
            .show()
    }

    private fun showUndoSnackbar() {
        val count = viewModel.selectedCount.value
        Snackbar.make(
            b.root,
            resources.getString(R.string.projects_deleted, count),
            Snackbar.LENGTH_LONG,
        ).setAction(R.string.undo) {
            viewModel.undoBatchDelete()
        }.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
