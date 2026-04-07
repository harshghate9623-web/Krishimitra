package com.krishimitra

import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * Camera State Manager
 * Safely manages camera lifecycle and prevents crashes on physical devices
 */
class CameraStateManager {

    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null
    private val TAG = "CameraStateManager"

    fun initialize(provider: ProcessCameraProvider?, executor: ExecutorService?) {
        this.cameraProvider = provider
        this.cameraExecutor = executor
    }

    fun setCamera(cam: Camera?) {
        this.camera = cam
    }

    fun getCamera(): Camera? = camera

    fun enableTorch(enable: Boolean): Boolean {
        return try {
            val control = camera?.cameraControl
            if (control != null) {
                control.enableTorch(enable)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to control torch: ${e.message}")
            false
        }
    }

    fun hasTorch(): Boolean {
        return camera?.cameraInfo?.hasFlashUnit() ?: false
    }

    fun release() {
        try {
            camera = null
            cameraProvider?.unbindAll()
            cameraProvider = null

            cameraExecutor?.let { executor ->
                executor.shutdown()
                if (!executor.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                    executor.shutdownNow()
                }
            }
            cameraExecutor = null
        } catch (e: Exception) {
            Log.e(TAG, "Error during camera release: ${e.message}")
        }
    }

    fun isInitialized(): Boolean {
        return camera != null && cameraProvider != null
    }
}