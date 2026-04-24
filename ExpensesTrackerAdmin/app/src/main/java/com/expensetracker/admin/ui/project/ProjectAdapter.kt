package com.expensetracker.admin.ui.project

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.ItemProjectBinding
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectStatus
import com.expensetracker.admin.domain.model.ProjectWithSpent
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils

class ProjectAdapter(
    private val onItemClick: (Project) -> Unit,
    private val onDeleteClick: (Project) -> Unit,
    private val onSelectionToggle: (Project) -> Unit = {},
) : ListAdapter<ProjectWithSpent, ProjectAdapter.ViewHolder>(DiffCallback) {

    var selectionMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    var selectedIds: Set<String> = emptySet()
        set(value) {
            val old = field
            field = value
            currentList.forEachIndexed { index, item ->
                val wasSelected = old.contains(item.project.projectId)
                val isSelected = value.contains(item.project.projectId)
                if (wasSelected != isSelected) {
                    notifyItemChanged(index)
                }
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemProjectBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemProjectBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val pos = absoluteAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val item = getItem(pos)
                    if (selectionMode) {
                        onSelectionToggle(item.project)
                    } else {
                        onItemClick(item.project)
                    }
                }
            }
            binding.root.setOnLongClickListener {
                val pos = absoluteAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onDeleteClick(getItem(pos).project)
                }
                true
            }
        }

        fun bind(item: ProjectWithSpent) {
            val project = item.project
            val totalSpent = item.totalSpentUsd
            val ctx = binding.root.context
            val isSelected = selectedIds.contains(project.projectId)

            // ── Row 1: IconCircle + name block ──────────────────────────
            binding.tvProjectCode.text = project.projectCode
            binding.tvProjectName.text = project.projectName

            // Status icon and colors
            val (iconRes, statusBgRes, statusText, statusColorRes) = when (project.projectStatus) {
                ProjectStatus.ACTIVE -> Quad4(
                    R.drawable.ic_briefcase,
                    R.drawable.bg_status_pill_active,
                    ctx.getString(R.string.status_active),
                    R.color.status_active,
                )
                ProjectStatus.COMPLETED -> Quad4(
                    R.drawable.ic_check_circle,
                    R.drawable.bg_status_pill_completed,
                    ctx.getString(R.string.status_completed),
                    R.color.status_completed,
                )
                ProjectStatus.ON_HOLD -> Quad4(
                    R.drawable.ic_pause_circle,
                    R.drawable.bg_status_pill_on_hold,
                    ctx.getString(R.string.status_on_hold),
                    R.color.status_on_hold,
                )
            }
            binding.ivStatusIcon.setImageResource(iconRes)
            binding.ivStatusIcon.setColorFilter(ContextCompat.getColor(ctx, statusColorRes))

            // ── Row 2: Manager + Date range ────────────────────────────
            binding.tvManager.text = project.projectManager
            val startFormatted = DateUtils.formatDate(project.startDate)
            val endFormatted = DateUtils.formatDate(project.endDate)
            binding.tvDateRange.text = "$startFormatted → $endFormatted"

            // ── Row 3: Budget progress bar ──────────────────────────────
            val budget = project.projectBudget
            val progress = if (budget > 0) {
                ((totalSpent / budget) * 100).toInt().coerceIn(0, 100)
            } else 0
            binding.progressBudget.progress = progress
            val progressColor = when {
                progress >= 90 -> R.color.error
                progress >= 70 -> R.color.warning
                else -> R.color.primary
            }
            binding.progressBudget.progressTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, progressColor))
            binding.progressBudget.progressBackgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.divider))

            // ── Row 4: Metric cards + usage summary ───────────────────────
            binding.tvBudget.text = CurrencyUtils.format(budget, "USD")
            binding.tvSpent.text = CurrencyUtils.format(totalSpent, "USD")
            binding.tvBudgetUsage.text = ctx.getString(R.string.budget_used_percent, progress)

            // Status pill
            binding.tvStatus.text = statusText
            binding.tvStatus.setBackgroundResource(statusBgRes)
            binding.tvStatus.setTextColor(ContextCompat.getColor(ctx, statusColorRes))

            // ── Selection mode visuals ───────────────────────────────────
            // Apply background color explicitly — MaterialCardView.isChecked does not change
            // the card background without a checkedIcon. Use surface_variant tint when selected.
            val cardBgColor = if (isSelected) {
                ContextCompat.getColor(ctx, R.color.surface_variant)
            } else {
                ContextCompat.getColor(ctx, R.color.surface)
            }
            binding.root.setCardBackgroundColor(cardBgColor)
            binding.root.strokeWidth = if (isSelected) 2 else 1
            binding.root.setStrokeColor(
                ContextCompat.getColor(
                    ctx,
                    if (isSelected) R.color.primary else R.color.divider,
                ),
            )
            binding.ivSelected.isVisible = isSelected
        }
    }

    private data class Quad4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private object DiffCallback : DiffUtil.ItemCallback<ProjectWithSpent>() {
        override fun areItemsTheSame(oldItem: ProjectWithSpent, newItem: ProjectWithSpent) =
            oldItem.project.projectId == newItem.project.projectId

        override fun areContentsTheSame(oldItem: ProjectWithSpent, newItem: ProjectWithSpent) =
            oldItem == newItem
    }
}
