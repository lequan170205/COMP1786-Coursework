package com.expensetracker.admin.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.auth.AuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class LoginViewModel @javax.inject.Inject constructor() : ViewModel() {

    private val _email = MutableStateFlow("")
    val email: StateFlow<String> = _email.asStateFlow()

    private val _password = MutableStateFlow("")
    val password: StateFlow<String> = _password.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _signInSuccess = MutableSharedFlow<Unit>()
    val signInSuccess: SharedFlow<Unit> = _signInSuccess.asSharedFlow()

    fun onEmailChanged(value: String) {
        _email.value = value
        if (_errorMessage.value != null) _errorMessage.value = null
    }

    fun onPasswordChanged(value: String) {
        _password.value = value
        if (_errorMessage.value != null) _errorMessage.value = null
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun signIn() {
        val email = _email.value.trim()
        val password = _password.value

        // Client-side validation
        if (email.isBlank()) {
            _errorMessage.value = "Please enter your email address."
            return
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            _errorMessage.value = "Please enter a valid email address."
            return
        }
        if (password.isBlank()) {
            _errorMessage.value = "Please enter your password."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null

            val error = AuthManager.signIn(email, password)

            _isLoading.value = false

            if (error != null) {
                _errorMessage.value = error
            } else {
                _signInSuccess.emit(Unit)
            }
        }
    }
}
