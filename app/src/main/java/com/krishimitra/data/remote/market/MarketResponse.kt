package com.krishimitra.data.remote.market

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

@Keep
data class MarketResponse(
    @SerializedName("total")   val total:   Int                = 0,
    @SerializedName("count")   val count:   Int                = 0,
    @SerializedName("offset")  val offset:  Int                = 0,
    @SerializedName("limit")   val limit:   Int                = 0,
    @SerializedName("records") val records: List<MarketRecord> = emptyList()
) {
    /**
     * Determines if more records are available for pagination.
     * Uses: total > (offset + current records fetched)
     */
    val hasMore: Boolean get() = records.isNotEmpty() && (offset + records.size) < total

    /**
     * Safely get the count of records in this response (never null).
     * Defaults to records.size if count field is zero/missing.
     */
    val actualCount: Int get() = if (count > 0) count else records.size

    /**
     * Whether this response contains any data.
     */
    val isEmpty: Boolean get() = records.isEmpty()
}

@Keep
data class MarketRecord(
    @SerializedName("state")        val state:       String? = null,
    @SerializedName("district")     val district:    String? = null,
    @SerializedName("market")       val market:      String? = null,
    @SerializedName("commodity")    val commodity:   String? = null,
    @SerializedName("variety")      val variety:     String? = null,
    @SerializedName("arrival_date") val arrivalDate: String? = null,
    @SerializedName("min_price")    val minPrice:    String? = null,
    @SerializedName("max_price")    val maxPrice:    String? = null,
    @SerializedName("modal_price")  val modalPrice:  String? = null
) {
    /**
     * Returns true if this record has at least one price value set.
     * Useful for filtering out incomplete records.
     */
    fun hasPriceData(): Boolean = !minPrice.isNullOrBlank() ||
            !maxPrice.isNullOrBlank() ||
            !modalPrice.isNullOrBlank()

    /**
     * Returns true if both commodity and market are present.
     * Useful for completeness checks before displaying.
     */
    fun isComplete(): Boolean = !commodity.isNullOrBlank() && !market.isNullOrBlank()
}