package com.expensetracker.admin.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.ProjectStatus
import com.expensetracker.admin.domain.model.ProjectWithSpent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProjectListViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    /**
     * Projects with their pre-computed total spent amounts.
     * Used by the adapter to display budget progress bars.
     */
    val projects: StateFlow<List<ProjectWithSpent>> = projectRepository.getAllProjectsWithSpent()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    // ─── Dashboard aggregates ─────────────────────────────────────────
    val projectCount: StateFlow<Int> = projectRepository.getTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalBudget: StateFlow<Double> = projectRepository.getTotalBudget()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val totalSpent: StateFlow<Double> = projectRepository.getTotalSpent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val activeCount: StateFlow<Int> = projectRepository.getActiveCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val completedCount: StateFlow<Int> = projectRepository.getCompletedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val onHoldCount: StateFlow<Int> = projectRepository.getOnHoldCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _deleteSuccess = MutableStateFlow(false)
    val deleteSuccess: StateFlow<Boolean> = _deleteSuccess.asStateFlow()

    // ─── Selection mode state ─────────────────────────────────────────
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _batchDeleteSuccess = MutableStateFlow(false)
    val batchDeleteSuccess: StateFlow<Boolean> = _batchDeleteSuccess.asStateFlow()

    private val _selectedCount = MutableStateFlow(0)
    val selectedCount: StateFlow<Int> = _selectedCount.asStateFlow()

    private val _batchDeleteIds = MutableStateFlow<List<String>>(emptyList())
    val batchDeleteIds: StateFlow<List<String>> = _batchDeleteIds.asStateFlow()

    // ─── Quick filter state ─────────────────────────────────────────────
    private val _quickFilter = MutableStateFlow<ProjectStatus?>(null)
    val quickFilter: StateFlow<ProjectStatus?> = _quickFilter.asStateFlow()

    /**
     * Filtered project list based on quick status filter.
     * Null filter = show all.
     */
    val filteredProjects: StateFlow<List<ProjectWithSpent>> = combine(
        projects,
        _quickFilter,
    ) { allProjects, filter ->
        if (filter == null) allProjects
        else allProjects.filter { it.project.projectStatus == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setQuickFilter(status: ProjectStatus?) {
        _quickFilter.value = status
    }

    // ─── Single delete ────────────────────────────────────────────────
    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            _isLoading.value = true
            projectRepository.deleteProject(projectId)
                .onSuccess { _deleteSuccess.value = true }
                .onFailure { _deleteSuccess.value = false }
            _isLoading.value = false
        }
    }

    fun resetDeleteSuccess() {
        _deleteSuccess.value = false
    }

    // ─── Selection mode ───────────────────────────────────────────────

    /**
     * Called on long-press — enters selection mode with the first item pre-selected.
     */
    fun enterSelectionMode(projectId: String) {
        _isSelectionMode.value = true
        _selectedIds.value = setOf(projectId)
        _selectedCount.value = 1
    }

    /**
     * Toggles selection for a given project. Exits selection mode if no items remain selected.
     */
    fun toggleSelection(projectId: String) {
        _selectedIds.value = _selectedIds.value.toMutableSet().apply {
            if (contains(projectId)) remove(projectId) else add(projectId)
        }
        _selectedCount.value = _selectedIds.value.size
        if (_selectedIds.value.isEmpty()) {
            _isSelectionMode.value = false
        }
    }

    /**
     * Exits selection mode and clears all selections.
     */
    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedIds.value = emptySet()
        _selectedCount.value = 0
    }

    /**
     * Soft-deletes all selected projects (cascades to their expenses).
     * Saves IDs for Undo before deleting.
     */
    fun deleteSelectedProjects() {
        viewModelScope.launch {
            _isLoading.value = true
            val ids = _selectedIds.value.toList()
            if (ids.isNotEmpty()) {
                _batchDeleteIds.value = ids // save for undo
                projectRepository.softDeleteProjects(ids)
                _batchDeleteSuccess.value = true
            }
            exitSelectionMode()
            _isLoading.value = false
        }
    }

    /**
     * Undoes the last batch delete by restoring the saved project IDs.
     */
    fun undoBatchDelete() {
        viewModelScope.launch {
            val ids = _batchDeleteIds.value
            if (ids.isNotEmpty()) {
                projectRepository.restoreProjects(ids)
            }
            _batchDeleteIds.value = emptyList()
        }
    }

    fun resetBatchDeleteSuccess() {
        _batchDeleteSuccess.value = false
    }

    // ─── Reset Database ─────────────────────────────────────────────────
    private val _resetSuccess = MutableSharedFlow<Boolean>()
    val resetSuccess: SharedFlow<Boolean> = _resetSuccess.asSharedFlow()

    /**
     * HARD-DELETES all local data from Room.
     * The Fragment MUST show a destructive AlertDialog before calling this.
     * This is a destructive, irreversible operation.
     */
    fun resetDatabase() {
        viewModelScope.launch {
            try {
                projectRepository.resetDatabase()
                _resetSuccess.emit(true)
            } catch (e: Exception) {
                _resetSuccess.emit(false)
            }
        }
    }

    // ─── Refresh ────────────────────────────────────────────────────────
    fun refreshProjects() {
        viewModelScope.launch {
            _isLoading.value = true
            // The Flow from Room is reactive — just briefly show loading state
            kotlinx.coroutines.delay(300)
            _isLoading.value = false
        }
    }
}