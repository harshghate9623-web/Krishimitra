package com.krishimitra

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.krishimitra.data.remote.news.Article
import com.krishimitra.data.remote.news.attribution
import com.krishimitra.data.remote.news.formattedDate

/**
 * ListAdapter for displaying news articles from NewsAPI.org.
 * Features:
 * - DiffUtil on background thread (efficient list updates)
 * - Safe image loading via Glide with fallback
 * - Click listeners for opening articles in browser
 * - Optional views handled gracefully (tvDescription, ivImage, btnReadMore)
 * - Safe extension functions for display formatting
 *
 * Layout: item_news.xml
 * Expected views:
 *   - tvTitle (required)
 *   - ivNewsImage (required)
 *   - tvSource (required)
 *   - tvDate (optional)
 *   - tvDescription (optional)
 *   - btnReadMore (optional)
 */
class NewsAdapter : ListAdapter<Article, NewsAdapter.NewsViewHolder>(DIFF_CALLBACK) {

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<Article>() {
            /**
             * Articles are the same if they have the same URL (unique identifier).
             * Updated articles with same URL are considered "same" but may have different content.
             */
            override fun areItemsTheSame(old: Article, new: Article): Boolean =
                old.url == new.url

            /**
             * Contents are the same if all article fields match.
             * Triggers full rebind on any field change (title, description, image, etc.).
             */
            override fun areContentsTheSame(old: Article, new: Article): Boolean =
                old == new

            /**
             * Payload for partial updates (not used here, but defined for completeness).
             * Could be optimized later to only redraw specific views on specific field changes.
             */
            override fun getChangePayload(old: Article, new: Article): Any? {
                return null  // Full bind on any change
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NewsViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_news, parent, false)
        return NewsViewHolder(view)
    }

    override fun onBindViewHolder(holder: NewsViewHolder, position: Int) {
        val article = getItem(position)
        if (article != null) {
            holder.bind(article)
        }
    }

    /**
     * ViewHolder for a single news article item.
     * All view references are private and nulled after use.
     */
    inner class NewsViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val tvTitle: TextView = itemView.findViewById(R.id.tvTitle)
        private val ivImage: ImageView = itemView.findViewById(R.id.ivNewsImage)
        private val tvSource: TextView = itemView.findViewById(R.id.tvSource)
        private val tvDate: TextView? = itemView.findViewById(R.id.tvDate)
        private val tvDescription: TextView? = itemView.findViewById(R.id.tvDescription)
        private val btnReadMore: TextView? = itemView.findViewById(R.id.btnReadMore)

        /**
         * Bind an Article to this ViewHolder.
         * Uses safe extension functions to handle null values gracefully.
         * Manages Glide image loading with proper cleanup on rebind.
         *
         * @param article Article from API (may have null/empty fields)
         */
        fun bind(article: Article) {
            // ✅ Use safe display extensions — fallback to "Untitled" if null
            tvTitle.text = article.displayTitle
            tvSource.text = article.attribution()

            // ✅ Show formatted date if view exists
            if (tvDate != null) {
                tvDate.text = article.formattedDate()
                tvDate.visibility = View.VISIBLE
            }

            // ✅ Show description if view exists
            if (tvDescription != null) {
                tvDescription.text = article.displayDescription
                tvDescription.visibility = View.VISIBLE
            }

            // ✅ Load image with Glide — hide entirely if no URL
            if (article.hasImage) {
                ivImage.visibility = View.VISIBLE
                Glide.with(itemView.context.applicationContext)
                    .load(article.urlToImage)
                    .placeholder(R.drawable.ic_news)
                    .error(R.drawable.ic_news)
                    .centerCrop()
                    .into(ivImage)
            } else {
                // No image — hide view and clear Glide cache to prevent stale images
                ivImage.visibility = View.GONE
                Glide.with(itemView.context.applicationContext).clear(ivImage)
            }

            // ✅ Setup click listeners to open article in browser
            val openUrl = {
                val url = article.url
                if (!url.isNullOrBlank() &&
                    (url.startsWith("http://") || url.startsWith("https://"))
                ) {
                    try {
                        itemView.context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        )
                    } catch (e: Exception) {
                        Toast.makeText(
                            itemView.context.applicationContext,
                            "No browser found to open article",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        itemView.context.applicationContext,
                        "Article URL is not available",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            // ✅ Entire item clickable
            itemView.setOnClickListener { openUrl() }

            // ✅ "Read More" button also clickable (if it exists)
            btnReadMore?.let { button ->
                button.visibility = View.VISIBLE
                button.setOnClickListener { openUrl() }
            } ?: run {
                // btnReadMore doesn't exist in layout — no-op
            }
        }
    }
}