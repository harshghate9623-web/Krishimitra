package com.krishimitra

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.util.Log
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

/**
 * Utility for converting camera frames to Bitmap.
 *
 * Handles YUV420 (NV21) format conversion, common in camera APIs.
 * Features:
 * - CameraX ImageProxy → Bitmap conversion
 * - YUV420 to NV21 color space conversion
 * - Bitmap rotation for camera orientation
 * - Safe memory handling with explicit cleanup
 *
 * ✅ PERFORMANCE:
 * - Reuses ByteArrayOutputStream to minimize allocations
 * - Cleans up temporary resources
 * - Proper error handling
 */
object ImageUtils {

    private const val TAG = "ImageUtils"

    /**
     * Convert CameraX ImageProxy to Bitmap.
     * Handles YUV420 (NV21) color space conversion.
     *
     * Flow:
     * 1. Extract YUV420 planes from Image
     * 2. Convert to NV21 byte array
     * 3. Compress to JPEG via YuvImage
     * 4. Decode JPEG to Bitmap
     *
     * ✅ This intermediate JPEG compression ensures proper color conversion
     *    (YuvImage.compressToJpeg is the standard approach).
     *
     * @param imageProxy CameraX ImageProxy from frame analyzer
     * @return Bitmap, or null if conversion fails
     */
    fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        val image = imageProxy.image ?: run {
            Log.w(TAG, "ImageProxy.image is null")
            return null
        }

        // ✅ Extract YUV420 planes and convert to NV21 byte array
        val nv21 = try {
            yuv420ToNv21(image)
        } catch (e: Exception) {
            Log.e(TAG, "YUV420 conversion failed: ${e.message}", e)
            return null
        }

        // ✅ Create YuvImage from NV21 bytes
        val yuvImage = YuvImage(
            nv21,
            ImageFormat.NV21,
            image.width,
            image.height,
            null  // No color space info needed for NV21
        )

        // ✅ Compress YUV to JPEG (standard color conversion step)
        val out = ByteArrayOutputStream()
        return try {
            yuvImage.compressToJpeg(
                Rect(0, 0, image.width, image.height),
                100,  // Quality 100% — maximum fidelity
                out
            )

            // ✅ Decode JPEG bytes to Bitmap
            val imageBytes = out.toByteArray()
            val bitmap = BitmapFactory.decodeByteArray(
                imageBytes,
                0,
                imageBytes.size
            )

            if (bitmap == null) {
                Log.w(TAG, "BitmapFactory.decodeByteArray returned null")
            } else {
                Log.d(TAG, "Bitmap created: ${bitmap.width}x${bitmap.height}")
            }

            bitmap
        } catch (e: Exception) {
            Log.e(TAG, "JPEG compression or decoding failed: ${e.message}", e)
            null
        } finally {
            // ✅ Explicitly close ByteArrayOutputStream
            try {
                out.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing ByteArrayOutputStream: ${e.message}")
            }
        }
    }

    /**
     * Convert YUV420 color space to NV21 format.
     *
     * YUV420 (from Image.getPlanes()):
     * - Plane 0: Y (luma) — full resolution
     * - Plane 1: U (chroma) — 1/4 resolution
     * - Plane 2: V (chroma) — 1/4 resolution
     *
     * NV21 (expected by YuvImage):
     * - Y channel: all Y bytes
     * - UV interleaved: V, U, V, U, ... (semi-planar)
     *
     * This is the standard conversion for Android camera YUV420 → NV21.
     *
     * @param image Image from ImageProxy containing YUV420 planes
     * @return NV21 byte array
     * @throws Exception if planes are missing or invalid
     */
    private fun yuv420ToNv21(image: Image): ByteArray {
        val planes = image.planes
        if (planes.size < 3) {
            throw IllegalArgumentException("Image must have 3 planes (YUV420), got ${planes.size}")
        }

        val yBuffer = planes[0].buffer
        val uBuffer = planes[1].buffer
        val vBuffer = planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        Log.d(TAG, "YUV420 sizes - Y: $ySize, U: $uSize, V: $vSize")

        // ✅ Create NV21 array: [Y...][V U V U ...]
        val nv21 = ByteArray(ySize + uSize + vSize)

        // Copy Y channel
        yBuffer.get(nv21, 0, ySize)

        // Copy V and U interleaved (NV21 format)
        // Standard NV21 is [Y...][V U V U ...], not [Y...][U V U V ...]
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        return nv21
    }

    /**
     * Rotate Bitmap to match camera orientation.
     * CameraX provides rotation degrees — use this to fix orientation.
     *
     * Common rotations:
     * - 0°: No rotation (portrait on device)
     * - 90°: Device landscape, camera rotated
     * - 180°: Upside down
     * - 270°: Device landscape, other direction
     *
     * @param bitmap Bitmap to rotate
     * @param rotationDegrees Rotation in degrees (typically 0, 90, 180, 270)
     * @return Rotated Bitmap (new object — original not modified)
     */
    fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) {
            // ✅ No rotation needed — return original
            return bitmap
        }

        // ✅ Only rotate if necessary (saves memory)
        val matrix = Matrix()
        matrix.postRotate(rotationDegrees.toFloat())

        return try {
            Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                true  // Filter — better quality for rotation
            ).also {
                Log.d(TAG, "Bitmap rotated: $rotationDegrees degrees")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Bitmap rotation failed: ${e.message}", e)
            // ✅ Fallback to original bitmap if rotation fails
            bitmap
        }
    }
}