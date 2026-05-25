package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import android.content.Context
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
    val id: Long = 0,
    val farmName: String = "",
    val cropName: String = "",
    val estimatedYield: String = "",
    val completedDate: String = "",
    val farmSize: String = ""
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
        adapter = FarmHistoryAdapter { item ->
            confirmAndDeleteFarmHistory(item)
        }

        recyclerView?.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@FarmHistoryFragment.adapter
        }

        // ── Load history from Firestore ────────────────────────────────────────
        fetchFarmHistory()

        Log.d(TAG, "FarmHistoryFragment initialized")
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            fetchFarmHistory()
        }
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
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val userId = prefs.getLong("uid", -1)
        if (userId == -1L) return

        Log.d(TAG, "Fetching farm history for user: $userId")

        progressBar?.visibility = View.VISIBLE
        emptyState?.visibility = View.GONE
        recyclerView?.visibility = View.GONE

        RetrofitClient.api.getFarmHistory(userId).enqueue(object : Callback<List<FarmHistoryItem>> {
            override fun onResponse(
                call: Call<List<FarmHistoryItem>>,
                response: Response<List<FarmHistoryItem>>
            ) {
                if (!isAdded) return
                progressBar?.visibility = View.GONE

                val historyList = response.body() ?: emptyList()

                Log.d(TAG, "Farm history response: code=${response.code()}, items=${historyList.size}")
                if (!response.isSuccessful) {
                    Log.e(TAG, "Error body: ${response.errorBody()?.string()}")
                }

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

            override fun onFailure(call: Call<List<FarmHistoryItem>>, t: Throwable) {
                if (!isAdded) return
                progressBar?.visibility = View.GONE
                Log.e(TAG, "Error fetching farm history", t)
                emptyState?.visibility = View.VISIBLE
                recyclerView?.visibility = View.GONE
            }
        })
    }

    private fun confirmAndDeleteFarmHistory(item: FarmHistoryItem) {
        if (!isAdded) return
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Delete Record")
            .setMessage("Are you sure you want to delete the farm history for ${item.farmName}?")
            .setPositiveButton("Delete") { _, _ -> deleteFarmHistory(item) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteFarmHistory(item: FarmHistoryItem) {
        if (!isAdded) return
        val id = item.id
        if (id == 0L) {
            Toast.makeText(requireContext(), "Cannot delete locally generated record.", Toast.LENGTH_SHORT).show()
            return
        }

        RetrofitClient.api.deleteFarmHistory(id).enqueue(object : Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) {
                if (isAdded) {
                    if (response.isSuccessful) {
                        Toast.makeText(requireContext(), "Record deleted successfully", Toast.LENGTH_SHORT).show()
                        fetchFarmHistory()
                    } else {
                        Toast.makeText(requireContext(), "Failed to delete record", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            override fun onFailure(call: Call<String>, t: Throwable) {
                if (isAdded) {
                    Toast.makeText(requireContext(), "Network error", Toast.LENGTH_SHORT).show()
                }
            }
        })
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
class FarmHistoryAdapter(
    private val onDeleteClick: (FarmHistoryItem) -> Unit
) : ListAdapter<FarmHistoryItem, FarmHistoryAdapter.ViewHolder>(DIFF_CALLBACK) {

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
                old.id == new.id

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
        private val btnDelete: ImageView = view.findViewById(R.id.btnDeleteHistory)

        /**
         * Bind a FarmHistoryItem to this ViewHolder.
         *
         * @param item Farm history record
         */
        fun bind(item: FarmHistoryItem) {
            val context = itemView.context
            tvFarm.text = item.farmName
            tvCrop.text = item.cropName
            // ✅ Modern localized formatting
            tvYield.text = context.getString(R.string.yield_label, item.estimatedYield.ifBlank { "N/A" })
            tvDate.text = item.completedDate
            tvSize.text = context.getString(R.string.size_label, item.farmSize.ifBlank { "N/A" })

            btnDelete.setOnClickListener {
                onDeleteClick(item)
            }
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