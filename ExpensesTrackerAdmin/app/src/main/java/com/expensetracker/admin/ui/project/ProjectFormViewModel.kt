package com.expensetracker.admin.ui.project

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectFormField
import com.expensetracker.admin.domain.model.ProjectStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * ViewModel for the project create / edit form.
 *
 * Validation runs per-field as soon as the user touches a field.
 * Once all fields are valid, pressing "Next" shows a confirmation screen
 * populated with the entered values. Only "Confirm & Save" persists to the DB.
 */
@HiltViewModel
class ProjectFormViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val projectIdToEdit: String? = savedStateHandle["projectId"]

    // ─── Form backing state ──────────────────────────────────────────────
    private val _projectCode = MutableStateFlow("")
    val projectCode: StateFlow<String> = _projectCode.asStateFlow()

    private val _projectName = MutableStateFlow("")
    val projectName: StateFlow<String> = _projectName.asStateFlow()

    private val _description = MutableStateFlow("")
    val description: StateFlow<String> = _description.asStateFlow()

    private val _startDate = MutableStateFlow<Long?>(null)
    val startDate: StateFlow<Long?> = _startDate.asStateFlow()

    private val _endDate = MutableStateFlow<Long?>(null)
    val endDate: StateFlow<Long?> = _endDate.asStateFlow()

    private val _manager = MutableStateFlow("")
    val manager: StateFlow<String> = _manager.asStateFlow()

    private val _budget = MutableStateFlow("")
    val budget: StateFlow<String> = _budget.asStateFlow()

    private val _status = MutableStateFlow(ProjectStatus.ACTIVE)
    val status: StateFlow<ProjectStatus> = _status.asStateFlow()

    private val _specialReqs = MutableStateFlow("")
    val specialReqs: StateFlow<String> = _specialReqs.asStateFlow()

    private val _clientDept = MutableStateFlow("")
    val clientDept: StateFlow<String> = _clientDept.asStateFlow()

    private val _createdAt = MutableStateFlow(0L)
    val createdAt: StateFlow<Long> = _createdAt.asStateFlow()

    private val _updatedAt = MutableStateFlow(0L)
    val updatedAt: StateFlow<Long> = _updatedAt.asStateFlow()

    // ─── Touch tracking (field shows error only after user has touched it) ─
    private val _touched = MutableStateFlow(emptySet<ProjectFormField>())
    val touched: StateFlow<Set<ProjectFormField>> = _touched.asStateFlow()

    // ─── Per-field validation errors ──────────────────────────────────────
    private val _fieldErrors = MutableStateFlow<Map<ProjectFormField, String?>>(emptyMap())
    val fieldErrors: StateFlow<Map<ProjectFormField, String?>> = _fieldErrors.asStateFlow()

    // ─── Confirmation step ─────────────────────────────────────────────────
    private val _showConfirmation = MutableStateFlow(false)
    val showConfirmation: StateFlow<Boolean> = _showConfirmation.asStateFlow()

    // ─── Saving state ─────────────────────────────────────────────────────
    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    // ─── Events ───────────────────────────────────────────────────────────
    private val _saveSuccess = MutableSharedFlow<Unit>()
    val saveSuccess: SharedFlow<Unit> = _saveSuccess.asSharedFlow()

    private val _errorMessage = MutableSharedFlow<String>()
    val errorMessage: SharedFlow<String> = _errorMessage.asSharedFlow()

    // ─── Editing mode ─────────────────────────────────────────────────────
    val isEditing: Boolean = projectIdToEdit != null
    private var existingProject: Project? = null

    // ─── Project code uniqueness check ─────────────────────────────────
    /**
     * Tracks whether an async uniqueness check is in-flight.
     * The "Next" / "Save" buttons are blocked while this is true.
     */
    private val _isCheckingCodeUniqueness = MutableStateFlow(false)
    val isCheckingCodeUniqueness: StateFlow<Boolean> = _isCheckingCodeUniqueness.asStateFlow()

    /** Debounce job — cancelled and restarted on every keystroke. */
    private var codeUniquenessJob: Job? = null

    /** Debounce delay in ms — gives the user time to finish typing before hitting the DB. */
    private val CODE_CHECK_DEBOUNCE_MS = 400L

    /**
     * Stores the async uniqueness check result.
     * null = code is unique (or check not yet run); non-null = error message.
     * Set to null on every keystroke (reset), then updated by the async check.
     */
    private val _codeUniquenessError = MutableStateFlow<String?>(null)
    val codeUniquenessError: StateFlow<String?> = _codeUniquenessError.asStateFlow()

    init {
        if (isEditing) {
            loadProject(projectIdToEdit!!)
        }
    }

    private fun loadProject(id: String) {
        viewModelScope.launch {
            projectRepository.getProjectByIdSync(id)?.let { project ->
                existingProject = project
                _projectCode.value = project.projectCode
                _projectName.value = project.projectName
                _description.value = project.projectDescription
                _startDate.value = project.startDate
                _endDate.value = project.endDate
                _manager.value = project.projectManager
                _budget.value = project.projectBudget.toString()
                _status.value = project.projectStatus
                _specialReqs.value = project.specialRequirements ?: ""
                _clientDept.value = project.clientDepartment ?: ""
                _createdAt.value = project.createdAt
                _updatedAt.value = project.updatedAt
            }
        }
    }

    /**
     * Performs an async uniqueness check for the project code.
     * Called debounced on every keystroke via `onProjectCodeChanged`.
     * Sets `_codeUniquenessError` to an error message if the code is taken,
     * or null if it is unique / the same as the current edit.
     */
    private suspend fun checkCodeUniqueness(code: String) {
        // Skip if the code is blank — the format validation will handle that case
        if (code.isBlank()) {
            _codeUniquenessError.value = null
            return
        }
        // Pass `existingProject?.projectId` so the check correctly skips the current record when editing
        val isUnique = projectRepository.isProjectCodeUnique(code, existingProject?.projectId)
        if (!isUnique) {
            _codeUniquenessError.value = "This project code is already in use"
            // Re-trigger the field error display if the user has already touched the field
            if (ProjectFormField.PROJECT_CODE in _touched.value) {
                validateField(ProjectFormField.PROJECT_CODE)
            }
        } else {
            _codeUniquenessError.value = null
        }
        _isCheckingCodeUniqueness.value = false
    }

    // ─── Field updates (triggered from UI as user types / selects) ────────
    fun onProjectCodeChanged(value: String) {
        _projectCode.value = value
        if (ProjectFormField.PROJECT_CODE in _touched.value) validateField(ProjectFormField.PROJECT_CODE)
        // Debounced async uniqueness check — reset previous job and start a new one
        _codeUniquenessError.value = null  // clear stale error while user is typing
        codeUniquenessJob?.cancel()
        codeUniquenessJob = viewModelScope.launch {
            delay(CODE_CHECK_DEBOUNCE_MS)
            checkCodeUniqueness(value)
        }
    }

    fun onProjectNameChanged(value: String) {
        _projectName.value = value
        if (ProjectFormField.PROJECT_NAME in _touched.value) validateField(ProjectFormField.PROJECT_NAME)
    }

    fun onDescriptionChanged(value: String) {
        _description.value = value
        if (ProjectFormField.DESCRIPTION in _touched.value) validateField(ProjectFormField.DESCRIPTION)
    }

    fun onStartDateChanged(value: Long?) {
        _startDate.value = value
        if (ProjectFormField.START_DATE in _touched.value) validateField(ProjectFormField.START_DATE)
        // Re-validate endDate if it exists (end must be ≥ start)
        if (_endDate.value != null && ProjectFormField.END_DATE in _touched.value) {
            validateField(ProjectFormField.END_DATE)
        }
    }

    fun onEndDateChanged(value: Long?) {
        _endDate.value = value
        if (ProjectFormField.END_DATE in _touched.value) validateField(ProjectFormField.END_DATE)
    }

    fun onManagerChanged(value: String) {
        _manager.value = value
        if (ProjectFormField.MANAGER in _touched.value) validateField(ProjectFormField.MANAGER)
    }

    fun onBudgetChanged(value: String) {
        _budget.value = value
        if (ProjectFormField.BUDGET in _touched.value) validateField(ProjectFormField.BUDGET)
    }

    fun onStatusChanged(value: ProjectStatus) {
        _status.value = value
    }

    fun onSpecialReqsChanged(value: String) {
        _specialReqs.value = value
    }

    fun onClientDeptChanged(value: String) {
        _clientDept.value = value
    }

    // ─── Touch tracking ───────────────────────────────────────────────────
    fun onFieldFocused(field: ProjectFormField) {
        if (field !in _touched.value) {
            _touched.value = _touched.value + field
            validateField(field)
        }
    }

    // ─── Validation ───────────────────────────────────────────────────────
    private fun validateField(field: ProjectFormField) {
        _fieldErrors.update { errors ->
            errors.toMutableMap().apply {
                put(field, computeError(field))
            }
        }
    }

    private fun computeError(field: ProjectFormField): String? {
        return when (field) {
            ProjectFormField.PROJECT_CODE -> {
                when {
                    _projectCode.value.isBlank() -> "Please enter a project code"
                    _projectCode.value.length < 3 -> "Project code must be at least 3 characters"
                    !_projectCode.value.matches(Regex("^[A-Za-z0-9\\-]+$")) ->
                        "Only letters, numbers, and dashes allowed"
                    // Async uniqueness error — set by debounced checkCodeUniqueness()
                    _codeUniquenessError.value != null -> _codeUniquenessError.value
                    else -> null
                }
            }

            ProjectFormField.PROJECT_NAME -> {
                when {
                    _projectName.value.isBlank() -> "Please enter the project name"
                    _projectName.value.length < 2 -> "Project name must be at least 2 characters"
                    else -> null
                }
            }

            ProjectFormField.DESCRIPTION -> {
                when {
                    _description.value.isBlank() -> "Please enter the project description"
                    _description.value.length < 5 -> "Description must be at least 5 characters"
                    else -> null
                }
            }

            ProjectFormField.START_DATE -> {
                if (_startDate.value == null) "Please select a start date" else null
            }

            ProjectFormField.END_DATE -> {
                when {
                    _endDate.value == null -> "Please select an end date"
                    _startDate.value != null && _endDate.value!! < _startDate.value!! ->
                        "End date must be on or after start date"
                    else -> null
                }
            }

            ProjectFormField.MANAGER -> {
                when {
                    _manager.value.isBlank() -> "Please enter the project manager"
                    _manager.value.length < 2 -> "Manager name must be at least 2 characters"
                    else -> null
                }
            }

            ProjectFormField.BUDGET -> {
                when (val budget = _budget.value.toDoubleOrNull()) {
                    null -> "Please enter a valid number"
                    else -> if (budget <= 0) "Budget must be greater than 0" else null
                }
            }
        }
    }

    /** Validates ALL fields and returns true only if every error is null. */
    fun isFormValid(): Boolean {
        ProjectFormField.entries.forEach { validateField(it) }
        return _fieldErrors.value.values.all { it == null }
    }

    /** Returns true only if every required field is non-null / non-blank (ignores untouched errors). */
    fun isReadyToConfirm(): Boolean {
        return _projectCode.value.isNotBlank() &&
                _projectName.value.isNotBlank() &&
                _description.value.isNotBlank() &&
                _startDate.value != null &&
                _endDate.value != null &&
                _manager.value.isNotBlank() &&
                _budget.value.toDoubleOrNull()?.let { it > 0 } == true
    }

    // ─── Confirmation step ─────────────────────────────────────────────────
    /**
     * Called when the user presses "Next" on the form.
     * Validates all fields; if valid, sets showConfirmation = true
     * so the UI can display the confirmation screen.
     */
    fun onNextPressed(): Boolean {
        // Cancel any in-flight uniqueness check and run synchronously
        codeUniquenessJob?.cancel()
        val uniquenessPassed = runCodeUniquenessCheckSync()

        // Mark all fields as touched to surface all errors
        _touched.value = ProjectFormField.entries.toSet()
        if (!isFormValid()) return false
        if (!uniquenessPassed) return false

        if (!isReadyToConfirm()) return false

        _showConfirmation.value = true
        return true
    }

    /**
     * Cancels any debounced job and runs the uniqueness check synchronously.
     * Updates `_codeUniquenessError` accordingly.
     * Returns `true` if the code is unique (or check not applicable), `false` if it is a duplicate.
     */
    private fun runCodeUniquenessCheckSync(): Boolean {
        val code = _projectCode.value
        // Run blocking check on the current thread (Room is a suspend API but this runs on
        // the main thread — Room with SQLite is fast enough for a single-row lookup).
        // This call is synchronous and will block briefly; for heavier DBs use a coroutine.
        var isUnique = true
        // Skip if blank (format validation will handle it)
        if (code.isNotBlank()) {
            // Use runBlocking as a safety bridge — in practice Room's SQLite is sub-ms for single-row lookups
            isUnique = kotlinx.coroutines.runBlocking {
                projectRepository.isProjectCodeUnique(code, existingProject?.projectId)
            }
        }
        if (!isUnique) {
            _codeUniquenessError.value = "This project code is already in use"
            _isCheckingCodeUniqueness.value = false
            // Re-trigger the field error display
            if (ProjectFormField.PROJECT_CODE in _touched.value) {
                validateField(ProjectFormField.PROJECT_CODE)
            }
        }
        return isUnique
    }

    /** Called when the user presses "Save Project". Validates, then saves to DB. */
    fun onConfirmSave() {
        // Cancel any in-flight uniqueness check and run synchronously
        codeUniquenessJob?.cancel()
        val uniquenessPassed = runCodeUniquenessCheckSync()

        _touched.value = ProjectFormField.entries.toSet()
        if (!isFormValid()) return
        if (!uniquenessPassed) return

        _isSaving.value = true
        viewModelScope.launch {
            try {
                val project = buildProject()
                val result = if (isEditing) {
                    projectRepository.updateProject(project)
                } else {
                    projectRepository.insertProject(project)
                }
                result.fold(
                    onSuccess = { _saveSuccess.emit(Unit) },
                    onFailure = { _errorMessage.emit(it.message ?: "Failed to save project") },
                )
            } catch (e: Exception) {
                _errorMessage.emit(e.message ?: "Failed to save project")
            } finally {
                _isSaving.value = false
            }
        }
    }

    /** Called when the user presses "Edit" on the confirmation screen — returns to the form. */
    fun onEditFromConfirmation() {
        _showConfirmation.value = false
    }

    // ─── Build domain model ───────────────────────────────────────────────
    private fun buildProject(): Project {
        val now = System.currentTimeMillis()
        // For new projects, createdAt is set here for the first time.
        // For existing projects, createdAt is restored from the DB in loadProject().
        val createdAt = if (existingProject != null) _createdAt.value else now
        return Project(
            projectId = existingProject?.projectId ?: UUID.randomUUID().toString(),
            projectCode = _projectCode.value.trim(),
            projectName = _projectName.value.trim(),
            projectDescription = _description.value.trim(),
            startDate = _startDate.value!!,
            endDate = _endDate.value!!,
            projectManager = _manager.value.trim(),
            projectStatus = _status.value,
            projectBudget = _budget.value.toDoubleOrNull() ?: 0.0,
            specialRequirements = _specialReqs.value.takeIf { it.isNotBlank() },
            clientDepartment = _clientDept.value.takeIf { it.isNotBlank() },
            createdAt = createdAt,
            updatedAt = now,          // always set to current time on every save
            // Always reset isSynced so every local change (new or edited) is picked up on next sync
            lastSyncedAt = null,
            isSynced = false,
        )
    }
}
