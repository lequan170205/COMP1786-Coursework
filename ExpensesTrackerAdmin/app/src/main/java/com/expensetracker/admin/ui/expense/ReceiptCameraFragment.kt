package com.expensetracker.admin.ui.expense

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.navigation.fragment.findNavController
import com.expensetracker.admin.R
import com.expensetracker.admin.databinding.FragmentReceiptCameraBinding
import com.expensetracker.admin.util.ReceiptImageManager
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject

/**
 * Full-screen CameraX fragment for capturing receipt photos.
 *
 * Usage:
 * 1. Navigate here from ExpenseFormFragment.
 * 2. On capture, the saved file path is sent back via FragmentResult.
 * 3. ExpenseFormFragment receives the result and updates the ViewModel.
 */
@AndroidEntryPoint
class ReceiptCameraFragment : Fragment() {

    private var _b: FragmentReceiptCameraBinding? = null
    private val b get() = _b!!

    @Inject
    lateinit var receiptImageManager: ReceiptImageManager

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService

    /** Flash state: 0 = OFF, 1 = ON, 2 = AUTO */
    private var flashMode = ImageCapture.FLASH_MODE_OFF

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _b = FragmentReceiptCameraBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupButtons()
        startCamera()
    }

    private fun setupButtons() {
        // ── Capture button ────────────────────────────────────────────
        b.btnCapture.setOnClickListener { capturePhoto() }

        // ── Close button ────────────────────────────────────────────
        b.btnClose.setOnClickListener {
            findNavController().navigateUp()
        }

        // ── Flash toggle ─────────────────────────────────────────────
        updateFlashIcon()
        b.btnFlash.setOnClickListener {
            flashMode = when (flashMode) {
                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
                ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
                else -> ImageCapture.FLASH_MODE_OFF
            }
            imageCapture?.flashMode = flashMode
            updateFlashIcon()
        }
    }

    private fun updateFlashIcon() {
        val iconRes = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF -> R.drawable.ic_flash_off
            ImageCapture.FLASH_MODE_ON -> R.drawable.ic_flash_on
            else -> R.drawable.ic_flash_auto
        }
        b.btnFlash.setImageResource(iconRes)
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())

        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()

                // ── Preview use case ─────────────────────────────────
                val preview = Preview.Builder()
                    .build()
                    .also {
                        it.setSurfaceProvider(b.previewView.surfaceProvider)
                    }

                // ── Image capture use case ──────────────────────────
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(flashMode)
                    // JPEG quality: 95 balances file size vs visual quality
                    .setJpegQuality(95)
                    .build()

                // ── Select back camera ───────────────────────────────
                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                // ── Unbind any existing use cases and bind new ones ──
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    viewLifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture,
                )

            } catch (e: Exception) {
                Log.e(TAG, "Camera binding failed", e)
                Snackbar.make(
                    b.root,
                    "Failed to start camera: ${e.message}",
                    Snackbar.LENGTH_LONG,
                ).show()
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    /**
     * Captures a photo using CameraX.
     * On success: saves the JPEG to internal storage and passes the path
     * back to ExpenseFormFragment via FragmentResult.
     * On failure: shows an error Snackbar.
     */
    private fun capturePhoto() {
        val capture = imageCapture ?: return

        // Create output file and get the content Uri for CameraX
        val (outputFile, _) = receiptImageManager.createImageFile()

        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()

        // Show loading overlay
        b.captureOverlay.isVisible = true
        b.btnCapture.isEnabled = false

        capture.takePicture(
            outputOptions,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    requireActivity().runOnUiThread {
                        b.captureOverlay.isVisible = false
                        b.btnCapture.isEnabled = true

                        // Resolve the actual file path that was saved
                        val savedPath = outputFile.absolutePath

                        Log.d(TAG, "Receipt saved: $savedPath")

                        // Pass result back to ExpenseFormFragment
                        setFragmentResult(
                            CAMERA_REQUEST_KEY,
                            Bundle().apply { putString(CAMERA_PATH_KEY, savedPath) },
                        )

                        // Navigate back
                        findNavController().navigateUp()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed", exception)
                    requireActivity().runOnUiThread {
                        b.captureOverlay.isVisible = false
                        b.btnCapture.isEnabled = true

                        Snackbar.make(
                            b.root,
                            "Failed to capture photo: ${exception.message}",
                            Snackbar.LENGTH_LONG,
                        ).show()
                    }
                }
            },
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        _b = null
    }

    companion object {
        private const val TAG = "ReceiptCamera"
        /** Request key for FragmentResult routing. */
        const val CAMERA_REQUEST_KEY = "camera_receipt_request"
        /** Bundle key for the actual path value. */
        const val CAMERA_PATH_KEY = "camera_receipt_path"
    }
}
