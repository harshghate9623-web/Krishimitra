package com.krishimitra.data.remote.weather

import android.util.Log
import com.krishimitra.BuildConfig
import com.google.gson.GsonBuilder
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.TlsVersion
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Singleton Retrofit instance for OpenWeatherMap API.
 *
 * Features:
 * - Modern TLS 1.2+ support with fallback
 * - Logging disabled in release builds (API key in URL)
 * - 30-second timeouts for all operations
 * - Lenient JSON parsing for API resilience
 * - Lazy initialization of API service
 *
 * Usage:
 *   val response = RetrofitInstance.api.getWeather(lat, lon, BuildConfig.WEATHER_API_KEY)
 */
object RetrofitInstance {

    private const val BASE_URL = "https://api.openweathermap.org/"
    private const val TIMEOUT_SECONDS = 30L
    private const val TAG = "RetrofitInstance"

    /**
     * Log BODY in debug only.
     * CRITICAL: NEVER log in release — URL contains the API key as query parameter.
     */
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BODY
        } else {
            HttpLoggingInterceptor.Level.NONE
        }
    }

    /**
     * Balanced TLS configuration.
     * Supports TLS 1.2 and 1.3 while maintaining compatibility across Android versions.
     */
    private val connectionSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
        .tlsVersions(TlsVersion.TLS_1_2, TlsVersion.TLS_1_3)
        .build()

    /**
     * Standard TLS configuration for general compatibility.
     */
    private val compatibleSpec = ConnectionSpec.COMPATIBLE_TLS

    /**
     * OkHttp client with security and timeout configuration.
     * 30-second timeout on all operations (connection, read, write).
     */
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectionSpecs(listOf(connectionSpec, compatibleSpec))
        .addInterceptor(loggingInterceptor)
        .build()

    /**
     * Lenient JSON parsing to survive minor API response variations.
     * serializeNulls ensures null values are preserved.
     */
    private val gson = GsonBuilder()
        .setLenient()
        .serializeNulls()
        .create()

    /**
     * Lazily-initialized Retrofit API service.
     * Lazy initialization defers OkHttp client creation until first use.
     *
     * Base URL: https://api.openweathermap.org/
     * Converter: Gson with lenient parsing
     *
     * @return WeatherApiService for making weather API calls
     */
    val api: WeatherApiService by lazy {
        Log.d(TAG, "Initializing Retrofit for OpenWeatherMap")
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(WeatherApiService::class.java)
    }
}