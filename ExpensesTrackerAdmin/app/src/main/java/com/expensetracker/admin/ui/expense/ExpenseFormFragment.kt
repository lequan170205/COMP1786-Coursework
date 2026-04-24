package com.expensetracker.admin.ui.expense

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import javax.inject.Inject
import androidx.fragment.app.setFragmentResultListener
import coil.load
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentExpenseFormBinding
import com.expensetracker.admin.domain.model.ExpenseFormField
import com.expensetracker.admin.domain.model.ExpenseType
import com.expensetracker.admin.domain.model.PaymentMethod
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils
import com.expensetracker.admin.util.LocationManager
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import io.github.jan.supabase.storage.Storage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import kotlin.time.Duration.Companion.minutes

@AndroidEntryPoint
class ExpenseFormFragment : Fragment() {

    private var _b: FragmentExpenseFormBinding? = null
    private val b get() = _b!!

    /** ANTI-ZOMBIE LAYER 1: Suppresses doAfterTextChanged while the Fragment
     *  programmatically pre-populates EditText fields from Flow data (including
     *  conflict-resolution pulls from Supabase). Without this flag, a
     *  programmatic setText() from a pulled Flow value would fire
     *  doAfterTextChanged → onAmountChanged → isSynced=false on every sync. */
    private var suppressTextWatcher = false

    private val args: ExpenseFormFragmentArgs by navArgs()
    private val viewModel: ExpenseFormViewModel by viewModels()

    @Inject
    lateinit var locationManager: LocationManager

