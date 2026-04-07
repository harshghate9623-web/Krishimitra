package com.krishimitra.data.local

/**
 * Enum for plant disease detection source/mode.
 *
 * VALUES:
 * - AR: Real-time detection via camera (ARLiveFragment)
 * - UPLOAD: Image picker detection (AnalyzeFragment)
 * - UNKNOWN: Fallback for migrations or unknown sources
 *
 * ✅ TYPE-SAFE:
 * Prevents invalid mode strings (e.g., typos) at compile time.
 * Stored as String in Room via TypeConverter.
 */
enum class DetectionMode {
    /**
     * Real-time detection from camera feed.
     * Device: ARLiveFragment streams frames to TFLite classifier.
     * No image saved (too much data for every frame).
     */
    AR,

    /**
     * Batch detection from picked/captured image.
     * Device: AnalyzeFragment → gallery/camera → upload to classifier.
     * Image saved for history display and user reference.
     */
    UPLOAD,

    /**
     * Unknown or uninitialized mode.
     * Used as fallback in TypeConverter if mode string doesn't parse.
     */
    UNKNOWN
}