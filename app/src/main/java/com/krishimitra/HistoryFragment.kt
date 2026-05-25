package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.krishimitra.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fragment for viewing detection history.
 */
class HistoryFragment : Fragment() {

    private var database: AppDatabase? = null
    private var recyclerView: RecyclerView? = null
    private var emptyState: LinearLayout? = null
    private var btnClear: TextView? = null
    private var historyAdapter: HistoryAdapter? = null

    private val TAG = "HistoryFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_history, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        database = AppDatabase.getDatabase(requireContext())
        recyclerView = view.findViewById(R.id.recyclerHistory)
        emptyState = view.findViewById(R.id.emptyState)
        btnClear = view.findViewById(R.id.btnClear)

        historyAdapter = HistoryAdapter(
            onItemClick = { item ->
                item.diseaseName.takeIf { it.isNotBlank() }?.let { disease ->
                    (activity as? MainActivity)?.navigateToAIAsk(disease)
                }
            },
            onDeleteClick = { item ->
                confirmAndDeleteHistoryItem(item)
            }
        )

        recyclerView?.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = historyAdapter
        }

        btnClear?.setOnClickListener { confirmAndClearHistory() }
        loadHistory()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        recyclerView?.adapter = null
        recyclerView = null
        emptyState = null
        btnClear = null
        historyAdapter = null
    }

    private fun loadHistory() {
        val db = database ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            db.detectionDao().getAll().collect { list ->
                if (!isAdded) return@collect
                if (list.isEmpty()) {
                    emptyState?.visibility = View.VISIBLE
                    recyclerView?.visibility = View.GONE
                } else {
                    emptyState?.visibility = View.GONE
                    recyclerView?.visibility = View.VISIBLE
                    historyAdapter?.submitList(list)
                }
            }
        }
    }

    private fun confirmAndClearHistory() {
        if (!isAdded) return
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.confirm_clear_history_title))
            .setMessage(getString(R.string.confirm_clear_history_msg))
            .setPositiveButton(getString(R.string.clear_history)) { _, _ -> clearHistory() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun clearHistory() {
        val db = database ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { db.detectionDao().clearAll() }
                showToast(getString(R.string.history_cleared_toast))
            } catch (e: Exception) {
                showToast(getString(R.string.error_load_failed))
            }
        }
    }

    private fun confirmAndDeleteHistoryItem(item: com.krishimitra.data.local.DetectionHistory) {
        if (!isAdded) return
        AlertDialog.Builder(requireContext())
            .setTitle("Delete Record")
            .setMessage("Are you sure you want to delete this record?")
            .setPositiveButton("Delete") { _, _ -> deleteHistoryItem(item) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun deleteHistoryItem(item: com.krishimitra.data.local.DetectionHistory) {
        val db = database ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { db.detectionDao().deleteById(item.id) }
                showToast("Record deleted successfully")
            } catch (e: Exception) {
                showToast("Failed to delete record")
            }
        }
    }

    private fun showToast(message: String) {
        if (isAdded) {
            Toast.makeText(requireContext().applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}