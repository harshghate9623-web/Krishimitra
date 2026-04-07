
package com.krishimitra.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * TensorFlow Lite-based plant disease classifier.
 * 
 * FEATURES:
 * - GPU acceleration (if device supports it)
 * - Multi-threaded CPU fallback
 * - Top-K prediction support
 * - Confidence filtering
 * - Memory-safe with explicit cleanup
 * 
 * ✅ THREAD-SAFETY:
 * TFLite Interpreter is NOT thread-safe.
 * MUST call [classify]/[classifyTop3] from a single background thread.
 * Use Dispatchers.Default or Dispatchers.IO in coroutines.
 * 
 * ✅ USAGE:
 * ```
 * val classifier = TFLiteClassifier.create(context) ?: return  // null = init failed
 * val results    = classifier.classifyTop3(bitmap)
 * classifier.close()  // always close in onDestroyView / finally block
 * ```
 * 
 * ✅ RESOURCES:
 * - Model file: assets/plant_disease_model.tflite
 * - Labels file: assets/labels.txt (one label per line)
 */
class TFLiteClassifier private constructor(
    private val interpreter: Interpreter,
    private val labels: List<String>,
    private val gpuDelegate: GpuDelegate?
) : Closeable {

    // ── Configuration ─────────────────────────────────────────────────────────
    private val TAG = "TFLiteClassifier"

    // ═════════════════════════════════════════════════════════════════════════
    // PUBLIC API
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Classify a bitmap and return top prediction.
     * Returns Pair<diseaseName, confidence>.
     * Kept for backward compatibility with ARLiveFragment and AnalyzeFragment.
     * 
     * ✅ THREAD-SAFE: Capture local reference before async call.
     * 
     * @param bitmap Input image (any size, will be resized to 224×224)
     * @return Pair of (disease_name, confidence_0to1)
     */
    fun classify(bitmap: Bitmap): Pair<String, Float> {
        val result = classifyTop(bitmap, topK = 1).firstOrNull() ?: ClassificationResult.empty()
        return Pair(result.label, result.confidence)
    }

    /**
     * Classify a bitmap and return top K predictions.
     * Results sorted by confidence (highest first).
     * Filters out predictions below minConfidence.
     * 
     * ✅ RECOMMENDED: Use this for better UX (show alternatives).
     * 
     * @param bitmap Input image (any size, will be resized to 224×224)
     * @param topK Maximum results to return (default 3)
     * @param minConfidence Minimum confidence threshold (default 0.01)
     * @return List<ClassificationResult> sorted by confidence descending
     */
    fun classifyTop3(
        bitmap: Bitmap,
        topK: Int = 3,
        minConfidence: Float = 0.01f
    ): List<ClassificationResult> = classifyTop(bitmap, topK, minConfidence)

    // ══════════════════════════════════════════════════════���══════════════════
    // PRIVATE INFERENCE
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Core inference implementation.
     * Converts bitmap to ByteBuffer, runs interpreter, parses output.
     * 
     * @param bitmap Input image
     * @param topK Maximum results
     * @param minConfidence Minimum confidence threshold
     * @return Predictions sorted by confidence descending
     */
    private fun classifyTop(
        bitmap: Bitmap,
        topK: Int,
        minConfidence: Float = 0f
    ): List<ClassificationResult> {
        // ✅ Convert bitmap to model input format
        val inputBuffer = convertBitmapToByteBuffer(bitmap)

        // ✅ Prepare output buffer (1 batch, N classes)
        val output = Array(1) { FloatArray(labels.size) }

        return try {
            // ✅ Run TFLite inference
            interpreter.run(inputBuffer, output)

            // ✅ Parse output and sort by confidence
            output[0]
                .mapIndexed { index, confidence ->
                    ClassificationResult(
                        label = labels.getOrElse(index) { "Unknown" },
                        confidence = confidence,
                        index = index
                    )
                }
                .filter { it.confidence >= minConfidence }
                .sortedByDescending { it.confidence }
                .take(topK)
        } catch (e: Exception) {
            Log.e(TAG, "Inference error: ${e.message}", e)
            emptyList()
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // PREPROCESSING: Bitmap → ByteBuffer
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Convert Bitmap to ByteBuffer input for TFLite model.
     * 
     * PROCESS:
     * 1. Resize to 224×224 (model input size)
     * 2. Extract RGB pixels
     * 3. Normalize to [0, 1] (divide by 255)
     * 4. Write as FloatBuffer in native byte order
     * 
     * ✅ INPUT NORMALIZATION:
     * This assumes model was trained with [0, 1] normalization.
     * If model used ImageNet stats (mean=0.485, std=0.229 for R, etc.),
     * adjust the normalization formula here.
     * 
     * @param bitmap Input image (any resolution)
     * @return ByteBuffer ready for interpreter.run()
     */
    private fun convertBitmapToByteBuffer(bitmap: Bitmap): ByteBuffer {
        // ✅ Allocate ByteBuffer for model input
        val byteBuffer = ByteBuffer
            .allocateDirect(FLOAT_SIZE * INPUT_SIZE * INPUT_SIZE * CHANNELS)
            .apply { order(ByteOrder.nativeOrder()) }

        // ✅ Resize bitmap to model input size if needed
        val resized = if (bitmap.width == INPUT_SIZE && bitmap.height == INPUT_SIZE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        }

        // ✅ Extract RGB pixels
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        // ✅ Normalize RGB values to [0, 1] and write to buffer
        for (px in pixels) {
            // Extract ARGB components (ignore alpha)
            val r = ((px shr 16) and 0xFF) * INV_255  // Red
            val g = ((px shr 8) and 0xFF) * INV_255   // Green
            val b = (px and 0xFF) * INV_255           // Blue

            byteBuffer.putFloat(r)
            byteBuffer.putFloat(g)
            byteBuffer.putFloat(b)
        }

        // ✅ Only recycle if we created a new scaled bitmap
        if (resized !== bitmap) resized.recycle()

        return byteBuffer
    }

    // ═════════════════════════════════════════════════════════════════════════
    // RESOURCE CLEANUP
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Close TFLite interpreter and GPU delegate.
     * ✅ CRITICAL: Call this in onDestroyView() or finally block.
     * 
     * Not closing can cause:
     * - Memory leaks
     * - GPU delegate not released
     * - Native resource exhaustion
     */
    override fun close() {
        try {
            interpreter.close()
            Log.d(TAG, "Interpreter closed")
        } catch (e: Exception) {
            Log.w(TAG, "Error closing interpreter: ${e.message}")
        }

        try {
            gpuDelegate?.close()
            Log.d(TAG, "GPU delegate closed")
        } catch (e: Exception) {
            Log.w(TAG, "Error closing GPU delegate: ${e.message}")
        }

        Log.d(TAG, "TFLiteClassifier closed")
    }

    // ═══════════���═════════════════════════════════════════════════════════════
    // FACTORY / COMPANION
    // ═════════════════════════════════════════════════════════════════════════

    companion object {
        // ── Constants ─────────────────────────────────────────────────────────
        private const val TAG = "TFLiteClassifier"
        private const val MODEL_FILE = "plant_disease_model.tflite"
        private const val LABELS_FILE = "labels.txt"
        private const val INPUT_SIZE = 224  // Model expects 224×224 images
        private const val CHANNELS = 3      // RGB
        private const val FLOAT_SIZE = 4    // Bytes per float
        private const val INV_255 = 1f / 255f  // Normalization constant
        private const val NUM_THREADS = 4   // CPU threads if GPU unavailable

        /**
         * Factory method to create TFLiteClassifier.
         * Returns null if model or labels cannot be loaded.
         * 
         * ✅ IDEMPOTENT: Safe to call multiple times (creates new instance each time).
         * 
         * PROCESS:
         * 1. Load model from assets (memory-mapped for efficiency)
         * 2. Load labels from assets
         * 3. Check if GPU is available and compatible
         * 4. Create Interpreter with GPU (if available) or CPU threads
         * 5. Return classifier instance
         * 
         * @param context Application context (for assets access)
         * @return TFLiteClassifier instance, or null if initialization fails
         */
        fun create(context: Context): TFLiteClassifier? {
            return try {
                Log.d(TAG, "Initializing TFLiteClassifier...")

                // ✅ Load model and labels
                val modelBuffer = loadModelFile(context)
                val labels = loadLabels(context)

                if (labels.isEmpty()) {
                    Log.e(TAG, "Labels file is empty or missing — aborting initialization")
                    return null
                }

                Log.d(TAG, "Loaded ${labels.size} labels")

                // ✅ Configure interpreter options
                val compatList = CompatibilityList()
                var gpuDelegate: GpuDelegate? = null

                val options = Interpreter.Options().apply {
                    if (compatList.isDelegateSupportedOnThisDevice) {
                        gpuDelegate = GpuDelegate(compatList.bestOptionsForThisDevice)
                        addDelegate(gpuDelegate)
                        Log.d(TAG, "GPU delegate initialized")
                    } else {
                        numThreads = NUM_THREADS
                        Log.d(TAG, "GPU unavailable — using $NUM_THREADS CPU threads")
                    }
                }

                // ✅ Create and return classifier
                TFLiteClassifier(Interpreter(modelBuffer, options), labels, gpuDelegate).also {
                    Log.d(TAG, "TFLiteClassifier created successfully")
                }
            } catch (e: IOException) {
                Log.e(TAG, "IO error loading model/labels: ${e.message}", e)
                null
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected initialization error: ${e.message}", e)
                null
            }
        }

        /**
         * Load TFLite model from assets using memory mapping.
         * Memory mapping is efficient and zero-copy.
         * 
         * @param context Application context
         * @return MappedByteBuffer pointing to model file
         * @throws IOException if file not found or cannot be read
         */
        @Throws(IOException::class)
        private fun loadModelFile(context: Context): MappedByteBuffer {
            val assetFileDescriptor = context.assets.openFd(MODEL_FILE)
            val fileInputStream = assetFileDescriptor.createInputStream()
            val fileChannel = fileInputStream.channel

            val startOffset = assetFileDescriptor.startOffset
            val declaredLength = assetFileDescriptor.declaredLength

            return fileChannel.map(
                FileChannel.MapMode.READ_ONLY,
                startOffset,
                declaredLength
            ).also {
                Log.d(TAG, "Model file memory-mapped: $MODEL_FILE")
            }
        }

        /**
         * Load labels from assets file.
         * File format: one label per line, blank lines filtered.
         * 
         * @param context Application context
         * @return List<String> of label names (empty if file not found)
         */
        private fun loadLabels(context: Context): List<String> {
            return try {
                context.assets.open(LABELS_FILE)
                    .bufferedReader()
                    .readLines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            } catch (e: IOException) {
                Log.e(TAG, "Cannot read $LABELS_FILE: ${e.message}", e)
                emptyList()
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// RESULT MODEL
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Single classification result from TFLite model.
 * 
 * @property label Disease name (e.g., "Early Blight")
 * @property confidence Score 0.0–1.0 (0 = no confidence, 1 = certain)
 * @property index Class index in model output (internal use)
 */
data class ClassificationResult(
    val label: String,
    val confidence: Float,
    val index: Int = -1
) {
    /**
     * Confidence as percentage string.
     * Example: "95.3%"
     */
    val confidencePercent: String
        get() = String.format("%.1f%%", confidence * 100)

    /**
     * Check if confidence exceeds threshold.
     * Useful for filtering low-confidence results.
     * 
     * @param threshold Minimum confidence (default 0.50 = 50%)
     * @return true if confidence >= threshold
     */
    fun isAboveThreshold(threshold: Float = 0.50f) = confidence >= threshold

    companion object {
        /**
         * Empty/unknown result as fallback.
         * Used when inference fails or no results available.
         */
        fun empty() = ClassificationResult(label = "Unknown", confidence = 0f)
    }
}