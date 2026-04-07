package com.krishimitra

/**
 * DEPRECATED: MarketRate was used as a static placeholder during development.
 *
 * ✅ REPLACED BY: [com.krishimitra.data.remote.market.MarketRecord]
 *
 * MarketRecord is fetched live from the data.gov.in Mandi API and provides
 * real-time market prices to farmers. Hardcoded prices in MarketRate are
 * misleading and have been completely removed.
 *
 * If offline/fallback data is needed in future, implement a Room cache
 * backed by [com.krishimitra.data.local.AppDatabase] instead.
 *
 * Migration Path:
 * - Old: MarketRate (hardcoded)
 * - New: MarketRecord (live API) via MarketRetrofitInstance.getInstance(context).api
 *
 * Usage Example:
 * ```
 * val response = MarketRetrofitInstance.getInstance(context)
 *     .api.getMarketRates(state = "Punjab", limit = 50)
 * if (response.isSuccessful) {
 *     val records = response.body()?.records.orEmpty()
 *     records.forEach { record ->
 *         if (record.isComplete() && record.hasPriceData()) {
 *             // Safe to display
 *         }
 *     }
 * }
 * ```
 */
@Deprecated(
    message = "Use MarketRecord from com.krishimitra.data.remote.market instead. " +
            "Fetch live prices via MarketRetrofitInstance.getInstance(context).api",
    replaceWith = ReplaceWith(
        "MarketRecord",
        "com.krishimitra.data.remote.market.MarketRecord"
    ),
    level = DeprecationLevel.WARNING
)
data class MarketRate(
    val cropName: String,
    val mandiName: String,
    val price: String,
    val isUp: Boolean
)