    @Inject
    lateinit var storage: Storage

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    // ─── Permission launchers ─────────────────────────────────────────
    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!isAdded || _b == null) return@registerForActivityResult
        if (granted) launchCamera()
        else Snackbar.make(b.root, R.string.camera_permission_rationale, Snackbar.LENGTH_LONG).show()
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { perms ->
        if (!isAdded || _b == null) return@registerForActivityResult
        val fine = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fine || coarse) fetchLocation()
        else Snackbar.make(b.root, R.string.location_permission_rationale, Snackbar.LENGTH_LONG).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentExpenseFormBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupCameraResultListener()
        setupDropdowns()
        setupDatePicker()
        setupTextWatchers()
        setupExtras()
        observeViewModel()
    }

    private fun setupDropdowns() {
        // Currency
        val currencies = listOf("USD", "EUR", "GBP", "VND", "JPY", "AUD", "CAD", "SGD")
        b.actvCurrency.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, currencies),
        )
        // Default text is set by the field observer (allows edit mode to override without conflict)
        b.actvCurrency.setOnItemClickListener { _, _, pos, _ ->
            viewModel.onCurrencyChanged(currencies[pos])
        }

        // Expense type
        val expenseTypes = ExpenseType.entries.map { it.displayName }
        b.actvExpenseType.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, expenseTypes),
        )
        b.actvExpenseType.setOnItemClickListener { _, _, pos, _ ->
            viewModel.onExpenseTypeChanged(ExpenseType.entries[pos])
            viewModel.onFieldFocused(ExpenseFormField.EXPENSE_TYPE)
        }

        // Payment method
        val paymentMethods = PaymentMethod.entries.map { it.displayName }
        b.actvPaymentMethod.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, paymentMethods),
        )
        b.actvPaymentMethod.setOnItemClickListener { _, _, pos, _ ->
            viewModel.onPaymentMethodChanged(PaymentMethod.entries[pos])
            viewModel.onFieldFocused(ExpenseFormField.PAYMENT_METHOD)
        }

        // Payment status
        val paymentStatuses = PaymentStatus.entries.map { it.displayName }
        b.actvPaymentStatus.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, paymentStatuses),
        )
        // Default text is set by the field observer (allows edit mode to override without conflict)
        b.actvPaymentStatus.setOnItemClickListener { _, _, pos, _ ->
            viewModel.onPaymentStatusChanged(PaymentStatus.entries[pos])
            viewModel.onFieldFocused(ExpenseFormField.PAYMENT_STATUS)
        }
    }

    private fun setupDatePicker() {
        b.etDateOfExpense.setOnClickListener {
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Date of Expense")
                .build()
            picker.addOnPositiveButtonClickListener { date ->
                viewModel.onDateChanged(date)
                b.etDateOfExpense.setText(DateUtils.formatDate(date))
                viewModel.onFieldFocused(ExpenseFormField.DATE_OF_EXPENSE)
            }
            picker.show(parentFragmentManager, "date_expense")
        }
        b.tilDateOfExpense.setEndIconOnClickListener { b.etDateOfExpense.performClick() }
    }

    private fun setupTextWatchers() {
        // ANTI-ZOMBIE LAYER 1: Guard each watcher with suppressTextWatcher.
        // When suppressTextWatcher=true (during Flow-driven pre-population), the
        // watcher fires but the body is skipped — preventing the reactive loop
        // where a programmatic setText() from a pulled Room value dirtied the record.
        b.etAmount.doAfterTextChanged {
            if (suppressTextWatcher) return@doAfterTextChanged
            viewModel.onAmountChanged(it.toString())
        }
        b.etClaimant.doAfterTextChanged {
            if (suppressTextWatcher) return@doAfterTextChanged
            viewModel.onClaimantChanged(it.toString())
        }
        b.etDescription.doAfterTextChanged {
            if (suppressTextWatcher) return@doAfterTextChanged
            viewModel.onDescriptionChanged(it.toString())
        }
        b.etLocation.doAfterTextChanged {
            if (suppressTextWatcher) return@doAfterTextChanged
            viewModel.onLocationChanged(it.toString())
        }

        b.etAmount.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ExpenseFormField.AMOUNT) }
        b.etClaimant.setOnFocusChangeListener { _, _ -> viewModel.onFieldFocused(ExpenseFormField.CLAIMANT) }
    }

    private fun setupExtras() {
        // Camera / receipt
        b.btnCaptureReceipt.setOnClickListener {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                launchCamera()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        b.btnRemoveReceipt.setOnClickListener {
            viewModel.onReceiptCaptured("")
            b.cardReceiptPreview.isVisible = false
        }

        // Location
        b.btnGetLocation.setOnClickListener {
            val fine = ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION,
            )
            val coarse = ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION,
            )
            if (fine == PackageManager.PERMISSION_GRANTED ||
                coarse == PackageManager.PERMISSION_GRANTED
            ) {
                fetchLocation()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }
        }

        // Save button
        b.btnSaveExpense.setOnClickListener {
            viewModel.saveExpense()
        }
    }

    /**
     * Listens for the receipt path sent back from ReceiptCameraFragment
     * via FragmentResult, then updates the ViewModel.
     */
    private fun setupCameraResultListener() {
        setFragmentResultListener(ReceiptCameraFragment.CAMERA_REQUEST_KEY) { _, bundle ->
            val path = bundle.getString(ReceiptCameraFragment.CAMERA_PATH_KEY)
            if (!path.isNullOrBlank()) {
                viewModel.onReceiptCaptured(path)
                Snackbar.make(b.root, "Receipt captured", Snackbar.LENGTH_SHORT).show()
            }
        }
    }

    private fun normalizeReceiptObjectPath(path: String): String {
        val withoutQuery = path.substringBefore("?")
        val publicPrefix = "/storage/v1/object/public/receipts/"
        val authPrefix = "/storage/v1/object/authenticated/receipts/"
        val signedPrefix = "/storage/v1/object/sign/receipts/"

        return when {
            withoutQuery.contains(publicPrefix) -> withoutQuery.substringAfter(publicPrefix)
            withoutQuery.contains(authPrefix) -> withoutQuery.substringAfter(authPrefix)
            withoutQuery.contains(signedPrefix) -> withoutQuery.substringAfter(signedPrefix)
            withoutQuery.startsWith("receipts/") -> withoutQuery.removePrefix("receipts/")
            else -> withoutQuery
        }
    }

    private suspend fun resolveReceiptPreviewUrl(path: String?): String? {
        if (path.isNullOrBlank()) return null

        val isLocalFile = path.startsWith("/") || path.startsWith("file://") || path.startsWith("content://")
        if (isLocalFile) {
            return if (path.startsWith("file://") || path.startsWith("content://")) path else "file://$path"
        }

        val objectPath = normalizeReceiptObjectPath(path)
        return runCatching {
            storage["receipts"].createSignedUrl(
                path = objectPath,
                expiresIn = 10.minutes,
            )
        }.getOrElse {
            null
        }
    }

    private fun launchCamera() {
        // Navigate to ReceiptCameraFragment — result received via FragmentResultListener
        val action = ExpenseFormFragmentDirections
            .actionExpenseFormToReceiptCamera()
        findNavController().navigate(action)
    }

    private fun fetchLocation() {
        viewLifecycleOwner.lifecycleScope.launch {
            val result = locationManager.getLastKnownLocation()
            result.fold(
                onSuccess = { locationData ->
                    viewModel.onLocationReceived(
                        lat = locationData.latitude,
                        lng = locationData.longitude,
                        address = locationData.address,
                    )
                    val label = locationData.address ?: "(${locationData.latitude}, ${locationData.longitude})"
                    Snackbar.make(b.root, "Location: $label", Snackbar.LENGTH_SHORT).show()
                },
                onFailure = { error ->
                    Snackbar.make(
                        b.root,
                        "Could not get location: ${error.message}",
                        Snackbar.LENGTH_LONG,
                    ).show()
                },
            )
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // ── Pre-populate form fields from ViewModel (edit mode) ──
                // ANTI-ZOMBIE LAYER 1: suppressTextWatcher=true prevents doAfterTextChanged
                // from firing when we programmatically populate fields from Flow data
                // (e.g. conflict resolution pull). Without this, setText() from a pulled
                // Flow would trigger onAmountChanged → isSynced=false → conflict loop.
                launch {
                    viewModel.dateOfExpense.collectLatest { date ->
                        date?.let {
                            val formatted = DateUtils.formatDate(it)
                            if (b.etDateOfExpense.text.toString() != formatted) {
                                suppressTextWatcher = true
                                b.etDateOfExpense.setText(formatted)
                                suppressTextWatcher = false
                            }
                        }
                    }
                }
                launch {
                    viewModel.amount.collectLatest { amount ->
                        if (b.etAmount.text.toString() != amount) {
                            suppressTextWatcher = true
                            b.etAmount.setText(amount)
                            suppressTextWatcher = false
                        }
                    }
                }
                launch {
                    viewModel.convertedAmountUsd.collectLatest { usd ->
                        if (usd != null) {
                            b.tvAmountUsd.text = "≈ ${CurrencyUtils.format(usd, "USD")}"
                            b.tvAmountUsd.visibility = android.view.View.VISIBLE
                        } else {
                            b.tvAmountUsd.visibility = android.view.View.GONE
                        }
                    }
                }
                launch {
                    viewModel.currency.collectLatest { currency ->
                        if (b.actvCurrency.text.toString() != currency) {
                            suppressTextWatcher = true
                            b.actvCurrency.setText(currency, false)
                            suppressTextWatcher = false
                        }
                    }
                }
                launch {
                    viewModel.expenseType.collectLatest { type ->
                        type?.let {
                            val displayName = it.displayName
                            if (b.actvExpenseType.text.toString() != displayName) {
                                suppressTextWatcher = true
                                b.actvExpenseType.setText(displayName, false)
                                suppressTextWatcher = false
                            }
                        }
                    }
                }
                launch {
                    viewModel.paymentMethod.collectLatest { method ->
                        method?.let {
                            val displayName = it.displayName
                            if (b.actvPaymentMethod.text.toString() != displayName) {
                                suppressTextWatcher = true
                                b.actvPaymentMethod.setText(displayName, false)
                                suppressTextWatcher = false
                            }
                        }
                    }
                }
                launch {
                    viewModel.claimant.collectLatest { claimant ->
                        if (b.etClaimant.text.toString() != claimant) {
                            suppressTextWatcher = true
                            b.etClaimant.setText(claimant)
                            suppressTextWatcher = false
                        }
                    }
                }
                launch {
                    viewModel.paymentStatus.collectLatest { status ->
                        val displayName = status.displayName
                        if (b.actvPaymentStatus.text.toString() != displayName) {
                            suppressTextWatcher = true
                            b.actvPaymentStatus.setText(displayName, false)
                            suppressTextWatcher = false
                        }
                    }
                }
                launch {
                    viewModel.description.collectLatest { desc ->
                        if (b.etDescription.text.toString() != desc) {
                            suppressTextWatcher = true
                            b.etDescription.setText(desc)
                            suppressTextWatcher = false
                        }
                    }
                }
                launch {
                    viewModel.location.collectLatest { loc ->
                        if (b.etLocation.text.toString() != loc) {
                            suppressTextWatcher = true
                            b.etLocation.setText(loc)
                            suppressTextWatcher = false
                        }
                    }
                }

                // ── Validation errors ─────────────────────────────────
                launch {
                    viewModel.fieldErrors.collectLatest { errors ->
                        b.tilDateOfExpense.error = errors[ExpenseFormField.DATE_OF_EXPENSE]
                        b.tilAmount.error = errors[ExpenseFormField.AMOUNT]
                        b.tilExpenseType.error = errors[ExpenseFormField.EXPENSE_TYPE]
                        b.tilPaymentMethod.error = errors[ExpenseFormField.PAYMENT_METHOD]
                        b.tilClaimant.error = errors[ExpenseFormField.CLAIMANT]
                        b.tilPaymentStatus.error = errors[ExpenseFormField.PAYMENT_STATUS]
                    }
                }

                // ── Disable save button when form is invalid ────────
                launch {
                    viewModel.fieldErrors.collectLatest { errors ->
                        val allValid = errors.values.all { it == null }
                        b.btnSaveExpense.isEnabled = allValid
                    }
                }

                // ── Receipt preview ───────────────────────────────────
                // Handles three path formats:
                //   - Local file path (e.g. /data/user/0/.../receipts/uuid.jpg) → file:// Uri
                //   - Relative Supabase path (e.g. "expense-id/receipt.jpg")    → short-lived signed URL
                //   - Absolute HTTP URL (legacy)                                → normalized to object path
                launch {
                    viewModel.receiptPath.collectLatest { path ->
                        val resolved = resolveReceiptPreviewUrl(path)
                        if (resolved != null) {
                            b.cardReceiptPreview.isVisible = true
                            b.ivReceiptPreview.load(resolved) {
                                placeholder(R.drawable.ic_camera)
                                error(R.drawable.ic_camera)
                            }
                        } else {
                            b.cardReceiptPreview.isVisible = false
                        }
                    }
                }

                // ── Save success ─────────────────────────────────────
                launch {
                    viewModel.saveSuccess.collectLatest {
                        Snackbar.make(b.root, "Expense saved successfully", Snackbar.LENGTH_SHORT).show()
                        findNavController().navigateUp()
                    }
                }

                // ── Errors ───────────────────────────────────────────
                launch {
                    viewModel.errorMessage.collectLatest { msg ->
                        Snackbar.make(b.root, msg, Snackbar.LENGTH_LONG).show()
                    }
                }

                // ── Saving state ──────────────────────────────────────
                launch {
                    viewModel.isSaving.collectLatest { saving ->
                        b.progressSave.isVisible = saving
                        b.btnSaveExpense.isEnabled = !saving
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
