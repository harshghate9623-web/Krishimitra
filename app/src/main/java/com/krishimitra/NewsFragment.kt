package com.krishimitra

import android.Manifest
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.krishimitra.data.LocationData
import com.krishimitra.data.remote.market.MarketRetrofitInstance
import com.krishimitra.data.remote.news.NewsRetrofitInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Fragment for Agricultural News, Government Schemes, and Market Watch.
 */
class NewsFragment : Fragment() {

    private var recyclerView: RecyclerView? = null
    private var tabNews: TextView? = null
    private var tabSchemes: TextView? = null
    private var tabMarket: TextView? = null
    private var tvHeaderTitle: TextView? = null
    private var tvHeaderSubtitle: TextView? = null
    private var marketFilterLayout: View? = null
    private var spinnerState: Spinner? = null
    private var spinnerDistrict: Spinner? = null
    private var progressBar: ProgressBar? = null
    private var tvEmptyState: View? = null
    private var tvEmptyStateText: TextView? = null
    private var layoutTabs: View? = null

    private var newsAdapter: NewsAdapter? = null
    private var marketAdapter: MarketAdapter? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var fetchJob: Job? = null
    private var spinnerUpdateCount = 0
    private val isUpdatingSpinners get() = spinnerUpdateCount > 0

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (!isAdded) return@registerForActivityResult
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true || permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) detectLocationAndFetchMarket()
        else fetchMarketRates()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_news, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        recyclerView = view.findViewById(R.id.recyclerViewUpdates)
        tvHeaderTitle = view.findViewById(R.id.tvHeaderTitle)
        tvHeaderSubtitle = view.findViewById(R.id.tvHeaderSubtitle)
        tabNews = view.findViewById(R.id.tabNews)
        tabSchemes = view.findViewById(R.id.tabSchemes)
        tabMarket = view.findViewById(R.id.tabMarket)
        marketFilterLayout = view.findViewById(R.id.marketFilterLayout)
        spinnerState = view.findViewById(R.id.spinnerState)
        spinnerDistrict = view.findViewById(R.id.spinnerDistrict)
        progressBar = view.findViewById(R.id.progressBarNews)
        tvEmptyState = view.findViewById(R.id.tvEmptyState)
        tvEmptyStateText = tvEmptyState?.findViewById(R.id.tvEmptyStateText)
        layoutTabs = view.findViewById(R.id.layoutNewsTabs)

        recyclerView?.layoutManager = LinearLayoutManager(requireContext())
        newsAdapter = NewsAdapter()
        marketAdapter = MarketAdapter()

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        setupTabs()
        setupSpinners()

        val type = arguments?.getString("type")
        if (type != null) {
            layoutTabs?.visibility = View.GONE
            when (type) {
                "news" -> loadNewsTab()
                "schemes" -> loadSchemesTab()
                "market" -> loadMarketTab()
                else -> loadMarketTab()
            }
        } else {
            layoutTabs?.visibility = View.VISIBLE
            setActiveTab(tabMarket)
            loadMarketTab()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        fetchJob?.cancel()
        recyclerView?.adapter = null
        recyclerView = null
        tabNews = null
        tabSchemes = null
        tabMarket = null
        tvHeaderTitle = null
        tvHeaderSubtitle = null
        marketFilterLayout = null
        spinnerState = null
        spinnerDistrict = null
        progressBar = null
        tvEmptyState = null
        tvEmptyStateText = null
        layoutTabs = null
        newsAdapter = null
        marketAdapter = null
    }

    private fun setupTabs() {
        tabNews?.setOnClickListener { setActiveTab(tabNews); loadNewsTab() }
        tabSchemes?.setOnClickListener { setActiveTab(tabSchemes); loadSchemesTab() }
        tabMarket?.setOnClickListener { setActiveTab(tabMarket); loadMarketTab() }
    }

    private fun setActiveTab(activeTab: TextView?) {
        listOf(tabNews, tabSchemes, tabMarket).forEach { tab ->
            tab?.setBackgroundResource(0)
            tab?.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
        }
        activeTab?.setBackgroundResource(R.drawable.analyze_button_bg)
        activeTab?.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
    }

    private fun loadNewsTab() {
        tvHeaderTitle?.text = getString(R.string.tab_news)
        tvHeaderSubtitle?.text = getString(R.string.stay_informed)
        marketFilterLayout?.visibility = View.GONE
        tvEmptyState?.visibility = View.GONE
        recyclerView?.adapter = newsAdapter
        loadNews("agriculture farming crops India")
    }

    private fun loadSchemesTab() {
        tvHeaderTitle?.text = getString(R.string.tab_schemes)
        tvHeaderSubtitle?.text = getString(R.string.explore_schemes)
        marketFilterLayout?.visibility = View.GONE
        tvEmptyState?.visibility = View.GONE
        val adapter = SchemeAdapter()
        recyclerView?.adapter = adapter
        adapter.submitList(SchemeData.schemes)
    }

    private fun loadMarketTab() {
        tvHeaderTitle?.text = getString(R.string.tab_market)
        tvHeaderSubtitle?.text = getString(R.string.live_market_rates)
        marketFilterLayout?.visibility = View.VISIBLE
        recyclerView?.adapter = marketAdapter
        checkLocationPermissionAndDetect()
    }

    private fun setupSpinners() {
        val stateAdapter = ArrayAdapter<String>(requireContext(), android.R.layout.simple_spinner_item, LocationData.states).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerState?.adapter = stateAdapter
        spinnerState?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isUpdatingSpinners) return
                val selectedState = LocationData.states.getOrNull(position) ?: return
                spinnerUpdateCount++
                updateDistrictSpinner(selectedState)
                spinnerUpdateCount--
                if (marketFilterLayout?.visibility == View.VISIBLE) fetchMarketRates()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        spinnerDistrict?.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isUpdatingSpinners) return
                if (marketFilterLayout?.visibility == View.VISIBLE) fetchMarketRates()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun updateDistrictSpinner(state: String) {
        val districts = LocationData.districtsMap[state] ?: listOf(getString(R.string.select_district))
        val adapter = ArrayAdapter<String>(requireContext(), android.R.layout.simple_spinner_item, districts).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerDistrict?.adapter = adapter
    }

    private fun checkLocationPermissionAndDetect() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else detectLocationAndFetchMarket()
    }

    private fun detectLocationAndFetchMarket() {
        if (!isAdded) return
        try {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                fetchMarketRates()
                return
            }
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).addOnSuccessListener { location ->
                if (!isAdded || location == null) { fetchMarketRates(); return@addOnSuccessListener }
                geocodeLocationAsync(location.latitude, location.longitude) { state, district ->
                    if (!isAdded) return@geocodeLocationAsync
                    processDetectedLocation(state, district)
                }
            }.addOnFailureListener { if (isAdded) fetchMarketRates() }
        } catch (e: Exception) { fetchMarketRates() }
    }

    private fun geocodeLocationAsync(latitude: Double, longitude: Double, onResult: (String?, String?) -> Unit) {
        if (!Geocoder.isPresent()) { onResult(null, null); return }
        try {
            val geocoder = Geocoder(requireContext(), Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (addresses.isNotEmpty()) onResult(addresses[0].adminArea, addresses[0].subAdminArea ?: addresses[0].locality)
                        else onResult(null, null)
                    }
                    override fun onError(errorMessage: String?) { onResult(null, null) }
                })
            } else {
                viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        @Suppress("DEPRECATION")
                        val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                        withContext(Dispatchers.Main) { if (isAdded) { if (!addresses.isNullOrEmpty()) onResult(addresses[0].adminArea, addresses[0].subAdminArea ?: addresses[0].locality) else onResult(null, null) } }
                    } catch (e: Exception) { withContext(Dispatchers.Main) { if (isAdded) onResult(null, null) } }
                }
            }
        } catch (e: Exception) { onResult(null, null) }
    }

    private fun processDetectedLocation(detectedState: String?, detectedDistrict: String?) {
        if (!isAdded) return
        spinnerUpdateCount++
        val stateIndex = LocationData.states.indexOfFirst { it.equals(detectedState, ignoreCase = true) }
        if (stateIndex != -1) {
            spinnerState?.setSelection(stateIndex)
            val selectedState = LocationData.states[stateIndex]
            val districts = LocationData.districtsMap[selectedState] ?: listOf(getString(R.string.select_district))
            val districtAdapter = ArrayAdapter<String>(requireContext(), android.R.layout.simple_spinner_item, districts).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            spinnerDistrict?.adapter = districtAdapter
            val districtIndex = districts.indexOfFirst { it.equals(detectedDistrict, ignoreCase = true) }
            if (districtIndex != -1) spinnerDistrict?.setSelection(districtIndex)
        }
        spinnerUpdateCount--
        fetchMarketRates()
    }

    private fun fetchMarketRates() {
        if (!isAdded || marketFilterLayout?.visibility != View.VISIBLE) return
        fetchJob?.cancel()
        progressBar?.visibility = View.VISIBLE
        tvEmptyState?.visibility = View.GONE
        val selectedState = spinnerState?.selectedItem?.toString()?.trim()?.takeIf { it != "All States" && it.isNotBlank() }
        val selectedDistrict = spinnerDistrict?.selectedItem?.toString()?.trim()?.takeIf { it != "All Districts" && it.isNotBlank() }
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { MarketRetrofitInstance.getInstance(requireContext()).api.getMarketRates(state = selectedState, district = selectedDistrict) }
                if (!isAdded) return@launch
                progressBar?.visibility = View.GONE
                if (response.isSuccessful) {
                    val records = response.body()?.records ?: emptyList()
                    if (records.isNotEmpty()) {
                        marketAdapter?.submitList(records)
                        tvEmptyState?.visibility = View.GONE
                    } else showEmptyState(getString(R.string.no_data_available))
                } else showEmptyState(getString(R.string.error_load_failed))
            } catch (e: Exception) { if (isAdded) { progressBar?.visibility = View.GONE; showEmptyState(getString(R.string.connection_failed)) } }
        }
    }

    private fun loadNews(query: String) {
        if (!isAdded) return
        fetchJob?.cancel()
        progressBar?.visibility = View.VISIBLE
        tvEmptyState?.visibility = View.GONE
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { NewsRetrofitInstance.getInstance(requireContext()).api.getNewsByCategory(query = query) }
                if (!isAdded) return@launch
                progressBar?.visibility = View.GONE
                if (response.isSuccessful) {
                    val articles = response.body()?.articles ?: emptyList()
                    if (articles.isNotEmpty()) {
                        newsAdapter?.submitList(articles)
                        tvEmptyState?.visibility = View.GONE
                    } else showEmptyState(getString(R.string.no_data_available))
                } else showEmptyState(getString(R.string.error_load_failed))
            } catch (e: Exception) { if (isAdded) { progressBar?.visibility = View.GONE; showEmptyState(getString(R.string.connection_failed)) } }
        }
    }

    private fun showEmptyState(message: String) {
        if (!isAdded) return
        tvEmptyStateText?.text = message
        tvEmptyState?.visibility = View.VISIBLE
    }
}