package com.krishimitra.data.remote.market

/**
 * Extension functions for MarketRecord to safely parse, format, and display market data.
 *
 * All functions handle:
 * - Null values (return null or safe default string)
 * - Whitespace (trim before parsing)
 * - Comma-separated price values (API quirk: "1,200" from data.gov.in)
 * - Malformed numbers (toDoubleOrNull() — never crashes)
 * - Division by zero (priceVolatilityPercent guards against modal=0)
 */

// ═════════════════════════════════════════════════════════════════════════════
// PRICE PARSING — Safely convert String? to Double?
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Parse modal price as Double.
 * Handles comma-separated values like "1,200" from data.gov.in API.
 * Returns null if price is missing, blank, or non-numeric.
 *
 * @return Parsed Double or null
 */
fun MarketRecord.modalPriceAsDouble(): Double? =
    modalPrice?.replace(",", "")?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

/**
 * Parse minimum price as Double.
 * Handles comma-separated values like "1,200" from data.gov.in API.
 * Returns null if price is missing, blank, or non-numeric.
 *
 * @return Parsed Double or null
 */
fun MarketRecord.minPriceAsDouble(): Double? =
    minPrice?.replace(",", "")?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

/**
 * Parse maximum price as Double.
 * Handles comma-separated values like "1,200" from data.gov.in API.
 * Returns null if price is missing, blank, or non-numeric.
 *
 * @return Parsed Double or null
 */
fun MarketRecord.maxPriceAsDouble(): Double? =
    maxPrice?.replace(",", "")?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

// ═════════════════════════════════════════════════════════════════════════════
// DISPLAY FORMATTING — User-facing strings with proper units and formatting
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Format modal price for display.
 * Returns "₹1,200 / Quintal" or "Price N/A" if parsing fails.
 *
 * Examples:
 * - Input: "1200" → Output: "₹1200 / Quintal"
 * - Input: "1,200" → Output: "₹1200 / Quintal"
 * - Input: null → Output: "Price N/A"
 *
 * @return Formatted string safe for display
 */
fun MarketRecord.formattedModalPrice(): String =
    modalPriceAsDouble()?.let { price ->
        // Format without decimal places (whole number), add thousand separators
        "%,d".format(price.toLong()) + " ₹/Qt"
    } ?: "Price N/A"

/**
 * Format price range (min–max) for display.
 * Returns "₹1,200 – ₹1,500" or "Range N/A" if either price is missing.
 *
 * Examples:
 * - Input: min="1200", max="1500" → Output: "₹1,200 – ₹1,500"
 * - Input: min="1,200", max="1,500" → Output: "₹1,200 – ₹1,500"
 * - Input: min=null, max="1500" → Output: "Range N/A"
 *
 * @return Formatted range string safe for display
 */
fun MarketRecord.formattedPriceRange(): String {
    val min = minPriceAsDouble()
    val max = maxPriceAsDouble()
    return if (min != null && max != null && min <= max) {
        "₹%,d – ₹%,d".format(min.toLong(), max.toLong())
    } else {
        "Range N/A"
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// DISPLAY NAMES — Safe fallback strings for null/empty fields
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Get market name for display, with fallback.
 *
 * Examples:
 * - Input: "Mandi Delhi" → Output: "Mandi Delhi"
 * - Input: null → Output: "Unknown Market"
 * - Input: "   " (whitespace) → Output: "Unknown Market"
 *
 * @return Market name or "Unknown Market" fallback
 */
fun MarketRecord.displayMarket(): String =
    market?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown Market"

/**
 * Get commodity/crop name for display, with fallback.
 *
 * Examples:
 * - Input: "Wheat" → Output: "Wheat"
 * - Input: null → Output: "Unknown Crop"
 * - Input: "   " (whitespace) → Output: "Unknown Crop"
 *
 * @return Commodity name or "Unknown Crop" fallback
 */
fun MarketRecord.displayCommodity(): String =
    commodity?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown Crop"

/**
 * Get district name for display, with fallback.
 *
 * Examples:
 * - Input: "Ludhiana" → Output: "Ludhiana"
 * - Input: null → Output: "Unknown District"
 * - Input: "   " (whitespace) → Output: "Unknown District"
 *
 * @return District name or "Unknown District" fallback
 */
fun MarketRecord.displayDistrict(): String =
    district?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown District"

/**
 * Get state name for display, with fallback.
 *
 * Examples:
 * - Input: "Punjab" → Output: "Punjab"
 * - Input: null → Output: "Unknown State"
 * - Input: "   " (whitespace) → Output: "Unknown State"
 *
 * @return State name or "Unknown State" fallback
 */
fun MarketRecord.displayState(): String =
    state?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown State"

/**
 * Get variety/subtype name for display, with generic fallback.
 *
 * Examples:
 * - Input: "Basmati" → Output: "Basmati"
 * - Input: null → Output: "General"
 * - Input: "   " (whitespace) → Output: "General"
 *
 * @return Variety name or "General" fallback
 */
fun MarketRecord.displayVariety(): String =
    variety?.trim()?.takeIf { it.isNotEmpty() } ?: "General"

// ═════════════════════════════════════════════════════════════════════════════
// ANALYTICS — Price volatility for colour-coding high-risk items
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Calculate price volatility as a percentage spread.
 * Useful for colour-coding records (green=stable, yellow=moderate, red=high volatility).
 *
 * Formula: ((max - min) / modal) * 100
 *
 * Examples:
 * - min=1000, max=1200, modal=1100 → 18.18%
 * - min=1000, max=1000, modal=1000 → 0%
 * - min=null, max=1200, modal=1100 → null (incomplete data)
 * - modal=0 → null (guards against division by zero)
 *
 * @return Volatility percentage (0–100+) or null if data incomplete
 */
fun MarketRecord.priceVolatilityPercent(): Double? {
    val minP = minPriceAsDouble() ?: return null
    val maxP = maxPriceAsDouble() ?: return null
    val modalP = modalPriceAsDouble() ?: return null

    // Guard against division by zero
    if (modalP == 0.0) return null

    // Guard against inverted min/max (data error)
    if (minP > maxP) return null

    return ((maxP - minP) / modalP) * 100.0
}

/**
 * Helper to determine if record has complete data for display.
 * Useful for filtering out incomplete API records before UI rendering.
 *
 * @return true if both commodity and market are present and non-blank
 */
fun MarketRecord.isComplete(): Boolean =
    !commodity.isNullOrBlank() && !market.isNullOrBlank()

/**
 * Helper to check if record has at least one price value set.
 * Useful for filtering before display or analytics.
 *
 * @return true if minPrice, maxPrice, or modalPrice is present
 */
fun MarketRecord.hasPriceData(): Boolean =
    !minPrice.isNullOrBlank() || !maxPrice.isNullOrBlank() || !modalPrice.isNullOrBlank()