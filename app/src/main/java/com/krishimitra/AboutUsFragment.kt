package com.krishimitra

import androidx.fragment.app.Fragment

/**
 * About Us screen for KrishiMitra.
 * Displays static information about the app and its purpose.
 *
 * Features:
 * - No programmatic logic (purely informational)
 * - Layout inflation via constructor (cleaner than onCreateView)
 * - No view binding or lifecycle management needed
 *
 * Layout: fragment_about_us.xml
 * Expected content: Static text views with app info, mission, features, etc.
 */
class AboutUsFragment : Fragment(R.layout.fragment_about_us)