package com.krishimitra.data.remote.news

import androidx.annotation.Keep
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Retrofit service for NewsAPI.org.
 * API key is injected via OkHttp interceptor in NewsRetrofitInstance — NOT passed as parameter.
 *
 * Base URL: https://newsapi.org/
 *
 * Usage:
 *   val response = NewsRetrofitInstance.getInstance(context).api
 *       .getNewsByCategory(query = "agriculture India")
 */
@Keep
interface NewsApiService {

    /**
     * Full-text search for news articles by keyword.
     * Supports filtering by domains, date range, language, and sorting.
     *
     * @param query Search keywords (required). E.g., "agriculture farming India"
     * @param domains Comma-separated domains to include. E.g., "timesofindia.com,thehindu.com"
     * @param from Start date in ISO 8601 format (YYYY-MM-DDTHH:mm:ssZ). E.g., "2026-03-01T00:00:00Z"
     * @param language Language code (default: "en"). ISO 639-1 format.
     * @param sortBy Sort order (default: "publishedAt"). Options: publishedAt, relevancy, popularity
     * @param pageSize Results per page (default: 20, max: 100)
     * @param page Page number for pagination (default: 1)
     *
     * @return Response containing articles array or error
     */
    @GET("v2/everything")
    suspend fun getNewsByCategory(
        @Query("q")        query:    String,
        @Query("domains")  domains:  String? = null,
        @Query("from")     from:     String? = null,
        @Query("language") language: String  = "en",
        @Query("sortBy")   sortBy:   String  = "publishedAt",
        @Query("pageSize") pageSize: Int     = 20,
        @Query("page")     page:     Int     = 1
    ): Response<NewsResponse>

    /**
     * Top headlines for specific country and optional category.
     * Useful for government scheme announcements, breaking news.
     * Scoped to India (country=in) by default.
     *
     * @param country Country code (default: "in"). ISO 3166-1 alpha-2 format.
     * @param category News category. Options: business, entertainment, general, health, science, sports, technology
     * @param query Optional search keywords to filter headlines
     * @param pageSize Results per page (default: 20, max: 100)
     * @param page Page number for pagination (default: 1)
     *
     * @return Response containing top headline articles or error
     */
    @GET("v2/top-headlines")
    suspend fun getTopHeadlines(
        @Query("country")  country:  String  = "in",
        @Query("category") category: String? = null,
        @Query("q")        query:    String? = null,
        @Query("pageSize") pageSize: Int     = 20,
        @Query("page")     page:     Int     = 1
    ): Response<NewsResponse>
}