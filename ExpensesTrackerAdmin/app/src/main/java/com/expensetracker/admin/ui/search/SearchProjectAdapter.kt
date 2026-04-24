package com.expensetracker.admin.ui.search

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.ItemProjectSearchBinding
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils

class SearchProjectAdapter(
    private val onItemClick: (Project) -> Unit,
) : ListAdapter<Project, SearchProjectAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemProjectSearchBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemProjectSearchBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val pos = absoluteAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onItemClick(getItem(pos))
                }
            }
        }

        fun bind(project: Project) {
            val ctx = binding.root.context

            binding.tvProjectCode.text = project.projectCode
            binding.tvProjectName.text = project.projectName
            binding.tvManager.text = project.projectManager
            binding.tvDateRange.text = buildString {
                append(DateUtils.formatDate(project.startDate))
                append(" → ")
                append(DateUtils.formatDate(project.endDate))
            }
            binding.tvBudget.text = CurrencyUtils.format(project.projectBudget, "USD")

            val (statusText, statusBgRes, statusColorRes) = when (project.projectStatus) {
                ProjectStatus.ACTIVE -> Triple(
                    ctx.getString(R.string.status_active),
                    R.drawable.bg_status_pill_active,
                    R.color.status_active,
                )
                ProjectStatus.COMPLETED -> Triple(
                    ctx.getString(R.string.status_completed),
                    R.drawable.bg_status_pill_completed,
                    R.color.status_completed,
                )
                ProjectStatus.ON_HOLD -> Triple(
                    ctx.getString(R.string.status_on_hold),
                    R.drawable.bg_status_pill_on_hold,
                    R.color.status_on_hold,
                )
            }
            binding.tvStatus.text = statusText
            binding.tvStatus.setBackgroundResource(statusBgRes)
            binding.tvStatus.setTextColor(ContextCompat.getColor(ctx, statusColorRes))
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Project>() {
        override fun areItemsTheSame(oldItem: Project, newItem: Project) =
            oldItem.projectId == newItem.projectId

        override fun areContentsTheSame(oldItem: Project, newItem: Project) =
            oldItem == newItem
    }
}
