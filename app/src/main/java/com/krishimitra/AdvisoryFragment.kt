package com.krishimitra

import android.content.Context
import android.graphics.Paint
import android.location.Geocoder
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import com.krishimitra.data.remote.weather.RetrofitInstance
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

// ═════════════════════════════════════════════════════════════════════════════
// DATA MODELS
// ═════════════════════════════════════════════════════════════════════════════

data class AdvisoryPlan(
    val cropName: String,
    var totalSteps: Int,
    var expectedYield: String,
    var currentProgress: Int,
    var currentPhase: String,
    val tasks: MutableList<AdvisoryStep>
)

data class AdvisoryStep(
    val id: Int,
    var title: String,
    var details: String,
    var prescription: String? = null,
    var note: String? = null,
    var amount: String? = null,
    var isCompleted: Boolean = false,
    val weight: Int = 1
)

data class FarmContext(
    val id: Long,
    val name: String,
    val location: String,
    val crop: String,
    val soilN: Int,
    val soilP: Int,
    val soilK: Int,
    var plan: AdvisoryPlan,
    val chatHistory: MutableList<Pair<String, String>> = mutableListOf(),
    var weatherInfo: String = "Unknown",
    var isPlanReady: Boolean = false,
    var isGenerating: Boolean = false,
    val size: String = "",
    var startDate: String? = null,
    var historySaved: Boolean = false
)

// ═════════════════════════════════════════════════════════════════════════════
// VIEWMODEL
// ═════════════════════════════════════════════════════════════════════════════

class AdvisoryViewModel : ViewModel() {
    val farms = mutableListOf<FarmContext>()
    var selectedFarmIndex: Int = -1
    var isInitialized = false
    var currentFarm: String = ""
    val farmData = mutableMapOf<String, FarmContext>()
}

// ═════════════════════════════════════════════════════════════════════════════
// FRAGMENT
// ═════════════════════════════════════════════════════════════════════════════

class AdvisoryFragment : Fragment() {

    private var taskListContainer: LinearLayout? = null
    private var tvCropName: TextView? = null
    private var tvProgressValue: TextView? = null
    private var tvPlanMetrics: TextView? = null
    private var tvPhaseTitle: TextView? = null
    private var etMessage: EditText? = null
    private var btnSendCard: MaterialCardView? = null
    private var circularProgressBar: ProgressBar? = null
    private var farmSelector: AutoCompleteTextView? = null
    private var progressBarsContainer: LinearLayout? = null
    private var layoutPlanLoading: LinearLayout? = null
    private var tvAdvisorResponse: TextView? = null
    private var chatResponseCard: MaterialCardView? = null
    private var pbChatLoading: ProgressBar? = null

    private lateinit var markwon: Markwon
    private lateinit var sharedViewModel: SharedFarmViewModel

