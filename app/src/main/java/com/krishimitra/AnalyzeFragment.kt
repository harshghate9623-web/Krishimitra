package com.krishimitra

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.krishimitra.data.local.AppDatabase
import com.krishimitra.data.local.DetectionHistory
import com.krishimitra.data.local.DetectionMode
import com.krishimitra.ml.ClassificationResult
import com.krishimitra.ml.TFLiteClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Analyze fragment for plant disease detection via gallery/camera upload.
 */
class AnalyzeFragment : Fragment() {

    private var database: AppDatabase? = null
    private var classifier: TFLiteClassifier? = null

    private var imagePreview: ImageView? = null
    private var tvUploadPrompt: TextView? = null
    private var placeholderResult: View? = null
    private var actualResult: LinearLayout? = null

    private var tvLowConfidenceWarning: TextView? = null

    private var tvDiseaseName1: TextView? = null
    private var tvConfidence1: TextView? = null
    private var btnAskAI1: MaterialButton? = null

    private var divider1: View? = null
    private var layoutPrediction2: LinearLayout? = null
    private var tvDiseaseName2: TextView? = null
    private var tvConfidence2: TextView? = null
    private var btnAskAI2: MaterialButton? = null

    private var divider2: View? = null
    private var layoutPrediction3: LinearLayout? = null
    private var tvDiseaseName3: TextView? = null
    private var tvConfidence3: TextView? = null
    private var btnAskAI3: MaterialButton? = null

    private var btnAnalyze: MaterialButton? = null
    private var btnGallery: MaterialButton? = null
    private var btnCamera: MaterialButton? = null
    private var progressBarAnalyze: ProgressBar? = null

    private var selectedBitmap: Bitmap? = null
    private var photoUri: Uri? = null
    private var lastDetectedDisease: String? = null
    private var selectedCrop: String? = null

