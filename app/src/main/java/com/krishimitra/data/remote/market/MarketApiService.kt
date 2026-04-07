package com.krishimitra.data.remote.market

import androidx.annotation.Keep
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query

@Keep
interface MarketApiService {

    /**
     * Fetch paginated mandi market rates from data.gov.in.
     * API key injected automatically via OkHttp interceptor in MarketRetrofitInstance.
     * format=json also injected via interceptor.
     *
     * Supports filtering by state, district, and commodity.
     * Returns paginated results with total count for infinite scroll.
     */
    @Headers("Cache-Control: max-age=3600")
    @GET("9ef84268-d588-465a-a308-a864a43d0070")
    suspend fun getMarketRates(
        @Query("offset")             offset:    Int     = 0,
        @Query("limit")              limit:     Int     = 100,
        @Query("filters[state]")     state:     String? = null,
        @Query("filters[district]")  district:  String? = null,
        @Query("filters[commodity]") commodity: String? = null
    ): Response<MarketResponse>

    /**
     * Lightweight call to get total record count without fetching records.
     * Useful for determining pagination availability before main query.
     *
     * @param limit Should be 1 to minimize payload
     * @param state Optional state filter for count
     * @param district Optional district filter for count
     * @return Response containing total count in MarketResponse.total field
     */
    @GET("9ef84268-d588-465a-a308-a864a43d0070")
    suspend fun getMarketRatesCount(
        @Query("limit")             limit:    Int     = 1,
        @Query("filters[state]")    state:    String? = null,
        @Query("filters[district]") district: String? = null
    ): Response<MarketResponse>
}