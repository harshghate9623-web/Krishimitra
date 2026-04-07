package com.krishimitra.data.remote.news

import java.text.SimpleDateFormat
import java.util.*

/**
 * Returns a user-friendly attribution string for the article source.
 * Format: "Source Name" or "Source Name • Author Name" if author exists.
 *
 * Examples:
 * - source="BBC News", author=null → "BBC News"
 * - source="BBC News", author="John Smith" → "BBC News • John Smith"
 * - source=null, author="John Smith" → "Unknown Source • John Smith"
 *
 * @return Safe attribution string, never null or blank
 */
fun Article.attribution(): String {
    val sourceName = source.displayName
    val authorName = author?.trim()?.takeIf { it.isNotEmpty() }

    return if (authorName != null) {
        "$sourceName • $authorName"
    } else {
        sourceName
    }
}

/**
 * Returns a human-readable relative or absolute date.
 * Uses relative time for recent articles (e.g., "5m ago", "2h ago").
 * Falls back to absolute date (e.g., "24 Mar 2026") for older articles.
 *
 * Examples:
 * - Published 5 minutes ago → "5m ago"
 * - Published 2 hours ago → "2h ago"
 * - Published 3 days ago → "24 Mar 2026"
 * - publishedAt=null → "Unknown date"
 *
 * @return Formatted date string safe for display, never null
 */
fun Article.formattedDate(): String {
    val millis = publishedAtMillis() ?: return "Unknown date"
    val diff = System.currentTimeMillis() - millis

    // Guard against negative time difference (future date)
    if (diff < 0) return "Just now"

    return when {
        diff < 60_000        -> "Just now"  // Less than 1 minute
        diff < 3_600_000     -> "${diff / 60_000}m ago"  // Minutes
        diff < 86_400_000    -> "${diff / 3_600_000}h ago"  // Hours
        else -> {
            // Fall back to absolute date for older articles
            try {
                SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(millis))
            } catch (e: Exception) {
                "Unknown date"
            }
        }
    }
}