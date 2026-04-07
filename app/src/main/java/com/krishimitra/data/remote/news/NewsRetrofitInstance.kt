package com.krishimitra.data.remote.news

import android.content.Context
import android.util.Log
import com.google.gson.GsonBuilder
import com.krishimitra.BuildConfig
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Singleton Retrofit instance for NewsAPI.org.
 */
class NewsRetrofitInstance private constructor(context: Context) {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
        else HttpLoggingInterceptor.Level.NONE
    }

    private val apiKeyInterceptor = Interceptor { chain ->
        val key = BuildConfig.NEWS_API_KEY.trim()
        val url = chain.request().url.newBuilder()
            .addQueryParameter("apiKey", key)
            .build()
        val request = chain.request().newBuilder().url(url).build()
        chain.proceed(request)
    }

    private val userAgentInterceptor = Interceptor { chain ->
        val request = chain.request().newBuilder()
            .addHeader("User-Agent", "KrishiMitra/1.0 (Android; News)")
            .build()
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
                    lastResponse?.close()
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
        throw lastException ?: IOException("News API request failed after 3 attempts.")
    }

    private val okHttpClient = OkHttpClient.Builder()
        .cache(Cache(context.cacheDir, 5L * 1024L * 1024L))
        .addInterceptor(retryInterceptor)
        .addInterceptor(userAgentInterceptor)
        .addInterceptor(apiKeyInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val api: NewsApiService = Retrofit.Builder()
        .baseUrl("https://newsapi.org/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(GsonBuilder().setLenient().serializeNulls().create()))
        .build()
        .create(NewsApiService::class.java)

    companion object {
        @Volatile
        private var INSTANCE: NewsRetrofitInstance? = null
        fun getInstance(context: Context): NewsRetrofitInstance {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: NewsRetrofitInstance(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}