    private val client: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
            else HttpLoggingInterceptor.Level.NONE
        }
        OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private var activeCall: okhttp3.Call? = null

    private val groqApiKey: String get() = BuildConfig.GROQ_API_KEY
    private val weatherApiKey: String get() = BuildConfig.WEATHER_API_KEY
    private val primaryModel = "llama-3.3-70b-versatile"
    private val fallbackModel = "llama-3.1-8b-instant"

    private lateinit var viewModel: AdvisoryViewModel

    private val systemContextAdvisory: String
        get() {
            val langName = when (sharedViewModel.currentLanguageCode) {
                "hi" -> "Hindi"
                "mr" -> "Marathi"
                else -> "English"
            }
            return "You are KrishiMitra, a highly efficient senior agricultural advisor. " +
                    "Your goal is to provide ONLY essential agricultural advice and technical instructions. " +
                    "STRICT RULE: Do NOT use any introductory phrases, greetings, or conversational filler. " +
                    "Do NOT say 'Certainly', 'I understand', 'Here is the information', 'Let's delve into', etc. " +
                    "Start your response immediately with the direct answer or the first step of the instructions. " +
                    "Keep answers practical, technical, and concise. " +
                    "IMPORTANT: Always respond in $langName language."
        }

    private val TAG = "AdvisoryFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_advisory, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[AdvisoryViewModel::class.java]
        sharedViewModel = ViewModelProvider(requireActivity())[SharedFarmViewModel::class.java]

        markwon = Markwon.create(requireContext())

        taskListContainer = view.findViewById(R.id.taskListContainer)
        tvCropName = view.findViewById(R.id.tvCropDetailsAdvisory)
        tvProgressValue = view.findViewById(R.id.tvProgressValue)
        tvPlanMetrics = view.findViewById(R.id.tvPlanMetrics)
        tvPhaseTitle = view.findViewById(R.id.tvPhaseTitle)
        etMessage = view.findViewById(R.id.etAdvisoryMessage)
        btnSendCard = view.findViewById(R.id.btnSendMessage)
        circularProgressBar = view.findViewById(R.id.progressBarAdvisory)
        farmSelector = view.findViewById(R.id.farmSelector)
        progressBarsContainer = view.findViewById(R.id.progressBarsContainer)
        layoutPlanLoading = view.findViewById(R.id.layoutPlanLoading)
        tvAdvisorResponse = view.findViewById(R.id.tvAdvisorResponse)
        chatResponseCard = view.findViewById(R.id.chatResponseCard)
        pbChatLoading = view.findViewById(R.id.pbChatLoading)

        if (groqApiKey.isBlank()) {
            showError(getString(R.string.error_gemini_api_key_missing))
            return
        }

        fetchFarmsAndSetup()

        btnSendCard?.setOnClickListener { sendAdvisorQuery() }
        etMessage?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendAdvisorQuery()
                true
            } else false
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded && !viewModel.isInitialized) {
            // ViewModel was invalidated (e.g. crop changed in Profile) — re-fetch
            fetchFarmsAndSetup()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        activeCall?.cancel()
        activeCall = null

        taskListContainer = null
        tvCropName = null
        tvProgressValue = null
        tvPlanMetrics = null
        tvPhaseTitle = null
        etMessage = null
        btnSendCard = null
        circularProgressBar = null
        farmSelector = null
        progressBarsContainer = null
        layoutPlanLoading = null
        tvAdvisorResponse = null
        chatResponseCard = null
        pbChatLoading = null
    }

    private fun sendAdvisorQuery() {
        val query = etMessage?.text?.toString()?.trim() ?: return
        if (query.isNotEmpty()) {
            askAdvisor(query, showUserMessage = true)
            etMessage?.text?.clear()
        }
    }

    private fun fetchFarmsAndSetup() {
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        if (uid == -1L) return

        RetrofitClient.api.getUserFarms(uid)
            .enqueue(object : Callback<List<FarmResponse>> {
                override fun onResponse(call: Call<List<FarmResponse>>, response: Response<List<FarmResponse>>) {
                    if (!isAdded) return
                    val userFarms = response.body()
                    if (!response.isSuccessful || userFarms == null || userFarms.isEmpty()) {
                        showError(getString(R.string.error_no_farms))
                        return
                    }

                    val newFarms = mutableListOf<FarmContext>()
                    val oldFarmData = viewModel.farmData.toMap()
                    viewModel.farmData.clear()

                    userFarms.forEach { farm ->
                        val name = farm.name
                        val crop = farm.currentCrop
                        val location = farm.location
                        val soilN = farm.soilN.toInt()
                        val soilP = farm.soilP.toInt()
                        val soilK = farm.soilK.toInt()
                        val progress = farm.progress
                        val farmId = farm.id
                        val size = farm.size

                        val existing = oldFarmData[name]
                        val ctx = if (existing != null && existing.crop == crop) {
                            existing
                        } else {
                            FarmContext(farmId, name, location, crop, soilN, soilP, soilK, getEmptyPlan(crop), size = size)
                        }
                        ctx.plan.currentProgress = progress
                        // If backend already reports 100%, mark history as saved to prevent duplicates
                        if (progress >= 100) ctx.historySaved = true
                        newFarms.add(ctx)
                        viewModel.farmData[name] = ctx
                    }

                    viewModel.farms.clear()
                    viewModel.farms.addAll(newFarms)

                    if (viewModel.selectedFarmIndex == -1 || viewModel.selectedFarmIndex >= viewModel.farms.size) {
                        val savedIndex = viewModel.farms.indexOfFirst { it.name == viewModel.currentFarm }
                        viewModel.selectedFarmIndex = if (savedIndex != -1) savedIndex else 0
                    }
                    viewModel.isInitialized = true

                    setupFarmSelector()
                    loadFarmByIndex(viewModel.selectedFarmIndex)
                }

                override fun onFailure(call: Call<List<FarmResponse>>, t: Throwable) {
                    if (isAdded) showError(getString(R.string.error_load_failed))
                }
            })
    }

    private fun loadFarmByIndex(index: Int) {
        if (!isAdded || index < 0 || index >= viewModel.farms.size) return
        viewModel.selectedFarmIndex = index
        val ctx = viewModel.farms[index]
        viewModel.currentFarm = ctx.name
        tvCropName?.text = ctx.crop

        // Reset plan only if the crop has actually changed
        if (ctx.plan.cropName.lowercase() != ctx.crop.lowercase()) {
            ctx.isPlanReady = false
            ctx.isGenerating = false
            ctx.plan = getEmptyPlan(ctx.crop)
            ctx.chatHistory.clear()
            ctx.startDate = null
            ctx.historySaved = false
            // Clear saved task state for this farm since crop changed
            clearSavedTasks(ctx.id)
        }

        if (ctx.chatHistory.isEmpty()) {
            tvAdvisorResponse?.text = ""
            tvAdvisorResponse?.visibility = View.GONE
            chatResponseCard?.visibility = View.GONE
        } else {
            renderHistoryToUI(ctx)
        }

        when {
            ctx.isPlanReady -> {
                // Plan already loaded — just restore task states and show UI
                restoreTaskCompletionFromPrefs(ctx)
                showLoading(false)
                updateUI(ctx.plan)
            }
            ctx.isGenerating -> showLoading(true)
            else -> {
                // First time for this farm — generate plan
                activeCall?.cancel()
                showLoading(true)
                ctx.isGenerating = true
                if (ctx.startDate == null) {
                    ctx.startDate = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date())
                }
                fetchWeatherAndGeneratePlan(ctx)
            }
        }
    }

    private fun fetchWeatherAndGeneratePlan(ctx: FarmContext) {
        if (ctx.location.isBlank()) {
            generateInitialAIPlan(ctx)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val addresses = withContext(Dispatchers.IO) {
                    val geocoder = Geocoder(requireContext(), Locale.getDefault())
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(ctx.location, 1)
                }
                if (addresses.isNullOrEmpty()) {
                    generateInitialAIPlan(ctx)
                    return@launch
                }
                val response = withContext(Dispatchers.IO) {
                    RetrofitInstance.api.getWeather(addresses[0].latitude, addresses[0].longitude, weatherApiKey)
                }
                if (response.isSuccessful) {
                    response.body()?.let { w ->
                        ctx.weatherInfo = "${w.main.temp}°C, ${w.weather.firstOrNull()?.main ?: "N/A"}, Humidity: ${w.main.humidity}%"
                    }
                }
                generateInitialAIPlan(ctx)
            } catch (e: Exception) {
                generateInitialAIPlan(ctx)
            }
        }
    }

    private fun generateInitialAIPlan(ctx: FarmContext, useFallback: Boolean = false) {
        val langName = when (sharedViewModel.currentLanguageCode) {
            "hi" -> "Hindi"
            "mr" -> "Marathi"
            else -> "English"
        }
        val prompt = """
            Create a COMPREHENSIVE, detailed, and highly specific 8-step agricultural task guide for growing ${ctx.crop}.
            FARM CONTEXT:
            - Soil NPK: N=${ctx.soilN}, P=${ctx.soilP}, K=${ctx.soilK}
            - Weather: ${ctx.weatherInfo}
            - Location: ${ctx.location.ifBlank { "India" }}
            MANDATORY REQUIREMENT: You MUST generate EXACTLY 8 distinct, actionable tasks. 
            Respond ONLY with a valid JSON object. 
            Ensure all content within the JSON is in $langName language.
            {
              "expectedYield": "...",
              "phase": "...",
              "tasks": [
                { "title": "Step 1: ...", "details": "...", "prescription": "...", "amount": "...", "note": "...", "weight": 3 },
                ... 8 tasks total ...
              ]
            }
        """.trimIndent()

        val messagesArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", "You are a professional agricultural JSON data generator. Answer in $langName.")
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            })
        }

        askGroqWithMessages(messagesArray, lowTemp = true, useFallback = useFallback,
            on429 = {
                activity?.runOnUiThread {
                    if (!useFallback) generateInitialAIPlan(ctx, true)
                    else {
                        ctx.isGenerating = false
                        if (isAdded) showError(getString(R.string.error_api_quota_exceeded))
                    }
                }
            },
            onError = { code, msg ->
                activity?.runOnUiThread {
                    ctx.isGenerating = false
                    if (isAdded) showError(getString(R.string.error_load_failed))
                }
            },
            onResult = { response ->
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    parsePlanResponse(ctx, response, useFallback)
                }
            }
        )
    }

    private fun parsePlanResponse(ctx: FarmContext, response: String, useFallback: Boolean) {
        try {
            val startIndex = response.indexOf("{")
            val endIndex = response.lastIndexOf("}")
            if (startIndex == -1 || endIndex == -1) throw Exception("Invalid JSON")
            val planJson = JSONObject(response.substring(startIndex, endIndex + 1))
            val tasksJson = planJson.getJSONArray("tasks")
            val tasks = mutableListOf<AdvisoryStep>()
            for (i in 0 until tasksJson.length()) {
                val t = tasksJson.getJSONObject(i)
                tasks.add(AdvisoryStep(i + 1, t.optString("title"), t.optString("details"),
                    t.optString("prescription").takeIf { it.isNotBlank() && it != "null" },
                    t.optString("note").takeIf { it.isNotBlank() && it != "null" },
                    t.optString("amount").takeIf { it.isNotBlank() && it != "null" },
                    false, t.optInt("weight", 1).coerceIn(1, 5)))
            }
            val savedProgress = ctx.plan.currentProgress
            ctx.plan = AdvisoryPlan(ctx.crop, tasks.size, planJson.optString("expectedYield", "N/A"), savedProgress, planJson.optString("phase", "Active"), tasks)
            ctx.isPlanReady = true
            ctx.isGenerating = false
            // Restore from SharedPreferences (ID-based, survives app restarts)
            restoreTaskCompletionFromPrefs(ctx)
            // Recalculate progress based on actual restored state
            recalculateAndSyncProgress(ctx.plan)
            if (ctx.name == viewModel.currentFarm) {
                showLoading(false)
                updateUI(ctx.plan)
            }
        } catch (e: Exception) {
            if (!useFallback) generateInitialAIPlan(ctx, true)
            else {
                ctx.isGenerating = false
                showError(getString(R.string.error_load_failed))
            }
        }
    }

    private fun setupFarmSelector() {
        if (!isAdded) return
        val names = viewModel.farms.map { "${it.name} (${it.crop})" }.toTypedArray()
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, names)
        farmSelector?.setAdapter(adapter)
        if (viewModel.selectedFarmIndex != -1 && viewModel.selectedFarmIndex < names.size) {
            farmSelector?.setText(names[viewModel.selectedFarmIndex], false)
        }
        farmSelector?.setOnItemClickListener { _, _, pos, _ ->
            if (pos != viewModel.selectedFarmIndex) loadFarmByIndex(pos)
        }
    }

    private fun askAdvisor(query: String, showUserMessage: Boolean = true, useFallback: Boolean = false) {
        val ctx = viewModel.farms.getOrNull(viewModel.selectedFarmIndex) ?: return
        if (!useFallback && showUserMessage) {
            ctx.chatHistory.add("user" to query)
            renderHistoryToUI(ctx)
        }
        val messagesArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemContextAdvisory)
            })
            ctx.chatHistory.forEach { (r, c) ->
                val groqRole = if (r == "model") "assistant" else r
                put(JSONObject().apply {
                    put("role", groqRole)
                    put("content", c)
                })
            }
            if (!showUserMessage) {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", query)
                })
            }
        }

        activity?.runOnUiThread {
            pbChatLoading?.visibility = View.VISIBLE
            chatResponseCard?.visibility = View.VISIBLE
            view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.post {
                view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.fullScroll(View.FOCUS_DOWN)
            }
        }

        askGroqWithMessages(messagesArray, lowTemp = false, useFallback = useFallback,
            on429 = { activity?.runOnUiThread { pbChatLoading?.visibility = View.GONE; if (!useFallback) askAdvisor(query, showUserMessage, true) } },
            onError = { code, msg -> activity?.runOnUiThread { pbChatLoading?.visibility = View.GONE; appendSystemMessage("Error $code") } },
            onResult = { text ->
                activity?.runOnUiThread {
                    pbChatLoading?.visibility = View.GONE
                    if (!showUserMessage) ctx.chatHistory.add("user" to query)
                    ctx.chatHistory.add("model" to text)
                    renderHistoryToUI(ctx)
                }
            }
        )
    }

    private fun renderHistoryToUI(ctx: FarmContext) {
        if (!isAdded) return
        val historyMarkdown = ctx.chatHistory.joinToString("\n\n") { (role, text) ->
            "**${if (role == "user") getString(R.string.label_your_query) else getString(R.string.label_krishimitra_ai)}**: $text"
        }
        tvAdvisorResponse?.let {
            markwon.setMarkdown(it, historyMarkdown)
            it.visibility = if (historyMarkdown.isNotBlank()) View.VISIBLE else View.GONE
        }
        val isChatActive = ctx.chatHistory.isNotEmpty() || pbChatLoading?.visibility == View.VISIBLE
        chatResponseCard?.visibility = if (isChatActive) View.VISIBLE else View.GONE
        view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.post {
            view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun appendSystemMessage(msg: String) {
        if (!isAdded) return
        val current = tvAdvisorResponse?.text?.toString() ?: ""
        val newText = if (current.isBlank()) "**System**: $msg" else "$current\n\n**System**: $msg"
        tvAdvisorResponse?.let {
            markwon.setMarkdown(it, newText)
            it.visibility = View.VISIBLE
        }
        chatResponseCard?.visibility = View.VISIBLE
        pbChatLoading?.visibility = View.GONE
    }

    private fun askGroqWithMessages(messages: JSONArray, lowTemp: Boolean, useFallback: Boolean, on429: () -> Unit, onError: (Int, String?) -> Unit, onResult: (String) -> Unit) {
        if (groqApiKey.isBlank()) return
        val model = if (useFallback) fallbackModel else primaryModel
        val url = "https://api.groq.com/openai/v1/chat/completions"
        val requestJson = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("max_tokens", 2048)
            put("temperature", if (lowTemp) 0.1 else 0.7)
        }
        val requestBody = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Bearer $groqApiKey")
            .post(requestBody)
            .build()
        val call: okhttp3.Call = client.newCall(request)
        activeCall = call
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) { if (call.isCanceled()) return; activity?.runOnUiThread { onError(-1, e.message) } }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                if (call.isCanceled()) return
                val body = response.body?.string()
                when {
                    response.isSuccessful && body != null -> {
                        try {
                            val text = JSONObject(body)
                                .getJSONArray("choices")
                                .getJSONObject(0)
                                .getJSONObject("message")
                                .getString("content")
                                .trim()
                            onResult(text)
                        } catch (e: Exception) {
                            Log.e(TAG, "Parse error: ${e.message}, body: $body")
                            activity?.runOnUiThread { onError(200, "Parse Error") }
                        }
                    }
                    response.code == 429 -> on429()
                    else -> {
                        Log.e(TAG, "HTTP ${response.code}: $body")
                        activity?.runOnUiThread { onError(response.code, "HTTP Error") }
                    }
                }
            }
        })
    }

    private fun updateUI(plan: AdvisoryPlan) {
        if (!isAdded) return
        tvCropName?.text = plan.cropName
        tvPlanMetrics?.text = getString(R.string.plan_metrics_format, plan.totalSteps, plan.expectedYield)
        tvPhaseTitle?.text = plan.currentPhase
        tvProgressValue?.text = getString(R.string.progress_percent_format, plan.currentProgress)
        circularProgressBar?.progress = plan.currentProgress
        updateSegmentedProgressBar(plan)
        taskListContainer?.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        plan.tasks.forEach { task ->
            val v = inflater.inflate(R.layout.item_advisory_task, taskListContainer, false)
            val tvTitle = v.findViewById<TextView>(R.id.tvTaskTitle)
            tvTitle.text = task.title
            if (task.isCompleted) tvTitle.paintFlags = tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            v.findViewById<TextView>(R.id.tvTaskDetails).text = task.details
            val cb = v.findViewById<CheckBox>(R.id.cbTaskStatus)
            cb.setOnCheckedChangeListener(null)
            cb.isChecked = task.isCompleted
            cb.setOnCheckedChangeListener { _, isChecked ->
                task.isCompleted = isChecked
                val ctx = viewModel.farms.getOrNull(viewModel.selectedFarmIndex)
                if (ctx != null) saveCompletedTasks(ctx)
                recalculateAndSyncProgress(plan)
                updateUI(plan)
            }
            v.findViewById<View>(R.id.prescriptionCard).visibility = if (!task.prescription.isNullOrBlank()) View.VISIBLE else View.GONE
            v.findViewById<TextView>(R.id.tvPrescription).text = getString(R.string.label_prescription, task.prescription ?: "")
            v.findViewById<TextView>(R.id.tvAmount).text = getString(R.string.label_amount, task.amount ?: "N/A")
            v.findViewById<TextView>(R.id.tvTaskNote).apply {
                visibility = if (!task.note.isNullOrBlank()) View.VISIBLE else View.GONE
                text = getString(R.string.label_tip, task.note ?: "")
            }
            v.findViewById<Button>(R.id.btnReadMore).setOnClickListener {
                val d = "Provide a deep-dive technical guide and detailed instructions for the task: '${task.title}' in the context of growing ${plan.cropName} at ${plan.currentPhase} phase. Focus on best practices and precision."
                askAdvisor(d, false)
                scrollToChat()
            }
            v.findViewById<Button>(R.id.btnAlternative).setOnClickListener {
                val d = "The user is looking for an alternative way to perform: '${task.title}'. Based on the crop (${plan.cropName}) and NPK context, suggest a direct, actionable alternative agricultural method or material. Skip greetings."
                askAdvisor(d, false)
                scrollToChat()
            }
            v.alpha = if (task.isCompleted) 0.6f else 1.0f
            taskListContainer?.addView(v)
        }
    }

    private fun updateSegmentedProgressBar(plan: AdvisoryPlan) {
        if (!isAdded) return
        progressBarsContainer?.removeAllViews()
        val h = resources.getDimensionPixelSize(R.dimen.progress_segment_height)
        plan.tasks.forEach { task ->
            progressBarsContainer?.addView(View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(0, h, task.weight.toFloat()).apply { setMargins(0, 0, 4, 0) }
                setBackgroundResource(if (task.isCompleted) R.drawable.analyze_button_bg else android.R.color.darker_gray)
                alpha = if (task.isCompleted) 1.0f else 0.3f
            })
        }
    }

    private fun scrollToChat() {
        view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.post {
            view?.findViewById<NestedScrollView>(R.id.scrollViewAdvisory)?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun showLoading(show: Boolean) {
        if (isAdded) {
            layoutPlanLoading?.visibility = if (show) View.VISIBLE else View.GONE
            taskListContainer?.visibility = if (show) View.GONE else View.VISIBLE
        }
    }

    private fun showError(msg: String) {
        if (!isAdded) return
        showLoading(false)
        tvPhaseTitle?.text = getString(R.string.advisory_badge_normal)
        taskListContainer?.apply {
            removeAllViews()
            addView(TextView(context).apply { text = msg; setPadding(16, 16, 16, 16) })
            addView(Button(context).apply { text = getString(R.string.retry); setOnClickListener { fetchFarmsAndSetup() } })
        }
    }

    // ── Task Persistence via SharedPreferences ────────────────────────────────

    private fun taskPrefsKey(farmId: Long) = "advisory_tasks_$farmId"

    /** Save the set of completed task IDs for a farm to SharedPreferences. */
    private fun saveCompletedTasks(ctx: FarmContext) {
        if (!isAdded) return
        val completedIds = ctx.plan.tasks.filter { it.isCompleted }.map { it.id }.toSet()
        requireContext()
            .getSharedPreferences("AdvisoryTasks", Context.MODE_PRIVATE)
            .edit()
            .putStringSet(taskPrefsKey(ctx.id), completedIds.map { it.toString() }.toSet())
            .apply()
    }

    /** Restore completed tasks from SharedPreferences into the plan's task list. */
    private fun restoreTaskCompletionFromPrefs(ctx: FarmContext) {
        if (!isAdded) return
        val savedIds = requireContext()
            .getSharedPreferences("AdvisoryTasks", Context.MODE_PRIVATE)
            .getStringSet(taskPrefsKey(ctx.id), emptySet()) ?: emptySet()
        ctx.plan.tasks.forEach { task ->
            task.isCompleted = task.id.toString() in savedIds
        }
    }

    /** Clear saved task state for a farm (called when crop changes). */
    private fun clearSavedTasks(farmId: Long) {
        if (!isAdded) return
        requireContext()
            .getSharedPreferences("AdvisoryTasks", Context.MODE_PRIVATE)
            .edit()
            .remove(taskPrefsKey(farmId))
            .apply()
    }

    private fun restoreTaskCompletion(plan: AdvisoryPlan, progress: Int) {
        val total = plan.tasks.sumOf { it.weight }.toFloat()
        var current = 0f
        val target = (progress / 100f) * total
        plan.tasks.forEach { task ->
            if (current + task.weight <= target + 0.1f) {
                task.isCompleted = true
                current += task.weight
            } else return
        }
    }

    private fun recalculateAndSyncProgress(plan: AdvisoryPlan) {
        val total = plan.tasks.sumOf { it.weight }
        val done = plan.tasks.filter { it.isCompleted }.sumOf { it.weight }
        plan.currentProgress = if (total > 0) ((done.toFloat() / total) * 100).toInt() else 0
        
        val farm = viewModel.farms.getOrNull(viewModel.selectedFarmIndex) ?: return

        Log.d(TAG, "Progress: ${plan.currentProgress}% for ${farm.crop} (done=$done, total=$total, historySaved=${farm.historySaved})")

        // Sync progress to backend (fire and forget)
        RetrofitClient.api.updateFarm(
            farm.id,
            FarmUpdateRequest(
                name = farm.name,
                size = farm.size,
                location = farm.location,
                currentCrop = farm.crop,
                soilN = farm.soilN.toDouble(),
                soilP = farm.soilP.toDouble(),
                soilK = farm.soilK.toDouble(),
                progress = plan.currentProgress
            )
        ).enqueue(object : Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) {
                Log.d(TAG, "updateFarm response: ${response.code()}")
            }
            override fun onFailure(call: Call<String>, t: Throwable) {
                Log.e(TAG, "updateFarm failed", t)
            }
        })

        // Save to farm history DIRECTLY when 100% — not inside callback
        if (plan.currentProgress == 100 && !farm.historySaved) {
            farm.historySaved = true
            saveToFarmHistory(farm, plan)
        }
    }

    private fun saveToFarmHistory(farm: FarmContext, plan: AdvisoryPlan) {
        if (!isAdded) {
            Log.w(TAG, "saveToFarmHistory: Fragment not added")
            return
        }
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        if (uid == -1L) {
            Log.w(TAG, "saveToFarmHistory: No uid")
            return
        }

        val completedDate = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date())
        val dateRange = if (farm.startDate != null) "${farm.startDate} - $completedDate" else completedDate

        Log.d(TAG, "Saving farm history: farm=${farm.name}, crop=${plan.cropName}, dates=$dateRange, uid=$uid")

        val historyItem = FarmHistoryItem(
            farmName = farm.name,
            cropName = plan.cropName,
            estimatedYield = plan.expectedYield,
            completedDate = dateRange,
            farmSize = farm.size
        )

        RetrofitClient.api.addFarmHistory(uid, historyItem).enqueue(object : Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) {
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    if (response.isSuccessful) {
                        Log.d(TAG, "✅ Farm history saved: ${response.body()}")
                        Toast.makeText(requireContext(), "🎉 Advisory complete! Saved to Farm History.", Toast.LENGTH_LONG).show()
                    } else {
                        val err = response.errorBody()?.string()
                        Log.e(TAG, "❌ Farm history failed: HTTP ${response.code()}, $err")
                        Toast.makeText(requireContext(), "Failed to save history: ${response.code()}", Toast.LENGTH_LONG).show()
                        farm.historySaved = false
                    }
                }
            }
            override fun onFailure(call: Call<String>, t: Throwable) {
                Log.e(TAG, "❌ Farm history network error", t)
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    Toast.makeText(requireContext(), "Network error saving history: ${t.message}", Toast.LENGTH_LONG).show()
                    farm.historySaved = false
                }
            }
        })
    }

    companion object {
        fun getEmptyPlan(crop: String) = AdvisoryPlan(crop, 0, "...", 0, "Initializing...", mutableListOf())
    }
}