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
 * AI Ask Fragment — multi-turn chatbot with Groq API (OpenAI-compatible).
 */
class AIAskFragment : Fragment() {

    private var rvChatHistory: androidx.recyclerview.widget.RecyclerView? = null
    private var btnBack: android.widget.ImageView? = null
    private var progressBar: ProgressBar? = null
    private var etCustomQuery: TextInputEditText? = null
    private var btnHomeRemedies: TextView? = null
    private var btnChemicalSolution: TextView? = null
    private var btnPrevention: TextView? = null
    private var btnAskCustom: android.widget.ImageView? = null
    
    private lateinit var chatAdapter: ChatAdapter

    private lateinit var sharedViewModel: SharedFarmViewModel
    private lateinit var markwon: Markwon

    private val apiKey: String get() = BuildConfig.GROQ_API_KEY
    private val primaryModel = "llama-3.3-70b-versatile"
    private val fallbackModel = "llama-3.1-8b-instant"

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

    private var activeDisease: String? = null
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

        rvChatHistory = view.findViewById(R.id.rvChatHistory)
        btnBack = view.findViewById(R.id.btnBack)
        progressBar = view.findViewById(R.id.progressBarAI)
        etCustomQuery = view.findViewById(R.id.etCustomQuery)
        btnHomeRemedies = view.findViewById(R.id.btnHomeRemedies)
        btnChemicalSolution = view.findViewById(R.id.btnChemicalSolution)
        btnPrevention = view.findViewById(R.id.btnPrevention)
        btnAskCustom = view.findViewById(R.id.btnAskCustom)

        chatAdapter = ChatAdapter(markwon)
        rvChatHistory?.adapter = chatAdapter

        btnBack?.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        if (apiKey.isBlank()) {
            chatAdapter.addMessage(ChatMessage("model", getString(R.string.error_gemini_api_key_missing)))
            setQuickActionButtonsEnabled(false)
            return
        }

