package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.*

// ═════════════════════════════════════════════════════════════════════════════
// DATA MODEL
// ═══════════════════════════════════════════════════════════════════════════���═

/**
 * Farm history record — represents a completed crop cycle.
 *
 * @property farmName Name of the farm
 * @property cropName Crop that was grown
 * @property estimatedYield Expected or actual yield from crop
 * @property completedDate When the cycle was completed (formatted date string)
 * @property farmSize Size of the farm (e.g., "5 acres")
 */
data class FarmHistoryItem(
    val farmName: String,
    val cropName: String,
    val estimatedYield: String,
    val completedDate: String,
    val farmSize: String
)

// ═════════════════════════════════════════════════════════════════════════════
// FRAGMENT
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Farm History Fragment — displays past crop cycles and yields.
 * Features:
 * - Lists all completed farm/crop cycles from Firestore
 * - Shows farm name, crop, estimated yield, completion date, farm size
 * - Real-time Firestore query with error handling
 * - Empty state UI when no history
 * - Loading progress bar during fetch
 *
 * CRASH PREVENTION:
 * - Checks isAdded before all UI updates
 * - Safe Firestore callback handling
 * - View references nulled in onDestroyView
 * - Date formatting with error fallback
 * - Adapter reference cleared
 */
class FarmHistoryFragment : Fragment() {

    // ── Dependencies ──────────────────────────────────────────────────────────
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    // ── Nullable view refs — nulled in onDestroyView ──────────────────────────
    private var recyclerView: RecyclerView? = null
    private var emptyState: LinearLayout? = null
    private var progressBar: ProgressBar? = null
    private var adapter: FarmHistoryAdapter? = null

    // ── Logging ───────────────────────────────────────────────────────────────
    private val TAG = "FarmHistoryFragment"

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────���───────────────────────────────────────────────────────

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_farm_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ── Bind views ────────────────────────────────────────────────────────
        recyclerView = view.findViewById(R.id.rvFarmHistory)
        emptyState = view.findViewById(R.id.emptyStateFarmHistory)
        progressBar = view.findViewById(R.id.pbFarmHistory)

        // ── Setup adapter ────────────────────────────────────────────────────
        /**
         * ✅ Adapter created once in onViewCreated.
         * Data updates via submitList() — no adapter recreation.
         */
        adapter = FarmHistoryAdapter()

