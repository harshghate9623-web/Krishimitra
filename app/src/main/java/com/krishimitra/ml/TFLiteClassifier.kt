
package com.krishimitra.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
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
    private val gpuDelegate: GpuDelegate?,
    private val isInputQuantized: Boolean,
    private val isOutputQuantized: Boolean,
    private val inputQuantParams: Pair<Float, Int>?,   // scale, zeroPoint
    private val outputQuantParams: Pair<Float, Int>?   // scale, zeroPoint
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

    /**
     * Classify a bitmap and return top K predictions, filtered to only include
     * diseases belonging to the specified crop.
     *
     * This is used by the AR scanner when the user has pre-selected a crop,
     * eliminating cross-crop misclassifications (e.g., a Tomato leaf being
     * detected as "Chili - Yellowish").
     *
     * ✅ RE-NORMALIZATION:
     * The raw softmax output distributes probability across ALL 136 classes.
     * When we filter to just one crop (e.g., 10 Tomato classes), their raw
     * confidences are tiny fractions of the full distribution. We re-normalize
     * so confidences are relative within the crop's disease subset.
     * Example: raw 12% Tomato class → normalized 48% (if Tomato total = 25%).
     *
     * @param bitmap Input image
     * @param cropName Crop to filter for (e.g., "Tomato", "Rice")
     * @param topK Maximum results to return (default 3)
     * @param minConfidence Minimum confidence threshold after re-normalization (default 0.01)
     * @return List<ClassificationResult> filtered to cropName, re-normalized, sorted by confidence
     */
    fun classifyTop3ForCrop(
        bitmap: Bitmap,
        cropName: String,
        topK: Int = 3,
        minConfidence: Float = 0.01f
    ): List<ClassificationResult> {
        // Run full classification on all classes
        val allResults = classifyTop(bitmap, topK = labels.size, minConfidence = 0f)

        // Filter to only keep labels that start with the selected crop prefix
        // Labels are in "Crop - Disease" format (e.g., "Tomato - Ageti Jhulsa")
        val cropPrefix = "$cropName - "
        val cropResults = allResults
            .filter { it.label.startsWith(cropPrefix, ignoreCase = true) ||
                      it.label.equals(cropName, ignoreCase = true) }

        Log.d(TAG, "classifyTop3ForCrop: cropName=$cropName, cropPrefix='$cropPrefix', allResults.size=${allResults.size}, cropResults.size=${cropResults.size}")

        if (cropResults.isEmpty()) {
            Log.w(TAG, "classifyTop3ForCrop: No crop results found for $cropName")
            return emptyList()
        }

        // Re-normalize confidences within the crop's disease subset.
        // Raw softmax spreads probability across 136 classes; after filtering
        // to ~10 crop classes their raw values are too low to trigger UI thresholds.
        // Re-normalizing makes them relative within the crop (sum to ~1.0).
        val totalConf = cropResults.sumOf { it.confidence.toDouble() }.toFloat()
        Log.d(TAG, "classifyTop3ForCrop: totalConf of crop results = $totalConf")

        val normalized = if (totalConf > 0f) {
            cropResults.map { it.copy(confidence = it.confidence / totalConf) }
        } else {
            cropResults
        }

        val filtered = normalized
            .filter { it.confidence >= minConfidence }
            .sortedByDescending { it.confidence }
            .take(topK)

        Log.d(TAG, "classifyTop3ForCrop: final filtered results size = ${filtered.size}")
        for ((idx, res) in filtered.withIndex()) {
            Log.d(TAG, "  [$idx] label='${res.label}', confidence=${res.confidence}")
        }

        return filtered
    }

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
    /**
     * Runs a single TFLite inference and returns raw class probabilities/confidences.
     */
    private fun runSingleInference(bitmap: Bitmap): FloatArray? {
        val inputBuffer = convertBitmapToByteBuffer(bitmap)
        return try {
            val confidences: FloatArray

            if (isOutputQuantized) {
                // ✅ INT8 output: allocate byte array, then dequantize
                val output = Array(1) { ByteArray(labels.size) }
                interpreter.run(inputBuffer, output)
                val scale = outputQuantParams?.first ?: 1f
                val zeroPoint = outputQuantParams?.second ?: 0
                confidences = FloatArray(labels.size) { i ->
                    maxOf(0f, ((output[0][i].toInt() and 0xFF) - zeroPoint) * scale)
                }
            } else {
                // ✅ FLOAT32 output
                val output = Array(1) { FloatArray(labels.size) }
                interpreter.run(inputBuffer, output)
                confidences = FloatArray(labels.size) { i ->
                    maxOf(0f, output[0][i])
                }
            }
            confidences
        } catch (e: Exception) {
            Log.e(TAG, "Single inference failed: ${e.message}", e)
            null
        }
    }

    /**
     * Flips a bitmap horizontally. Helper for Test-Time Augmentation (TTA).
     */
    private fun flipBitmapHorizontal(src: Bitmap): Bitmap {
        val matrix = Matrix().apply { postScale(-1f, 1f) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun classifyTop(
        bitmap: Bitmap,
        topK: Int,
        minConfidence: Float = 0f
    ): List<ClassificationResult> {
        return try {
            // ✅ Test-Time Augmentation (TTA): original + horizontal flip
            val conf1 = runSingleInference(bitmap) ?: return emptyList()

            // Run on horizontally flipped copy
            val flipped = flipBitmapHorizontal(bitmap)
            val conf2 = runSingleInference(flipped)
            flipped.recycle()

            val confidences = if (conf2 != null) {
                FloatArray(labels.size) { i -> (conf1[i] + conf2[i]) / 2f }
            } else {
                conf1
            }

            // ✅ Parse output, apply bias correction, and sort by confidence
            confidences
                .mapIndexed { index, confidence ->
                    val label = labels.getOrElse(index) { "Unknown" }
                    // Apply bias correction to Chili/Chilli classes to suppress false-positive bias
                    val adjustedConfidence = if (label.contains("Chili", ignoreCase = true) || label.contains("Chilli", ignoreCase = true)) {
                        confidence * CHILI_BIAS_FACTOR
                    } else {
                        confidence
                    }
                    ClassificationResult(
                        label = label,
                        confidence = maxOf(0f, adjustedConfidence),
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
        // ✅ Allocate ByteBuffer for model input (size depends on quantization)
        val bytesPerPixelChannel = if (isInputQuantized) 1 else FLOAT_SIZE
        val byteBuffer = ByteBuffer
            .allocateDirect(bytesPerPixelChannel * INPUT_SIZE * INPUT_SIZE * CHANNELS)
            .apply { order(ByteOrder.nativeOrder()) }

        // ✅ Resize and crop bitmap to square model input size if needed
        val resized = if (bitmap.width == INPUT_SIZE && bitmap.height == INPUT_SIZE) {
            bitmap
        } else {
            centerCropAndResize(bitmap, INPUT_SIZE)
        }

        // ✅ Enhance image contrast and sharpness to handle low-quality/blurry inputs
        val enhanced = enhanceBitmap(resized)
        if (resized !== bitmap && resized !== enhanced) resized.recycle()

        // ✅ Ensure ARGB_8888 config for correct pixel extraction
        // Gallery/camera images may arrive in RGBA_F16, RGB_565, or HARDWARE configs
        val safeBitmap = if (enhanced.config != Bitmap.Config.ARGB_8888) {
            enhanced.copy(Bitmap.Config.ARGB_8888, false).also {
                if (enhanced !== bitmap) enhanced.recycle()
            }
        } else {
            enhanced
        }

        // ✅ Extract RGB pixels
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        safeBitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        if (isInputQuantized) {
            // ✅ INT8 input: write raw 0-255 byte values (no normalization)
            val scale = inputQuantParams?.first ?: (1f / 255f)
            val zeroPoint = inputQuantParams?.second ?: 0
            for (px in pixels) {
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                // Quantize: q = round(value / scale) + zeroPoint
                byteBuffer.put(r.toByte())
                byteBuffer.put(g.toByte())
                byteBuffer.put(b.toByte())
            }
        } else {
            // ✅ FLOAT32 input: raw [0, 255] float values (no normalization)
            for (px in pixels) {
                val r = ((px shr 16) and 0xFF).toFloat()
                val g = ((px shr 8) and 0xFF).toFloat()
                val b = (px and 0xFF).toFloat()
                byteBuffer.putFloat(r)
                byteBuffer.putFloat(g)
                byteBuffer.putFloat(b)
            }
        }

        // ✅ Recycle intermediate bitmaps (never recycle the original)
        if (safeBitmap !== enhanced && safeBitmap !== bitmap) safeBitmap.recycle()
        if (enhanced !== resized && enhanced !== bitmap) enhanced.recycle()
        if (resized !== bitmap) resized.recycle()

        return byteBuffer
    }

    /**
     * Enhances the input bitmap to handle low-quality, blurry, dark, or low-contrast images.
     * 
     * FEATURES:
     * - YUV conversion: preserves original leaf colors by only modifying the Y (luminance) channel.
     * - Adaptive preprocessing: bypasses contrast/brightness enhancement if the image is already well-lit
     *   and high-contrast, matching the training dataset as closely as possible.
     * - Mild Laplacian Sharpening: softens edge halos and prevents amplification of high-frequency noise.
     */
    private fun enhanceBitmap(src: Bitmap): Bitmap {
        val width = src.width
        val height = src.height
        val pixels = IntArray(width * height)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val ys = FloatArray(pixels.size)
        val us = FloatArray(pixels.size)
        val vs = FloatArray(pixels.size)
        
        var sumY = 0.0
        var sumYSq = 0.0

        // 1. RGB to YUV BT.601 conversion & stats calculation
        for (i in pixels.indices) {
            val color = pixels[i]
            val r = ((color shr 16) and 0xFF).toFloat()
            val g = ((color shr 8) and 0xFF).toFloat()
            val b = (color and 0xFF).toFloat()

            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val u = -0.169f * r - 0.331f * g + 0.500f * b + 128f
            val v = 0.500f * r - 0.419f * g - 0.081f * b + 128f

            ys[i] = y
            us[i] = u
            vs[i] = v

            sumY += y
            sumYSq += y * y
        }

        val n = pixels.size.toDouble()
        val meanY = sumY / n
        val varianceY = (sumYSq / n) - (meanY * meanY)
        val stdDevY = Math.sqrt(Math.max(0.0, varianceY))

        // 2. Adaptive contrast stretching (only if low contrast or poorly lit)
        // Standard high-quality images have standard deviation >= 30 and mean in [75, 180]
        if (stdDevY < 30.0 || meanY < 75.0 || meanY > 180.0) {
            val minY = ys.minOrNull() ?: 0f
            val maxY = ys.maxOrNull() ?: 255f
            val rangeY = maxY - minY

            if (rangeY > 5f) {
                for (i in ys.indices) {
                    // Soft stretch: Blend 60% stretched with 40% original
                    val stretchedY = ((ys[i] - minY) * 255f / rangeY).coerceIn(0f, 255f)
                    ys[i] = 0.6f * stretchedY + 0.4f * ys[i]
                }
            }
        }

        // 3. YUV to RGB back conversion
        for (i in pixels.indices) {
            val y = ys[i]
            val u = us[i]
            val v = vs[i]

            val r = (y + 1.402f * (v - 128f)).coerceIn(0f, 255f).toInt()
            val g = (y - 0.344f * (u - 128f) - 0.714f * (v - 128f)).coerceIn(0f, 255f).toInt()
            val b = (y + 1.772f * (u - 128f)).coerceIn(0f, 255f).toInt()

            val alpha = pixels[i] and -0x1000000
            pixels[i] = alpha or (r shl 16) or (g shl 8) or b
        }

        // 4. Soft Sharpening Filter (Milder Laplacian convolution)
        val sharpenedPixels = IntArray(width * height)
        System.arraycopy(pixels, 0, sharpenedPixels, 0, pixels.size)

        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                var sumR = 0f
                var sumG = 0f
                var sumB = 0f

                // Center
                val pCenter = pixels[y * width + x]
                sumR += ((pCenter shr 16) and 0xFF) * 1.8f
                sumG += ((pCenter shr 8) and 0xFF) * 1.8f
                sumB += (pCenter and 0xFF) * 1.8f

                // Direct neighbors
                val pTop = pixels[(y - 1) * width + x]
                val pBottom = pixels[(y + 1) * width + x]
                val pLeft = pixels[y * width + (x - 1)]
                val pRight = pixels[y * width + (x + 1)]

                val neighborsR = (((pTop shr 16) and 0xFF) + ((pBottom shr 16) and 0xFF) +
                                  ((pLeft shr 16) and 0xFF) + ((pRight shr 16) and 0xFF))
                val neighborsG = (((pTop shr 8) and 0xFF) + ((pBottom shr 8) and 0xFF) +
                                  ((pLeft shr 8) and 0xFF) + ((pRight shr 8) and 0xFF))
                val neighborsB = ((pTop and 0xFF) + (pBottom and 0xFF) +
                                  (pLeft and 0xFF) + (pRight and 0xFF))

                sumR -= neighborsR * 0.2f
                sumG -= neighborsG * 0.2f
                sumB -= neighborsB * 0.2f

                val newR = sumR.coerceIn(0f, 255f).toInt()
                val newG = sumG.coerceIn(0f, 255f).toInt()
                val newB = sumB.coerceIn(0f, 255f).toInt()

                val alpha = pCenter and -0x1000000
                sharpenedPixels[y * width + x] = alpha or (newR shl 16) or (newG shl 8) or newB
            }
        }

        val enhancedBitmap = Bitmap.createBitmap(width, height, src.config ?: Bitmap.Config.ARGB_8888)
        enhancedBitmap.setPixels(sharpenedPixels, 0, width, 0, 0, width, height)
        return enhancedBitmap
    }

    /**
     * Resizes a bitmap by cropping it to a square from the center to preserve aspect ratio.
     * This avoids squashing/stretching the image and yields much higher accuracy.
     */
    private fun centerCropAndResize(bitmap: Bitmap, targetSize: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val minEdge = minOf(width, height)
        val x = (width - minEdge) / 2
        val y = (height - minEdge) / 2
        
        val cropped = Bitmap.createBitmap(bitmap, x, y, minEdge, minEdge)
        
        return if (minEdge == targetSize) {
            cropped
        } else {
            val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
            if (cropped !== bitmap && cropped !== scaled) {
                cropped.recycle()
            }
            scaled
        }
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
        private const val MODEL_FILE = "plant_disease_int8.tflite"
        // Calibration factor to suppress false-positive bias for Chilli classes
        private const val CHILI_BIAS_FACTOR = 0.5f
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

                // ✅ Configure interpreter options (GPU delegate with CPU fallback)
                val compatList = CompatibilityList()
                var gpuDelegate: GpuDelegate? = null
                val options = Interpreter.Options().apply {
                    if (compatList.isDelegateSupportedOnThisDevice) {
                        val delegateOptions = compatList.bestOptionsForThisDevice
                        gpuDelegate = GpuDelegate(delegateOptions)
                        addDelegate(gpuDelegate)
                        Log.d(TAG, "GPU delegate enabled successfully")
                    } else {
                        numThreads = NUM_THREADS
                        Log.d(TAG, "GPU not supported. Using $NUM_THREADS CPU threads")
                    }
                }

                val interp = Interpreter(modelBuffer, options)

                // ✅ Auto-detect input/output tensor types
                val inputDetails = interp.getInputTensor(0)
                val outputDetails = interp.getOutputTensor(0)

                val isInputQuantized = inputDetails.dataType() == org.tensorflow.lite.DataType.UINT8
                val isOutputQuantized = outputDetails.dataType() == org.tensorflow.lite.DataType.UINT8

                val inputQuantParams = if (isInputQuantized) {
                    val params = inputDetails.quantizationParams()
                    Pair(params.scale, params.zeroPoint)
                } else null

                val outputQuantParams = if (isOutputQuantized) {
                    val params = outputDetails.quantizationParams()
                    Pair(params.scale, params.zeroPoint)
                } else null

                val inputShape = inputDetails.shape()
                Log.d(TAG, "Model input shape: ${inputShape.toList()}, type: ${inputDetails.dataType()}")
                Log.d(TAG, "Model output type: ${outputDetails.dataType()}, shape: ${outputDetails.shape().toList()}")
                Log.d(TAG, "Input quantized: $isInputQuantized, Output quantized: $isOutputQuantized")

                // ✅ Create and return classifier
                TFLiteClassifier(interp, labels, gpuDelegate, isInputQuantized, isOutputQuantized, inputQuantParams, outputQuantParams).also {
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
                    .map { line ->
                        // Strip leading index prefix like "0 Anthracnose" → "Anthracnose"
                        val spaceIdx = line.indexOf(' ')
                        if (spaceIdx > 0 && line.substring(0, spaceIdx).all { c -> c.isDigit() }) {
                            line.substring(spaceIdx + 1).trim()
                        } else {
                            line
                        }
                    }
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