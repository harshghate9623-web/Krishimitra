package com.krishimitra.data.remote.market

import android.content.Context
import android.util.Log
import com.krishimitra.BuildConfig
import com.google.gson.GsonBuilder
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Singleton Retrofit instance for data.gov.in Mandi API.
 */
class MarketRetrofitInstance private constructor(context: Context) {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
        else HttpLoggingInterceptor.Level.NONE
    }

    private val apiKeyInterceptor = Interceptor { chain ->
        val key = BuildConfig.DATA_GOV_API_KEY.trim()
        val url = chain.request().url.newBuilder()
            .addQueryParameter("api-key", key)
            .addQueryParameter("format", "json")
            .build()
        val request = chain.request().newBuilder().url(url).build()
        chain.proceed(request)
    }

    private val retryInterceptor = Interceptor { chain ->
        var lastException: IOException? = null
        var lastResponse: okhttp3.Response? = null

        repeat(3) { attempt ->
            try {
                val response = chain.proceed(chain.request())
                if (response.isSuccessful || (response.code in 400..499)) {
                    lastResponse?.close()
                    return@Interceptor response
                }
                if (response.code in 500..599) {
                    lastResponse?.close()
                    lastResponse = null
                    if (attempt < 2) {
                        Thread.sleep(1000L * (attempt + 1))
                    }
                } else {
                    return@Interceptor response
                }
            } catch (e: IOException) {
                lastException = e
                if (attempt < 2) {
                    try {
                        Thread.sleep(1000L * (attempt + 1))
                    } catch (sleepException: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("Retry interrupted", sleepException)
                    }
                }
            }
        }
        lastResponse?.close()
        throw lastException ?: IOException("Market API request failed after 3 attempts.")
    }

    private val okHttpClient = OkHttpClient.Builder()
        .cache(Cache(context.cacheDir, 10L * 1024L * 1024L))
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(retryInterceptor)
        .addInterceptor(apiKeyInterceptor)
        .addInterceptor(loggingInterceptor)
        .build()

    val api: MarketApiService = Retrofit.Builder()
        .baseUrl("https://api.data.gov.in/resource/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(GsonBuilder().setLenient().serializeNulls().create()))
        .build()
        .create(MarketApiService::class.java)

    companion object {
        @Volatile
        private var INSTANCE: MarketRetrofitInstance? = null
        fun getInstance(context: Context): MarketRetrofitInstance {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MarketRetrofitInstance(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}