        recyclerView?.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@FarmHistoryFragment.adapter
        }

        // ── Load history from Firestore ────────────────────────────────────────
        fetchFarmHistory()

        Log.d(TAG, "FarmHistoryFragment initialized")
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Log.d(TAG, "onDestroyView called")

        // ✅ Clear adapter reference before nulling RecyclerView
        recyclerView?.adapter = null
        recyclerView = null
        emptyState = null
        progressBar = null
        adapter = null
    }

    // ═════════════════════════════════════════════════════════════════════════
    // DATA FETCHING
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Fetch farm history from Firestore.
     * Queries user's farm_history subcollection, ordered by timestamp descending.
     *
     * Collection structure:
     * users/{userId}/farm_history/{docId}
     *   - farmName: String
     *   - cropName: String
     *   - estimatedYield: String
     *   - timestamp: Timestamp
     *   - farmSize: String
     */
    private fun fetchFarmHistory() {
        val userId = auth.currentUser?.uid ?: return
        Log.d(TAG, "Fetching farm history for user: $userId")

        progressBar?.visibility = View.VISIBLE
        emptyState?.visibility = View.GONE
        recyclerView?.visibility = View.GONE

        db.collection("users")
            .document(userId)
            .collection("farm_history")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { result ->
                if (!isAdded) return@addOnSuccessListener

                progressBar?.visibility = View.GONE

                // ── Parse Firestore documents to FarmHistoryItem ───────────────
                val historyList = result.mapNotNull { doc ->
                    try {
                        FarmHistoryItem(
                            farmName = doc.getString("farmName") ?: "Unknown",
                            cropName = doc.getString("cropName") ?: "Unknown",
                            estimatedYield = doc.getString("estimatedYield") ?: "Calculating...",
                            // ✅ Safe Firestore timestamp conversion with fallback
                            completedDate = doc.getTimestamp("timestamp")?.toDate()?.let {
                                try {
                                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(it)
                                } catch (e: Exception) {
                                    Log.w(TAG, "Date format error: ${e.message}")
                                    "Unknown"
                                }
                            } ?: "Unknown",
                            farmSize = doc.getString("farmSize") ?: "--"
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Error parsing farm history item: ${e.message}")
                        null  // Skip malformed items
                    }
                }

                // ── Update UI ────────────────────────────────────────────────
                if (historyList.isEmpty()) {
                    emptyState?.visibility = View.VISIBLE
                    recyclerView?.visibility = View.GONE
                    Log.d(TAG, "No farm history found")
                } else {
                    emptyState?.visibility = View.GONE
                    recyclerView?.visibility = View.VISIBLE
                    adapter?.submitList(historyList)
                    Log.d(TAG, "Farm history loaded: ${historyList.size} items")
                }
            }
            .addOnFailureListener { exception ->
                if (!isAdded) return@addOnFailureListener

                progressBar?.visibility = View.GONE
                Log.e(TAG, "Error fetching farm history: ${exception.message}", exception)

                // ✅ Show error state (optional — could show error toast here)
                emptyState?.visibility = View.VISIBLE
                recyclerView?.visibility = View.GONE
            }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// ADAPTER
// ═══════════════════════════════════════════════════��═════════════════════════

/**
 * Adapter for farm history list.
 * Shows farm name, crop, yield, completion date, and farm size.
 *
 * Features:
 * - DiffUtil for efficient list updates
 * - All view references private
 * - Safe null handling
 */
class FarmHistoryAdapter :
    ListAdapter<FarmHistoryItem, FarmHistoryAdapter.ViewHolder>(DIFF_CALLBACK) {

    companion object {
        /**
         * DiffUtil callback for efficient list comparison.
         * Items are the same if farm+crop+date match (unique composite key).
         */
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<FarmHistoryItem>() {
            /**
             * Items are the same if they represent the same farm/crop/date combination.
             * Multiple entries for same farm/crop/date are considered duplicates.
             */
            override fun areItemsTheSame(
                old: FarmHistoryItem,
                new: FarmHistoryItem
            ): Boolean =
                old.farmName == new.farmName &&
                        old.cropName == new.cropName &&
                        old.completedDate == new.completedDate

            /**
             * Contents are the same if all fields match.
             * Triggers rebind if any field changes.
             */
            override fun areContentsTheSame(
                old: FarmHistoryItem,
                new: FarmHistoryItem
            ): Boolean =
                old == new
        }

        private const val TAG = "FarmHistoryAdapter"
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ViewHolder
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * ViewHolder for a single farm history item.
     * All view references are private — only accessible via bind().
     */
    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvFarm: TextView = view.findViewById(R.id.tvHistoryFarmName)
        private val tvCrop: TextView = view.findViewById(R.id.tvHistoryCropName)
        private val tvYield: TextView = view.findViewById(R.id.tvHistoryYield)
        private val tvDate: TextView = view.findViewById(R.id.tvHistoryDate)
        private val tvSize: TextView = view.findViewById(R.id.tvHistorySize)

        /**
         * Bind a FarmHistoryItem to this ViewHolder.
         *
         * @param item Farm history record
         */
        fun bind(item: FarmHistoryItem) {
            tvFarm.text = item.farmName
            tvCrop.text = item.cropName
            // ✅ Safe formatting with fallback
            tvYield.text = "Yield: ${item.estimatedYield.ifBlank { "N/A" }}"
            tvDate.text = item.completedDate
            tvSize.text = "Size: ${item.farmSize.ifBlank { "N/A" }}"
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Adapter Overrides
    // ─────────────────────────────────────────────────────────────────────────

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_farm_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        if (item != null) {
            holder.bind(item)
        }
    }
}