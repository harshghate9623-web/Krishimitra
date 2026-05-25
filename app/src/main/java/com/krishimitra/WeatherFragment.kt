package com.krishimitra

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.*
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.krishimitra.data.remote.weather.ForecastResponse
import com.krishimitra.data.remote.weather.RetrofitInstance
import com.krishimitra.data.remote.weather.WeatherResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

/**
 * Fragment for displaying current weather and farming recommendations.
 * Displays dynamic temperature and rainfall charts based on real-time forecast.
 */
class WeatherFragment : Fragment() {

    private var tvTemperature: TextView? = null
    private var tvCondition: TextView? = null
    private var tvHumidity: TextView? = null
    private var tvWind: TextView? = null
    private var tvRecommendation: TextView? = null
    private var tvLocationLabel: TextView? = null
    private var tvDateTime: TextView? = null
    private var ivWeatherIcon: ImageView? = null
    private var tempChart: LineChart? = null
    private var rainChart: BarChart? = null
    private var loadingView: View? = null
    private var contentView: View? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sharedViewModel: SharedFarmViewModel
    private var fetchJob: Job? = null
    private val apiKey: String get() = BuildConfig.WEATHER_API_KEY

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (!isAdded) return@registerForActivityResult
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true || permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) checkFarmLocationOrRequestGPS()
        else showError(getString(R.string.location_permission_denied))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_weather, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sharedViewModel = ViewModelProvider(requireActivity())[SharedFarmViewModel::class.java]
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        tvTemperature = view.findViewById(R.id.tvTemperature)
        tvCondition = view.findViewById(R.id.tvCondition)
        tvHumidity = view.findViewById(R.id.tvHumidity)
        tvWind = view.findViewById(R.id.tvWind)
        tvRecommendation = view.findViewById(R.id.tvRecommendation)
        tvLocationLabel = view.findViewById(R.id.tvLocationLabel)
        tvDateTime = view.findViewById(R.id.tvDateTime)
        ivWeatherIcon = view.findViewById(R.id.ivWeatherIcon)
        tempChart = view.findViewById(R.id.tempChart)
        rainChart = view.findViewById(R.id.rainChart)
        loadingView = view.findViewById(R.id.loadingView)
        contentView = view.findViewById(R.id.contentGroup)

        updateDateTime()
        setupCharts()
        checkFarmLocationOrRequestGPS()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        fetchJob?.cancel()
        tvTemperature = null
        tvCondition = null
        tvHumidity = null
        tvWind = null
        tvRecommendation = null
        tvLocationLabel = null
        tvDateTime = null
        ivWeatherIcon = null
        tempChart = null
        rainChart = null
        loadingView = null
        contentView = null
    }

    private fun updateDateTime() {
        try {
            val sdf = SimpleDateFormat(getString(R.string.weather_datetime_format), Locale.getDefault())
            tvDateTime?.text = sdf.format(Date())
        } catch (e: Exception) { tvDateTime?.text = "N/A" }
    }

    private fun setupCharts() {
        setupTempChart()
        setupRainChart()
    }

    private fun setupTempChart() {
        val tc = tempChart ?: return
        tc.apply {
            description.isEnabled = false
            legend.isEnabled = false
            axisRight.isEnabled = false
            setExtraOffsets(8f, 8f, 8f, 12f)
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                setDrawAxisLine(false)
                granularity = 1f
                textSize = 11f
                textColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
                yOffset = 8f
            }
            axisLeft.apply {
                setDrawAxisLine(false)
                gridColor = ContextCompat.getColor(requireContext(), R.color.text_tertiary)
                gridLineWidth = 0.5f
                textSize = 11f
                textColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
            }
            setTouchEnabled(false)
        }
    }

    private fun setupRainChart() {
        val rc = rainChart ?: return
        rc.apply {
            description.isEnabled = false
            legend.isEnabled = false
            axisRight.isEnabled = false
            setExtraOffsets(8f, 8f, 8f, 12f)
            axisLeft.apply {
                axisMinimum = 0f
                setDrawAxisLine(false)
                gridColor = ContextCompat.getColor(requireContext(), R.color.text_tertiary)
                gridLineWidth = 0.5f
                textSize = 11f
                textColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
            }
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                setDrawAxisLine(false)
                granularity = 1f
                textSize = 11f
                textColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)
                yOffset = 8f
            }
            setTouchEnabled(false)
        }
    }

    /**
     * Updates charts with real-time forecast data.
     */
    private fun updateCharts(forecast: ForecastResponse) {
        val tc = tempChart ?: return
        val rc = rainChart ?: return

        // 1. Hourly Temperature Chart (Next 24 Hours)
        // OWM forecast returns 3-hour steps. 8 items = 24 hours.
        val tempItems = forecast.list.take(8)
        val tempEntries = tempItems.mapIndexed { i, item -> Entry(i.toFloat(), item.main.temp.toFloat()) }
        val tempLabels = tempItems.map { item ->
            val date = Date(item.dt * 1000L)
            SimpleDateFormat("h a", Locale.getDefault()).format(date)
        }

        val tempDataSet = LineDataSet(tempEntries, getString(R.string.chart_label_temp)).apply {
            color = ContextCompat.getColor(requireContext(), R.color.primary)
            setCircleColor(ContextCompat.getColor(requireContext(), R.color.primary))
            lineWidth = 2.5f
            setDrawFilled(true)
            fillAlpha = 50
            fillColor = ContextCompat.getColor(requireContext(), R.color.primary_light)
            mode = LineDataSet.Mode.CUBIC_BEZIER
            setDrawValues(false)
            setDrawCircles(false)
        }
        
        tc.data = LineData(tempDataSet)
        tc.xAxis.valueFormatter = IndexAxisValueFormatter(tempLabels)
        
        // Dynamic Y-axis scaling for temperature to show variation clearly
        val minTemp = tempEntries.minOf { it.y }
        val maxTemp = tempEntries.maxOf { it.y }
        tc.axisLeft.axisMinimum = minTemp - 2f
        tc.axisLeft.axisMaximum = maxTemp + 2f
        
        tc.animateX(800)
        tc.invalidate()

        // 2. Daily Rainfall Prediction Chart (Next 5-7 Days)
        val dailyRainMap = forecast.list.groupBy {
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(it.dt * 1000L))
        }

        val rainEntries = mutableListOf<BarEntry>()
        val rainLabels = mutableListOf<String>()
        
        dailyRainMap.entries.take(7).forEachIndexed { i, entry ->
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(entry.key)
            val label = if (date != null) SimpleDateFormat("EEE", Locale.getDefault()).format(date) else entry.key
            // Sum rainfall in 3h windows for the day
            val totalRain = entry.value.sumOf { it.rain?.threeHour ?: 0.0 }.toFloat()
            rainEntries.add(BarEntry(i.toFloat(), totalRain))
            rainLabels.add(label)
        }

        val rainDataSet = BarDataSet(rainEntries, getString(R.string.chart_label_rain)).apply {
            color = ContextCompat.getColor(requireContext(), R.color.secondary)
            setDrawValues(true) 
            valueTextSize = 10f
            valueTextColor = ContextCompat.getColor(requireContext(), R.color.on_surface)
        }
        
        rc.data = BarData(rainDataSet).apply { barWidth = 0.6f }
        rc.xAxis.valueFormatter = IndexAxisValueFormatter(rainLabels)
        val maxRainValue = rainEntries.maxOfOrNull { it.y } ?: 0f
        rc.axisLeft.axisMaximum = (if (maxRainValue > 5f) maxRainValue * 1.5f else 10f)
        rc.animateY(1000)
        rc.invalidate()
    }

    private fun checkFarmLocationOrRequestGPS() {
        if (!isAdded) return
        val farmLocation = arguments?.getString("farm_location")
        if (!farmLocation.isNullOrBlank()) fetchWeatherForLocationName(farmLocation)
        else requestGPSLocation()
    }

    private fun requestGPSLocation() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        getDeviceLocation()
    }

    private fun getDeviceLocation() {
        if (!isAdded) return
        showLoading(true)
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (isAdded && location != null) fetchWeather(location.latitude, location.longitude)
                else getCurrentLocation()
            }.addOnFailureListener { if (isAdded) getCurrentLocation() }
        } catch (e: Exception) { if (isAdded) { showLoading(false); showError(getString(R.string.location_error)) } }
    }

    private fun getCurrentLocation() {
        if (!isAdded) return
        try {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).addOnSuccessListener { location ->
                if (isAdded && location != null) fetchWeather(location.latitude, location.longitude)
                else if (isAdded) { showLoading(false); showError(getString(R.string.location_not_found)) }
            }.addOnFailureListener { if (isAdded) { showLoading(false); showError(getString(R.string.location_error)) } }
        } catch (e: Exception) { if (isAdded) { showLoading(false); showError(getString(R.string.location_error)) } }
    }

    private fun fetchWeatherForLocationName(locationName: String) {
        if (!isAdded) return
        showLoading(true)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val geocoder = android.location.Geocoder(requireContext(), Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocationName(locationName, 1)
                if (!addresses.isNullOrEmpty()) fetchWeather(addresses[0].latitude, addresses[0].longitude)
                else withContext(Dispatchers.Main) { if (isAdded) getDeviceLocation() }
            } catch (e: Exception) { withContext(Dispatchers.Main) { if (isAdded) getDeviceLocation() } }
        }
    }

    private fun fetchWeather(lat: Double, lon: Double) {
        if (!isAdded || apiKey.isBlank()) return
        fetchJob?.cancel()
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Fetch current weather and 5-day forecast in parallel for better performance
                val weatherDeferred = async(Dispatchers.IO) { RetrofitInstance.api.getWeather(lat, lon, apiKey) }
                val forecastDeferred = async(Dispatchers.IO) { RetrofitInstance.api.getForecast(lat, lon, apiKey) }

                val weatherResponse = weatherDeferred.await()
                val forecastResponse = forecastDeferred.await()

                if (!isAdded) return@launch
                showLoading(false)

                if (weatherResponse.isSuccessful) {
                    weatherResponse.body()?.let { updateUI(it) } ?: showError(getString(R.string.weather_empty_response))
                } else {
                    showError(getString(R.string.weather_api_error, weatherResponse.code()))
                }

                if (forecastResponse.isSuccessful) {
                    forecastResponse.body()?.let { updateCharts(it) }
                }
            } catch (e: Exception) {
                if (isAdded) {
                    showLoading(false)
                    showError(getString(R.string.weather_network_error))
                }
            }
        }
    }

    private fun updateUI(weather: WeatherResponse) {
        if (!isAdded) return
        try {
            tvLocationLabel?.text = weather.displayLocation
            tvTemperature?.text = getString(R.string.weather_temp_format, weather.main.temp)
            tvCondition?.text = weather.primaryCondition?.displayDescription ?: "Unknown"
            tvHumidity?.text = getString(R.string.humidity_format, weather.main.humidity)
            tvWind?.text = getString(R.string.weather_wind_format, weather.wind.speed * 3.6)

            val condition = weather.primaryCondition?.main ?: ""
            ivWeatherIcon?.setImageResource(getWeatherIcon(condition))
            tvRecommendation?.text = generateFarmingRecommendation(weather.main.temp, weather.main.humidity.toDouble(), weather.wind.speed, condition)
        } catch (e: Exception) { showError(getString(R.string.error_load_failed)) }
    }

    private fun getWeatherIcon(condition: String): Int = when (condition.lowercase()) {
        "clear" -> R.drawable.ic_clear_sky
        "clouds" -> R.drawable.ic_clouds
        "rain", "drizzle" -> R.drawable.ic_rain
        "thunderstorm" -> R.drawable.ic_thunderstorm
        else -> R.drawable.ic_mist
    }

    private fun generateFarmingRecommendation(temp: Double, humidity: Double, wind: Double, condition: String): String {
        val c = condition.lowercase()
        val windKmh = wind * 3.6
        return when {
            c.contains("thunder") -> "⛈ Stay indoors."
            c.contains("rain") -> "🌧 Avoid spraying."
            humidity > 90 -> "🍄 High fungal risk."
            windKmh > 50 -> "💨 Strong winds."
            temp > 40 -> "🔥 Extreme heat."
            temp < 5 -> "❄️ Frost risk."
            else -> "✅ Suitable for farming."
        }
    }

    private fun showLoading(show: Boolean) {
        if (!isAdded) return
        loadingView?.visibility = if (show) View.VISIBLE else View.GONE
        contentView?.visibility = if (show) View.GONE else View.VISIBLE
    }

    private fun showError(message: String) {
        if (isAdded) {
            showLoading(false)
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}