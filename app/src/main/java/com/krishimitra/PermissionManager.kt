package com.krishimitra

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment

/**
 * Centralized Permission Management for Device Compatibility
 * Handles Android 10+ scoped storage and runtime permissions
 */
object PermissionManager {

    // ═══════════════════════════════════════════════════════════════════════════
    // CAMERA PERMISSIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun isCameraPermissionGranted(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getCameraPermissionsNeeded(): Array<String> {
        return arrayOf(Manifest.permission.CAMERA)
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // STORAGE PERMISSIONS (Android 10+)
    // ═══════════════════════════════════════════════════════════════════════════

    fun isStoragePermissionGranted(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                // Android 13+: Use READ_MEDIA_IMAGES
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) == PackageManager.PERMISSION_GRANTED
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                // Android 11-12: Scoped storage, usually no permission needed for app-specific directories
                true
            }
            else -> {
                // Android 10 and below: READ_EXTERNAL_STORAGE
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun getStoragePermissionsNeeded(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            }
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q -> {
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            }
            else -> emptyArray()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LOCATION PERMISSIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun isLocationPermissionGranted(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getLocationPermissionsNeeded(): Array<String> {
        return arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // COMBINED PERMISSIONS
    // ═══════════════════════════════════════════════════════════════════════════

    fun getAllRequiredPermissions(): Array<String> {
        val permissions = mutableListOf<String>()
        permissions.addAll(getCameraPermissionsNeeded())
        permissions.addAll(getStoragePermissionsNeeded())
        permissions.addAll(getLocationPermissionsNeeded())
        permissions.add(Manifest.permission.INTERNET)
        return permissions.toTypedArray()
    }

    fun getMissingPermissions(context: Context): Array<String> {
        return getAllRequiredPermissions().filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    fun shouldShowPermissionRationale(fragment: Fragment, permission: String): Boolean {
        return fragment.shouldShowRequestPermissionRationale(permission)
    }
}