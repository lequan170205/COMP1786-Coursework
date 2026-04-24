package com.expensetracker.admin.ui.project

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentProjectDetailBinding
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ProjectDetailFragment : Fragment() {

    private var _b: FragmentProjectDetailBinding? = null
    private val b get() = _b!!

    private val args: ProjectDetailFragmentArgs by navArgs()
    private val viewModel: ProjectDetailViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentProjectDetailBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (args.projectId.isBlank()) {
            Snackbar.make(b.root, "Invalid project", Snackbar.LENGTH_LONG).show()
            findNavController().navigateUp()
            return
        }

        setupToolbar()
        setupButtons()
        observeViewModel()
    }

    private fun setupToolbar() {
        b.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    private fun setupButtons() {
        b.btnManageExpenses.setOnClickListener {
            val action = ProjectDetailFragmentDirections
                .actionProjectDetailToExpenseList(args.projectId)
            findNavController().navigate(action)
        }

        b.btnEdit.setOnClickListener {
            val action = ProjectDetailFragmentDirections
                .actionProjectDetailToProjectForm(projectId = args.projectId)
            findNavController().navigate(action)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.project.collectLatest { project ->
                        project?.let { populateUI(it) }
                    }
                }

                launch {
                    viewModel.totalExpense.collectLatest { total ->
                        b.tvTotalExpense.text = CurrencyUtils.format(total, "USD")
                        refreshBudgetProgress()
                    }
                }

                launch {
                    viewModel.paidExpense.collectLatest {
                        b.tvPaidExpense.text = CurrencyUtils.format(it, "USD")
                        refreshBudgetProgress()
                    }
                }

                launch {
                    viewModel.pendingExpense.collectLatest {
                        b.tvPendingExpense.text = CurrencyUtils.format(it, "USD")
                    }
                }
            }
        }
    }

    private fun refreshBudgetProgress() {
        val project = viewModel.project.value ?: return
        if (project.projectBudget <= 0) {
            b.layoutBudgetProgress.isVisible = false
            return
        }
        b.layoutBudgetProgress.isVisible = true

        val total = viewModel.totalExpense.value
        val pct = (total / project.projectBudget * 100).coerceIn(0.0, 100.0)
        val ctx = requireContext()
        val density = resources.displayMetrics.density

        val budgetCardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(0x17FFFFFF)
            setStroke((1 * density).toInt(), 0x24FFFFFF)
        }
        b.layoutBudgetProgress.background = budgetCardBg

        val trackBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(0x26FFFFFF)
        }
        b.progressTrack.background = trackBg

        val fillColor = when {
            pct >= 90 -> R.color.error
            pct >= 70 -> R.color.warning
            else -> R.color.success
        }
        val fillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * density
            setColor(ContextCompat.getColor(ctx, fillColor))
        }
        b.progressFill.background = fillBg
        b.tvBudgetSpent.setTextColor(Color.parseColor("#E2E8F0"))
        b.tvBudgetPct.setTextColor(ContextCompat.getColor(ctx, fillColor))

        b.progressTrack.post {
            val trackWidth = b.progressTrack.width
            val fillWidth = (trackWidth * pct / 100).toInt().coerceAtLeast(if (pct > 0) 8 else 0)
            val params = b.progressFill.layoutParams
            params.width = fillWidth
            b.progressFill.layoutParams = params
        }

        b.tvBudgetSpent.text = getString(
            R.string.budget_progress,
            CurrencyUtils.format(total, "USD"),
            CurrencyUtils.format(project.projectBudget, "USD"),
        )
        b.tvBudgetPct.text = String.format("%.0f%%", pct)
    }

    private fun populateUI(project: Project) {
        val ctx = requireContext()

        b.tvTotalSubtitle.text = getString(R.string.total_expenses)
        setDotColour(b.paidDot, R.color.success)
        setDotColour(b.pendingDot, R.color.warning)

        b.tvProjectCode.text = project.projectCode
        b.tvProjectName.text = project.projectName

        val (iconRes, statusColorRes) = when (project.projectStatus) {
            ProjectStatus.ACTIVE -> R.drawable.ic_briefcase to R.color.status_active
            ProjectStatus.COMPLETED -> R.drawable.ic_check_circle to R.color.status_completed
            ProjectStatus.ON_HOLD -> R.drawable.ic_pause_circle to R.color.status_on_hold
        }
        b.ivStatusIcon.setImageResource(iconRes)
        b.ivStatusIcon.setColorFilter(ContextCompat.getColor(ctx, statusColorRes))

        b.tvManager.text = project.projectManager
        b.tvDateRange.text = buildString {
            append(DateUtils.formatDate(project.startDate))
            append(" → ")
            append(DateUtils.formatDate(project.endDate))
        }

        val (statusPillBg, statusPillTextColor) = when (project.projectStatus) {
            ProjectStatus.ACTIVE -> R.drawable.bg_status_pill_active to R.color.status_active
            ProjectStatus.COMPLETED -> R.drawable.bg_status_pill_completed to R.color.status_completed
            ProjectStatus.ON_HOLD -> R.drawable.bg_status_pill_on_hold to R.color.status_on_hold
        }
        b.tvStatus.text = project.projectStatus.displayName
        b.tvStatus.setBackgroundResource(statusPillBg)
        b.tvStatus.setTextColor(ContextCompat.getColor(ctx, statusPillTextColor))

        b.tvDescription.text = project.projectDescription

        val syncTint = if (project.isSynced) R.color.status_active else R.color.text_secondary
        b.iconSynced.setColorFilter(ContextCompat.getColor(ctx, syncTint))

        if (!project.specialRequirements.isNullOrBlank()) {
            b.tvSpecialReqs.text = project.specialRequirements
            b.layoutSpecialReqs.isVisible = true
        } else {
            b.layoutSpecialReqs.isVisible = false
        }

        if (!project.clientDepartment.isNullOrBlank()) {
            b.tvClientDept.text = project.clientDepartment
            b.layoutClientDept.isVisible = true
        } else {
            b.layoutClientDept.isVisible = false
        }

        refreshBudgetProgress()
    }

    private fun setDotColour(view: View, colorRes: Int) {
        val bg = view.background as? GradientDrawable
            ?: GradientDrawable().also { view.background = it }
        bg.shape = GradientDrawable.OVAL
        bg.setColor(ContextCompat.getColor(requireContext(), colorRes))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