        setupInitialState()
        setupClickListeners()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            checkAndApplyPendingDisease()
        }
    }

    private fun checkAndApplyPendingDisease() {
        val pending = sharedViewModel.pendingDisease
        if (pending != null) {
            activeDisease = pending
            sharedViewModel.pendingDisease = null
            
            // Clear history and start new context for the detected disease
            conversationHistory.clear()
            chatAdapter.clearMessages()
            
            val q = getString(R.string.detected_disease_label, pending)
            chatAdapter.addMessage(ChatMessage("user", q))
            setQuickActionButtonsEnabled(true)
            askGroq("Diagnosis and detailed information for $pending. Also suggest immediate prevention and treatment.")
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        activeCall?.cancel()
        activeCall = null
        rvChatHistory?.adapter = null
        rvChatHistory = null
        btnBack = null
        progressBar = null
        etCustomQuery = null
        btnHomeRemedies = null
        btnChemicalSolution = null
        btnPrevention = null
        btnAskCustom = null
    }

    private fun setupInitialState() {
        activeDisease = arguments?.getString("detected_disease")?.trim()?.ifBlank { null }
        
        val disease = activeDisease
        if (disease != null) {
            val q = getString(R.string.detected_disease_label, disease)
            chatAdapter.addMessage(ChatMessage("user", q))
            setQuickActionButtonsEnabled(true)
            askGroq("Diagnosis for $disease.")
        } else {
            // Check ViewModel if arguments are missing
            checkAndApplyPendingDisease()
            if (activeDisease == null) {
                chatAdapter.addMessage(ChatMessage("model", getString(R.string.ai_advisor_desc)))
                setQuickActionButtonsEnabled(false)
            }
        }
    }

    private fun setupClickListeners() {
        btnHomeRemedies?.setOnClickListener {
            val d = activeDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            val q = "Home remedies for $d."
            chatAdapter.addMessage(ChatMessage("user", q))
            rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
            askGroq(q)
        }
        btnChemicalSolution?.setOnClickListener {
            val d = activeDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            val q = "Chemical solution for $d."
            chatAdapter.addMessage(ChatMessage("user", q))
            rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
            askGroq(q)
        }
        btnPrevention?.setOnClickListener {
            val d = activeDisease ?: run { showNoDiseaseToast(); return@setOnClickListener }
            val q = "Prevention for $d."
            chatAdapter.addMessage(ChatMessage("user", q))
            rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
            askGroq(q)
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
            showToast(getString(R.string.error_enter_question))
            return
        }
        chatAdapter.addMessage(ChatMessage("user", query))
        rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
        val imm = ContextCompat.getSystemService(requireContext(), InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(etCustomQuery?.windowToken, 0)
        etCustomQuery?.text?.clear()
        askGroq(query)
    }

    private fun showNoDiseaseToast() {
        showToast(getString(R.string.analyze_first_msg))
    }

    private fun askGroq(prompt: String, useFallback: Boolean = false) {
        if (!isAdded || apiKey.isBlank()) return
        activeCall?.cancel()
        val model = if (useFallback) fallbackModel else primaryModel
        showLoading(true)

        // Build OpenAI-compatible messages array
        val messagesArray = JSONArray().apply {
            // System message
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemContext)
            })
            // Conversation history
            conversationHistory.forEach { (role, content) ->
                val groqRole = if (role == "model") "assistant" else role
                put(JSONObject().apply {
                    put("role", groqRole)
                    put("content", content)
                })
            }
            // Current user message
            put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            })
        }

        val url = "https://api.groq.com/openai/v1/chat/completions"
        val requestJson = JSONObject().apply {
            put("model", model)
            put("messages", messagesArray)
            put("max_tokens", 1024)
            put("temperature", 0.7)
        }
        val requestBody = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Bearer $apiKey")
            .post(requestBody)
            .build()
        val call = client.newCall(request)
        activeCall = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (call.isCanceled()) return
                activity?.runOnUiThread { 
                    if (isAdded) { 
                        showLoading(false)
                        chatAdapter.addMessage(ChatMessage("model", getString(R.string.connection_failed)))
                        rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
                    } 
                }
            }
            override fun onResponse(call: Call, response: Response) {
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
                            conversationHistory.add("user" to prompt)
                            conversationHistory.add("model" to text)
                            if (conversationHistory.size > 20) conversationHistory.subList(0, 2).clear()
                            activity?.runOnUiThread {
                                if (isAdded) {
                                    showLoading(false)
                                    chatAdapter.addMessage(ChatMessage("model", text))
                                    rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
                                }
                            }
                        } catch (e: Exception) { 
                            Log.e(TAG, "Parse error: ${e.message}, body: $body")
                            activity?.runOnUiThread { 
                                if (isAdded) { 
                                    showLoading(false)
                                    chatAdapter.addMessage(ChatMessage("model", getString(R.string.error_load_failed)))
                                    rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
                                } 
                            } 
                        }
                    }
                    response.code == 429 -> activity?.runOnUiThread { 
                        if (!useFallback) askGroq(prompt, true) 
                        else { 
                            showLoading(false)
                            chatAdapter.addMessage(ChatMessage("model", getString(R.string.error_api_quota_exceeded)))
                            rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
                        } 
                    }
                    else -> {
                        Log.e(TAG, "HTTP ${response.code}: $body")
                        activity?.runOnUiThread { 
                            if (isAdded) { 
                                showLoading(false)
                                chatAdapter.addMessage(ChatMessage("model", getString(R.string.connection_failed)))
                                rvChatHistory?.scrollToPosition(chatAdapter.itemCount - 1)
                            } 
                        }
                    }
                }
            }
        })
    }

    private fun showLoading(show: Boolean) {
        if (!isAdded) return
        progressBar?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setQuickActionButtonsEnabled(enabled: Boolean) {
        btnHomeRemedies?.isEnabled = enabled
        btnChemicalSolution?.isEnabled = enabled
        btnPrevention?.isEnabled = enabled
    }
}