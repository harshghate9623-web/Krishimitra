package com.krishimitra.data.remote.weather

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

@Keep
data class ForecastResponse(
    @SerializedName("list") val list: List<ForecastItem> = emptyList(),
    @SerializedName("city") val city: CityData = CityData()
)

@Keep
data class ForecastItem(
    @SerializedName("dt")         val dt:      Long = 0L,
    @SerializedName("main")       val main:    MainData,
    @SerializedName("weather")    val weather: List<WeatherCondition> = emptyList(),
    @SerializedName("wind")       val wind:    WindData,
    @SerializedName("pop")        val pop:     Double = 0.0, // Probability of precipitation
    @SerializedName("rain")       val rain:    RainData? = null,
    @SerializedName("dt_txt")     val dtTxt:   String = ""
)

@Keep
data class RainData(
    @SerializedName("3h") val threeHour: Double = 0.0
)

@Keep
data class CityData(
    @SerializedName("name")    val name:    String = "",
    @SerializedName("country") val country: String = ""
)
