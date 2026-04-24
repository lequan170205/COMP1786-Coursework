package com.expensetracker.admin.ui.project

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.admin.data.repository.ExpenseRepository
import com.expensetracker.admin.data.repository.ProjectRepository
import com.expensetracker.admin.domain.model.Project
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProjectDetailViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
    private val expenseRepository: ExpenseRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val projectId: String = savedStateHandle["projectId"] ?: ""

    val project: StateFlow<Project?> = projectRepository
        .getProjectById(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    val totalExpense: StateFlow<Double> = expenseRepository
        .getTotalExpenseForProject(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0.0,
        )

    val paidExpense: StateFlow<Double> = expenseRepository
        .getPaidExpenseForProject(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0.0,
        )

    val pendingExpense: StateFlow<Double> = expenseRepository
        .getPendingExpenseForProject(projectId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0.0,
        )
}
