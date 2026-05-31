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
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.krishimitra.data.local.AppDatabase
import com.krishimitra.data.local.DetectionHistory
import com.krishimitra.data.local.DetectionMode
import android.graphics.Bitmap
import java.io.File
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

    companion object {
        private const val ARG_CROP_NAME = "arg_crop_name"

        /** Create an ARLiveFragment pre-filtered to a specific crop. */
        fun newInstance(cropName: String): ARLiveFragment {
            return ARLiveFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_CROP_NAME, cropName)
                }
            }
        }
    }

    private var _binding: FragmentArLiveBinding? = null
    private val binding get() = _binding!!

    private var database: AppDatabase? = null
    private var classifier: TFLiteClassifier? = null

    private var cameraExecutor: ExecutorService? = null
    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var isFlashOn = false

    /** The crop selected by the user on the CropSelectFragment. */
    private var selectedCrop: String? = null

    private var lastAnalysisTime = 0L
    private val analysisInterval = 500L  // Faster analysis for better EMA smoothing

    // ── Temporal Smoothing (Exponential Moving Average) ──────────────────────
    // Smooths predictions across frames to filter jitter and transient misclassifications.
    // A class must be consistently predicted over 2-3 frames to register.
    private val smoothedConfidences = mutableMapOf<String, Float>()
    private val smoothingAlpha = 0.4f  // Lower = more stable, higher = more responsive

    private var currentDisease: String? = null
    private var lastSavedDisease: String? = null

    private var bestPredictionLabel: String? = null
    private var bestPredictionConfidence = 0.0f
    private var bestPredictionUri: String? = null

    private var isScanningActive = false
    private var scanStartTime = 0L
    private var scanAnimator: android.animation.ObjectAnimator? = null
    
    private val isClassifying = AtomicBoolean(false)
    private val TAG = "ARLiveFragment"
    private val fragmentScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isAdded) return@registerForActivityResult
        if (isGranted) {
            startCamera()
        } else {
            showToast(getString(R.string.camera_permission_required))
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

        // Read the crop selected by the user
        selectedCrop = arguments?.getString(ARG_CROP_NAME)
        
        setupUI()
        checkAndStartCamera()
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

    /**
     * Extract the crop name portion from a label string.
     * E.g., "Tomato - Early Blight" → "Tomato"
     */
    private fun extractCropName(label: String): String {
        val idx = label.indexOf(" - ")
        return if (idx > 0) label.substring(0, idx).trim() else label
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
            else showToast(getString(R.string.error_no_disease_detected))
        }
        
        binding.btnStartScan.setOnClickListener {
            if (!isScanningActive) {
                startScanningUI()
            }
        }

        binding.btnCancelScan.setOnClickListener {
            resetScan()
        }
        
        binding.btnAIAsk.isEnabled = false
        binding.btnAIAsk.alpha = 0.5f
        updateUI(scanning = false, message = getString(R.string.align_leaf_msg))
    }
    
    private fun startScanningUI() {
        isScanningActive = true
        scanStartTime = System.currentTimeMillis()
        binding.btnStartScan.isEnabled = false
        binding.btnStartScan.text = getString(R.string.scanning)
        binding.btnCancelScan.visibility = View.VISIBLE
        binding.scanBar.visibility = View.VISIBLE

        // Reset previous detection state for a fresh scan
        currentDisease = null
        lastSavedDisease = null
        lastAnalysisTime = 0L
        bestPredictionLabel = null
        bestPredictionConfidence = 0.0f
        bestPredictionUri = null
        smoothedConfidences.clear()
        binding.btnAIAsk.isEnabled = false
        binding.btnAIAsk.alpha = 0.5f
        
        // ── AF/AE Center Lock ────────────────────────────────────────────────
        // Lock autofocus and auto-exposure on the center of the preview (where
        // the scanning frame is) so the leaf is sharp and properly exposed.
        triggerCenterFocusLock()
        
        // Cool scanning animation
        scanAnimator = android.animation.ObjectAnimator.ofFloat(
            binding.scanBar, "translationY", 0f, binding.scanBar.parent.let { (it as View).height.toFloat() }
        ).apply {
            duration = 2000
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            start()
        }
        
        updateUI(scanning = true, message = getString(R.string.keep_steady_msg))
    }
    
    private fun stopScanningUI() {
        isScanningActive = false
        binding.btnStartScan.isEnabled = true
        binding.btnStartScan.text = "Start Scan"
        binding.btnCancelScan.visibility = View.GONE
        binding.scanBar.visibility = View.GONE
        scanAnimator?.cancel()
        scanAnimator = null
    }

    private fun handleScanTimeout() {
        activity?.runOnUiThread {
            if (isAdded && _binding != null) {
                isScanningActive = false
                binding.btnStartScan.isEnabled = true
                binding.btnStartScan.text = "Try Again"
                binding.btnCancelScan.visibility = View.GONE
                binding.scanBar.visibility = View.GONE
                scanAnimator?.cancel()
                scanAnimator = null
                
                binding.tvDisease.text = getString(R.string.unavailable)
                binding.tvConfidence.text = ""
                binding.tvDescription.text = "Scan timed out. No disease detected."
                binding.tvScanMsg.text = "No disease detected. Please try again."
                binding.btnAIAsk.isEnabled = false
                binding.btnAIAsk.alpha = 0.5f
                binding.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.darker_gray)
            }
        }
    }

    private fun resetScan() {
        isScanningActive = false
        binding.btnStartScan.isEnabled = true
        binding.btnStartScan.text = "Start Scan"
        binding.btnCancelScan.visibility = View.GONE
        binding.scanBar.visibility = View.GONE
        scanAnimator?.cancel()
        scanAnimator = null
        
        currentDisease = null
        lastSavedDisease = null
        lastAnalysisTime = 0L
        bestPredictionLabel = null
        bestPredictionConfidence = 0.0f
        bestPredictionUri = null
        smoothedConfidences.clear()
        
        binding.tvDisease.text = getString(R.string.unavailable)
        binding.tvConfidence.text = ""
        binding.tvDescription.text = getString(R.string.align_leaf_msg)
        binding.tvScanMsg.text = getString(R.string.align_leaf_msg)
        binding.btnAIAsk.isEnabled = false
        binding.btnAIAsk.alpha = 0.5f
        binding.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.darker_gray)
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
        if (!isScanningActive) {
            imageProxy.close()
            return
        }

        // 15 seconds scan timeout check
        if (System.currentTimeMillis() - scanStartTime > 15000L) {
            val bestConfidence = bestPredictionConfidence
            val bestLabel = bestPredictionLabel
            val bestUri = bestPredictionUri
            
            imageProxy.close()
            
            if (bestConfidence >= 0.15f && bestLabel != null) {
                Log.i(TAG, "AR Scan timed out. Locking onto best prediction: $bestLabel with confidence $bestConfidence")
                activity?.runOnUiThread {
                    if (isAdded && _binding != null) {
                        stopScanningUI()
                        updateDetectionUI(bestLabel, bestConfidence, bestUri)
                        binding.tvScanMsg.text = "Scan completed (best match)"
                    }
                }
            } else {
                Log.i(TAG, "AR Scan timed out. No valid prediction found above 15% threshold.")
                handleScanTimeout()
            }
            return
        }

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

            // Use crop-filtered classification if user selected a crop
            val crop = selectedCrop
            val predictions = if (crop != null) {
                localCls.classifyTop3ForCrop(rotatedBitmap, crop)
            } else {
                localCls.classifyTop3(rotatedBitmap)
            }
            
            Log.d(TAG, "AR Scan frame classification done. Predictions size: ${predictions.size} (crop filter: $crop)")
            for (p in predictions) {
                Log.d(TAG, "Prediction: ${p.label} -> ${p.confidence} (index: ${p.index})")
            }

            if (predictions.isNotEmpty()) {
                // ── Temporal Smoothing (EMA) ─────────────────────────────────
                // Apply Exponential Moving Average across frames to filter out
                // jitter and transient misclassifications. A class must be
                // consistently predicted over 2-3 frames to register.
                val currentLabelsInFrame = mutableSetOf<String>()
                for (p in predictions) {
                    currentLabelsInFrame.add(p.label)
                    val prev = smoothedConfidences[p.label] ?: 0f
                    smoothedConfidences[p.label] = smoothingAlpha * p.confidence + (1f - smoothingAlpha) * prev
                }
                // Decay classes NOT seen in this frame toward zero
                val keysToDecay = smoothedConfidences.keys.filter { it !in currentLabelsInFrame }
                for (key in keysToDecay) {
                    val decayed = (1f - smoothingAlpha) * (smoothedConfidences[key] ?: 0f)
                    if (decayed < 0.01f) {
                        smoothedConfidences.remove(key)
                    } else {
                        smoothedConfidences[key] = decayed
                    }
                }

                // Find the best smoothed prediction
                val bestSmoothed = smoothedConfidences.maxByOrNull { it.value }
                val smoothedLabel = bestSmoothed?.key ?: predictions[0].label
                val smoothedConf = bestSmoothed?.value ?: predictions[0].confidence

                Log.d(TAG, "Smoothed prediction: $smoothedLabel -> ${String.format("%.3f", smoothedConf)} (raw top: ${predictions[0].label} -> ${String.format("%.3f", predictions[0].confidence)})")
                
                // Track best prediction using smoothed confidence
                if (smoothedConf > bestPredictionConfidence) {
                    // Delete previous best cache file to prevent cluttering
                    bestPredictionUri?.let { oldUri ->
                        try {
                            val path = android.net.Uri.parse(oldUri).path
                            if (path != null) {
                                val oldFile = File(path)
                                if (oldFile.exists()) {
                                    oldFile.delete()
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to delete old scan cache file", e)
                        }
                    }
                    bestPredictionConfidence = smoothedConf
                    bestPredictionLabel = smoothedLabel
                    bestPredictionUri = saveBitmapToCache(rotatedBitmap)
                }
                
                val isLocked = smoothedConf >= 0.35f
                
                activity?.runOnUiThread { 
                    if (isAdded && _binding != null) {
                        if (isLocked) {
                            stopScanningUI()
                            updateDetectionUI(smoothedLabel, smoothedConf, bestPredictionUri)
                        } else {
                            // Update UI dynamically while scanning
                            updateDetectionUI(smoothedLabel, smoothedConf, bestPredictionUri)
                        }
                    }
                }
            } else {
                // If predictions are empty, decay all smoothed confidences
                val keysToDecay = smoothedConfidences.keys.toList()
                for (key in keysToDecay) {
                    val decayed = (1f - smoothingAlpha) * (smoothedConfidences[key] ?: 0f)
                    if (decayed < 0.01f) {
                        smoothedConfidences.remove(key)
                    } else {
                        smoothedConfidences[key] = decayed
                    }
                }
                activity?.runOnUiThread {
                    if (isAdded && _binding != null) {
                        binding.tvDisease.text = getString(R.string.scanning)
                        binding.tvDescription.text = getString(R.string.keep_steady_msg)
                        binding.tvConfidence.text = ""
                    }
                }
            }
            rotatedBitmap.recycle()
        } catch (e: Exception) {
            Log.e(TAG, "Classification error: ${e.message}")
        } finally {
            isClassifying.set(false)
            imageProxy.close()
        }
    }

    private fun updateDetectionUI(diseaseName: String, confidence: Float, imageUri: String?) {
        val b = _binding ?: return
        val percent = (confidence * 100).toInt()
        b.tvConfidence.text = getString(R.string.confidence_percent_format, percent)

        // Show live prediction while scanning if confidence is decent (>= 15%)
        if (confidence < 0.15f) {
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
            if (diseaseName != lastSavedDisease) {
                lastSavedDisease = diseaseName
                saveDetectionToHistory(diseaseName, confidence, imageUri)
            }
        } else {
            b.tvDescription.text = getString(R.string.infection_detected)
            b.tvDisease.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_red_dark))
            b.statusIndicator.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_light)
            b.btnAIAsk.isEnabled = true
            b.btnAIAsk.alpha = 1.0f
            if (diseaseName != lastSavedDisease) {
                lastSavedDisease = diseaseName
                saveDetectionToHistory(diseaseName, confidence, imageUri)
            }
        }
    }

    private fun updateUI(scanning: Boolean, message: String) {
        val b = _binding ?: return
        b.tvDescription.text = message
        b.tvScanMsg.text = message
        b.tvDisease.text = if (scanning) getString(R.string.scanning) else getString(R.string.unavailable)
        b.tvConfidence.text = ""
        b.btnAIAsk.isEnabled = false
        b.btnAIAsk.alpha = 0.5f
    }

    private fun saveDetectionToHistory(disease: String, confidence: Float, imageUri: String?) {
        fragmentScope.launch {
            try {
                database?.detectionDao()?.insert(
                    DetectionHistory(
                        diseaseName = disease,
                        confidence = confidence.toDouble(),
                        timestamp = System.currentTimeMillis(),
                        mode = DetectionMode.AR,
                        cropName = selectedCrop ?: extractCropName(disease),
                        imageUri = imageUri
                    )
                )
            } catch (e: Exception) { Log.e(TAG, "History save failed") }
        }
    }

    private fun saveBitmapToCache(bitmap: Bitmap): String? {
        return try {
            val ctx = context ?: return null
            val cacheDir = ctx.externalCacheDir ?: ctx.cacheDir
            if (cacheDir != null && !cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val file = File(cacheDir, "ar_scan_${System.currentTimeMillis()}.jpg")
            file.parentFile?.mkdirs()

            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            android.net.Uri.fromFile(file).toString()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save AR bitmap to cache", e)
            null
        }
    }

    /**
     * Triggers autofocus and auto-exposure lock on the center of the preview.
     * This ensures the leaf in the scanning frame area is sharp and properly exposed,
     * preventing the camera from hunting for focus or adjusting exposure for the
     * background soil/sky instead of the leaf.
     */
    private fun triggerCenterFocusLock() {
        val cam = camera ?: return
        val b = _binding ?: return
        try {
            val factory = b.previewView.meteringPointFactory
            val centerX = b.previewView.width.toFloat() / 2f
            val centerY = b.previewView.height.toFloat() / 2f
            val centerPoint = factory.createPoint(centerX, centerY)

            val action = FocusMeteringAction.Builder(centerPoint,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
            )
                .setAutoCancelDuration(16, TimeUnit.SECONDS) // Keep locked for the full scan
                .build()

            cam.cameraControl.startFocusAndMetering(action)
            Log.i(TAG, "AF/AE center lock triggered for scan")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to trigger AF/AE lock: ${e.message}")
        }
    }

    private fun allPermissionsGranted(): Boolean {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}