package com.krishimitra

import android.app.Application
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate

/**
 * KrishiMitra Application entry point.
 */
class KrishiMitraApplication : Application() {

    private val TAG = "KrishiMitraApp"

    override fun onCreate() {
        super.onCreate()
        
        // Force light mode globally to maintain design integrity across all screens
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        
        Log.d(TAG, "KrishiMitra Application starting...")
        Log.d(TAG, "KrishiMitra Application ready")
    }
}