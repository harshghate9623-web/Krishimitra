package com.krishimitra

import android.net.Uri
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.krishimitra.data.local.DetectionHistory
import com.krishimitra.data.local.DetectionMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Adapter for detection history list.
 */
class HistoryAdapter(
    private val onItemClick: (DetectionHistory) -> Unit,
    private val onDeleteClick: (DetectionHistory) -> Unit
) : ListAdapter<DetectionHistory, HistoryAdapter.ViewHolder>(DIFF_CALLBACK) {

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<DetectionHistory>() {
            override fun areItemsTheSame(old: DetectionHistory, new: DetectionHistory) = old.id == new.id
            override fun areContentsTheSame(old: DetectionHistory, new: DetectionHistory) = old == new
        }
        private val DATE_FORMAT = SimpleDateFormat("MMM dd, yyyy  hh:mm a", Locale.getDefault())
        private const val TAG = "HistoryAdapter"
    }

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvDisease: TextView = view.findViewById(R.id.tvDisease)
        private val tvConfidence: TextView = view.findViewById(R.id.tvConfidence)
        private val tvDate: TextView = view.findViewById(R.id.tvDate)
        private val tvMode: TextView? = view.findViewById(R.id.tvMode)
        private val statusBadge: TextView = view.findViewById(R.id.statusBadge)
        private val ivThumbnail: ImageView = view.findViewById(R.id.ivThumbnail)
        private val btnDelete: ImageView = view.findViewById(R.id.btnDelete)

        fun bind(item: DetectionHistory) {
            val context = itemView.context
            tvDisease.text = item.diseaseName.ifBlank { context.getString(R.string.unknown_crop) }
            val percent = (item.confidence * 100).toInt()
            tvConfidence.text = context.getString(R.string.confidence_percent_format, percent)

            tvDate.text = if (item.timestamp > 0L) {
                try { DATE_FORMAT.format(Date(item.timestamp)) }
                catch (e: Exception) { context.getString(R.string.unknown_crop) }
            } else context.getString(R.string.unknown_crop)

            tvMode?.text = when (item.mode) {
                DetectionMode.AR -> context.getString(R.string.mode_ar)
                DetectionMode.UPLOAD -> context.getString(R.string.mode_upload)
                DetectionMode.UNKNOWN -> context.getString(R.string.mode_unknown)
            }

            val isHealthy = item.diseaseName.contains("Healthy", ignoreCase = true)
            if (isHealthy) {
                statusBadge.text = context.getString(R.string.status_healthy)
                statusBadge.backgroundTintList = ContextCompat.getColorStateList(context, android.R.color.holo_green_light)
                statusBadge.setTextColor(ContextCompat.getColor(context, android.R.color.holo_green_dark))
            } else {
                statusBadge.text = context.getString(R.string.status_disease)
                statusBadge.backgroundTintList = ContextCompat.getColorStateList(context, android.R.color.holo_red_light)
                statusBadge.setTextColor(ContextCompat.getColor(context, android.R.color.holo_red_dark))
            }

            val imageUri = item.imageUri
            if (!imageUri.isNullOrBlank()) {
                Glide.with(context.applicationContext)
                    .load(Uri.parse(imageUri))
                    .placeholder(R.drawable.ic_leaf)
                    .error(R.drawable.ic_leaf)
                    .centerCrop()
                    .into(ivThumbnail)
            } else {
                Glide.with(context.applicationContext)
                    .load(R.drawable.ic_leaf)
                    .into(ivThumbnail)
            }
            itemView.setOnClickListener { onItemClick(item) }
            btnDelete.setOnClickListener { onDeleteClick(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun getItemId(position: Int): Long = getItem(position).id.toLong()

    init {
        setHasStableIds(true)
    }
}