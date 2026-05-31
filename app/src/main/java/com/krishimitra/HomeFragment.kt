package com.krishimitra

import android.content.Context
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.cardview.widget.CardView
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.krishimitra.data.remote.market.MarketRetrofitInstance
import com.krishimitra.data.remote.news.NewsRetrofitInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private lateinit var sharedViewModel: SharedFarmViewModel

    private var tvGreeting: TextView? = null
    private var tvDate: TextView? = null
    private var spinnerFarmSelector: Spinner? = null
    private var cardWeather: CardView? = null
    
    // Weather
    private var tvWeatherLocation: TextView? = null
    private var tvTemp: TextView? = null
    private var tvWeatherCondition: TextView? = null
    private var tvWeatherHumidity: TextView? = null
    private var ivWeatherIcon: android.widget.ImageView? = null

    // Farm Details
    private var tvCurrentCrop: TextView? = null
    private var tvFarmSize: TextView? = null
    private var tvFarmLocationDetail: TextView? = null
    private var pbHomeCropProgress: ProgressBar? = null
    private var tvHomeCropProgressPercent: TextView? = null
    private var tvFarmSuggestion: TextView? = null

    // Quick Actions
    private var btnQuickAR: View? = null
    private var btnQuickUpload: View? = null
    private var btnQuickAnalyzeHistory: View? = null
    private var btnQuickAdvisory: View? = null
    private var btnQuickMarket: View? = null

    // See All
    private var tvSeeAllMarket: TextView? = null
    private var tvSeeAllNews: TextView? = null

    // RecyclerViews
    private var rvHomeMarket: RecyclerView? = null
    private var rvHomeNews: RecyclerView? = null

    private var newsAdapter: HomeNewsAdapter? = null
    private var marketAdapter: HomeMarketAdapter? = null

    private var userFarms: List<Map<String, Any>> = emptyList()
    private var selectedFarm: Map<String, Any>? = null
    
    private var lastWeatherCondition: String = ""
    private var lastWeatherTemp: Double = 0.0
    
    private var fetchJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_home, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        sharedViewModel = ViewModelProvider(requireActivity())[SharedFarmViewModel::class.java]

        initViews(view)
        setupListeners()
        setupRecyclerViews()

        updateGreeting()
        fetchMarketRates()
        fetchNews()
        fetchUserData() // Initial load
    }

    override fun onResume() {
        super.onResume()
        // If coming back from another activity
        fetchUserData()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) {
            // Triggered when switching back to HomeTab from another fragment via MainActivity's hide/show
            fetchUserData()
            updateGreeting()
        }
    }

    private fun initViews(view: View) {
        tvGreeting = view.findViewById(R.id.tvGreeting)
        tvDate = view.findViewById(R.id.tvDate)
        spinnerFarmSelector = view.findViewById(R.id.spinnerFarmSelector)
        cardWeather = view.findViewById(R.id.cardWeather)
        
        tvWeatherLocation = view.findViewById(R.id.tvWeatherLocation)
        tvTemp = view.findViewById(R.id.tvTemp)
        tvWeatherCondition = view.findViewById(R.id.tvWeatherCondition)
        tvWeatherHumidity = view.findViewById(R.id.tvWeatherHumidity)
        ivWeatherIcon = view.findViewById(R.id.ivWeatherIcon)

        tvCurrentCrop = view.findViewById(R.id.tvCurrentCrop)
        tvFarmSize = view.findViewById(R.id.tvFarmSize)
        tvFarmLocationDetail = view.findViewById(R.id.tvFarmLocationDetail)
        pbHomeCropProgress = view.findViewById(R.id.pbHomeCropProgress)
        tvHomeCropProgressPercent = view.findViewById(R.id.tvHomeCropProgressPercent)
        tvFarmSuggestion = view.findViewById(R.id.tvFarmSuggestion)

        // Quick Actions
        btnQuickAR = view.findViewById(R.id.btnQuickAR)
        btnQuickUpload = view.findViewById(R.id.btnQuickUpload)
        btnQuickAnalyzeHistory = view.findViewById(R.id.btnQuickAnalyzeHistory)
        btnQuickAdvisory = view.findViewById(R.id.btnQuickAdvisory)
        btnQuickMarket = view.findViewById(R.id.btnQuickMarket)

        // See All
        tvSeeAllMarket = view.findViewById(R.id.tvSeeAllMarket)
        tvSeeAllNews = view.findViewById(R.id.tvSeeAllNews)
        
        rvHomeMarket = view.findViewById(R.id.rvHomeMarket)
        rvHomeNews = view.findViewById(R.id.rvHomeNews)
    }

    private fun updateGreeting() {
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val name = prefs.getString("name", "") ?: ""
        
        val calendar = java.util.Calendar.getInstance()
        val hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        
        val timeGreeting = when (hour) {
            in 0..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            else -> "Good Evening"
        }
        
        tvGreeting?.text = if (name.isNotEmpty()) {
            "$timeGreeting, $name!"
        } else {
            "$timeGreeting!"
        }
        
        // Update Date format: Sunday, 31 Dec 2024
        val sdf = java.text.SimpleDateFormat("EEEE, dd MMM yyyy", java.util.Locale.getDefault())
        tvDate?.text = sdf.format(calendar.time)
    }

    private fun setupListeners() {
        cardWeather?.setOnClickListener {
            val location = selectedFarm?.get("location")?.toString()
            val weatherFragment = WeatherFragment().apply {
                arguments = Bundle().apply {
                    putString("farm_location", location)
                }
            }
            (requireActivity() as? MainActivity)?.loadFragment(weatherFragment)
        }

        btnQuickAR?.setOnClickListener {
            (requireActivity() as? MainActivity)?.navigateToNews("schemes")
        }
        btnQuickUpload?.setOnClickListener {
            (requireActivity() as? MainActivity)?.loadFragment(UploadCropSelectFragment())
        }
        btnQuickAnalyzeHistory?.setOnClickListener {
            (requireActivity() as? MainActivity)?.loadFragment(HistoryFragment())
        }
        btnQuickAdvisory?.setOnClickListener {
            (requireActivity() as? MainActivity)?.loadFragment(ProfileFragment())
        }
        btnQuickMarket?.setOnClickListener {
            (requireActivity() as? MainActivity)?.navigateToNews("news")
        }
        tvSeeAllMarket?.setOnClickListener {
            (requireActivity() as? MainActivity)?.switchTab(R.id.nav_market_container)
        }
        tvSeeAllNews?.setOnClickListener {
            (requireActivity() as? MainActivity)?.navigateToNews("news")
        }
    }

    private fun setupRecyclerViews() {
        newsAdapter = HomeNewsAdapter()
        marketAdapter = HomeMarketAdapter()

        rvHomeNews?.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext(), androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false)
        rvHomeNews?.adapter = newsAdapter

        rvHomeMarket?.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext(), androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false)
        rvHomeMarket?.adapter = marketAdapter
    }

    // ---------------- FETCH FARMS ----------------

    private fun fetchUserData() {
        if (!isAdded) return
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        if (uid == -1L) return

        RetrofitClient.api.getUserFarms(uid)
            .enqueue(object : retrofit2.Callback<List<FarmResponse>> {
                override fun onResponse(
                    call: retrofit2.Call<List<FarmResponse>>,
                    response: retrofit2.Response<List<FarmResponse>>
                ) {
                    if (response.isSuccessful && response.body() != null) {
                        userFarms = response.body()!!.map {
                            mapOf(
                                "id" to it.id,
                                "name" to it.name,
                                "location" to it.location,
                                "size" to it.size,
                                "currentCrop" to it.currentCrop,
                                "progress" to it.progress
                            )
                        }
                        setupSpinner()
                    }
                }

                override fun onFailure(
                    call: retrofit2.Call<List<FarmResponse>>,
                    t: Throwable
                ) {
                    showToast("Failed to fetch farms")
                }
            })
    }

    private fun setupSpinner() {
        if (userFarms.isEmpty()) {
            tvCurrentCrop?.text = getString(R.string.unknown_crop)
            tvFarmSize?.text = "0"
            tvFarmLocationDetail?.text = getString(R.string.unknown_crop)
            tvHomeCropProgressPercent?.text = getString(R.string.progress_percent_format, 0)
            pbHomeCropProgress?.progress = 0
            tvWeatherLocation?.text = getString(R.string.location_not_set)
            return
        }

        val names = userFarms.map { it["name"] as String }
        
        // Find previously selected farm index to maintain selection on resume
        var selectedIdx = 0
        if (selectedFarm != null) {
            val idx = userFarms.indexOfFirst { it["id"] == selectedFarm?.get("id") }
            if (idx != -1) selectedIdx = idx
        }

        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            names
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerFarmSelector?.adapter = adapter

        spinnerFarmSelector?.setSelection(selectedIdx)

        spinnerFarmSelector?.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    val newSelection = userFarms[position]
                    // Only fetch weather if location changed to save API calls
                    val locationChanged = selectedFarm == null || selectedFarm?.get("location") != newSelection["location"]
                    selectedFarm = newSelection
                    updateFarmDetailsUI(fetchWeather = locationChanged)
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
            
        // Initial setup for the first load
        if (selectedFarm == null) {
            selectedFarm = userFarms[selectedIdx]
            updateFarmDetailsUI(fetchWeather = true)
        } else {
            // Re-sync UI with possibly updated progress from fetchUserData
            selectedFarm = userFarms[selectedIdx]
            updateFarmDetailsUI(fetchWeather = false)
        }
    }

    private fun updateFarmDetailsUI(fetchWeather: Boolean = false) {
        val farm = selectedFarm ?: return
        
        val cropName = farm["currentCrop"]?.toString() ?: getString(R.string.unknown_crop)
        tvCurrentCrop?.text = cropName
        tvFarmSize?.text = farm["size"]?.toString() ?: "0"
        
        // Share crop name with other fragments (e.g., Market tab)
        sharedViewModel.selectedCropName.value = cropName.takeIf { it != getString(R.string.unknown_crop) }
        
        val location = farm["location"]?.toString() ?: getString(R.string.unknown_crop)
        tvFarmLocationDetail?.text = location
        
        val progress = (farm["progress"] as? Int) ?: (farm["progress"] as? Double)?.toInt() ?: 0
        tvHomeCropProgressPercent?.text = getString(R.string.progress_percent_format, progress)
        pbHomeCropProgress?.let { pb ->
            android.animation.ObjectAnimator.ofInt(pb, "progress", 0, progress)
                .setDuration(1000)
                .apply {
                    interpolator = android.view.animation.DecelerateInterpolator()
                    start()
                }
        }
        
        if (fetchWeather && location.isNotBlank() && location != getString(R.string.unknown_crop)) {
            fetchWeatherForLocation(location)
        } else {
            // Show suggestion based on crop alone when weather is not being re-fetched
            val crop = farm["currentCrop"]?.toString() ?: ""
            tvFarmSuggestion?.text = generateFarmSuggestion(crop, lastWeatherCondition, lastWeatherTemp)
        }
    }
    
    private fun fetchWeatherForLocation(location: String) {
        if (!isAdded) return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                tvWeatherLocation?.text = location
                
                val addresses = withContext(Dispatchers.IO) {
                    val geocoder = android.location.Geocoder(requireContext(), java.util.Locale.getDefault())
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(location, 1)
                }
                if (addresses.isNullOrEmpty()) return@launch
                
                val response = withContext(Dispatchers.IO) {
                    com.krishimitra.data.remote.weather.RetrofitInstance.api.getWeather(
                        addresses[0].latitude, 
                        addresses[0].longitude, 
                        BuildConfig.WEATHER_API_KEY
                    )
                }
                
                if (response.isSuccessful && response.body() != null) {
                    val w = response.body()!!
                    tvTemp?.text = getString(R.string.weather_temp_format, w.main.temp)
                    val condition = w.weather.firstOrNull()?.main ?: getString(R.string.unknown_crop)
                    tvWeatherCondition?.text = condition
                    tvWeatherHumidity?.text = getString(R.string.humidity_format, w.main.humidity.toInt())
                    updateWeatherIcon(condition)
                    // Update suggestion now that we have fresh weather data
                    lastWeatherCondition = condition
                    lastWeatherTemp = w.main.temp
                    val crop = selectedFarm?.get("currentCrop")?.toString() ?: ""
                    tvFarmSuggestion?.text = generateFarmSuggestion(crop, condition, w.main.temp)
                }
            } catch (_: Exception) {
                // Ignore silent failure on home screen
            }
        }
    }
    
    // ---------------- FETCH MARKET & NEWS ----------------

    private fun fetchMarketRates() {
        if (!isAdded) return
        
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { 
                    MarketRetrofitInstance.getInstance(requireContext()).api.getMarketRates(state = "Maharashtra", district = null) 
                }
                if (!isAdded) return@launch
                
                if (response.isSuccessful) {
                    val records = response.body()?.records ?: emptyList()
                    marketAdapter?.submitList(records.take(5)) // Show only top 5 on home
                }
            } catch (_: Exception) {
                // Ignore silent failure on home screen
            }
        }
    }

    private fun fetchNews() {
        if (!isAdded) return
        
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { 
                    NewsRetrofitInstance.getInstance(requireContext()).api.getNewsByCategory(query = "agriculture India") 
                }
                if (!isAdded) return@launch
                
                if (response.isSuccessful) {
                    val articles = response.body()?.articles ?: emptyList()

                    // Agriculture-only filter — comprehensive keyword matching
                    val agKeywords = listOf(
                        "agri", "farm", "crop", "harvest", "kisan", "farmer",
                        "irrigation", "soil", "mandi", "sowing", "fertilizer",
                        "pesticide", "wheat", "rice", "paddy", "cotton", "sugarcane",
                        "horticulture", "rural", "village", "monsoon", "rabi", "kharif"
                    )

                    val filteredArticles = articles.filter { article ->
                        val title = article.title?.lowercase() ?: ""
                        val desc = article.description?.lowercase() ?: ""
                        agKeywords.any { keyword -> title.contains(keyword) || desc.contains(keyword) }
                    }

                    // Fallback to general agriculture search results if strict filter removes all
                    val toShow = filteredArticles.ifEmpty { articles }
                    newsAdapter?.submitList(toShow.take(6))
                }
            } catch (_: Exception) {
                // Ignore silent failure on home screen
            }
        }
    }


    private fun updateWeatherIcon(condition: String) {
        val iconRes = when (condition.lowercase()) {
            "clear" -> R.drawable.ic_clear_sky
            "clouds", "overcast", "few clouds", "scattered clouds", "broken clouds" -> R.drawable.ic_clouds
            "rain", "drizzle", "shower rain", "light rain", "moderate rain" -> R.drawable.ic_rain
            "thunderstorm" -> R.drawable.ic_thunderstorm
            "snow" -> R.drawable.ic_default_weather
            "mist", "fog", "haze", "smoke" -> R.drawable.ic_mist
            else -> R.drawable.ic_sun_cloud
        }
        ivWeatherIcon?.setImageResource(iconRes)
    }

    private fun generateFarmSuggestion(crop: String, condition: String, temp: Double): String {
        val c = condition.lowercase()
        val cropName = crop.lowercase()
        
        // 1. Weather-based critical tips
        if (c.contains("rain")) {
            return when {
                cropName.contains("rice") || cropName.contains("paddy") -> 
                    "Paddy Tip: Maintain 5cm water level during tillering for max yield."
                else -> "Modern Technique: Use Raised Bed Planting to prevent root rot during rains."
            }
        }
        
        if (temp > 35) {
            return "Precision Tip: Use Plastic Mulching to reduce soil evaporation by up to 70% in heat."
        }
        
        // 2. Crop-specific modern knowledge
        return when {
            cropName.contains("cotton") -> {
                "Smart Farming: Use pheromone traps for Pink Bollworm monitoring without chemicals."
            }
            cropName.contains("wheat") -> {
                "Efficiency: Implement Zero-Till farming to save fuel and improve soil organic matter."
            }
            cropName.contains("rice") || cropName.contains("paddy") -> {
                "Modern Technique: Try SRI (System of Rice Intensification) to save 40% more water."
            }
            cropName.contains("tomato") || cropName.contains("chilli") -> {
                "Yield Booster: Use Trellising (staking) to improve air flow and reduce fruit rot."
            }
            cropName.contains("corn") || cropName.contains("maize") -> {
                "Smart Fertilizing: Use 'Point Placement' of urea near roots to reduce wastage by 30%."
            }
            cropName.contains("sugar") -> {
                "Modern Method: Switch to Drip Irrigation to increase sugar recovery rates by 15%."
            }
            // 3. General Modern Agricultural Wisdom
            else -> {
                val generalTips = listOf(
                    "IPM Tip: Intercrop with Marigolds to naturally repel harmful soil nematodes.",
                    "Soil Health: Use Leaf Color Charts (LCC) for precise Nitrogen application.",
                    "Sustainability: Incorporate crop residue instead of burning to boost soil carbon.",
                    "Water Efficiency: Shift to fertigation to deliver nutrients directly to root zones."
                )
                generalTips.random()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        fetchJob?.cancel()
        rvHomeMarket?.adapter = null
        rvHomeNews?.adapter = null
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}