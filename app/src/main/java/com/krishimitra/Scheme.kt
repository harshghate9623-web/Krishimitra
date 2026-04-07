package com.krishimitra

/**
 * Government agriculture scheme information.
 *
 * @property name Scheme name (e.g., "PM-KISAN Nidhi")
 * @property type Scheme category (e.g., "Subsidy", "Insurance", "Loan")
 * @property description Detailed explanation of benefits and coverage
 * @property eligibility Farmer eligibility criteria
 * @property url Optional link to official government page
 *               Used by SchemeAdapter to open scheme details in browser
 */
data class Scheme(
    val name: String,
    val type: String,
    val description: String,
    val eligibility: String,
    /**
     * ✅ IMPROVEMENT: URL field added
     * Allows "View Details" button to open official government pages.
     * Fallback to Google Search if URL is missing.
     */
    val url: String? = null
)

/**
 * Central repository of government agriculture schemes.
 * Covers major schemes relevant to Indian farmers.
 *
 * DATA STRUCTURE:
 * - Income support: PM-KISAN
 * - Crop insurance: PM Fasal Bima
 * - Credit/loans: Kisan Credit Card
 * - Soil health: Soil Health Card
 * - Irrigation: PM Krishi Sinchai
 * - Marketing: eNAM
 * - Organic farming: Paramparagat Krishi Vikas
 *
 * ✅ Easily expandable — add more schemes to the list.
 * Consider moving to Firestore in future for dynamic updates.
 */
object SchemeData {
    val schemes = listOf(
        Scheme(
            name = "PM-KISAN Nidhi",
            type = "Subsidy",
            description = "Direct income support of ₹6,000 per year to all landholding farmer families, " +
                    "paid in three equal instalments. Helps with seeds, fertilizer, and agricultural inputs.",
            eligibility = "All landholding farmers (marginal, small, and large)",
            url = "https://pmkisan.gov.in"
        ),

        Scheme(
            name = "PM Fasal Bima Yojana",
            type = "Insurance",
            description = "Financial support to farmers suffering crop loss or damage due to natural calamities, " +
                    "pests, and diseases. Provides compensation to recover losses.",
            eligibility = "All farmers including sharecroppers and tenant farmers",
            url = "https://pmfby.gov.in"
        ),

        Scheme(
            name = "Kisan Credit Card",
            type = "Loan",
            description = "Short-term credit for cultivation expenses, post-harvest expenses, and allied activities " +
                    "at subsidised interest rates. Flexible repayment options.",
            eligibility = "Owner cultivators, tenant farmers, sharecroppers (with land records)",
            url = "https://www.nabard.org/content.aspx?id=573"
        ),

        Scheme(
            name = "Soil Health Card Scheme",
            type = "Advisory",
            description = "Provides farmers with detailed information on soil nutrient status and crop-wise " +
                    "fertiliser recommendations every 2 years. Reduces fertilizer waste, improves crop yield.",
            eligibility = "All farmers",
            url = "https://soilhealth.dac.gov.in"
        ),

        Scheme(
            name = "PM Krishi Sinchai Yojana",
            type = "Irrigation",
            description = "Focuses on assured irrigation and 'Per Drop More Crop' — expanding irrigation coverage " +
                    "and improving water use efficiency through drip and sprinkler systems.",
            eligibility = "All farmers with cultivable land",
            url = "https://pmksy.gov.in"
        ),

        Scheme(
            name = "eNAM",
            type = "Market",
            description = "Electronic National Agriculture Market — pan-India online trading portal for agricultural " +
                    "commodities. Eliminates middlemen, improves prices for farmers.",
            eligibility = "Farmers, traders, and buyers registered with local APMC (mandi)",
            url = "https://enam.gov.in"
        ),

        Scheme(
            name = "Paramparagat Krishi Vikas Yojana",
            type = "Organic",
            description = "Promotes organic farming through adoption of organic village clusters and certification support. " +
                    "Subsidizes input costs for organic certification.",
            eligibility = "Farmers willing to adopt certified organic practices (3-year commitment)",
            url = "https://pgsindia-ncof.gov.in/PKVY/Index.aspx"
        )
    )
}