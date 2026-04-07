package com.krishimitra

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

/**
 * HTTP Client Configuration for Device Compatibility
 * Optimizes connection handling, timeouts, and resource management
 */
object HttpClientConfig {

    fun createOptimizedClient(debugMode: Boolean = BuildConfig.DEBUG): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (debugMode) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            // Connection timeouts
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // Connection pooling for better resource management
            .connectionPool(ConnectionPool(
                maxIdleConnections = 5,
                keepAliveDuration = 5,
                timeUnit = TimeUnit.MINUTES
            ))
            // Retry on connection failure (safe)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun createClientForWeatherAPI(debugMode: Boolean = BuildConfig.DEBUG): OkHttpClient {
        return createOptimizedClient(debugMode)
    }

    fun createClientForGeminiAPI(debugMode: Boolean = BuildConfig.DEBUG): OkHttpClient {
        return createOptimizedClient(debugMode)
    }

    fun createClientForMarketAPI(debugMode: Boolean = BuildConfig.DEBUG): OkHttpClient {
        return createOptimizedClient(debugMode)
    }

    fun createClientForNewsAPI(debugMode: Boolean = BuildConfig.DEBUG): OkHttpClient {
        return createOptimizedClient(debugMode)
    }
}