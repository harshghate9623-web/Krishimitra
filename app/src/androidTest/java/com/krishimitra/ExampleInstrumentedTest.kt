package com.krishimitra

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.krishimitra.ml.TFLiteClassifier

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.krishimitra", appContext.packageName)
    }

    @Test
    fun testClassifierInference() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val classifier = TFLiteClassifier.create(appContext)
        assertNotNull("Classifier should be initialized successfully", classifier)

        // Create a dummy green bitmap of size 300x300 (to test cropping, resizing and preprocessing)
        val bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(34, 139, 34)) // Forest Green

        val results = classifier!!.classifyTop3(bitmap, topK = 3)
        assertNotNull("Classification results should not be null", results)
        assertTrue("Should return at least one prediction", results.isNotEmpty())
        
        println("Integration Test - Predictions count: ${results.size}")
        for ((idx, result) in results.withIndex()) {
            println("Prediction #${idx + 1}: ${result.label} (${result.confidencePercent})")
            assertNotNull(result.label)
            assertTrue(result.confidence in 0f..1f)
        }

        classifier.close()
        bitmap.recycle()
    }
}