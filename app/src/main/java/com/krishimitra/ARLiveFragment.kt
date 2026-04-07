package com.krishimitra

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.krishimitra.data.local.AppDatabase
import com.krishimitra.data.local.DetectionHistory
import com.krishimitra.data.local.DetectionMode
import com.krishimitra.databinding.FragmentArLiveBinding
import com.krishimitra.ml.TFLiteClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AR Live disease detection fragment.
 * Optimized for show/hide fragment strategy to prevent black screen and resource leaks.
 */
@ExperimentalGetImage
class ARLiveFragment : Fragment() {

    private var _binding: FragmentArLiveBinding? = null
    private val binding get() = _binding!!

    private var database: AppDatabase? = null
    private var classifier: TFLiteClassifier? = null

    private var cameraExecutor: ExecutorService? = null
    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var isFlashOn = false

    private var lastAnalysisTime = 0L
    private val analysisInterval = 800L  // Slightly faster analysis

    private var currentDisease: String? = null
    private var lastSavedDisease: String? = null

    private val fragmentScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val isClassifying = AtomicBoolean(false)
    private val TAG = "ARLiveFragment"

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isAdded) return@registerForActivityResult
        if (isGranted) {
            startCamera()
        } else {
            Toast.makeText(requireContext(), getString(R.string.camera_permission_required), Toast.LENGTH_LONG).show()
            updateUI(scanning = false, message = getString(R.string.camera_permission_denied_msg))
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentArLiveBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        database = AppDatabase.getDatabase(requireContext())
        classifier = TFLiteClassifier.create(requireContext())
        cameraExecutor = Executors.newSingleThreadExecutor()
        
        setupUI()
        
        // IMPORTANT: In show/hide strategy, only start if NOT hidden
        if (!isHidden) {
            checkAndStartCamera()
        }
    }

    /**
     * Handles fragment visibility changes in a show/hide strategy.
     */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            checkAndStartCamera()
        } else {
            stopCamera()
        }
    }

    override fun onResume() {
        super.onResume()
        // Ensure camera restarts when app is resumed while on this tab
        if (!isHidden && isAdded && allPermissionsGranted()) {
            startCamera()
        }
    }

    override fun onPause() {
        super.onPause()
        stopCamera()
    }

    private fun checkAndStartCamera() {
        if (allPermissionsGranted()) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        stopCamera()
        cameraExecutor?.shutdown()
        try {
            if (cameraExecutor?.awaitTermination(500, TimeUnit.MILLISECONDS) == false) {
                cameraExecutor?.shutdownNow()
            }
        } catch (e: InterruptedException) { cameraExecutor?.shutdownNow() }
        cameraExecutor = null
        
        if (!isClassifying.get()) classifier?.close()
        classifier = null
        fragmentScope.cancel()
        _binding = null
    }

    private fun setupUI() {
        binding.btnBack.setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_home) }
        binding.btnFlash.setOnClickListener { toggleFlash() }
        binding.btnAIAsk.setOnClickListener {
            val disease = currentDisease
            if (disease != null) (activity as? MainActivity)?.navigateToAIAsk(disease)
            else Toast.makeText(context, getString(R.string.error_no_disease_detected), Toast.LENGTH_SHORT).show()
        }
        binding.btnAIAsk.isEnabled = false
        binding.btnAIAsk.alpha = 0.5f
        updateUI(scanning = true, message = getString(R.string.align_leaf_msg))
    }

    private fun toggleFlash() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        isFlashOn = !isFlashOn
        cam.cameraControl.enableTorch(isFlashOn)
        val flashIcon = if (isFlashOn) android.R.drawable.ic_menu_compass else android.R.drawable.ic_lock_idle_low_battery
        binding.btnFlash.setImageResource(flashIcon)
        val flashColor = if (isFlashOn) android.R.color.holo_orange_light else android.R.color.white
        binding.btnFlash.imageTintList = ContextCompat.getColorStateList(requireContext(), flashColor)
    }

    private fun startCamera() {
        val ctx = context ?: return
        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
        cameraProviderFuture.addListener({
            val b = _binding ?: return@addListener
            try {
                val provider = cameraProviderFuture.get()
                cameraProvider = provider
                
                val preview = Preview.Builder()
                    .build()
                    .also { it.setSurfaceProvider(b.previewView.surfaceProvider) }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetResolution(android.util.Size(640, 480)) // Optimized resolution
                    .build()
                
                val executor = cameraExecutor ?: return@addListener
                imageAnalysis.setAnalyzer(executor) { imageProxy -> processImage(imageProxy) }

                provider.unbindAll()
                camera = provider.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalysis)
                
                Log.d(TAG, "Camera started and bound to lifecycle")
            } catch (e: Exception) {
                Log.e(TAG, "Camera start failed", e)
                activity?.runOnUiThread { if (isAdded) updateUI(false, getString(R.string.error_camera_fail)) }
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun stopCamera() {
        try {
            cameraProvider?.unbindAll()
            camera = null
            Log.d(TAG, "Camera stopped and unbound")
        } catch (e: Exception) {
            Log.e(TAG, "Error during camera stop", e)
        }
    }

    private fun processImage(imageProxy: ImageProxy) {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastAnalysisTime < analysisInterval) {
            imageProxy.close()
            return
        }
        lastAnalysisTime = currentTime
        val localCls = classifier ?: run { imageProxy.close(); return }
        if (!isClassifying.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        val bitmap = try { ImageUtils.imageProxyToBitmap(imageProxy) } catch (e: Exception) { null }
        if (bitmap == null) {
            isClassifying.set(false)
            imageProxy.close()
            return
        }
        try {
            val rotatedBitmap = ImageUtils.rotateBitmap(bitmap, imageProxy.imageInfo.rotationDegrees)
            if (rotatedBitmap !== bitmap) bitmap.recycle()
            val predictions = localCls.classifyTop3(rotatedBitmap)
            if (predictions.isNotEmpty()) {
                val (diseaseName, confidence) = predictions[0].let { it.label to it.confidence }
                activity?.runOnUiThread { if (isAdded && _binding != null) updateDetectionUI(diseaseName, confidence) }
            }
            rotatedBitmap.recycle()
        } catch (e: Exception) {
            Log.e(TAG, "Classification error: ${e.message}")
        } finally {
            isClassifying.set(false)
            imageProxy.close()
        }
    }

    private fun updateDetectionUI(diseaseName: String, confidence: Float) {
        val b = _binding ?: return
        val percent = (confidence * 100).toInt()
        b.tvConfidence.text = getString(R.string.confidence_percent_format, percent)

        if (confidence < 0.50f) {
            b.tvDisease.text = getString(R.string.scanning)
            b.tvDescription.text = getString(R.string.keep_steady_msg)
            b.tvDisease.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
            b.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.darker_gray)
            currentDisease = null
            b.btnAIAsk.isEnabled = false
            b.btnAIAsk.alpha = 0.5f
            return
        }

        b.tvDisease.text = diseaseName
        currentDisease = diseaseName

        if (diseaseName.contains("Healthy", ignoreCase = true)) {
            b.tvDescription.text = getString(R.string.healthy_leaf)
            b.tvDisease.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_green_dark))
            b.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_green_light)
            b.btnAIAsk.isEnabled = false
            b.btnAIAsk.alpha = 0.5f
        } else {
            b.tvDescription.text = getString(R.string.infection_detected)
            b.tvDisease.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_red_dark))
            b.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_light)
            b.btnAIAsk.isEnabled = true
            b.btnAIAsk.alpha = 1.0f
            if (diseaseName != lastSavedDisease) {
                lastSavedDisease = diseaseName
                saveDetectionToHistory(diseaseName, confidence)
            }
        }
    }

    private fun updateUI(scanning: Boolean, message: String) {
        val b = _binding ?: return
        b.tvDescription.text = message
        b.tvDisease.text = if (scanning) getString(R.string.scanning) else getString(R.string.unavailable)
        b.tvConfidence.text = ""
        b.btnAIAsk.isEnabled = false
        b.btnAIAsk.alpha = 0.5f
    }

    private fun saveDetectionToHistory(disease: String, confidence: Float) {
        fragmentScope.launch {
            try {
                database?.detectionDao()?.insert(
                    DetectionHistory(
                        diseaseName = disease,
                        confidence = confidence.toDouble(),
                        timestamp = System.currentTimeMillis(),
                        mode = DetectionMode.AR,
                        cropName = "Unknown",
                        imageUri = null
                    )
                )
            } catch (e: Exception) { Log.e(TAG, "History save failed") }
        }
    }

    private fun allPermissionsGranted(): Boolean {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
}