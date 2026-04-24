package com.expensetracker.admin.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.animation.LinearInterpolator
import androidx.appcompat.content.res.AppCompatResources
import com.google.android.material.button.MaterialButton
import com.expensetracker.admin.R

/**
 * A [MaterialButton] that replaces its icon with a spinning progress indicator
 * while [isLoading] is true, and restores the original state when false.
 *
 * Usage from XML:
 * ```xml
 * <com.expensetracker.admin.ui.widget.LoadingButton
 *     android:id="@+id/btnSync"
 *     style="@style/Widget.App.Button.Primary"
 *     android:layout_width="match_parent"
 *     android:layout_height="wrap_content"
 *     android:text="@string/sync_all"
 *     app:icon="@drawable/ic_sync" />
 * ```
 *
 * Usage from code:
 * ```kotlin
 * btnSync.isLoading = true   // shows spinner, disables button, sets text to "Syncing…"
 * btnSync.isLoading = false  // restores icon and original text, re-enables button
 * ```
 *
 * The `loadingText` attribute (optional) overrides the default "Syncing…" string.
 */
class LoadingButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialButtonStyle,
) : MaterialButton(context, attrs, defStyleAttr) {

    // ── State ─────────────────────────────────────────────────────────────

    private var _isLoading = false
    var isLoading: Boolean
        get() = _isLoading
        set(value) {
            if (_isLoading == value) return
            _isLoading = value
            applyLoadingState(value)
        }

    /** Text shown while loading (default: "Syncing…"). */
    private var _loadingText: String = context.getString(R.string.sync_in_progress)

    /** Original icon captured at construction or when loading first starts. */
    private var originalIcon: Drawable? = null

    /** Original text captured at construction or when loading first starts. */
    private var originalText: CharSequence = ""

    /** Drawable shown in place of the icon while loading. */
    private var spinnerDrawable: Drawable? = null

    /** ValueAnimator driving the spinner rotation. */
    private var spinnerAnimator: ValueAnimator? = null

    // ── Init ───────────────────────────────────────────────────────────────

    init {
        // Capture whatever the XML already set before we override anything.
        originalIcon = icon
        originalText = text

        // Read custom XML attributes.
        context.theme.obtainStyledAttributes(attrs, R.styleable.LoadingButton, 0, 0).apply {
            try {
                getString(R.styleable.LoadingButton_loadingText)?.let { _loadingText = it }
                getResourceId(R.styleable.LoadingButton_loadingSpinnerDrawable, 0)
                    .takeIf { it != 0 }
                    ?.let { spinnerDrawable = AppCompatResources.getDrawable(context, it) }
            } finally {
                recycle()
            }
        }

        // Fall back to the bundled spinner if not overridden in XML.
        spinnerDrawable = spinnerDrawable
            ?: AppCompatResources.getDrawable(context, R.drawable.ic_loading_spinner)
    }

    // ── Override parent setters to track originals ────────────────────────

    override fun setText(text: CharSequence?, type: BufferType?) {
        if (!_isLoading) originalText = text ?: ""
        super.setText(text, type)
    }

    override fun setIcon(icon: Drawable?) {
        if (!_isLoading) originalIcon = icon
        super.setIcon(icon)
    }

    // ── Apply / restore loading state ─────────────────────────────────────

    /**
     * Enter or exit loading state.
     *
     * Entering:
     * - Captures current icon + text as the "originals" to restore later.
     * - Replaces icon with the spinning drawable and starts the rotation.
     * - Overwrites text with [_loadingText] ("Syncing…").
     * - Disables the button (ignoring programmatic re-enables while loading).
     *
     * Exiting:
     * - Stops the spinner animation.
     * - Restores the original icon (or null if none was set).
     * - Restores the original text.
     * - Re-enables the button.
     */
    private fun applyLoadingState(loading: Boolean) {
        if (loading) {
            // Snapshot whatever is showing right now.
            originalText = text
            originalIcon = icon

            // Swap in the spinner and start it spinning.
            spinnerDrawable?.let { super.setIcon(it) }
            startSpinnerAnimation()

            // Show the loading label.
            super.setText(_loadingText, BufferType.NORMAL)

            // Lock the button disabled.
            super.setEnabled(false)
        } else {
            // Stop animation immediately.
            stopSpinnerAnimation()

            // Restore original icon (null-safe: clears icon if none was set).
            super.setIcon(originalIcon)

            // Restore original text.
            super.setText(originalText, BufferType.NORMAL)

            // Re-enable.  Super is used here because setEnabled(false) above
            // is not guarded by !_isLoading, so calling the public setter would
            // just re-disable through our override.
            super.setEnabled(true)
        }
    }

    // ── Spinner animation ─────────────────────────────────────────────────

    private fun startSpinnerAnimation() {
        stopSpinnerAnimation()
        spinnerAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                spinnerDrawable?.level = ((animator.animatedValue as Float) * 10000).toInt()
            }
            start()
        }
    }

    private fun stopSpinnerAnimation() {
        spinnerAnimator?.cancel()
        spinnerAnimator = null
        spinnerDrawable?.level = 0
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopSpinnerAnimation()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (_isLoading) startSpinnerAnimation()
    }
}
