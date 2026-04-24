package com.expensetracker.admin.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.BottomSheetAdvancedSearchBinding
import com.expensetracker.admin.domain.model.ExpenseSortBy
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.domain.model.SortOrder
import com.expensetracker.admin.util.DateUtils
import androidx.fragment.app.viewModels
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.datepicker.MaterialDatePicker
import dagger.hilt.android.AndroidEntryPoint

/**
 * Advanced filter bottom sheet for expense search within a single project.
 * Enforces parent-child relationship — only accessible from ExpenseListFragment.
 *
 * Controls:
 *  - Payment Status: single-select chips (All / Pending / Approved / Rejected)
 *  - Date Range: Material DatePicker from/to
 *  - Amount Range: min/max TextInputEditText (numberDecimal), validated client-side
 *  - Sort: two ChipGroups — dimension (Date / Amount) + direction (▼ Desc / ▲ Asc)
 *
 * All state is written directly to [ExpenseListViewModel] via setter methods.
 */
@AndroidEntryPoint
class ExpenseFilterBottomSheet : BottomSheetDialogFragment() {

    private var _b: BottomSheetAdvancedSearchBinding? = null
    private val b get() = _b!!

    private val viewModel: ExpenseListViewModel by viewModels({ requireParentFragment() })

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = BottomSheetAdvancedSearchBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupDismiss()
        setupStatusChips()
        setupDatePickers()
        setupAmountInputs()
        setupSortChips()
        setupButtons()
        prefillCurrentFilters()
    }

    // ── Dismiss ─────────────────────────────────────────────────────────────────

    private fun setupDismiss() {
        b.btnClose.setOnClickListener { dismiss() }
    }

    // ── Payment Status Chips ────────────────────────────────────────────────────

    private fun setupStatusChips() {
        b.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            val status: PaymentStatus? = when {
                checkedIds.isEmpty() -> null
                checkedIds.contains(R.id.chipPending)  -> PaymentStatus.PENDING
                checkedIds.contains(R.id.chipApproved) -> PaymentStatus.APPROVED
                checkedIds.contains(R.id.chipRejected) -> PaymentStatus.REJECTED
                else -> null
            }
            viewModel.setPaymentStatus(status)
        }
    }

    // ── Date Pickers ─────────────────────────────────────────────────────────────

    private fun setupDatePickers() {
        b.etDateFrom.setOnClickListener { pickDate(isFrom = true) }
        b.etDateTo.setOnClickListener   { pickDate(isFrom = false) }
    }

    private fun pickDate(isFrom: Boolean) {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(if (isFrom) getString(R.string.from_date) else getString(R.string.to_date))
            .build()

        picker.addOnPositiveButtonClickListener { date ->
            if (isFrom) {
                viewModel.setDateRange(date, viewModel.filters.value.endDate)
                b.etDateFrom.setText(DateUtils.formatDate(date))
            } else {
                viewModel.setDateRange(viewModel.filters.value.startDate, date)
                b.etDateTo.setText(DateUtils.formatDate(date))
            }
        }
        picker.show(parentFragmentManager, "date_filter")
    }

    // ── Amount Inputs ───────────────────────────────────────────────────────────

    private fun setupAmountInputs() {
        val clearError = { b.tvAmountError.isVisible = false }

        b.etAmountMin.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_NEXT) {
                b.etAmountMax.requestFocus()
                true
            } else false
        }

        b.etAmountMin.setOnFocusChangeListener { _, _ -> clearError() }
        b.etAmountMax.setOnFocusChangeListener { _, _ -> clearError() }
    }

    // ── Sort Chips ───────────────────────────────────────────────────────────────

    private fun setupSortChips() {
        b.chipGroupSortBy.setOnCheckedStateChangeListener { _, checkedIds ->
            val sortBy = when {
                checkedIds.contains(R.id.chipSortAmount) -> ExpenseSortBy.AMOUNT
                else                                       -> ExpenseSortBy.DATE
            }
            viewModel.setSort(sortBy, viewModel.filters.value.sortOrder)
        }

        b.chipGroupSortOrder.setOnCheckedStateChangeListener { _, checkedIds ->
            val sortOrder = when {
                checkedIds.contains(R.id.chipAsc) -> SortOrder.ASC
                else                               -> SortOrder.DESC
            }
            viewModel.setSort(viewModel.filters.value.sortBy, sortOrder)
        }
    }

    // ── Apply / Clear Buttons ───────────────────────────────────────────────────

    private fun setupButtons() {
        b.btnApply.setOnClickListener {
            val filters = viewModel.filters.value
            val startDate = filters.startDate
            val endDate   = filters.endDate
            if (startDate != null && endDate != null && startDate > endDate) {
                b.etDateTo.error = getString(R.string.err_end_after_start)
                return@setOnClickListener
            }

            val minText = b.etAmountMin.text?.toString()?.takeIf { it.isNotBlank() }
            val maxText = b.etAmountMax.text?.toString()?.takeIf { it.isNotBlank() }
            val minAmount = minText?.toDoubleOrNull()
            val maxAmount = maxText?.toDoubleOrNull()

            if (minAmount != null && maxAmount != null && minAmount > maxAmount) {
                b.tvAmountError.isVisible = true
                return@setOnClickListener
            }

            viewModel.setAmountRange(minAmount, maxAmount)
            dismiss()
        }

        b.btnClear.setOnClickListener {
            viewModel.clearAllFilters()
            clearAllFields()
            dismiss()
        }
    }

    private fun clearAllFields() {
        b.chipGroupStatus.clearCheck()
        b.etDateFrom.text?.clear()
        b.etDateTo.text?.clear()
        b.etAmountMin.text?.clear()
        b.etAmountMax.text?.clear()
        b.tvAmountError.isVisible = false
        b.etDateTo.error = null
        b.chipSortDate.isChecked = true
        b.chipDesc.isChecked = true
    }

    // ── Prefill ────────────────────────────────────────────────────────────────

    private fun prefillCurrentFilters() {
        val f = viewModel.filters.value

        when (f.paymentStatus) {
            PaymentStatus.PENDING  -> b.chipPending.isChecked = true
            PaymentStatus.APPROVED -> b.chipApproved.isChecked = true
            PaymentStatus.REJECTED -> b.chipRejected.isChecked = true
            null, PaymentStatus.PAID, PaymentStatus.REIMBURSED -> b.chipAll.isChecked = true
        }

        f.startDate?.let { b.etDateFrom.setText(DateUtils.formatDate(it)) }
        f.endDate?.let   { b.etDateTo.setText(DateUtils.formatDate(it)) }

        f.amountMin?.let { b.etAmountMin.setText(it.toString()) }
        f.amountMax?.let { b.etAmountMax.setText(it.toString()) }

        when (f.sortBy) {
            ExpenseSortBy.DATE   -> b.chipSortDate.isChecked = true
            ExpenseSortBy.AMOUNT -> b.chipSortAmount.isChecked = true
        }

        when (f.sortOrder) {
            SortOrder.DESC -> b.chipDesc.isChecked = true
            SortOrder.ASC  -> b.chipAsc.isChecked  = true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
