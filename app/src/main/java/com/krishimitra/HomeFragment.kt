package com.krishimitra

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.krishimitra.data.remote.market.MarketRecord
import com.krishimitra.data.remote.market.MarketRetrofitInstance
import com.krishimitra.data.remote.market.displayCommodity
import com.krishimitra.data.remote.market.formattedModalPrice
import com.krishimitra.data.remote.news.Article
import com.krishimitra.data.remote.news.NewsRetrofitInstance
import com.krishimitra.data.remote.news.attribution
import com.krishimitra.data.remote.news.formattedDate
import com.krishimitra.data.remote.weather.RetrofitInstance
import com.krishimitra.data.remote.weather.WeatherResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.*

/**
 * Shared ViewModel for cross-fragment communication and data caching.
 */
class SharedFarmViewModel : ViewModel() {
    var selectedFarmId: String? = null
    var selectedFarmName: String? = null
    var selectedFarmLocation: String? = null
    var currentLanguageCode: String = "en"
    var pendingDisease: String? = null 

    var cachedWeather: WeatherResponse? = null
    var cachedMarketRecords: List<MarketRecord>? = null
    var cachedArticles: List<Article>? = null
}

/**
 * Home/Dashboard Fragment for KrishiMitra.
 * Optimized with robust error handling for location and weather fetching.
 */
class HomeFragment : Fragment() {

    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private lateinit var sharedViewModel: SharedFarmViewModel
    private val gson = Gson()

    private var tvGreeting: TextView? = null
    private var spinnerFarmSelector: Spinner? = null
    private var tvTemp: TextView? = null
    private var tvLocation: TextView? = null
    private var tvHumidity: TextView? = null
    private var tvCondition: TextView? = null
    private var ivWeatherIcon: ImageView? = null
    private var tvCurrentCrop: TextView? = null
    private var tvFarmSize: TextView? = null
    private var tvFarmLocationDetail: TextView? = null
    private var rvMarket: RecyclerView? = null
    private var rvNews: RecyclerView? = null
    private var pbCropProgress: ProgressBar? = null
    private var tvCropProgressPercent: TextView? = null

    private var userFarms: List<Map<String, Any>> = emptyList()
    private var selectedFarm: Map<String, Any>? = null
    private val weatherApiKey: String get() = BuildConfig.WEATHER_API_KEY
    private var userDataListener: ListenerRegistration? = null
    private var marketAdapter: HomeMarketAdapter? = null
    private var newsAdapter: HomeNewsAdapter? = null
    private var spinnerUpdateCount = 0
    private val isUpdatingSpinner get() = spinnerUpdateCount > 0
    private val TAG = "HomeFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_home, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sharedViewModel = ViewModelProvider(requireActivity())[SharedFarmViewModel::class.java]

