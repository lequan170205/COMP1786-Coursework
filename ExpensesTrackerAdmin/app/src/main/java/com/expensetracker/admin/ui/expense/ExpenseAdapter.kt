package com.expensetracker.admin.ui.expense

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.ItemExpenseBinding
import com.expensetracker.admin.domain.model.Expense
import com.expensetracker.admin.domain.model.ExpenseType
import com.expensetracker.admin.domain.model.PaymentStatus
import com.expensetracker.admin.util.CurrencyUtils
import com.expensetracker.admin.util.DateUtils

class ExpenseAdapter(
    private val onItemClick: (Expense) -> Unit,
    private val onDeleteClick: (Expense) -> Unit,
    private val onSelectionToggle: (Expense) -> Unit = {},
) : ListAdapter<Expense, ExpenseAdapter.ViewHolder>(DiffCallback) {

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
            currentList.forEachIndexed { index, expense ->
                val wasSelected = old.contains(expense.expenseId)
                val isSelected = value.contains(expense.expenseId)
                if (wasSelected != isSelected) {
                    notifyItemChanged(index)
                }
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemExpenseBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemExpenseBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val pos = absoluteAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val expense = getItem(pos)
                    if (selectionMode) {
                        onSelectionToggle(expense)
                    } else {
                        onItemClick(expense)
                    }
                }
            }
            binding.root.setOnLongClickListener {
                val pos = absoluteAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onDeleteClick(getItem(pos))
                }
                true
            }
        }

        fun bind(expense: Expense) {
            val ctx = binding.root.context
            val isSelected = selectedIds.contains(expense.expenseId)

            // Expense type
            binding.tvExpenseType.text = expense.expenseType.displayName

            // Icon + color for expense type
            val typeIconRes = when (expense.expenseType) {
                ExpenseType.TRAVEL,
                ExpenseType.EQUIPMENT,
                ExpenseType.MATERIALS,
                ExpenseType.SERVICES,
                ExpenseType.SOFTWARE_LICENSES,
                ExpenseType.LABOUR_COSTS,
                ExpenseType.UTILITIES,
                ExpenseType.MISCELLANEOUS,
                -> R.drawable.ic_expense
            }
            binding.ivExpenseIcon.setImageResource(typeIconRes)
            binding.ivExpenseIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.primary))

            // Date
            binding.tvDate.text = DateUtils.formatDate(expense.dateOfExpense)
            binding.tvClaimant.text = expense.claimant

            // Description
            if (!expense.description.isNullOrBlank()) {
                binding.tvDescription.text = expense.description
                binding.tvDescription.visibility = View.VISIBLE
            } else {
                binding.tvDescription.visibility = View.GONE
            }

            // Location
            if (!expense.location.isNullOrBlank()) {
                binding.tvLocation.text = expense.location
                binding.layoutLocation.visibility = View.VISIBLE
            } else {
                binding.layoutLocation.visibility = View.GONE
            }

            // Amount
            binding.tvAmount.text = CurrencyUtils.format(expense.amount, expense.currency)

            // Payment status pill
            val (statusText, statusBgRes, statusTextColor) = when (expense.paymentStatus) {
                PaymentStatus.PAID -> Triple(
                    ctx.getString(R.string.pay_paid),
                    R.drawable.bg_status_pill_active,
                    R.color.status_active,
                )
                PaymentStatus.PENDING -> Triple(
                    ctx.getString(R.string.pay_pending),
                    R.drawable.bg_status_pill_on_hold,
                    R.color.status_on_hold,
                )
                PaymentStatus.REIMBURSED -> Triple(
                    ctx.getString(R.string.pay_reimbursed),
                    R.drawable.bg_status_pill_completed,
                    R.color.primary,
                )
                PaymentStatus.APPROVED -> Triple(
                    expense.paymentStatus.displayName,
                    R.drawable.bg_status_pill_active,
                    R.color.status_active,
                )
                PaymentStatus.REJECTED -> Triple(
                    expense.paymentStatus.displayName,
                    R.drawable.bg_status_pill_error,
                    R.color.error,
                )
            }
            binding.tvStatus.text = statusText
            binding.tvStatus.setBackgroundResource(statusBgRes)
            binding.tvStatus.setTextColor(ContextCompat.getColor(ctx, statusTextColor))

            // Selection mode visuals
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

    private object DiffCallback : DiffUtil.ItemCallback<Expense>() {
        override fun areItemsTheSame(oldItem: Expense, newItem: Expense) =
            oldItem.expenseId == newItem.expenseId

        override fun areContentsTheSame(oldItem: Expense, newItem: Expense) =
            oldItem == newItem
    }
}
