package com.expensetracker.admin.ui.expense

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.remote.CurrencyApi
import com.expensetracker.admin.data.repository.ExpenseRepository
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.Expense
import com.expensetracker.admin.domain.model.ExpenseFormField
import com.expensetracker.admin.domain.model.ExpenseType
import com.expensetracker.admin.domain.model.PaymentMethod
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils
import android.util.Log
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * ViewModel for the expense create / edit form.
 *
 * Validation runs per-field after the user has touched the field.
 * All required fields must be valid before saving is enabled.
 */
@HiltViewModel
class ExpenseFormViewModel @Inject constructor(
    private val expenseRepository: ExpenseRepository,
    private val projectRepository: ProjectRepository,
    private val currencyApi: CurrencyApi,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    companion object {
        private const val TAG = "ExpenseFormViewModel"
    }

    val projectId: String = savedStateHandle["projectId"] ?: ""

    private val expenseIdToEdit: String? = savedStateHandle["expenseId"]

    private var projectStartDate: Long? = null
    private var projectEndDate: Long? = null
    private var projectBudget: Double? = null

    private var currentTotalExpense: Double = 0.0
    private var originalExpenseAmount: Double = 0.0

    private var exchangeRates: Map<String, Double> = emptyMap()
    /** True once rates have been fetched at least once. */
    private var ratesLoaded = false

    /** Live USD preview shown in the UI below the amount field. */
    private val _convertedAmountUsd = MutableStateFlow<Double?>(null)
    val convertedAmountUsd: StateFlow<Double?> = _convertedAmountUsd.asStateFlow()

    // ─── Form backing state ──────────────────────────────────────────────
    private val _dateOfExpense = MutableStateFlow<Long?>(null)
    val dateOfExpense: StateFlow<Long?> = _dateOfExpense.asStateFlow()

    private val _amount = MutableStateFlow("")
    val amount: StateFlow<String> = _amount.asStateFlow()

    private val _currency = MutableStateFlow("USD")
    val currency: StateFlow<String> = _currency.asStateFlow()

    private val _expenseType = MutableStateFlow<ExpenseType?>(null)
    val expenseType: StateFlow<ExpenseType?> = _expenseType.asStateFlow()

    private val _paymentMethod = MutableStateFlow<PaymentMethod?>(null)
    val paymentMethod: StateFlow<PaymentMethod?> = _paymentMethod.asStateFlow()

    private val _claimant = MutableStateFlow("")
    val claimant: StateFlow<String> = _claimant.asStateFlow()

    private val _paymentStatus = MutableStateFlow(PaymentStatus.PENDING)
    val paymentStatus: StateFlow<PaymentStatus> = _paymentStatus.asStateFlow()

    private val _description = MutableStateFlow("")
    val description: StateFlow<String> = _description.asStateFlow()

    private val _location = MutableStateFlow("")
    val location: StateFlow<String> = _location.asStateFlow()

    private val _receiptPath = MutableStateFlow<String?>(null)
    val receiptPath: StateFlow<String?> = _receiptPath.asStateFlow()

    private val _latitude = MutableStateFlow<Double?>(null)
    val latitude: StateFlow<Double?> = _latitude.asStateFlow()

    private val _longitude = MutableStateFlow<Double?>(null)
    val longitude: StateFlow<Double?> = _longitude.asStateFlow()

    // ─── Touch tracking ───────────────────────────────────────────────────
    private val _touched = MutableStateFlow(emptySet<ExpenseFormField>())
    val touched: StateFlow<Set<ExpenseFormField>> = _touched.asStateFlow()

    // ─── Per-field validation errors ──────────────────────────────────────
    private val _fieldErrors = MutableStateFlow<Map<ExpenseFormField, String?>>(emptyMap())
    val fieldErrors: StateFlow<Map<ExpenseFormField, String?>> = _fieldErrors.asStateFlow()

    // ─── Saving state ─────────────────────────────────────────────────────
    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    // ─── Events ───────────────────────────────────────────────────────────
    private val _saveSuccess = MutableSharedFlow<Unit>()
    val saveSuccess: SharedFlow<Unit> = _saveSuccess.asSharedFlow()

    private val _errorMessage = MutableSharedFlow<String>()
    val errorMessage: SharedFlow<String> = _errorMessage.asSharedFlow()

    // ─── Editing mode ─────────────────────────────────────────────────────
    val isEditing: Boolean = expenseIdToEdit != null
    private var existingExpense: Expense? = null

    init {
        // Primary: Retrofit + Gson (same approach as User App)
        viewModelScope.launch {
            try {
                val response = currencyApi.getExchangeRates("usd")
                exchangeRates = response.rates
                ratesLoaded = true
                Log.d(TAG, "FX rates loaded: ${response.rates.size} currencies, date=${response.date}, eur=${response.rates["eur"]}, vnd=${response.rates["vnd"]}")
                refreshConvertedAmount()
            } catch (e: Exception) {
                Log.e(TAG, "Retrofit FX fetch failed: ${e::class.simpleName}: ${e.message}")
            }
        }
        // Fallback: direct OkHttp fetch (no Gson) — always runs on IO dispatcher.
        // Isolates whether Retrofit/Gson silently drops the "usd" key.
        viewModelScope.launch {
            try {
                val client = okhttp3.OkHttpClient()
                val req = okhttp3.Request.Builder()
                    .url("https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json")
                    .build()
                val resp = withContext(Dispatchers.IO) { client.newCall(req).execute() }
                val body = resp.body?.string() ?: ""
                Log.d(TAG, "Direct FX HTTP ${resp.code}, body preview: ${body.take(300)}")
                if (body.contains("\"usd\"")) {
                    Log.d(TAG, "Direct fetch: JSON contains 'usd' key — Gson should match it")
                } else {
                    Log.w(TAG, "Direct fetch: 'usd' NOT found. Body: ${body.take(100)}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Direct FX fetch failed: ${e::class.simpleName}: ${e.message}")
            }
        }

        viewModelScope.launch {
            projectRepository.getProjectByIdSync(projectId)?.let { project ->
                projectStartDate = project.startDate
                projectEndDate = project.endDate
                projectBudget = project.projectBudget

                if (ExpenseFormField.DATE_OF_EXPENSE in _touched.value) validateField(ExpenseFormField.DATE_OF_EXPENSE)
                if (ExpenseFormField.AMOUNT in _touched.value) validateField(ExpenseFormField.AMOUNT)
            }
        }

        viewModelScope.launch {
            expenseRepository.getTotalExpenseForProject(projectId).collectLatest { total ->
                currentTotalExpense = total
                if (ExpenseFormField.AMOUNT in _touched.value) validateField(ExpenseFormField.AMOUNT)
            }
        }
        if (isEditing) {
            loadExpense(expenseIdToEdit!!)
        }
    }

    private fun loadExpense(id: String) {
        viewModelScope.launch {
            expenseRepository.getExpenseByIdSync(id)?.let { expense ->
                existingExpense = expense
                originalExpenseAmount = expense.amountUsd ?: 0.0

                _dateOfExpense.value = expense.dateOfExpense
                _amount.value = expense.amount.toString()
                _currency.value = expense.currency
                _expenseType.value = expense.expenseType
                _paymentMethod.value = expense.paymentMethod
                _claimant.value = expense.claimant
                _paymentStatus.value = expense.paymentStatus
                _description.value = expense.description ?: ""
                _location.value = expense.location ?: ""
                _receiptPath.value = expense.receiptImagePath
                _latitude.value = expense.latitude
                _longitude.value = expense.longitude
            }
        }
    }

    private fun getAmountInUsd(amount: Double, currencyCode: String): Double {
        if (currencyCode.equals("USD", ignoreCase = true)) return amount
        val rate = exchangeRates[currencyCode.lowercase()] ?: return amount
        return if (rate > 0) amount / rate else amount
    }

    // ─── Field updates ─────────────────────────────────────────────────────
    fun onDateChanged(value: Long?) {
        _dateOfExpense.value = value
        if (ExpenseFormField.DATE_OF_EXPENSE in _touched.value) validateField(ExpenseFormField.DATE_OF_EXPENSE)
    }

    fun onAmountChanged(value: String) {
        _amount.value = value
        refreshConvertedAmount()
        if (ExpenseFormField.AMOUNT in _touched.value) validateField(ExpenseFormField.AMOUNT)
    }

    fun onCurrencyChanged(value: String) {
        _currency.value = value
        refreshConvertedAmount()
        if (ExpenseFormField.AMOUNT in _touched.value) validateField(ExpenseFormField.AMOUNT)
    }

    /** Re-calculates the USD preview from the current amount + currency. */
    private fun refreshConvertedAmount() {
        val raw = _amount.value.toDoubleOrNull()
        _convertedAmountUsd.value = if (raw != null && raw > 0) {
            getAmountInUsd(raw, _currency.value)
        } else {
            null
        }
    }

    fun onExpenseTypeChanged(value: ExpenseType) {
        _expenseType.value = value
        if (ExpenseFormField.EXPENSE_TYPE in _touched.value) validateField(ExpenseFormField.EXPENSE_TYPE)
    }

    fun onPaymentMethodChanged(value: PaymentMethod) {
        _paymentMethod.value = value
        if (ExpenseFormField.PAYMENT_METHOD in _touched.value) validateField(ExpenseFormField.PAYMENT_METHOD)
    }

    fun onClaimantChanged(value: String) {
        _claimant.value = value
        if (ExpenseFormField.CLAIMANT in _touched.value) validateField(ExpenseFormField.CLAIMANT)
    }

    fun onPaymentStatusChanged(value: PaymentStatus) {
        _paymentStatus.value = value
        if (ExpenseFormField.PAYMENT_STATUS in _touched.value) validateField(ExpenseFormField.PAYMENT_STATUS)
    }

    fun onDescriptionChanged(value: String) {
        _description.value = value
    }

    fun onLocationChanged(value: String) {
        _location.value = value
    }

    fun onReceiptCaptured(path: String) {
        _receiptPath.value = path
    }

    fun onLocationReceived(lat: Double, lng: Double, address: String?) {
        _latitude.value = lat
        _longitude.value = lng
        if (!address.isNullOrBlank()) _location.value = address
    }

    // ─── Touch tracking ───────────────────────────────────────────────────
    fun onFieldFocused(field: ExpenseFormField) {
        if (!_touched.value.contains(field)) {
            _touched.value = _touched.value + field
            validateField(field)
        }
    }

    // ─── Validation ────────────────────────────────────────────────────────
    private fun validateField(field: ExpenseFormField) {
        _fieldErrors.update { errors ->
            errors.toMutableMap().apply {
                put(field, computeError(field))
            }
        }
    }

    private fun computeError(field: ExpenseFormField): String? {
        return when (field) {
            ExpenseFormField.DATE_OF_EXPENSE -> {
                val date = _dateOfExpense.value
                when {
                    date == null -> "Please select the date of the expense"
                    projectStartDate != null && date < projectStartDate!! ->
                        "Date cannot be before project start (${DateUtils.formatDate(projectStartDate!!)})"
                    projectEndDate != null && date > projectEndDate!! ->
                        "Date cannot be after project end (${DateUtils.formatDate(projectEndDate!!)})"
                    else -> null
                }
            }

            ExpenseFormField.AMOUNT -> {
                val rawAmount = _amount.value.toDoubleOrNull()
                when {
                    rawAmount == null -> "Please enter a valid number"
                    rawAmount <= 0 -> "Amount must be greater than 0"
                    projectBudget != null -> {
                        val amountUsd = getAmountInUsd(rawAmount, _currency.value)
                        val projectedTotalUsd = currentTotalExpense - originalExpenseAmount + amountUsd

                        if (projectedTotalUsd > projectBudget!!) {
                            val remainingUsd = (projectBudget!! - (currentTotalExpense - originalExpenseAmount)).coerceAtLeast(0.0)
                            val rate = exchangeRates[_currency.value.lowercase()] ?: 1.0
                            val remainingInLocal = remainingUsd * rate
                            val formattedRemaining = CurrencyUtils.format(remainingInLocal, _currency.value)
                            "Exceeds project budget! Max allowed: $formattedRemaining"
                        } else null
                    }
                    else -> null
                }
            }

            ExpenseFormField.EXPENSE_TYPE -> {
                if (_expenseType.value == null) "Please select an expense type" else null
            }

            ExpenseFormField.PAYMENT_METHOD -> {
                if (_paymentMethod.value == null) "Please select a payment method" else null
            }

            ExpenseFormField.CLAIMANT -> {
                when {
                    _claimant.value.isBlank() -> "Please enter the claimant name"
                    _claimant.value.length < 2 -> "Claimant name must be at least 2 characters"
                    else -> null
                }
            }

            ExpenseFormField.PAYMENT_STATUS -> null // always valid — defaults to PENDING
        }
    }

    fun isFormValid(): Boolean {
        ExpenseFormField.entries.forEach { validateField(it) }
        return _fieldErrors.value.values.all { it == null }
    }

    fun isReadyToSave(): Boolean {
        return _dateOfExpense.value != null &&
                _amount.value.toDoubleOrNull()?.let { it > 0 } == true &&
                _expenseType.value != null &&
                _paymentMethod.value != null &&
                _claimant.value.isNotBlank()
    }

    // ─── Save ─────────────────────────────────────────────────────────────
    //
    // OFFLINE-FIRST: This function writes ONLY to the local Room database.
    // No network call is made here. The row is always marked isSynced=false
    // so the background sync engine picks it up and pushes it to Supabase
    // when connectivity is available.
    //
    // The key invariant that prevents stale-data overwrites:
    // pullExpensesFromSupabase() checks local.isSynced == false BEFORE applying
    // any cloud row. A local pending edit ALWAYS wins — the cloud version is
    // skipped without being applied. This is enforced in SyncRepository.
    //
    // ANTI-ZOMBIE GUARD:
    // When the sync engine pulls resolved server data back into Room (conflict
    // resolution via the accept-server path), Room emits a new Flow value. The Fragment
    // then programmatically calls setText() on each EditText to reflect the pulled
    // data. Without a guard, doAfterTextChanged fires for EACH programmatic
    // setText call and dirty the record immediately (isSynced=false), creating
    // an infinite conflict loop.
    //
    // TWO-LAYER DEFENSE:
    //   Layer 1 (Fragment)  — setTextFromCode flag suppresses doAfterTextChanged
    //                          when the Fragment pre-populates fields from Flow data.
    //   Layer 2 (ViewModel) — isModified flag blocks saveExpense() for existing
    //                          records when no field has been touched by the user.
    //
    fun saveExpense() {
        // android.util.Log.e("ZOMBIE_TRAP", "saveExpense triggered! Stacktrace: ", Exception("Phantom Call"))
        viewModelScope.launch {
            _touched.value = ExpenseFormField.entries.toSet()
            if (!isFormValid()) return@launch

            // ANTI-ZOMBIE LAYER 2 — Existing record with no user edits.
            // If the user is editing an existing expense but hasn't actually changed
            // any field, do NOT write to Room. Writing would reset isSynced=false on a
            // clean record, causing the sync engine to push it again unnecessarily and
            // potentially re-triggering a conflict loop if the User App already has
            // the same version.
            if (isEditing && existingExpense != null && _touched.value.isEmpty()) {
                android.util.Log.w(TAG, "saveExpense: suppressed — existing record with no user edits. " +
                    "Not dirtying clean synced row.")
                return@launch
            }

            _isSaving.value = true
            val expense = buildExpense()
            val result = if (isEditing) {
                expenseRepository.updateExpense(expense)
            } else {
                expenseRepository.insertExpense(expense)
            }
            result.fold(
                onSuccess = { _saveSuccess.emit(Unit) },
                onFailure = { _errorMessage.emit(it.message ?: "Failed to save expense") },
            )
            _isSaving.value = false
        }
    }

    // ─── Build domain model ───────────────────────────────────────────────
    private fun buildExpense(): Expense {
        val now = System.currentTimeMillis()
        val rawAmount = _amount.value.toDoubleOrNull() ?: 0.0
        val calculatedUsd = getAmountInUsd(rawAmount, _currency.value)
        return Expense(
            expenseId = existingExpense?.expenseId ?: UUID.randomUUID().toString(),
            projectId = projectId,
            dateOfExpense = _dateOfExpense.value!!,
            amount = _amount.value.toDoubleOrNull() ?: 0.0,
            currency = _currency.value,
            amountUsd = calculatedUsd,
            expenseType = _expenseType.value!!,
            paymentMethod = _paymentMethod.value!!,
            claimant = _claimant.value.trim(),
            paymentStatus = _paymentStatus.value,
            description = _description.value.takeIf { it.isNotBlank() },
            location = _location.value.takeIf { it.isNotBlank() },
            receiptImagePath = _receiptPath.value,
            latitude = _latitude.value,
            longitude = _longitude.value,
            createdAt = existingExpense?.createdAt ?: now,
            updatedAt = now,
            // version: PRESERVE the cloud's version from existingExpense. Without this,
            // edited records fall through to data-class default version=1L, causing the
            // next sync to push with version=1L against a cloud that is already at
            // version=2 (DB trigger bumped on INSERT). This mismatch triggers a false
            // conflict even when no User App edit occurred.
            version = existingExpense?.version ?: 1L,
            // isSynced: always false for offline-first — every local edit must be re-pushed.
            // lastSyncedAt: null signals the sync engine this row needs to be pushed.
            lastSyncedAt = null,
            isSynced = false,
        )
    }
}
