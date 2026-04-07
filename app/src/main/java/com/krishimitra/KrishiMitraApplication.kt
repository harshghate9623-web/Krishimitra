package com.krishimitra

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * KrishiMitra Application entry point.
 * Initializes Firebase, App Check, and other global configuration.
 */
class KrishiMitraApplication : Application() {

    private val TAG = "KrishiMitraApp"

    override fun onCreate() {
        super.onCreate()

        Log.d(TAG, "KrishiMitra Application starting...")

        try {
            // ✅ Explicitly initialize Firebase
            FirebaseApp.initializeApp(this)
            Log.d(TAG, "Firebase initialized")

            // ✅ Initialize Firebase App Check
            // This helps prevent unauthorized access and resolves some GMS broker issues
            val firebaseAppCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                firebaseAppCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "App Check initialized in DEBUG mode")
            } else {
                firebaseAppCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "App Check initialized in RELEASE mode")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Firebase/AppCheck initialization failed: ${e.message}")
        }

        Log.d(TAG, "KrishiMitra Application ready")
    }
}