package com.krishimitra.data.remote.weather

import androidx.annotation.Keep
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Retrofit service for OpenWeatherMap API.
 */
@Keep
interface WeatherApiService {

    @GET("data/2.5/weather")
    suspend fun getWeather(
        @Query("lat")   lat:    Double,
        @Query("lon")   lon:    Double,
        @Query("appid") apiKey: String,
        @Query("units") units:  String = "metric",
        @Query("lang")  lang:   String = "en"
    ): Response<WeatherResponse>

    @GET("data/2.5/forecast")
    suspend fun getForecast(
        @Query("lat")   lat:    Double,
        @Query("lon")   lon:    Double,
        @Query("appid") apiKey: String,
        @Query("units") units:  String = "metric",
        @Query("lang")  lang:   String = "en"
    ): Response<ForecastResponse>
}