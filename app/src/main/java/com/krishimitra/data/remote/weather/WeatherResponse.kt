package com.krishimitra.data.remote.weather

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

/**
 * Root response from OpenWeatherMap Current Weather API.
 * Contains weather conditions, temperature, wind, location info, and timestamps.
 *
 * All fields have safe defaults to prevent NullPointerException.
 *
 * @property main Temperature, humidity, pressure data
 * @property wind Wind speed and direction
 * @property weather List of weather conditions (usually 1 item)
 * @property name City/location name
 * @property sys Country code, sunrise/sunset times
 * @property visibility Visibility distance in meters
 * @property dt Unix timestamp (seconds since epoch)
 */
@Keep
data class WeatherResponse(
    @SerializedName("main")       val main:       MainData                      = MainData(),
    @SerializedName("wind")       val wind:       WindData                      = WindData(),
    @SerializedName("weather")    val weather:    List<WeatherCondition>        = emptyList(),
    @SerializedName("name")       val name:       String                        = "",
    @SerializedName("sys")        val sys:        SysData                       = SysData(),
    @SerializedName("visibility") val visibility: Int                           = 0,
    @SerializedName("dt")         val dt:         Long                          = 0L
) {
    /**
     * Get the primary weather condition (usually the first item in weather list).
     * @return First WeatherCondition or null if list is empty
     */
    val primaryCondition: WeatherCondition? get() = weather.firstOrNull()

    /**
     * Check if location name is available and non-blank.
     * @return true if name is present and not empty
     */
    val hasLocationName: Boolean get() = name.isNotBlank()

    /**
     * Format location display string with pin emoji.
     * @return "CityName 📍" or "Current Location" if name is blank
     */
    val displayLocation: String get() = if (hasLocationName) "$name 📍" else "Current Location"
}

/**
 * Temperature, humidity, and pressure data from weather API.
 * All fields have defaults of 0 to prevent NPE.
 *
 * @property temp Current temperature in selected unit (metric: Celsius)
 * @property humidity Relative humidity (0-100)
 * @property feelsLike Feels-like temperature (wind chill + humidity)
 * @property tempMin Minimum temperature in 24-hour period
 * @property tempMax Maximum temperature in 24-hour period
 * @property pressure Atmospheric pressure (hPa)
 */
@Keep
data class MainData(
    @SerializedName("temp")       val temp:      Double = 0.0,
    @SerializedName("humidity")   val humidity:  Int    = 0,
    @SerializedName("feels_like") val feelsLike: Double = 0.0,
    @SerializedName("temp_min")   val tempMin:   Double = 0.0,
    @SerializedName("temp_max")   val tempMax:   Double = 0.0,
    @SerializedName("pressure")   val pressure:  Int    = 0
) {
    /**
     * Check if temperature is in a reasonable range for Earth.
     * Useful for catching sensor errors or API malformations.
     *
     * @return true if temp is between -60°C and +60°C
     */
    fun isValidTemp(): Boolean = temp in -60.0..60.0

    /**
     * Check if humidity is in valid range (0-100).
     * @return true if humidity is 0-100
     */
    fun isValidHumidity(): Boolean = humidity in 0..100
}

/**
 * Wind data from weather API.
 * Speed is always in m/s (metric) or mph (imperial) depending on units parameter.
 *
 * @property speed Wind speed in m/s (metric) or mph (imperial)
 * @property deg Wind direction in degrees (0-360, null if not available)
 */
@Keep
data class WindData(
    @SerializedName("speed") val speed: Double = 0.0,
    @SerializedName("deg")   val deg:   Int?   = null
) {
    /**
     * Convert wind speed from m/s to km/h.
     * Only use if units parameter was "metric".
     *
     * Conversion: m/s × 3.6 = km/h
     *
     * @return Wind speed in km/h
     */
    fun speedKmh(): Double = speed * 3.6

    /**
     * Convert wind speed from m/s to mph.
     * Only use if units parameter was "metric".
     *
     * Conversion: m/s × 2.237 = mph
     *
     * @return Wind speed in mph
     */
    fun speedMph(): Double = speed * 2.237

    /**
     * Get wind direction as compass cardinal (N, NE, E, SE, S, SW, W, NW).
     * @return Cardinal direction or null if deg is null
     */
    fun cardinalDirection(): String? = deg?.let { degrees ->
        when (degrees) {
            in 0..22 -> "N"
            in 23..67 -> "NE"
            in 68..112 -> "E"
            in 113..157 -> "SE"
            in 158..202 -> "S"
            in 203..247 -> "SW"
            in 248..292 -> "W"
            in 293..337 -> "NW"
            in 338..360 -> "N"
            else -> null
        }
    }
}

/**
 * Single weather condition descriptor.
 * Weather list can have multiple conditions (e.g., rain + wind).
 *
 * @property main Short condition code (Clear, Clouds, Rain, Thunderstorm, etc.)
 * @property description Long human-readable description (e.g., "light rain")
 * @property icon Weather icon code (01d, 01n, 02d, etc.)
 */
@Keep
data class WeatherCondition(
    @SerializedName("main")        val main:        String = "",
    @SerializedName("description") val description: String = "",
    @SerializedName("icon")        val icon:        String = ""
) {
    /**
     * Get display-ready description with proper capitalization.
     * @return Capitalized description (e.g., "Light rain" from "light rain")
     */
    val displayDescription: String
        get() = description.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    /**
     * Check if this condition indicates precipitation.
     * @return true if condition is Rain, Drizzle, Thunderstorm, or Snow
     */
    fun hasPrecipitation(): Boolean =
        main.lowercase() in listOf("rain", "drizzle", "thunderstorm", "snow")
}

/**
 * System data — sunrise, sunset, and country code.
 *
 * @property country ISO 3166-1 country code (e.g., "IN" for India)
 * @property sunrise Unix timestamp (seconds) of sunrise at location
 * @property sunset Unix timestamp (seconds) of sunset at location
 */
@Keep
data class SysData(
    @SerializedName("country") val country: String? = null,
    @SerializedName("sunrise") val sunrise: Long?   = null,
    @SerializedName("sunset")  val sunset:  Long?   = null
) {
    /**
     * Check if sunrise/sunset times are available.
     * @return true if both sunrise and sunset are present and non-zero
     */
    val hasSunTimes: Boolean get() = sunrise != null && sunset != null && sunrise!! > 0 && sunset!! > 0

    /**
     * Convert sunrise Unix timestamp to formatted time string.
     *
     * @return Time in "HH:mm" format or "Unknown" if not available
     */
    fun sunriseTime(): String = sunrise?.let {
        val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        sdf.format(java.util.Date(it * 1000))  // Convert seconds to milliseconds
    } ?: "Unknown"

    /**
     * Convert sunset Unix timestamp to formatted time string.
     *
     * @return Time in "HH:mm" format or "Unknown" if not available
     */
    fun sunsetTime(): String = sunset?.let {
        val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        sdf.format(java.util.Date(it * 1000))
    } ?: "Unknown"
}