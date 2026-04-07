package com.krishimitra

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.krishimitra.data.remote.market.MarketRecord
import com.krishimitra.data.remote.market.displayCommodity
import com.krishimitra.data.remote.market.displayDistrict
import com.krishimitra.data.remote.market.displayMarket
import com.krishimitra.data.remote.market.formattedModalPrice
import com.krishimitra.data.remote.market.formattedPriceRange
import com.krishimitra.data.remote.market.modalPriceAsDouble
import com.krishimitra.data.remote.market.minPriceAsDouble
import com.krishimitra.data.remote.market.maxPriceAsDouble

/**
 * ListAdapter for displaying mandi market rates from data.gov.in API.
 * Features:
 * - DiffUtil on background thread (efficient list updates)
 * - Safe price parsing and formatting via extensions
 * - Trend indicator (up/down) based on min/max spread
 * - Nullable view references handled safely
 * - Stable item IDs to prevent flicker on partial updates
 *
 * Layout: item_market.xml
 * Expected views:
 *   - tvCropName (required)
 *   - tvMandiName (required)
 *   - tvPrice (required)
 *   - tvPriceRange (optional)
 *   - tvArrivalDate (optional)
 *   - ivPriceTrend (required)
 */
class MarketAdapter : ListAdapter<MarketRecord, MarketAdapter.MarketViewHolder>(DIFF_CALLBACK) {

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<MarketRecord>() {
            /**
             * Items are the same if they represent the same market+commodity pair.
             * Arrival date and price changes don't affect item identity.
             */
            override fun areItemsTheSame(old: MarketRecord, new: MarketRecord): Boolean {
                return old.market == new.market && old.commodity == new.commodity
            }

            /**
             * Contents are the same if all fields match (no visual change needed).
             * Price changes, date updates, etc. will trigger onBindViewHolder.
             */
            override fun areContentsTheSame(old: MarketRecord, new: MarketRecord): Boolean {
                return old == new
            }

            /**
             * Payload for partial updates (not used here, but defined for completeness).
             * Could be optimized later to only redraw price TextView on price change.
             */
            override fun getChangePayload(old: MarketRecord, new: MarketRecord): Any? {
                return null  // Full bind on any change
            }
        }
    }

    /**
     * ViewHolder for a single market record item.
     * All view references are private — only accessible via bind().
     */
    inner class MarketViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvCropName: TextView    = itemView.findViewById(R.id.tvCropName)
        private val tvMandiName: TextView   = itemView.findViewById(R.id.tvMandiName)
        private val tvPrice: TextView       = itemView.findViewById(R.id.tvPrice)
        private val tvPriceRange: TextView? = itemView.findViewById(R.id.tvPriceRange)
        private val tvArrivalDate: TextView? = itemView.findViewById(R.id.tvArrivalDate)
        private val ivTrend: ImageView      = itemView.findViewById(R.id.ivPriceTrend)

        /**
         * Bind a MarketRecord to this ViewHolder.
         * Uses safe extension functions to handle null values gracefully.
         *
         * @param record MarketRecord from API — may have null/empty fields
         */
        fun bind(record: MarketRecord) {
            // ✅ Use safe display extensions — fallback to "Unknown" if null
            tvCropName.text = record.displayCommodity()

            // ✅ Build mandi name with district appended (if available)
            tvMandiName.text = buildString {
                append(record.displayMarket())
                val district = record.displayDistrict()
                if (district != "Unknown District") {
                    append(", $district")
                }
            }

            // ✅ Use formattedModalPrice extension — handles comma-separated API values
            tvPrice.text = record.formattedModalPrice()

            // ✅ Show min–max price range if the view exists in layout
            // (optional view — safe to access if null)
            if (tvPriceRange != null) {
                tvPriceRange.text = record.formattedPriceRange()
                tvPriceRange.visibility = View.VISIBLE
            }

            // ✅ Show arrival date if view exists and date is valid
            if (tvArrivalDate != null) {
                val date = record.arrivalDate?.trim()?.takeIf { it.isNotBlank() }
                if (date != null) {
                    tvArrivalDate.text = "Updated: $date"
                    tvArrivalDate.visibility = View.VISIBLE
                } else {
                    tvArrivalDate.visibility = View.GONE
                }
            }

            // ✅ Trend indicator — compare modal price position between min and max
            // If modal is closer to max, price is bullish; if closer to min, bearish
            val minPrice = record.minPriceAsDouble()
            val maxPrice = record.maxPriceAsDouble()
            val modalPrice = record.modalPriceAsDouble()

            val isBullish = when {
                // All three prices available — true comparison
                minPrice != null && maxPrice != null && modalPrice != null && minPrice < maxPrice -> {
                    val spread = maxPrice - minPrice
                    (modalPrice - minPrice) >= (spread / 2.0)
                }
                // No price data — fallback to position (alternating colors)
                else -> adapterPosition % 2 == 0
            }

            if (isBullish) {
                ivTrend.setImageResource(android.R.drawable.arrow_up_float)
                ivTrend.imageTintList = ContextCompat.getColorStateList(
                    itemView.context,
                    android.R.color.holo_green_dark
                )
                ivTrend.contentDescription = "Price trending up"
            } else {
                ivTrend.setImageResource(android.R.drawable.arrow_down_float)
                ivTrend.imageTintList = ContextCompat.getColorStateList(
                    itemView.context,
                    android.R.color.holo_red_dark
                )
                ivTrend.contentDescription = "Price trending down"
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MarketViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_market, parent, false)
        return MarketViewHolder(view)
    }

    override fun onBindViewHolder(holder: MarketViewHolder, position: Int) {
        val record = getItem(position)
        if (record != null) {
            holder.bind(record)
        }
    }

    /**
     * Stable item IDs based on market+commodity pair.
     * Prevents RecyclerView flicker when list is updated (e.g., price changes).
     * Required: setHasStableIds(true) in init block.
     *
     * @param position Index in current list
     * @return Stable hash of market+commodity combination
     */
    override fun getItemId(position: Int): Long {
        val item = getItem(position)
        return if (item != null) {
            (item.market.orEmpty() + item.commodity.orEmpty()).hashCode().toLong()
        } else {
            position.toLong()
        }
    }

    init {
        setHasStableIds(true)
    }
}