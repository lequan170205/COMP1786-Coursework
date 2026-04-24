package com.expensetracker.admin.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentLoginBinding
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class LoginFragment : Fragment() {

    private var _b: FragmentLoginBinding? = null
    private val b get() = _b!!

    private val vm: LoginViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentLoginBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ── Text input listeners ───────────────────────────────────────────
        b.etEmail.doAfterTextChanged { vm.onEmailChanged(it?.toString() ?: "") }
        b.etPassword.doAfterTextChanged { vm.onPasswordChanged(it?.toString() ?: "") }

        // ── Submit button ─────────────────────────────────────────────────
        b.btnSignIn.setOnClickListener {
            vm.signIn()
        }

        // ── Collect state ──────────────────────────────────────────────────
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    vm.isLoading.collect { loading ->
                        b.btnSignIn.isEnabled = !loading
                        b.btnSignIn.text = if (loading) {
                            getString(R.string.signing_in)
                        } else {
                            getString(R.string.sign_in)
                        }
                        b.etEmail.isEnabled = !loading
                        b.etPassword.isEnabled = !loading
                    }
                }

                launch {
                    vm.errorMessage.collect { error ->
                        if (error != null) {
                            Snackbar.make(b.root, error, Snackbar.LENGTH_LONG)
                                .setBackgroundTint(resources.getColor(R.color.error, null))
                                .show()
                            vm.clearError()
                        }
                    }
                }

                launch {
                    vm.signInSuccess.collect {
                        // Navigation is handled by MainActivity auth guard — nothing to do here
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