    private val isClassifying = AtomicBoolean(false)
    private val TAG = "AnalyzeFragment"

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                handleImageUri(uri)
            }
        }

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success && photoUri != null) {
                handleImageUri(photoUri!!)
            } else if (!success) {
                showToast(getString(R.string.try_clearer_image))
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                launchCamera()
            } else {
                showToast(getString(R.string.camera_permission_required))
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_analyze, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        selectedCrop = arguments?.getString(ARG_CROP_NAME)
        selectedCrop?.let { crop ->
            view.findViewById<TextView>(R.id.tvAnalyzeHeader)?.text = getString(R.string.upload_analysis_crop_format, crop)
        }

        database = AppDatabase.getDatabase(requireContext())
        classifier = TFLiteClassifier.create(requireContext())

        imagePreview = view.findViewById(R.id.imagePreview)
        tvUploadPrompt = view.findViewById(R.id.tvUploadPrompt)
        placeholderResult = view.findViewById(R.id.placeholderResult)
        actualResult = view.findViewById(R.id.actualResult)

        tvLowConfidenceWarning = view.findViewById(R.id.tvLowConfidenceWarning)

        tvDiseaseName1 = view.findViewById(R.id.tvDiseaseName1)
        tvConfidence1 = view.findViewById(R.id.tvConfidence1)
        btnAskAI1 = view.findViewById(R.id.btnAskAI1)

        divider1 = view.findViewById(R.id.divider1)
        layoutPrediction2 = view.findViewById(R.id.layoutPrediction2)
        tvDiseaseName2 = view.findViewById(R.id.tvDiseaseName2)
        tvConfidence2 = view.findViewById(R.id.tvConfidence2)
        btnAskAI2 = view.findViewById(R.id.btnAskAI2)

        divider2 = view.findViewById(R.id.divider2)
        layoutPrediction3 = view.findViewById(R.id.layoutPrediction3)
        tvDiseaseName3 = view.findViewById(R.id.tvDiseaseName3)
        tvConfidence3 = view.findViewById(R.id.tvConfidence3)
        btnAskAI3 = view.findViewById(R.id.btnAskAI3)

        btnAnalyze = view.findViewById(R.id.btnAnalyze)
        btnGallery = view.findViewById(R.id.btnGallery)
        btnCamera = view.findViewById(R.id.btnCamera)
        progressBarAnalyze = view.findViewById(R.id.progressBarAnalyze)

        setupClickListeners()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        if (!isClassifying.get()) {
            classifier?.close()
        }
        classifier = null
        selectedBitmap?.recycle()
        selectedBitmap = null

        imagePreview = null
        tvUploadPrompt = null
        placeholderResult = null
        actualResult = null

        tvLowConfidenceWarning = null

        tvDiseaseName1 = null
        tvConfidence1 = null
        btnAskAI1 = null

        divider1 = null
        layoutPrediction2 = null
        tvDiseaseName2 = null
        tvConfidence2 = null
        btnAskAI2 = null

        divider2 = null
        layoutPrediction3 = null
        tvDiseaseName3 = null
        tvConfidence3 = null
        btnAskAI3 = null

        btnAnalyze = null
        btnGallery = null
        btnCamera = null
        progressBarAnalyze = null
    }

    private fun setupClickListeners() {
        btnGallery?.setOnClickListener { galleryLauncher.launch("image/*") }
        btnCamera?.setOnClickListener {
            if (PermissionManager.isCameraPermissionGranted(requireContext())) {
                launchCamera()
            } else {
                cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
            }
        }
        btnAnalyze?.setOnClickListener {
            val bitmap = selectedBitmap
            if (bitmap != null) {
                analyzeImage(bitmap)
            } else {
                showToast(getString(R.string.select_image_first))
            }
        }
    }

    private fun launchCamera() {
        try {
            val context = requireContext()
            val cacheDir = context.externalCacheDir ?: context.cacheDir
            if (cacheDir != null && !cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val file = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            file.parentFile?.mkdirs()

            val authority = "${context.packageName}.provider"
            photoUri = FileProvider.getUriForFile(context, authority, file)
            cameraLauncher.launch(photoUri)
        } catch (e: Exception) {
            Log.e(TAG, "Camera launch failed: ${e.message}", e)
            showToast(getString(R.string.error_camera_fail))
        }
    }

    private fun handleImageUri(uri: Uri) {
        if (!isAdded) return
        photoUri = uri  // Save the selected gallery URI so it gets stored in history
        setButtonsEnabled(false)

        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val source = android.graphics.ImageDecoder.createSource(requireContext().contentResolver, uri)
                        android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(requireContext().contentResolver, uri)
                    }
                } catch (e: Exception) { null }
            }

            if (!isAdded) return@launch
            if (bitmap != null) updateImagePreview(bitmap)
            else showToast(getString(R.string.error_load_failed))
            setButtonsEnabled(true)
        }
    }

    private fun updateImagePreview(bitmap: Bitmap) {
        if (!isAdded) return
        selectedBitmap?.recycle()
        selectedBitmap = bitmap
        imagePreview?.setImageBitmap(bitmap)
        imagePreview?.setPadding(0, 0, 0, 0)
        imagePreview?.scaleType = ImageView.ScaleType.CENTER_CROP
        imagePreview?.imageTintList = null
        tvUploadPrompt?.visibility = View.GONE
        actualResult?.visibility = View.GONE
        placeholderResult?.visibility = View.VISIBLE
        lastDetectedDisease = null
        
        tvLowConfidenceWarning?.visibility = View.GONE
        btnAskAI1?.isEnabled = false
        btnAskAI2?.isEnabled = false
        btnAskAI3?.isEnabled = false
    }

    private fun analyzeImage(bitmap: Bitmap) {
        if (!isAdded) return
        if (isClassifying.get()) {
            showToast(getString(R.string.inference_in_progress))
            return
        }

        showLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val localClassifier = classifier
            if (localClassifier == null) {
                showLoading(false)
                showToast(getString(R.string.error_configuration))
                return@launch
            }

            isClassifying.set(true)
            val results = withContext(Dispatchers.Default) {
                try {
                    val crop = selectedCrop
                    if (crop != null) {
                        localClassifier.classifyTop3ForCrop(bitmap, crop)
                    } else {
                        localClassifier.classifyTop3(bitmap)
                    }
                }
                catch (e: Exception) { null }
                finally {
                    isClassifying.set(false)
                    if (!isAdded) localClassifier.close()
                }
            }

            if (!isAdded) return@launch
            showLoading(false)

            if (results == null || results.isEmpty()) {
                showToast(getString(R.string.error_load_failed))
                return@launch
            }

            showDetectionResults(results)
        }
    }

    private fun showDetectionResults(results: List<ClassificationResult>) {
        val topResult = results[0]
        
        placeholderResult?.visibility = View.GONE
        actualResult?.visibility = View.VISIBLE

        // Show/hide low confidence warning banner based on the top prediction
        if (topResult.confidence < 0.15f) {
            tvLowConfidenceWarning?.visibility = View.VISIBLE
        } else {
            tvLowConfidenceWarning?.visibility = View.GONE
        }

        // Bind Row 1
        tvDiseaseName1?.text = topResult.label
        val percent1 = (topResult.confidence * 100).toInt()
        tvConfidence1?.text = getString(R.string.confidence_percent_format, percent1)
        
        lastDetectedDisease = topResult.label
        
        // Save the top prediction to history
        saveDetectionToHistory(topResult.label, topResult.confidence)
        
        val isHealthy1 = topResult.label.contains("Healthy", ignoreCase = true)
        if (isHealthy1) {
            btnAskAI1?.visibility = View.GONE
        } else {
            btnAskAI1?.visibility = View.VISIBLE
            btnAskAI1?.isEnabled = true
            btnAskAI1?.setOnClickListener {
                (activity as? MainActivity)?.navigateToAIAsk(topResult.label)
            }
        }

        // Bind Row 2
        if (results.size > 1) {
            layoutPrediction2?.visibility = View.VISIBLE
            divider1?.visibility = View.VISIBLE
            val res2 = results[1]
            tvDiseaseName2?.text = res2.label
            val percent2 = (res2.confidence * 100).toInt()
            tvConfidence2?.text = getString(R.string.confidence_percent_format, percent2)

            val isHealthy2 = res2.label.contains("Healthy", ignoreCase = true)
            if (isHealthy2) {
                btnAskAI2?.visibility = View.GONE
            } else {
                btnAskAI2?.visibility = View.VISIBLE
                btnAskAI2?.isEnabled = true
                btnAskAI2?.setOnClickListener {
                    (activity as? MainActivity)?.navigateToAIAsk(res2.label)
                }
            }
        } else {
            layoutPrediction2?.visibility = View.GONE
            divider1?.visibility = View.GONE
        }

        // Bind Row 3
        if (results.size > 2) {
            layoutPrediction3?.visibility = View.VISIBLE
            divider2?.visibility = View.VISIBLE
            val res3 = results[2]
            tvDiseaseName3?.text = res3.label
            val percent3 = (res3.confidence * 100).toInt()
            tvConfidence3?.text = getString(R.string.confidence_percent_format, percent3)

            val isHealthy3 = res3.label.contains("Healthy", ignoreCase = true)
            if (isHealthy3) {
                btnAskAI3?.visibility = View.GONE
            } else {
                btnAskAI3?.visibility = View.VISIBLE
                btnAskAI3?.isEnabled = true
                btnAskAI3?.setOnClickListener {
                    (activity as? MainActivity)?.navigateToAIAsk(res3.label)
                }
            }
        } else {
            layoutPrediction3?.visibility = View.GONE
            divider2?.visibility = View.GONE
        }
    }

    private fun saveDetectionToHistory(disease: String, confidence: Float) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                database?.detectionDao()?.insert(
                    DetectionHistory(
                        diseaseName = disease,
                        confidence = confidence.toDouble(),
                        timestamp = System.currentTimeMillis(),
                        mode = DetectionMode.UPLOAD,
                        cropName = selectedCrop ?: extractCropName(disease),
                        imageUri = photoUri?.toString()
                    )
                )
            } catch (e: Exception) { Log.e(TAG, "History save failed") }
        }
    }

    private fun extractCropName(label: String): String {
        val idx = label.indexOf(" - ")
        return if (idx > 0) label.substring(0, idx).trim() else label
    }

    private fun showLoading(show: Boolean) {
        if (!isAdded) return
        progressBarAnalyze?.visibility = if (show) View.VISIBLE else View.GONE
        btnAnalyze?.isEnabled = !show
        btnGallery?.isEnabled = !show
        btnCamera?.isEnabled = !show
        if (show) {
            placeholderResult?.visibility = View.VISIBLE
            actualResult?.visibility = View.GONE
        }
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        if (!isAdded) return
        btnGallery?.isEnabled = enabled
        btnCamera?.isEnabled = enabled
        btnAnalyze?.isEnabled = enabled
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val ARG_CROP_NAME = "arg_crop_name"

        fun newInstance(cropName: String?): AnalyzeFragment {
            return AnalyzeFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_CROP_NAME, cropName)
                }
            }
        }
    }
}