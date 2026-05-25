package com.krishimitra

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.krishimitra.data.remote.news.Article
import com.krishimitra.data.remote.news.attribution
import com.krishimitra.data.remote.news.formattedDate

/**
 * Compact adapter for the Home screen Updates horizontal row.
 * Uses item_home_news.xml — a smaller card designed for the home preview.
 * Opens the article URL in the browser on tap.
 */
class HomeNewsAdapter : ListAdapter<Article, HomeNewsAdapter.ViewHolder>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Article>() {
            override fun areItemsTheSame(old: Article, new: Article) = old.url == new.url
            override fun areContentsTheSame(old: Article, new: Article) = old == new
        }
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvTitle: TextView  = itemView.findViewById(R.id.tvTitle)
        private val tvSource: TextView = itemView.findViewById(R.id.tvSource)
        private val tvDate: TextView   = itemView.findViewById(R.id.tvDate)

        fun bind(article: Article) {
            tvTitle.text = article.displayTitle
            tvSource.text = article.attribution()
            tvDate.text = article.formattedDate()

            itemView.setOnClickListener {
                val url = article.url
                if (!url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))) {
                    try {
                        itemView.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (e: Exception) {
                        Toast.makeText(itemView.context.applicationContext, "No browser found", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_home_news, parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        getItem(position)?.let { holder.bind(it) }
    }
}
