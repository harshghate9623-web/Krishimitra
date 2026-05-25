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
import com.krishimitra.data.remote.market.displayMarket
import com.krishimitra.data.remote.market.formattedModalPrice
import com.krishimitra.data.remote.market.modalPriceAsDouble
import com.krishimitra.data.remote.market.minPriceAsDouble
import com.krishimitra.data.remote.market.maxPriceAsDouble

/**
 * Compact adapter for the Home screen Market Watch horizontal row.
 * Uses item_home_market.xml — a smaller card designed for the home preview.
 */
class HomeMarketAdapter : ListAdapter<MarketRecord, HomeMarketAdapter.ViewHolder>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<MarketRecord>() {
            override fun areItemsTheSame(old: MarketRecord, new: MarketRecord) =
                old.market == new.market && old.commodity == new.commodity
            override fun areContentsTheSame(old: MarketRecord, new: MarketRecord) = old == new
        }
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvCropName: TextView = itemView.findViewById(R.id.tvCropName)
        private val tvPrice: TextView    = itemView.findViewById(R.id.tvPrice)
        private val tvMandiName: TextView = itemView.findViewById(R.id.tvMandiName)
        private val ivTrend: ImageView   = itemView.findViewById(R.id.ivPriceTrend)

        fun bind(record: MarketRecord) {
            tvCropName.text = record.displayCommodity()
            tvPrice.text = record.formattedModalPrice()
            tvMandiName.text = "per quintal · ${record.displayMarket()}"

            // Trend arrow
            val min = record.minPriceAsDouble()
            val max = record.maxPriceAsDouble()
            val modal = record.modalPriceAsDouble()
            val bullish = if (min != null && max != null && modal != null && min < max) {
                (modal - min) >= ((max - min) / 2.0)
            } else {
                adapterPosition % 2 == 0
            }

            if (bullish) {
                ivTrend.setImageResource(android.R.drawable.arrow_up_float)
                ivTrend.imageTintList = ContextCompat.getColorStateList(itemView.context, android.R.color.holo_green_dark)
            } else {
                ivTrend.setImageResource(android.R.drawable.arrow_down_float)
                ivTrend.imageTintList = ContextCompat.getColorStateList(itemView.context, android.R.color.holo_red_dark)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_home_market, parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        getItem(position)?.let { holder.bind(it) }
    }
}
