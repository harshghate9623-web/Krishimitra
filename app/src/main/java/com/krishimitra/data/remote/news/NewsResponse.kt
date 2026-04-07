package com.krishimitra.data.remote.news

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import java.text.SimpleDateFormat
import java.util.*

/**
 * Response wrapper from NewsAPI.org.
 * Contains status, optional error info, and articles array.
 *
 * @property status "ok" on success, "error" on failure
 * @property code Optional error code (e.g., "apiKeyInvalid", "parameterInvalid")
 * @property message Optional error message
 * @property totalResults Total number of results available (for pagination)
 * @property articles List of Article objects
 */
@Keep
data class NewsResponse(
    @SerializedName("status")       val status:       String          = "error",
    @SerializedName("code")         val code:         String?         = null,
    @SerializedName("message")      val message:      String?         = null,
    @SerializedName("totalResults") val totalResults: Int             = 0,
    @SerializedName("articles")     val articles:     List<Article>   = emptyList()
) {
    /**
     * Whether the API request was successful.
     * @return true if status == "ok"
     */
    val isSuccess: Boolean get() = status == "ok"

    /**
     * User-friendly error message for failed requests.
     * Returns message if available, falls back to code, or null if successful.
     *
     * @return Error message string or null if isSuccess=true
     */
    val errorMessage: String? get() = if (!isSuccess) message ?: code else null

    /**
     * Whether response is successful but contains no articles.
     * Useful for distinguishing "no results" from API errors.
     *
     * @return true if status=="ok" AND articles.isEmpty()
     */
    val isEmpty: Boolean get() = isSuccess && articles.isEmpty()

    /**
     * Safely get article count.
     * @return Number of articles in this response
     */
    val articleCount: Int get() = articles.size
}

/**
 * Single news article from NewsAPI.org.
 * All fields can be null — always use safe accessors (displayTitle, displayDescription, etc.).
 *
 * @property title Article headline
 * @property description Brief summary (usually first 160 chars)
 * @property content Full article text (may be truncated by API)
 * @property author Journalist/source author name
 * @property url Direct link to article on publisher website
 * @property urlToImage Thumbnail image URL
 * @property publishedAt ISO 8601 publication timestamp (UTC)
 * @property source Publication source (name and ID)
 */
@Keep
data class Article(
    @SerializedName("title")       val title:       String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("content")     val content:     String? = null,
    @SerializedName("author")      val author:      String? = null,
    @SerializedName("url")         val url:         String? = null,
    @SerializedName("urlToImage")  val urlToImage:  String? = null,
    @SerializedName("publishedAt") val publishedAt: String? = null,
    @SerializedName("source")      val source:      Source  = Source()
) {
    /**
     * Safe article title for display.
     * Falls back to "Untitled" if title is null or empty.
     *
     * @return Non-null, non-blank title string
     */
    val displayTitle: String
        get() = title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled"

    /**
     * Safe article description for display.
     * Prefers description, falls back to first 200 chars of content, or placeholder.
     *
     * @return Non-null, non-blank description string
     */
    val displayDescription: String
        get() = description?.trim()?.takeIf { it.isNotEmpty() }
            ?: content?.take(200)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "No description available"

    /**
     * Whether this article has a valid thumbnail image URL.
     * @return true if urlToImage is present and not blank
     */
    val hasImage: Boolean get() = !urlToImage.isNullOrBlank()

    /**
     * Whether this article has a valid publisher URL.
     * @return true if url is present and not blank
     */
    val hasUrl: Boolean get() = !url.isNullOrBlank()
}

/**
 * News source/publisher metadata.
 *
 * @property id Source identifier (unique per publisher)
 * @property name Publisher name
 */
@Keep
data class Source(
    @SerializedName("id")   val id:   String? = null,
    @SerializedName("name") val name: String? = null
) {
    /**
     * Safe source name for display.
     * Falls back to "Unknown Source" if name is null or blank.
     *
     * @return Non-null, non-blank source name
     */
    val displayName: String get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown Source"
}

/**
 * Parse publishedAt ISO 8601 timestamp to milliseconds since epoch.
 * Returns null if parsing fails or timestamp is missing.
 *
 * Examples:
 * - Input: "2026-03-24T10:30:00Z" → Output: 1748099400000L
 * - Input: null → Output: null
 * - Input: "invalid" → Output: null (no crash)
 *
 * @return Long milliseconds or null if parsing fails
 */
fun Article.publishedAtMillis(): Long? = runCatching {
    if (publishedAt.isNullOrBlank()) return@runCatching null
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.parse(publishedAt)?.time
}.getOrNull()