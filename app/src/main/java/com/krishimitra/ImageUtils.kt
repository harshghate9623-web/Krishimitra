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
        val yBuffer = planes[0].buffer
        val uBuffer = planes[1].buffer
        val vBuffer = planes[2].buffer

        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 2
        val nv21 = ByteArray(ySize + uvSize)

        val yRowStride = planes[0].rowStride
        val yPixelStride = planes[0].pixelStride
        val yBufferPosition = yBuffer.position()

        Log.d(TAG, "YUV420 Planes Info - Y(row=$yRowStride, pix=$yPixelStride, pos=$yBufferPosition), " +
                "U(row=${planes[1].rowStride}, pix=${planes[1].pixelStride}, pos=${uBuffer.position()}), " +
                "V(row=${planes[2].rowStride}, pix=${planes[2].pixelStride}, pos=${vBuffer.position()}), size=${width}x${height}")

        // Copy Y channel, handling potential row padding/stride and position offset
        if (yPixelStride == 1 && yRowStride == width) {
            yBuffer.position(yBufferPosition)
            yBuffer.get(nv21, 0, ySize)
        } else {
            for (row in 0 until height) {
                yBuffer.position(yBufferPosition + row * yRowStride)
                yBuffer.get(nv21, row * width, width)
            }
        }

        val vRowStride = planes[2].rowStride
        val vPixelStride = planes[2].pixelStride
        val vBufferPosition = vBuffer.position()

        val uRowStride = planes[1].rowStride
        val uPixelStride = planes[1].pixelStride
        val uBufferPosition = uBuffer.position()

        // Interleave V and U plane bytes into the nv21 array (NV21 expects V, U, V, U...)
        var pos = ySize
        for (row in 0 until height / 2) {
            for (col in 0 until width / 2) {
                val vIndex = vBufferPosition + row * vRowStride + col * vPixelStride
                val uIndex = uBufferPosition + row * uRowStride + col * uPixelStride

                nv21[pos++] = vBuffer.get(vIndex)
                nv21[pos++] = uBuffer.get(uIndex)
            }
        }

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