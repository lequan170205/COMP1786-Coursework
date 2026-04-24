package com.expensetracker.admin.ui.widget

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.expensetracker.admin.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton

/**
 * A reusable bottom sheet dialog for destructive confirmation actions (sign out, reset database).
 *
 * Usage:
 * ```
 * ConfirmationBottomSheet.show(
 *     fragment = this,
 *     title = getString(R.string.sign_out_title),
 *     message = getString(R.string.sign_out_message),
 *     iconRes = R.drawable.ic_logout,
 *     iconCircleColor = R.color.primary,        // optional, defaults to error red
 *     confirmText = getString(R.string.sign_out),
 *     confirmColor = R.color.error,              // optional, defaults to error red
 *     onConfirm = { signOut() }
 * )
 * ```
 */
class ConfirmationBottomSheet : BottomSheetDialogFragment() {

    private var onConfirm: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        return inflater.inflate(R.layout.bottom_sheet_confirmation, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val title = arguments?.getString(ARG_TITLE) ?: ""
        val message = arguments?.getString(ARG_MESSAGE) ?: ""
        val iconRes = arguments?.getInt(ARG_ICON_RES, R.drawable.ic_warning_dialog)
            ?: R.drawable.ic_warning_dialog
        val iconCircleColor = arguments?.getInt(ARG_ICON_CIRCLE_COLOR, R.color.error)
            ?: R.color.error
        val confirmText = arguments?.getString(ARG_CONFIRM_TEXT) ?: getString(R.string.confirm)
        val confirmColor = arguments?.getInt(ARG_CONFIRM_COLOR, R.color.error)
            ?: R.color.error
        val isDangerous = arguments?.getBoolean(ARG_DANGEROUS, true) ?: true

        view.findViewById<TextView>(R.id.tvTitle).text = title
        view.findViewById<TextView>(R.id.tvMessage).text = message

        // Set icon
        val ivIcon = view.findViewById<ImageView>(R.id.ivIcon)
        ivIcon.setImageResource(iconRes)

        // Set icon circle background color
        val iconCircle = view.findViewById<FrameLayout>(R.id.iconCircle)
        val circleColor = ContextCompat.getColor(requireContext(), iconCircleColor)
        (iconCircle.background as? GradientDrawable)?.setColor(circleColor)
            ?: iconCircle.setBackgroundColor(circleColor)

        // Set confirm button
        val btnConfirm = view.findViewById<MaterialButton>(R.id.btnConfirm)
        btnConfirm.text = confirmText
        if (isDangerous) {
            btnConfirm.setBackgroundColor(ContextCompat.getColor(requireContext(), confirmColor))
        }

        view.findViewById<MaterialButton>(R.id.btnCancel).setOnClickListener { dismiss() }
        btnConfirm.setOnClickListener {
            onConfirm?.invoke()
            dismiss()
        }
    }

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_MESSAGE = "message"
        private const val ARG_ICON_RES = "icon_res"
        private const val ARG_ICON_CIRCLE_COLOR = "icon_circle_color"
        private const val ARG_CONFIRM_TEXT = "confirm_text"
        private const val ARG_CONFIRM_COLOR = "confirm_color"
        private const val ARG_DANGEROUS = "dangerous"

        fun show(
            fragment: androidx.fragment.app.Fragment,
            title: String,
            message: String,
            iconRes: Int = R.drawable.ic_warning_dialog,
            iconCircleColor: Int = R.color.error,
            confirmText: String,
            confirmColor: Int = R.color.error,
            dangerous: Boolean = true,
            onConfirm: () -> Unit,
        ) {
            val sheet = ConfirmationBottomSheet().apply {
                this.onConfirm = onConfirm
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putString(ARG_MESSAGE, message)
                    putInt(ARG_ICON_RES, iconRes)
                    putInt(ARG_ICON_CIRCLE_COLOR, iconCircleColor)
                    putString(ARG_CONFIRM_TEXT, confirmText)
                    putInt(ARG_CONFIRM_COLOR, confirmColor)
                    putBoolean(ARG_DANGEROUS, dangerous)
                }
            }
            sheet.show(fragment.childFragmentManager, "confirmation_sheet")
        }
    }
}