        initViews(view)
        loadPersistentCache() 
        fetchUserData()      
        loadNews()           
    }

    private fun initViews(view: View) {
        tvGreeting = view.findViewById(R.id.tvGreeting)
        spinnerFarmSelector = view.findViewById(R.id.spinnerFarmSelector)
        tvTemp = view.findViewById(R.id.tvHomeTemp)
        tvLocation = view.findViewById(R.id.tvHomeLocation)
        tvHumidity = view.findViewById(R.id.tvHomeHumidity)
        tvCondition = view.findViewById(R.id.tvHomeCondition)
        ivWeatherIcon = view.findViewById(R.id.ivHomeWeatherIcon)
        tvCurrentCrop = view.findViewById(R.id.tvCurrentCrop)
        tvFarmSize = view.findViewById(R.id.tvFarmSize)
        tvFarmLocationDetail = view.findViewById(R.id.tvFarmLocationDetail)
        rvMarket = view.findViewById(R.id.rvMarketHome)
        rvNews = view.findViewById(R.id.rvNewsHome)
        pbCropProgress = view.findViewById(R.id.pbHomeCropProgress)
        tvCropProgressPercent = view.findViewById(R.id.tvHomeCropProgressPercent)

        marketAdapter = HomeMarketAdapter()
        newsAdapter = HomeNewsAdapter()

        rvMarket?.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        rvNews?.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        rvMarket?.adapter = marketAdapter
        rvNews?.adapter = newsAdapter

        setupClickListeners(view)
    }

    private fun loadPersistentCache() {
        val prefs = context?.getSharedPreferences("HomeCache", Context.MODE_PRIVATE) ?: return
        
        prefs.getString("cached_weather", null)?.let {
            try {
                val weather = gson.fromJson(it, WeatherResponse::class.java)
                sharedViewModel.cachedWeather = weather
                updateWeatherUI(weather)
            } catch (e: Exception) {}
        }

        prefs.getString("cached_market", null)?.let {
            try {
                val type = object : TypeToken<List<MarketRecord>>() {}.type
                val records: List<MarketRecord> = gson.fromJson(it, type)
                if (records.isNotEmpty()) {
                    sharedViewModel.cachedMarketRecords = records
                    marketAdapter?.submitList(records)
                }
            } catch (e: Exception) {}
        }

        prefs.getString("cached_news", null)?.let {
            try {
                val type = object : TypeToken<List<Article>>() {}.type
                val articles: List<Article> = gson.fromJson(it, type)
                if (articles.isNotEmpty()) {
                    sharedViewModel.cachedArticles = articles
                    newsAdapter?.submitList(articles)
                }
            } catch (e: Exception) {}
        }
    }

    private fun saveToPersistentCache(key: String, data: Any) {
        val prefs = context?.getSharedPreferences("HomeCache", Context.MODE_PRIVATE) ?: return
        prefs.edit().putString(key, gson.toJson(data)).apply()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        userDataListener?.remove()
        userDataListener = null
        listOf(rvMarket, rvNews).forEach { it?.adapter = null }
        tvGreeting = null
        spinnerFarmSelector = null
        tvTemp = null
        tvLocation = null
        tvHumidity = null
        tvCondition = null
        ivWeatherIcon = null
        tvCurrentCrop = null
        tvFarmSize = null
        tvFarmLocationDetail = null
        rvMarket = null
        rvNews = null
        pbCropProgress = null
        tvCropProgressPercent = null
        marketAdapter = null
        newsAdapter = null
    }

    private fun setupClickListeners(view: View) {
        view.findViewById<View>(R.id.weatherCardHome).setOnClickListener {
            val fragment = WeatherFragment().apply {
                arguments = Bundle().apply { putString("farm_location", sharedViewModel.selectedFarmLocation) }
            }
            (activity as? MainActivity)?.loadFragment(fragment)
        }
        view.findViewById<View>(R.id.actionScan).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_ar) }
        view.findViewById<View>(R.id.actionUpload).setOnClickListener { (activity as? MainActivity)?.loadFragment(AnalyzeFragment()) }
        view.findViewById<View>(R.id.actionHistory).setOnClickListener { (activity as? MainActivity)?.loadFragment(HistoryFragment()) }
        view.findViewById<View>(R.id.actionSoil).setOnClickListener {
            selectedFarm?.let { farm ->
                val fragment = SoilEditFragment().apply {
                    arguments = Bundle().apply {
                        putString("farm_id", farm["id"] as? String)
                        putString("farm_name", farm["name"] as? String)
                    }
                }
                (activity as? MainActivity)?.loadFragment(fragment)
            } ?: Toast.makeText(requireContext(), getString(R.string.error_select_farm_first), Toast.LENGTH_SHORT).show()
        }
        view.findViewById<View>(R.id.actionSchemes).setOnClickListener { (activity as? MainActivity)?.navigateToNews("schemes") }
        view.findViewById<TextView>(R.id.tvNewsShowAll).setOnClickListener { (activity as? MainActivity)?.navigateToNews("news") }
        view.findViewById<TextView>(R.id.tvMarketShowAll).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_market) }
        view.findViewById<View>(R.id.aiAdvisorCard).setOnClickListener { (activity as? MainActivity)?.switchTab(R.id.nav_ai) }
    }

    private fun fetchUserData() {
        val userId = auth.currentUser?.uid ?: return
        userDataListener?.remove()
        userDataListener = db.collection("users").document(userId)
            .addSnapshotListener { document, error ->
                if (error != null) {
                    Log.e(TAG, "Firestore listen failed", error)
                    return@addSnapshotListener
                }
                if (!isAdded || document == null || !document.exists()) return@addSnapshotListener
                
                val name = document.getString("name")?.takeIf { it.isNotBlank() } ?: "Farmer"
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val greeting = when {
                    hour < 12 -> getString(R.string.greeting_morning)
                    hour < 17 -> getString(R.string.greeting_afternoon)
                    else -> getString(R.string.greeting_evening)
                }
                tvGreeting?.text = getString(R.string.greeting_format, greeting, name)
                
                @Suppress("UNCHECKED_CAST")
                userFarms = document.get("farms") as? List<Map<String, Any>> ?: emptyList()
                if (userFarms.isNotEmpty()) {
                    setupFarmSelector()
                } else {
                    handleNoFarmsState()
                }
            }
    }

    private fun handleNoFarmsState() {
        tvCurrentCrop?.text = getString(R.string.unknown_crop)
        tvFarmSize?.text = "--"
        tvFarmLocationDetail?.text = getString(R.string.location_not_set)
        tvLocation?.text = getString(R.string.location_not_set)
        pbCropProgress?.progress = 0
        tvCropProgressPercent?.text = "0%"
    }

    private fun setupFarmSelector() {
        val ctx = context ?: return
        val farmNames = userFarms.mapNotNull { it["name"] as? String }
        if (farmNames.isEmpty()) return
        
        val adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, farmNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        
        spinnerUpdateCount++
        spinnerFarmSelector?.adapter = adapter
        
        val restoredIndex = sharedViewModel.selectedFarmName?.let { name ->
            farmNames.indexOfFirst { it == name }.takeIf { it >= 0 }
        } ?: 0
        
        spinnerFarmSelector?.setSelection(restoredIndex)
        spinnerUpdateCount--
        
        spinnerFarmSelector?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isUpdatingSpinner) return
                selectedFarm = userFarms.getOrNull(position)
                sharedViewModel.selectedFarmName = farmNames.getOrNull(position)
                sharedViewModel.selectedFarmId = selectedFarm?.get("id") as? String
                sharedViewModel.selectedFarmLocation = selectedFarm?.get("location") as? String
                updateDashboardForSelectedFarm()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        
        selectedFarm = userFarms.getOrNull(restoredIndex)
        updateDashboardForSelectedFarm()
    }

    private fun updateDashboardForSelectedFarm() {
        val farm = selectedFarm ?: return
        tvCurrentCrop?.text = farm["currentCrop"] as? String ?: getString(R.string.unknown_crop)
        tvFarmSize?.text = farm["size"] as? String ?: "--"
        val location = farm["location"] as? String ?: ""
        tvFarmLocationDetail?.text = location.ifBlank { getString(R.string.location_not_set) }
        tvLocation?.text = location.ifBlank { getString(R.string.location_not_set) }
        val progress = (farm["progress"] as? Long)?.toInt() ?: 0
        pbCropProgress?.progress = progress
        tvCropProgressPercent?.text = getString(R.string.progress_percent_format, progress)
        
        if (location.isNotBlank()) {
            fetchLocationSpecificData(location)
        }
    }

    private fun fetchLocationSpecificData(locationName: String) {
        if (!isAdded) return
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val ctx = context ?: return@launch
                val prefs = ctx.getSharedPreferences("GeoCache", Context.MODE_PRIVATE)
                
                var lat = prefs.getFloat("${locationName}_lat", 0f).toDouble()
                var lon = prefs.getFloat("${locationName}_lon", 0f).toDouble()
                var state = prefs.getString("${locationName}_state", null)
                var district = prefs.getString("${locationName}_dist", null)

                if (lat == 0.0 || state == null) {
                    val geocoder = Geocoder(ctx, Locale.getDefault())
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocationName(locationName, 1)
                    val address = addresses?.firstOrNull()
                    
                    if (address != null) {
                        lat = address.latitude
                        lon = address.longitude
                        state = address.adminArea ?: ""
                        district = address.subAdminArea ?: address.locality ?: ""
                        
                        prefs.edit().putFloat("${locationName}_lat", lat.toFloat())
                            .putFloat("${locationName}_lon", lon.toFloat())
                            .putString("${locationName}_state", state)
                            .putString("${locationName}_dist", district)
                            .apply()
                    } else {
                        withContext(Dispatchers.Main) {
                            if (isAdded) tvLocation?.text = getString(R.string.location_not_found)
                        }
                        return@launch
                    }
                }

                // API Key Safety
                if (weatherApiKey.isBlank() || weatherApiKey == "YOUR_API_KEY_HERE") {
                    withContext(Dispatchers.Main) {
                        if (isAdded) tvTemp?.text = "API Key Error"
                    }
                    return@launch
                }

                // Parallel fetch
                val weatherDeferred = async { 
                    try { RetrofitInstance.api.getWeather(lat, lon, weatherApiKey) } 
                    catch (e: Exception) { null } 
                }
                
                val marketDeferred = async { 
                    try {
                        val marketApi = MarketRetrofitInstance.getInstance(ctx).api
                        var response = marketApi.getMarketRates(state = state!!, district = district!!)
                        if (!response.isSuccessful || response.body()?.records.isNullOrEmpty()) {
                            response = marketApi.getMarketRates(state = state)
                        }
                        response
                    } catch (e: Exception) { null }
                }

                val weatherResponse = weatherDeferred.await()
                val marketResponse = marketDeferred.await()

                withContext(Dispatchers.Main) {
                    if (!isAdded) return@withContext
                    
                    if (weatherResponse != null && weatherResponse.isSuccessful) {
                        weatherResponse.body()?.let { 
                            sharedViewModel.cachedWeather = it
                            saveToPersistentCache("cached_weather", it)
                            updateWeatherUI(it) 
                        }
                    } else {
                        tvTemp?.text = "--"
                    }
                    
                    if (marketResponse != null && marketResponse.isSuccessful) {
                        val records = marketResponse.body()?.records ?: emptyList()
                        if (records.isNotEmpty()) {
                            sharedViewModel.cachedMarketRecords = records
                            saveToPersistentCache("cached_market", records)
                            marketAdapter?.submitList(records)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching location data", e)
            }
        }
    }

    private fun updateWeatherUI(weather: WeatherResponse) {
        if (!isAdded) return
        tvTemp?.text = getString(R.string.weather_temp_format, weather.main.temp)
        tvHumidity?.text = getString(R.string.humidity_format, weather.main.humidity)
        tvCondition?.text = weather.weather.firstOrNull()?.main ?: "Clear"
        
        val conditionStr = tvCondition?.text.toString().lowercase()
        val iconRes = when {
            conditionStr.contains("clear") -> R.drawable.ic_clear_sky
            conditionStr.contains("cloud") -> R.drawable.ic_clouds
            conditionStr.contains("rain") -> R.drawable.ic_rain
            conditionStr.contains("thunder") -> R.drawable.ic_thunderstorm
            conditionStr.contains("mist") || conditionStr.contains("fog") || conditionStr.contains("haze") -> R.drawable.ic_mist
            else -> R.drawable.ic_default_weather
        }
        ivWeatherIcon?.setImageResource(iconRes)
    }

    private fun loadNews() {
        if (!isAdded) return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val ctx = context ?: return@launch
                val response = withContext(Dispatchers.IO) { 
                    try { NewsRetrofitInstance.getInstance(ctx).api.getNewsByCategory(query = "agriculture India") }
                    catch (e: Exception) { null }
                }
                if (isAdded && response != null && response.isSuccessful && response.body()?.isSuccess == true) {
                    val articles = response.body()?.articles?.take(5) ?: emptyList()
                    if (articles.isNotEmpty()) {
                        sharedViewModel.cachedArticles = articles
                        saveToPersistentCache("cached_news", articles)
                        newsAdapter?.submitList(articles)
                    }
                }
            } catch (e: Exception) {}
        }
    }
}

