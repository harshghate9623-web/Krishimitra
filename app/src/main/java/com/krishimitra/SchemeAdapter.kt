package com.krishimitra

import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip

/**
 * Adapter for government schemes list.
 * Features:
 * - DiffUtil for efficient list updates
 * - Chip for scheme type categorization
 * - "View Details" button opens official government pages
 * - Fallback to Google Search if URL unavailable
 * - All view references private — no external access
 *
 * ✅ USAGE:
 * - val adapter = SchemeAdapter()
 * - recyclerView.adapter = adapter
 * - adapter.submitList(SchemeData.schemes)
 */
class SchemeAdapter : ListAdapter<Scheme, SchemeAdapter.SchemeViewHolder>(DIFF_CALLBACK) {

    companion object {
        /**
         * DiffUtil callback for efficient list comparison.
         * Items are the same if scheme name matches (unique identifier).
         */
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<Scheme>() {
            /**
             * Schemes are the same if they have the same name.
             * Name is treated as the unique identifier.
             */
            override fun areItemsTheSame(old: Scheme, new: Scheme) =
                old.name == new.name

            /**
             * Contents are the same if all fields match.
             * Triggers rebind if any field changes.
             */
            override fun areContentsTheSame(old: Scheme, new: Scheme) =
                old == new
        }

        private const val TAG = "SchemeAdapter"
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ViewHolder
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * ViewHolder for a single scheme card.
     * All view references are private — only accessible via bind().
     */
    inner class SchemeViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tvSchemeName)
        private val chipType: Chip = view.findViewById(R.id.chipSchemeType)
        private val tvDesc: TextView = view.findViewById(R.id.tvSchemeDesc)
        private val tvEligibility: TextView = view.findViewById(R.id.tvEligibility)
        private val btnViewDetails: MaterialButton? = view.findViewById(R.id.btnViewDetails)

        /**
         * Bind a Scheme to this ViewHolder.
         * Sets up all UI elements and click listeners.
         *
         * @param scheme Government agriculture scheme
         */
        fun bind(scheme: Scheme) {
            // ── Scheme details ────────────────────────────────────────────────
            tvName.text = scheme.name
            chipType.text = scheme.type
            tvDesc.text = scheme.description
            tvEligibility.text = "Eligibility: ${scheme.eligibility}"

            // ── "View Details" button ─────────────────────────────────────────
            /**
             * ✅ IMPROVEMENT: Button now wired up — was in layout but unused.
             * Opens official government page or fallback Google Search.
             */
            btnViewDetails?.setOnClickListener {
                openSchemeDetails(scheme)
            }
        }

        /**
         * Open scheme details in browser.
         * Priority:
         * 1. Official URL if available
         * 2. Google Search for scheme name if no URL
         *
         * @param scheme Scheme to open
         */
        private fun openSchemeDetails(scheme: Scheme) {
            val url = scheme.url

            if (!url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))) {
                // ✅ Valid URL — open directly
                openUrl(url, "scheme details")
            } else {
                // ✅ Fallback: Web search for scheme name
                Log.d(TAG, "No URL for ${scheme.name} — falling back to Google Search")
                val query = Uri.encode("${scheme.name} India government scheme")
                openUrl("https://www.google.com/search?q=$query", "scheme search")
            }
        }

        /**
         * Open URL in browser.
         * Safe error handling if no browser available.
         *
         * @param url URL to open
         * @param context Description for error message
         */
        private fun openUrl(url: String, context: String) {
            runCatching {
                itemView.context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                )
                Log.d(TAG, "Opened $context: $url")
            }.onFailure {
                Log.e(TAG, "Failed to open URL: ${it.message}")
                Toast.makeText(
                    itemView.context,
                    "Could not open $context. Please check your browser.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Adapter Overrides
    // ─────────────────────────────────────────────────────────────────────────

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SchemeViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_scheme, parent, false)
        return SchemeViewHolder(view)
    }

    override fun onBindViewHolder(holder: SchemeViewHolder, position: Int) {
        val scheme = getItem(position)
        if (scheme != null) {
            holder.bind(scheme)
        }
    }
}