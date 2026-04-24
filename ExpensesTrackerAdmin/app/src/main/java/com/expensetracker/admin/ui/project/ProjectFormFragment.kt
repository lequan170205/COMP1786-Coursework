package com.expensetracker.admin.ui.project

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentProjectFormBinding
import com.expensetracker.admin.databinding.ViewConfirmationSummaryBinding
import com.expensetracker.admin.domain.model.ProjectFormField
import com.expensetracker.admin.domain.model.ProjectStatus
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.snackbar.Snackbar
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ProjectFormFragment : Fragment() {

    private var _b: FragmentProjectFormBinding? = null
    private val b get() = _b!!

    private val args: ProjectFormFragmentArgs by navArgs()
    private val viewModel: ProjectFormViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentProjectFormBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupStatusDropdown()
        setupDatePickers()
        setupTextWatchers()
        setupButtons()
        observeViewModel()
    }

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    private fun setupStatusDropdown() {
        val items = ProjectStatus.entries.map { it.displayName }
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, items)
        b.actvStatus.setAdapter(adapter)
        b.actvStatus.setOnItemClickListener { _, _, position, _ ->
            viewModel.onStatusChanged(ProjectStatus.entries[position])
        }
        // Default
        b.actvStatus.setText(ProjectStatus.ACTIVE.displayName, false)
    }

    private fun setupDatePickers() {
        b.etStartDate.setOnClickListener {
            showDatePicker("Start Date") { date ->
                viewModel.onStartDateChanged(date)
                b.etStartDate.setText(DateUtils.formatDate(date))
                viewModel.onFieldFocused(ProjectFormField.START_DATE)
            }
        }
        b.tilStartDate.setEndIconOnClickListener { b.etStartDate.performClick() }

        b.etEndDate.setOnClickListener {
            showDatePicker("End Date") { date ->
                viewModel.onEndDateChanged(date)
                b.etEndDate.setText(DateUtils.formatDate(date))
                viewModel.onFieldFocused(ProjectFormField.END_DATE)
            }
        }
        b.tilEndDate.setEndIconOnClickListener { b.etEndDate.performClick() }
    }

    private fun showDatePicker(title: String, onSelected: (Long) -> Unit) {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(title)
            .build()
        picker.addOnPositiveButtonClickListener { date -> onSelected(date) }
        picker.show(parentFragmentManager, title)
    }

    private fun setupTextWatchers() {
        b.etProjectCode.doAfterTextChanged { viewModel.onProjectCodeChanged(it.toString()) }
        b.etProjectName.doAfterTextChanged { viewModel.onProjectNameChanged(it.toString()) }
        b.etDescription.doAfterTextChanged { viewModel.onDescriptionChanged(it.toString()) }
        b.etManager.doAfterTextChanged { viewModel.onManagerChanged(it.toString()) }
        b.etBudget.doAfterTextChanged { viewModel.onBudgetChanged(it.toString()) }
        b.etSpecialReqs.doAfterTextChanged { viewModel.onSpecialReqsChanged(it.toString()) }
        b.etClientDept.doAfterTextChanged { viewModel.onClientDeptChanged(it.toString()) }

        // Track focus for touch-based validation
        b.etProjectCode.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ProjectFormField.PROJECT_CODE) }
        b.etProjectName.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ProjectFormField.PROJECT_NAME) }
        b.etDescription.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ProjectFormField.DESCRIPTION) }
        b.etManager.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ProjectFormField.MANAGER) }
        b.etBudget.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ProjectFormField.BUDGET) }
    }

    private fun setupButtons() {
        // Step 1: "Next" — validates all fields and shows confirmation screen
        b.btnNext.setOnClickListener {
            val valid = viewModel.onNextPressed()
            if (!valid) {
                Snackbar.make(b.root, "Please fix the errors above", Snackbar.LENGTH_SHORT).show()
            }
        }

        // Step 2: "Back to Form" — returns from confirmation back to the form
        b.btnBackToForm.setOnClickListener {
            viewModel.onEditFromConfirmation()
        }

        // Step 3: "Save Project" — persists to the database
        b.btnSaveProject.setOnClickListener {
            viewModel.onConfirmSave()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // ── Confirmation step toggle ──────────────────────────
                launch {
                    viewModel.showConfirmation.collectLatest { show ->
                        b.formContainer.isVisible = !show
                        b.confirmationContainer.isVisible = show
                        // Swap the bottom action bar: "Next" in form mode, (Back + Save Project) in confirmation mode
                        b.btnNext.isVisible = !show
                        b.confirmationButtons.isVisible = show
                        if (show) populateConfirmation()
                    }
                }

                // ── Disable "Next" when form has validation errors OR uniqueness check is in-flight ─
                launch {
                    viewModel.fieldErrors.collectLatest { errors ->
                        val allValid = errors.values.all { it == null }
                        val isCheckingUniqueness = viewModel.isCheckingCodeUniqueness.value
                        b.btnNext.isEnabled = allValid && !isCheckingUniqueness
                    }
                }

                // ── Disable "Save" when errors OR uniqueness check OR saving is active ─────────
                launch {
                    viewModel.fieldErrors.collectLatest { errors ->
                        val hasErrors = errors.values.any { it != null }
                        val isCheckingUniqueness = viewModel.isCheckingCodeUniqueness.value
                        val isSaving = viewModel.isSaving.value
                        b.btnSaveProject.isEnabled = !hasErrors && !isCheckingUniqueness && !isSaving
                    }
                }

                // ── Disable "Save" when uniqueness check completes (re-enable) ─────────────
                launch {
                    viewModel.isCheckingCodeUniqueness.collectLatest { isChecking ->
                        // Also disable save while uniqueness is in-flight
                        val hasErrors = viewModel.fieldErrors.value.values.any { it != null }
                        val isSaving = viewModel.isSaving.value
                        b.btnSaveProject.isEnabled = !hasErrors && !isChecking && !isSaving
                    }
                }

                // ── Disable "Save" when save starts ───────────────────────────────────────
                launch {
                    viewModel.isSaving.collectLatest { isSaving ->
                        b.progressConfirm.isVisible = isSaving
                        b.btnBackToForm.isEnabled = !isSaving
                    }
                }

                // ── Pre-populate form fields from ViewModel (edit mode) ──
                launch {
                    viewModel.projectCode.collectLatest { code ->
                        if (b.etProjectCode.text.toString() != code) {
                            b.etProjectCode.setText(code)
                        }
                    }
                }
                launch {
                    viewModel.projectName.collectLatest { name ->
                        if (b.etProjectName.text.toString() != name) {
                            b.etProjectName.setText(name)
                        }
                    }
                }
                launch {
                    viewModel.description.collectLatest { desc ->
                        if (b.etDescription.text.toString() != desc) {
                            b.etDescription.setText(desc)
                        }
                    }
                }
                launch {
                    viewModel.manager.collectLatest { mgr ->
                        if (b.etManager.text.toString() != mgr) {
                            b.etManager.setText(mgr)
                        }
                    }
                }
                launch {
                    viewModel.budget.collectLatest { budget ->
                        if (b.etBudget.text.toString() != budget) {
                            b.etBudget.setText(budget)
                        }
                    }
                }
                launch {
                    viewModel.specialReqs.collectLatest { reqs ->
                        if (b.etSpecialReqs.text.toString() != reqs) {
                            b.etSpecialReqs.setText(reqs)
                        }
                    }
                }
                launch {
                    viewModel.clientDept.collectLatest { dept ->
                        if (b.etClientDept.text.toString() != dept) {
                            b.etClientDept.setText(dept)
                        }
                    }
                }
                launch {
                    viewModel.startDate.collectLatest { date ->
                        date?.let {
                            val formatted = DateUtils.formatDate(it)
                            if (b.etStartDate.text.toString() != formatted) {
                                b.etStartDate.setText(formatted)
                            }
                        }
                    }
                }
                launch {
                    viewModel.endDate.collectLatest { date ->
                        date?.let {
                            val formatted = DateUtils.formatDate(it)
                            if (b.etEndDate.text.toString() != formatted) {
                                b.etEndDate.setText(formatted)
                            }
                        }
                    }
                }
                launch {
                    viewModel.status.collectLatest { status ->
                        val displayName = status.displayName
                        if (b.actvStatus.text.toString() != displayName) {
                            b.actvStatus.setText(displayName, false)
                        }
                    }
                }

                // ── Live validation errors ─────────────────────────────
                launch {
                    viewModel.fieldErrors.collectLatest { errors ->
                        b.tilProjectCode.error = errors[ProjectFormField.PROJECT_CODE]
                        b.tilProjectName.error = errors[ProjectFormField.PROJECT_NAME]
                        b.tilDescription.error = errors[ProjectFormField.DESCRIPTION]
                        b.tilStartDate.error = errors[ProjectFormField.START_DATE]
                        b.tilEndDate.error = errors[ProjectFormField.END_DATE]
                        b.tilManager.error = errors[ProjectFormField.MANAGER]
                        b.tilBudget.error = errors[ProjectFormField.BUDGET]
                    }
                }

                // ── Saving indicator ────────────────────────────────────
                launch {
                    viewModel.isSaving.collectLatest { isSaving ->
                        b.progressConfirm.isVisible = isSaving
                        b.btnBackToForm.isEnabled = !isSaving
                    }
                }

                // ── Save success ───────────────────────────────────────
                launch {
                    viewModel.saveSuccess.collectLatest {
                        Snackbar.make(b.root, "Project saved successfully", Snackbar.LENGTH_SHORT).show()
                        findNavController().navigateUp()
                    }
                }

                // ── Error messages ──────────────────────────────────────
                launch {
                    viewModel.errorMessage.collectLatest { msg ->
                        Snackbar.make(b.root, msg, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun populateConfirmation() {
        val summaryBinding = ViewConfirmationSummaryBinding.bind(b.confirmationCard.root)

        summaryBinding.rowCode.tvKey.text = getString(R.string.project_id)
        summaryBinding.rowCode.tvValue.text = b.etProjectCode.text.toString()

        summaryBinding.rowName.tvKey.text = getString(R.string.project_name)
        summaryBinding.rowName.tvValue.text = b.etProjectName.text.toString()

        summaryBinding.rowDescription.tvKey.text = getString(R.string.project_description)
        summaryBinding.rowDescription.tvValue.text = b.etDescription.text.toString()

        summaryBinding.rowDates.tvKey.text = "Dates"
        val startDateStr = viewModel.startDate.value?.let { DateUtils.formatDate(it) } ?: b.etStartDate.text.toString()
        val endDateStr = viewModel.endDate.value?.let { DateUtils.formatDate(it) } ?: b.etEndDate.text.toString()
        summaryBinding.rowDates.tvValue.text = "$startDateStr → $endDateStr"

        summaryBinding.rowManager.tvKey.text = getString(R.string.project_manager)
        summaryBinding.rowManager.tvValue.text = b.etManager.text.toString()

        summaryBinding.rowBudget.tvKey.text = getString(R.string.project_budget)
        summaryBinding.rowBudget.tvValue.text = CurrencyUtils.format(
            b.etBudget.text.toString().toDoubleOrNull() ?: 0.0, "USD",
        )

        summaryBinding.rowStatus.tvKey.text = getString(R.string.project_status)
        summaryBinding.rowStatus.tvValue.text = b.actvStatus.text.toString()

        // Special requirements (optional)
        if (b.etSpecialReqs.text.toString().isNotBlank()) {
            summaryBinding.rowSpecialReqs.tvKey.text = getString(R.string.special_requirements)
            summaryBinding.rowSpecialReqs.tvValue.text = b.etSpecialReqs.text.toString()
            summaryBinding.rowSpecialReqs.root.isVisible = true
        } else {
            summaryBinding.rowSpecialReqs.root.isVisible = false
        }

        // Client / department (optional)
        if (b.etClientDept.text.toString().isNotBlank()) {
            summaryBinding.rowClientDept.tvKey.text = getString(R.string.client_department)
            summaryBinding.rowClientDept.tvValue.text = b.etClientDept.text.toString()
            summaryBinding.rowClientDept.root.isVisible = true
        } else {
            summaryBinding.rowClientDept.root.isVisible = false
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
