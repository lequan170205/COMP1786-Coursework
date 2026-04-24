package com.expensetracker.admin.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentExpenseListBinding
import com.expensetracker.admin.util.CurrencyUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.combine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ExpenseListFragment : Fragment() {

    private var _b: FragmentExpenseListBinding? = null
    private val b get() = _b!!

    private val args: ExpenseListFragmentArgs by navArgs()
    private val viewModel: ExpenseListViewModel by viewModels()

    private val adapter = ExpenseAdapter(
        onItemClick = { expense ->
            val action = ExpenseListFragmentDirections
                .actionExpenseListToExpenseForm(
                    projectId = args.projectId,
                    expenseId = expense.expenseId,
                )
            findNavController().navigate(action)
        },
        onDeleteClick = { expense -> viewModel.enterSelectionMode(expense.expenseId) },
        onSelectionToggle = { expense -> viewModel.toggleSelection(expense.expenseId) },
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentExpenseListBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        b.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        setupRecyclerView()
        setupSearchBar()
        setupFilterChip()
        setupClearChip()
        setupFab()
        setupSelectionBar()
        observeViewModel()
    }

    private fun setupRecyclerView() {
        b.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        b.recyclerView.adapter = adapter
    }

    private fun setupSearchBar() {
        b.searchEditText.doAfterTextChanged { text ->
            viewModel.onSearchQueryChanged(text?.toString() ?: "")
        }
    }

    private fun setupFilterChip() {
        b.chipFilter.setOnClickListener {
            ExpenseFilterBottomSheet()
                .show(childFragmentManager, "expense_filter")
        }
    }

    private fun setupClearChip() {
        b.chipClear.setOnClickListener {
            viewModel.clearAllFilters()
        }
    }

    private fun setupFab() {
        b.fabAdd.setOnClickListener {
            if (!viewModel.isSelectionMode.value) {
                val action = ExpenseListFragmentDirections
                    .actionExpenseListToExpenseForm(projectId = args.projectId)
                findNavController().navigate(action)
            }
        }
    }

    private fun setupSelectionBar() {
        val bar = b.selectionBar.root
        bar.findViewById<View>(R.id.btnCancel).setOnClickListener {
            viewModel.exitSelectionMode()
        }
        bar.findViewById<View>(R.id.btnDelete).setOnClickListener {
            showBatchDeleteDialog()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {

                // All three update atomically — no stale-value race between collectors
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

                launch {
                    viewModel.project.collectLatest { project ->
                        b.toolbar.title = project?.projectName ?: getString(R.string.manage_expenses)
                    }
                }

                launch {
                    viewModel.expenses.collectLatest { expenses ->
                        adapter.submitList(expenses)
                        updateListVisibility(expenses.isEmpty())
                    }
                }

                launch {
                    viewModel.totalExpense.collectLatest { total ->
                        b.tvTotalExpense.text = CurrencyUtils.format(total, "USD")
                    }
                }

                launch {
                    viewModel.expenseCount.collectLatest { count ->
                        b.tvExpenseCount.text = count.toString()
                    }
                }

                launch {
                    viewModel.activeFilterCount.collectLatest { count ->
                        b.tvFilterBadge.apply {
                            isVisible = count > 0
                            text = count.toString()
                        }
                    }
                }

                launch {
                    viewModel.filters.collectLatest { filters ->
                        b.chipClear.isVisible = filters.isActive
                    }
                }

                launch {
                    viewModel.deleteSuccess.collectLatest { success ->
                        if (success) {
                            Snackbar.make(b.root, R.string.expense_deleted, Snackbar.LENGTH_SHORT).show()
                            viewModel.resetDeleteSuccess()
                        }
                    }
                }

                launch {
                    viewModel.batchDeleteSuccess.collectLatest { success ->
                        if (success) {
                            showUndoSnackbar()
                            viewModel.resetBatchDeleteSuccess()
                        }
                    }
                }

                launch {
                    viewModel.isLoading.collectLatest { loading ->
                        b.progressBar.isVisible = loading
                    }
                }
            }
        }
    }

    private fun updateListVisibility(isEmpty: Boolean) {
        val hasFilters = viewModel.filters.value.isActive || viewModel.searchQuery.value.isNotBlank()
        b.emptyState.isVisible = isEmpty
        b.recyclerView.isVisible = !isEmpty
        if (isEmpty && hasFilters) {
            b.tvEmptyTitle.setText(R.string.no_expenses_found)
            b.tvEmptySubtitle.setText(R.string.no_expenses_found_hint)
        } else {
            b.tvEmptyTitle.setText(R.string.no_expenses)
            b.tvEmptySubtitle.setText(R.string.no_expenses_hint)
        }
    }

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
            .setTitle(R.string.confirm_batch_delete_expenses_title)
            .setMessage(resources.getQuantityString(
                R.plurals.confirm_batch_delete_expenses_message, count, count
            ))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                viewModel.deleteSelectedExpenses()
            }
            .show()
    }

    private fun showUndoSnackbar() {
        val count = viewModel.selectedCount.value
        Snackbar.make(
            b.root,
            resources.getString(R.string.expenses_deleted, count),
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
