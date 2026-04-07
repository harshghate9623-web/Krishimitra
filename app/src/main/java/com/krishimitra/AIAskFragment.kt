package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import io.noties.markwon.Markwon
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * AI Ask Fragment — multi-turn chatbot with Gemini API.
 */
class AIAskFragment : Fragment() {

    private var tvUserQuery: TextView? = null
    private var tvAIResponse: TextView? = null
    private var progressBar: ProgressBar? = null
    private var etCustomQuery: TextInputEditText? = null
    private var btnHomeRemedies: MaterialButton? = null
    private var btnChemicalSolution: MaterialButton? = null
    private var btnPrevention: MaterialButton? = null
    private var btnAskCustom: MaterialButton? = null
    private var scrollView: ScrollView? = null

    private lateinit var sharedViewModel: SharedFarmViewModel
    private lateinit var markwon: Markwon

    private val apiKey: String get() = BuildConfig.GEMINI_API_KEY
    private val primaryModel = "gemini-2.0-flash"
    private val fallbackModel = "gemini-2.5-flash-lite"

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

    private var activeCall: Call? = null
    private val conversationHistory = mutableListOf<Pair<String, String>>()

    private val systemContext: String
        get() {
            val langName = when (sharedViewModel.currentLanguageCode) {
                "hi" -> "Hindi"
                "mr" -> "Marathi"
                else -> "English"
            }
            return "You are KrishiMitra, an expert senior agricultural advisor for Indian farmers. " +
                    "Always respond in $langName language."
        }

    private val detectedDisease: String?
        get() = arguments?.getString("detected_disease")?.trim()?.ifBlank { null }

    private val TAG = "AIAskFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_ai_ask, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        sharedViewModel = ViewModelProvider(requireActivity())[SharedFarmViewModel::class.java]
        markwon = Markwon.create(requireContext())

        tvUserQuery = view.findViewById(R.id.tvUserQuery)
        tvAIResponse = view.findViewById(R.id.tvAIResponse)
        progressBar = view.findViewById(R.id.progressBarAI)
        etCustomQuery = view.findViewById(R.id.etCustomQuery)
        btnHomeRemedies = view.findViewById(R.id.btnHomeRemedies)
        btnChemicalSolution = view.findViewById(R.id.btnChemicalSolution)
        btnPrevention = view.findViewById(R.id.btnPrevention)
        btnAskCustom = view.findViewById(R.id.btnAskCustom)
        scrollView = view.findViewById(R.id.scrollViewAIAsk)

        if (apiKey.isBlank()) {
            tvUserQuery?.text = getString(R.string.error_configuration)
            tvAIResponse?.text = getString(R.string.error_gemini_api_key_missing)
            setQuickActionButtonsEnabled(false)
            return
        }

        setupInitialState()
        setupClickListeners()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        activeCall?.cancel()
        activeCall = null
        tvUserQuery = null
        tvAIResponse = null
        progressBar = null
        etCustomQuery = null
        btnHomeRemedies = null
        btnChemicalSolution = null
        btnPrevention = null
        btnAskCustom = null
        scrollView = null
    }

    private fun setupInitialState() {
        val disease = detectedDisease
        if (disease != null) {
            tvUserQuery?.text = getString(R.string.detected_disease_label, disease)
            setQuickActionButtonsEnabled(true)
            askGemini("Diagnosis for $disease.")
        } else {
            tvUserQuery?.text = getString(R.string.ai_advisor_card_title)
            tvAIResponse?.text = getString(R.string.ai_advisor_desc)
            setQuickActionButtonsEnabled(false)
        }
    }

    private fun setupClickListeners() {
        btnHomeRemedies?.setOnClickListener {
            val d = detectedDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            askGemini("Home remedies for $d.")
        }
        btnChemicalSolution?.setOnClickListener {
            val d = detectedDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            askGemini("Chemical solution for $d.")
        }
        btnPrevention?.setOnClickListener {
            val d = detectedDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            askGemini("Prevention for $d.")
        }
        btnAskCustom?.setOnClickListener { submitCustomQuery() }
        etCustomQuery?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitCustomQuery()
                true
            } else false
        }
    }

    private fun submitCustomQuery() {
        val query = etCustomQuery?.text?.toString()?.trim() ?: return
        if (query.isEmpty()) {
            Toast.makeText(context, getString(R.string.error_enter_question), Toast.LENGTH_SHORT).show()
            return
        }
        tvUserQuery?.text = query
        val imm = ContextCompat.getSystemService(requireContext(), InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(etCustomQuery?.windowToken, 0)
        etCustomQuery?.text?.clear()
        askGemini(query)
    }

    private fun showNoDiseaseToast() {
        Toast.makeText(context, getString(R.string.analyze_first_msg), Toast.LENGTH_SHORT).show()
    }

    private fun askGemini(prompt: String, useFallback: Boolean = false) {
        if (!isAdded || apiKey.isBlank()) return
        activeCall?.cancel()
        val model = if (useFallback) fallbackModel else primaryModel
        showLoading(true)

        val contentsArray = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", systemContext)))
            })
            put(JSONObject().apply {
                put("role", "model")
                put("parts", JSONArray().put(JSONObject().put("text", "Understood.")))
            })
            conversationHistory.forEach { (role, content) ->
                put(JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", content)))
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1/models/$model:generateContent?key=$apiKey"
        val requestJson = JSONObject().apply {
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("maxOutputTokens", 1024)
                put("temperature", 0.7)
            })
        }
        val requestBody = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(url).addHeader("Content-Type", "application/json").post(requestBody).build()
        val call = client.newCall(request)
        activeCall = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (call.isCanceled()) return
                activity?.runOnUiThread { if (isAdded) { showLoading(false); tvAIResponse?.text = getString(R.string.connection_failed) } }
            }
            override fun onResponse(call: Call, response: Response) {
                if (call.isCanceled()) return
                val body = response.body?.string()
                when {
                    response.isSuccessful && body != null -> {
                        try {
                            val text = JSONObject(body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
                            conversationHistory.add("user" to prompt)
                            conversationHistory.add("model" to text)
                            if (conversationHistory.size > 20) conversationHistory.subList(0, 2).clear()
                            activity?.runOnUiThread {
                                if (isAdded) {
                                    showLoading(false)
                                    tvAIResponse?.let { markwon.setMarkdown(it, text) }
                                    scrollView?.post { scrollView?.fullScroll(ScrollView.FOCUS_DOWN) }
                                }
                            }
                        } catch (e: Exception) { activity?.runOnUiThread { if (isAdded) { showLoading(false); tvAIResponse?.text = getString(R.string.error_load_failed) } } }
                    }
                    response.code == 429 -> activity?.runOnUiThread { if (!useFallback) askGemini(prompt, true) else { showLoading(false); tvAIResponse?.text = getString(R.string.error_api_quota_exceeded) } }
                    else -> activity?.runOnUiThread { if (isAdded) { showLoading(false); tvAIResponse?.text = getString(R.string.connection_failed) } }
                }
            }
        })
    }

    private fun showLoading(show: Boolean) {
        if (!isAdded) return
        progressBar?.visibility = if (show) View.VISIBLE else View.GONE
        tvAIResponse?.visibility = if (show) View.GONE else View.VISIBLE
    }

    private fun setQuickActionButtonsEnabled(enabled: Boolean) {
        btnHomeRemedies?.isEnabled = enabled
        btnChemicalSolution?.isEnabled = enabled
        btnPrevention?.isEnabled = enabled
    }
}