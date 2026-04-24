package com.expensetracker.admin.ui.search

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentSearchBinding
import com.expensetracker.admin.domain.model.ProjectStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Project-only global search.
 * Expense search and filtering live inside [com.expensetracker.admin.ui.expense.ExpenseListFragment]
 * where parent projectId is enforced by navigation.
 */
@AndroidEntryPoint
class SearchFragment : Fragment() {

    private var _b: FragmentSearchBinding? = null
    private val b get() = _b!!

    private val viewModel: SearchViewModel by viewModels()

    // ── Adapter ─────────────────────────────────────────────────────────────────
    private val projectAdapter = SearchProjectAdapter(
        onItemClick = { project ->
            val action = SearchFragmentDirections
                .actionSearchToProjectDetail(project.projectId)
            findNavController().navigate(action)
        },
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentSearchBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupToolbar()
        setupSearchBar()
        setupQuickFilterChips()
        observeViewModel()
    }

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    private fun setupRecyclerView() {
        b.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        b.recyclerView.adapter = projectAdapter
    }

    private fun setupSearchBar() {
        b.searchEditText.doAfterTextChanged { text ->
            viewModel.onQueryChanged(text?.toString() ?: "")
        }
    }

    private fun setupQuickFilterChips() {
        b.chipGroupFilters.setOnCheckedStateChangeListener { _, checkedIds: List<Int> ->
            val status = when {
                checkedIds.isEmpty() -> null
                checkedIds.contains(R.id.chipActive)    -> ProjectStatus.ACTIVE
                checkedIds.contains(R.id.chipCompleted) -> ProjectStatus.COMPLETED
                checkedIds.contains(R.id.chipOnHold)    -> ProjectStatus.ON_HOLD
                else -> null
            }
            viewModel.setProjectStatus(status)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {

                // ── Project results ──────────────────────────────────────────────
                launch {
                    viewModel.searchResults.collectLatest { results ->
                        projectAdapter.submitList(results)
                        b.recyclerView.isVisible = results.isNotEmpty()
                        b.emptyState.isVisible = results.isEmpty()
                    }
                }

                // ── Active filter badge ───────────────────────────────────────
                launch {
                    viewModel.activeFilterCount.collectLatest { count ->
                        b.tvFilterBadge.apply {
                            isVisible = count > 0
                            text = count.toString()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
