package com.expensetracker.admin.ui.expense

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ExpenseRepository
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.Expense
import com.expensetracker.admin.domain.model.ExpenseSortBy
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExpenseListViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val projectRepository: ProjectRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val projectId: String = savedStateHandle["projectId"] ?: ""

    // ── Filter state ────────────────────────────────────────────────────────────
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filters = MutableStateFlow(ExpenseFilters())
    val filters: StateFlow<ExpenseFilters> = _filters.asStateFlow()

    /** Number of active non-default filter dimensions (excluding empty text query). */
    val activeFilterCount: StateFlow<Int> = _filters.map { f ->
        listOfNotNull(
            f.paymentStatus,
            f.startDate,
            f.endDate,
            f.amountMin,
            f.amountMax,
        ).size + if (f.sortBy != ExpenseSortBy.DATE || f.sortOrder != SortOrder.DESC) 1 else 0
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ── Filtered expense list ────────────────────────────────────────────────────
    /**
     * Debounced flatMapLatest:
     * - No query + no active filters → `getExpensesForProject` (fast, unfiltered)
     * - Has query OR active filters → `searchExpensesForProject` (scoped by projectId)
     */
    val expenses: StateFlow<List<Expense>> = combine(
        _searchQuery.debounce(300L),
        _filters,
    ) { query, filters -> Pair(query, filters) }
        .flatMapLatest { (query, filters) ->
            if (query.isNotBlank() || filters.isActive) {
                expenseRepository.searchExpensesForProject(projectId, filters, query)
            } else {
                expenseRepository.getExpensesForProject(projectId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    // ── Aggregation (unfiltered — used for summary card) ─────────────────────────
    val totalExpense: StateFlow<Double> = expenseRepository
        .getTotalExpenseForProject(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0.0,
        )

    val expenseCount: StateFlow<Int> = expenseRepository
        .getExpenseCountForProject(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0,
        )

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project.asStateFlow()

    private val _deleteSuccess = MutableStateFlow(false)
    val deleteSuccess: StateFlow<Boolean> = _deleteSuccess.asStateFlow()

    // ─── Selection mode state ─────────────────────────────────────────
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _selectedCount = MutableStateFlow(0)
    val selectedCount: StateFlow<Int> = _selectedCount.asStateFlow()

    private val _batchDeleteSuccess = MutableStateFlow(false)
    val batchDeleteSuccess: StateFlow<Boolean> = _batchDeleteSuccess.asStateFlow()

    private val _batchDeleteIds = MutableStateFlow<List<String>>(emptyList())
    val batchDeleteIds: StateFlow<List<String>> = _batchDeleteIds.asStateFlow()

    init {
        loadProject()
    }

    private fun loadProject() {
        viewModelScope.launch {
            _project.value = projectRepository.getProjectByIdSync(projectId)
        }
    }

    // ─── Filter methods ─────────────────────────────────────────────────────────

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun setPaymentStatus(status: PaymentStatus?) {
        _filters.value = _filters.value.copy(paymentStatus = status)
    }

    fun setDateRange(startDate: Long?, endDate: Long?) {
        _filters.value = _filters.value.copy(startDate = startDate, endDate = endDate)
    }

    fun setAmountRange(min: Double?, max: Double?) {
        _filters.value = _filters.value.copy(amountMin = min, amountMax = max)
    }

    fun setSort(sortBy: ExpenseSortBy, sortOrder: SortOrder) {
        _filters.value = _filters.value.copy(sortBy = sortBy, sortOrder = sortOrder)
    }

    fun clearAllFilters() {
        _searchQuery.value = ""
        _filters.value = ExpenseFilters()
    }

    // ─── Single delete ────────────────────────────────────────────────
    fun deleteExpense(expense: Expense) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                expenseRepository.deleteExpense(expense.expenseId)
                _deleteSuccess.value = true
            } catch (e: Exception) {
                _deleteSuccess.value = false
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun resetDeleteSuccess() {
        _deleteSuccess.value = false
    }

    // ─── Selection mode ───────────────────────────────────────────────

    fun enterSelectionMode(expenseId: String) {
        _isSelectionMode.value = true
        _selectedIds.value = setOf(expenseId)
        _selectedCount.value = 1
    }

    fun toggleSelection(expenseId: String) {
        _selectedIds.value = _selectedIds.value.toMutableSet().apply {
            if (contains(expenseId)) remove(expenseId) else add(expenseId)
        }
        _selectedCount.value = _selectedIds.value.size
        if (_selectedIds.value.isEmpty()) {
            _isSelectionMode.value = false
        }
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedIds.value = emptySet()
        _selectedCount.value = 0
    }

    /**
     * Soft-deletes all selected expenses.
     */
    fun deleteSelectedExpenses() {
        viewModelScope.launch {
            _isLoading.value = true
            val ids = _selectedIds.value.toList()
            if (ids.isNotEmpty()) {
                _batchDeleteIds.value = ids
                expenseRepository.softDeleteExpenses(ids)
                _batchDeleteSuccess.value = true
            }
            exitSelectionMode()
            _isLoading.value = false
        }
    }

    /**
     * Undoes the last batch delete by restoring the saved expense IDs.
     */
    fun undoBatchDelete() {
        viewModelScope.launch {
            val ids = _batchDeleteIds.value
            if (ids.isNotEmpty()) {
                expenseRepository.restoreExpenses(ids)
            }
            _batchDeleteIds.value = emptyList()
        }
    }

    fun resetBatchDeleteSuccess() {
        _batchDeleteSuccess.value = false
    }
}