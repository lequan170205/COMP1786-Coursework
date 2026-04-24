package com.expensetracker.admin.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.AdvancedFilters
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private data class SearchQuartet<A, B, C, D>(
    val query: A,
    val isAdvanced: B,
    val filters: C,
    val quickStatus: D,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _isAdvancedSearch = MutableStateFlow(false)
    val isAdvancedSearch: StateFlow<Boolean> = _isAdvancedSearch.asStateFlow()

    private val _advancedFilters = MutableStateFlow(AdvancedFilters())
    val advancedFilters: StateFlow<AdvancedFilters> = _advancedFilters.asStateFlow()

    // ── Quick status filter (chip bar) ──────────────────────────────────
    private val _filterStatus = MutableStateFlow<ProjectStatus?>(null)
    val filterStatus: StateFlow<ProjectStatus?> = _filterStatus.asStateFlow()

    // ── Active filter count — used to display a badge on the filter icon ──────────
    val activeFilterCount: StateFlow<Int> = combine(_query, _advancedFilters, _filterStatus) { q, f, s ->
        var count = 0
        if (q.isNotBlank()) count++
        if (f.isActive) count++
        if (s != null) count++
        count
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ── Project search results ───────────────────────────────────────────────────
    val searchResults: StateFlow<List<Project>> = combine(
        _query,
        _isAdvancedSearch,
        _advancedFilters,
        _filterStatus,
    ) { query, isAdvanced, filters, filterStatus ->
        SearchQuartet(query, isAdvanced, filters, filterStatus)
    }.debounce(300L)
        .flatMapLatest { (query, isAdvanced, filters, filterStatus) ->
            when {
                filterStatus != null -> projectRepository.advancedSearch(
                    filters.copy(status = filterStatus)
                )
                isAdvanced && filters.isActive -> projectRepository.advancedSearch(filters)
                query.isNotBlank() -> projectRepository.searchProjects(query)
                else -> projectRepository.getAllProjects()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000, 0),
            initialValue = emptyList(),
        )

    fun onQueryChanged(value: String) {
        _query.value = value
        if (value.isNotBlank()) {
            _isAdvancedSearch.value = false
            _advancedFilters.value = AdvancedFilters()
            _filterStatus.value = null
        }
    }

    fun toggleAdvancedSearch() {
        _isAdvancedSearch.value = !_isAdvancedSearch.value
        if (_isAdvancedSearch.value) {
            _query.value = ""
            _filterStatus.value = null
        } else {
            _advancedFilters.value = AdvancedFilters()
        }
    }

    // ── Advanced project filters ──────────────────────────────────────────────

    fun onAdvancedFiltersChanged(filters: AdvancedFilters) {
        _advancedFilters.value = filters
    }

    fun setFilterStartDate(date: Long?) {
        _advancedFilters.value = _advancedFilters.value.copy(startDate = date)
    }

    fun setFilterEndDate(date: Long?) {
        _advancedFilters.value = _advancedFilters.value.copy(endDate = date)
    }

    /** Quick-chip project status. */
    fun setProjectStatus(status: ProjectStatus?) {
        _filterStatus.value = status
    }

    /** Manager filter. */
    fun setFilterManager(manager: String?) {
        _advancedFilters.value = _advancedFilters.value.copy(manager = manager)
    }

    /**
     * Resets ALL filter state.
     * Called by the bottom sheet "Clear All" button.
     */
    fun clearAllFilters() {
        _advancedFilters.value = AdvancedFilters()
        _filterStatus.value = null
        _query.value = ""
        _isAdvancedSearch.value = false
    }
}