class HomeMarketAdapter : ListAdapter<MarketRecord, HomeMarketAdapter.VH>(DIFF_CALLBACK) {
    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<MarketRecord>() {
            override fun areItemsTheSame(o: MarketRecord, n: MarketRecord) = o.market == n.market && o.commodity == n.commodity
            override fun areContentsTheSame(o: MarketRecord, n: MarketRecord) = o == n
        }
    }
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        private val tvCrop: TextView = v.findViewById(R.id.tvMarketCrop)
        private val tvPrice: TextView = v.findViewById(R.id.tvMarketPrice)
        private val ivTrend: ImageView? = v.findViewById(R.id.ivMarketTrend)
        fun bind(item: MarketRecord) {
            tvCrop.text = item.displayCommodity()
            tvPrice.text = item.formattedModalPrice()
            val isUp = adapterPosition % 2 == 0
            ivTrend?.setImageResource(if (isUp) android.R.drawable.arrow_up_float else android.R.drawable.arrow_down_float)
            ivTrend?.imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor(if (isUp) "#4CAF50" else "#F44336"))
        }
    }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_market_horizontal, p, false))
    override fun onBindViewHolder(h: VH, p: Int) = h.bind(getItem(p))
}

class HomeNewsAdapter : ListAdapter<Article, HomeNewsAdapter.VH>(DIFF_CALLBACK) {
    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<Article>() {
            override fun areItemsTheSame(o: Article, n: Article) = o.url == n.url
            override fun areContentsTheSame(o: Article, n: Article) = o == n
        }
    }
    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        private val tvTitle: TextView = v.findViewById(R.id.tvNewsTitle)
        private val tvSource: TextView = v.findViewById(R.id.tvNewsSource)
        private val tvDate: TextView? = v.findViewById(R.id.tvNewsDate)
        fun bind(item: Article) {
            tvTitle.text = item.displayTitle
            tvSource.text = item.attribution()
            tvDate?.text = item.formattedDate()
            itemView.setOnClickListener { 
                item.url?.takeIf { it.startsWith("http") }?.let { url -> 
                    runCatching { itemView.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } 
                } 
            }
        }
    }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_news_horizontal, p, false))
    override fun onBindViewHolder(h: VH, p: Int) = h.bind(getItem(p))
}