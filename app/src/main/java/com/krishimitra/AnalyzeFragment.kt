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
    private var tvDiseaseName: TextView? = null
    private var tvConfidence: TextView? = null
    private var tvStatus: TextView? = null
    private var statusDot: View? = null
    private var btnAnalyze: MaterialButton? = null
    private var btnAskAI: MaterialButton? = null
    private var btnGallery: MaterialButton? = null
    private var btnCamera: MaterialButton? = null
    private var progressBarAnalyze: ProgressBar? = null

    private var selectedBitmap: Bitmap? = null
    private var photoUri: Uri? = null
    private var lastDetectedDisease: String? = null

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

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_analyze, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        database = AppDatabase.getDatabase(requireContext())
        classifier = TFLiteClassifier.create(requireContext())

        imagePreview = view.findViewById(R.id.imagePreview)
        tvUploadPrompt = view.findViewById(R.id.tvUploadPrompt)
        placeholderResult = view.findViewById(R.id.placeholderResult)
        actualResult = view.findViewById(R.id.actualResult)
        tvDiseaseName = view.findViewById(R.id.tvDiseaseName)
        tvConfidence = view.findViewById(R.id.tvConfidence)
        tvStatus = view.findViewById(R.id.tvStatus)
        statusDot = view.findViewById(R.id.statusDot)
        btnAnalyze = view.findViewById(R.id.btnAnalyze)
        btnAskAI = view.findViewById(R.id.btnAskAI)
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
        tvDiseaseName = null
        tvConfidence = null
        tvStatus = null
        statusDot = null
        btnAnalyze = null
        btnAskAI = null
        btnGallery = null
        btnCamera = null
        progressBarAnalyze = null
    }

    private fun setupClickListeners() {
        btnGallery?.setOnClickListener { galleryLauncher.launch("image/*") }
        btnCamera?.setOnClickListener { launchCamera() }
        btnAnalyze?.setOnClickListener {
            val bitmap = selectedBitmap
            if (bitmap != null) {
                analyzeImage(bitmap)
            } else {
                showToast(getString(R.string.select_image_first))
            }
        }
        btnAskAI?.setOnClickListener {
            val disease = lastDetectedDisease
            if (disease != null) {
                (activity as? MainActivity)?.navigateToAIAsk(disease)
            } else {
                showToast(getString(R.string.analyze_first_msg))
            }
        }
    }

    private fun launchCamera() {
        try {
            val file = File(requireContext().cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            val authority = "${requireContext().packageName}.provider"
            photoUri = FileProvider.getUriForFile(requireContext(), authority, file)
            cameraLauncher.launch(photoUri)
        } catch (e: Exception) {
            showToast(getString(R.string.error_camera_fail))
        }
    }

    private fun handleImageUri(uri: Uri) {
        if (!isAdded) return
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
        btnAskAI?.isEnabled = false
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
            val result = withContext(Dispatchers.Default) {
                try { localClassifier.classify(bitmap) }
                catch (e: Exception) { null }
                finally {
                    isClassifying.set(false)
                    if (!isAdded) localClassifier.close()
                }
            }

            if (!isAdded) return@launch
            showLoading(false)

            if (result == null) {
                showToast(getString(R.string.error_load_failed))
                return@launch
            }

            val (disease, confidence) = result
            val percent = (confidence * 100).toInt()

            if (confidence < 0.40f) {
                showLowConfidenceResult(percent)
                return@launch
            }
            showDetectionResult(disease, confidence, percent)
        }
    }

    private fun showDetectionResult(disease: String, confidence: Float, percent: Int) {
        lastDetectedDisease = disease
        placeholderResult?.visibility = View.GONE
        actualResult?.visibility = View.VISIBLE
        tvDiseaseName?.text = disease
        tvConfidence?.text = getString(R.string.confidence_percent_format, percent)

        val isHealthy = disease.contains("Healthy", ignoreCase = true)
        if (isHealthy) {
            tvStatus?.text = getString(R.string.healthy_leaf)
            statusDot?.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_green_light)
            tvConfidence?.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_green_dark))
            btnAskAI?.visibility = View.GONE
        } else {
            tvStatus?.text = getString(R.string.disease_detected)
            statusDot?.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.holo_red_light)
            tvConfidence?.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_red_dark))
            btnAskAI?.visibility = View.VISIBLE
            btnAskAI?.isEnabled = true
        }
        saveDetectionToHistory(disease, confidence)
    }

    private fun showLowConfidenceResult(percent: Int) {
        placeholderResult?.visibility = View.GONE
        actualResult?.visibility = View.VISIBLE
        tvDiseaseName?.text = getString(R.string.uncertain_result)
        tvConfidence?.text = getString(R.string.low_confidence_msg, percent)
        tvStatus?.text = getString(R.string.try_clearer_image)
        statusDot?.backgroundTintList = ContextCompat.getColorStateList(requireContext(), android.R.color.darker_gray)
        tvConfidence?.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
        btnAskAI?.visibility = View.GONE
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
                        cropName = "Unknown",
                        imageUri = photoUri?.toString()
                    )
                )
            } catch (e: Exception) { Log.e(TAG, "History save failed") }
        }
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
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }
}