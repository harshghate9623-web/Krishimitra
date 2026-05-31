package com.krishimitra

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.camera.core.ExperimentalGetImage
import androidx.core.os.LocaleListCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.bumptech.glide.Glide
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationView

/**
 * Main Activity for KrishiMitra.
 * Optimized with Show/Hide fragment strategy for zero-latency tab switching.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView
    private lateinit var customBottomNav: LinearLayout

    private lateinit var sharedViewModel: SharedFarmViewModel

    private lateinit var ivProfileHeader: ImageView
    private lateinit var tvNameHeader: TextView
    private lateinit var tvEmailHeader: TextView

    private val TAG = "MainActivity"

    // Fragment tags for show/hide strategy
    private val TAG_HOME = "home"
    private val TAG_AR = "ar"
    private val TAG_AI = "ai"
    private val TAG_MARKET = "market"
    private val TAG_ADVISORY = "advisory"

    private var activeFragment: Fragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        sharedViewModel = ViewModelProvider(this)[SharedFarmViewModel::class.java]

        initViews()
        setupToolbar()
        setupBottomNav()
        setupDrawerNav()
        setupBackPressed()
        fetchUserProfile()

        if (savedInstanceState == null) {
            initializeFragments()
        } else {
            // Restore active fragment reference after process death
            val currentId = savedInstanceState.getInt("selected_nav_id", R.id.nav_home_container)
            val currentTag = getTagByNavId(currentId)
            activeFragment = supportFragmentManager.findFragmentByTag(currentTag)
            updateBottomNavUI(currentId)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selected_nav_id", currentSelectedNavId)
    }

    @OptIn(ExperimentalGetImage::class)
    private fun initializeFragments() {
        val homeFragment = HomeFragment()
        val cropSelectFragment = CropSelectFragment()
        val aiFragment = AIAskFragment()
        val newsFragment = NewsFragment()
        val advisoryFragment = AdvisoryFragment()

        supportFragmentManager.beginTransaction().apply {
            add(R.id.fragmentContainer, advisoryFragment, TAG_ADVISORY).hide(advisoryFragment)
            add(R.id.fragmentContainer, newsFragment, TAG_MARKET).hide(newsFragment)
            add(R.id.fragmentContainer, aiFragment, TAG_AI).hide(aiFragment)
            add(R.id.fragmentContainer, cropSelectFragment, TAG_AR).hide(cropSelectFragment)
            add(R.id.fragmentContainer, homeFragment, TAG_HOME)
            commit()
        }
        activeFragment = homeFragment
        updateBottomNavUI(R.id.nav_home_container)
    }

    override fun onStart() {
        super.onStart()

        val prefs = getSharedPreferences("KrishiSession", MODE_PRIVATE)
        val loggedIn = prefs.getBoolean("isLoggedIn", false)

        if (!loggedIn) {
            startActivity(Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    private fun initViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        navigationView = findViewById(R.id.navigationView)
        customBottomNav = findViewById(R.id.customBottomNav)

        // Fix for NullPointerException when accessing header
        val headerView = if (navigationView.headerCount > 0) {
            navigationView.getHeaderView(0)
        } else {
            navigationView.inflateHeaderView(R.layout.drawer_header)
        }

        ivProfileHeader = headerView.findViewById(R.id.ivUserProfile)
        tvNameHeader = headerView.findViewById(R.id.tvUserNameDrawer)
        tvEmailHeader = headerView.findViewById(R.id.tvUserEmailDrawer)

        // Disable automatic icon tinting to show custom colorful logos
        navigationView.itemIconTintList = null
    }

    private fun setupToolbar() {
        findViewById<MaterialToolbar>(R.id.topBar).setNavigationOnClickListener {
            // Hamburger menu is on the START side (left)
            drawerLayout.openDrawer(GravityCompat.START)
        }
    }

    private fun setLocale(langCode: String) {
        val prefs = getSharedPreferences("Settings", Context.MODE_PRIVATE)
        prefs.edit().putString("My_Lang", langCode).apply()
        sharedViewModel.currentLanguageCode = langCode
        val appLocale: LocaleListCompat = LocaleListCompat.forLanguageTags(langCode)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

    private var currentSelectedNavId = R.id.nav_home_container

    private fun setupBottomNav() {
        val navIds = listOf(
            R.id.nav_home_container,
            R.id.nav_ar_container,
            R.id.nav_ai_container,
            R.id.nav_market_container,
            R.id.nav_advisory_container
        )

        navIds.forEach { id ->
            findViewById<View>(id).setOnClickListener {
                if (currentSelectedNavId != id) {
                    handleTabClick(id)
                }
            }
        }
    }

    private fun handleTabClick(selectedId: Int) {
        // Clear sub-fragments backstack to ensure we return to top-level tabs
        while (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStackImmediate()
        }

        updateBottomNavUI(selectedId)

        val targetTag = getTagByNavId(selectedId)
        val targetFragment = supportFragmentManager.findFragmentByTag(targetTag)

        if (targetFragment != null && targetFragment != activeFragment) {
            supportFragmentManager.beginTransaction()
                .setCustomAnimations(
                    R.anim.slide_in_right,
                    R.anim.slide_out_left
                )
                .hide(activeFragment!!)
                .show(targetFragment)
                .commitNow()
            activeFragment = targetFragment
        }
    }

    private fun updateBottomNavUI(selectedId: Int) {
        currentSelectedNavId = selectedId
        val transition = android.transition.AutoTransition().apply {
            duration = 200
            interpolator = android.view.animation.DecelerateInterpolator()
        }
        android.transition.TransitionManager.beginDelayedTransition(customBottomNav, transition)

        val navItems = listOf(
            Triple(R.id.nav_home_container, R.id.nav_home_icon, R.id.nav_home_text),
            Triple(R.id.nav_ar_container, R.id.nav_ar_icon, R.id.nav_ar_text),
            Triple(R.id.nav_ai_container, R.id.nav_ai_icon, R.id.nav_ai_text),
            Triple(R.id.nav_market_container, R.id.nav_market_icon, R.id.nav_market_text),
            Triple(R.id.nav_advisory_container, R.id.nav_advisory_icon, R.id.nav_advisory_text)
        )

        for ((containerId, iconId, textId) in navItems) {
            val container = findViewById<LinearLayout>(containerId)
            val icon = findViewById<ImageView>(iconId)
            val text = findViewById<TextView>(textId)

            if (containerId == selectedId) {
                container.setBackgroundResource(R.drawable.bg_bottom_nav_selected)
                icon.setColorFilter(androidx.core.content.ContextCompat.getColor(this, android.R.color.white))
                text.visibility = View.VISIBLE
            } else {
                container.setBackgroundResource(R.drawable.bg_bottom_nav_unselected)
                // Need to use primary color for unselected icons as per the design
                val typedValue = android.util.TypedValue()
                theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true)
                icon.setColorFilter(typedValue.data)
                text.visibility = View.GONE
            }
        }
    }

    private fun getTagByNavId(id: Int): String = when (id) {
        R.id.nav_home_container -> TAG_HOME
        R.id.nav_ar_container -> TAG_AR
        R.id.nav_ai_container -> TAG_AI
        R.id.nav_market_container -> TAG_MARKET
        R.id.nav_advisory_container -> TAG_ADVISORY
        else -> TAG_HOME
    }

    private fun setupDrawerNav() {
        navigationView.setNavigationItemSelectedListener { menuItem ->
            val fragment: Fragment? = when (menuItem.itemId) {
                R.id.menu_profile -> ProfileFragment()
                R.id.menu_history -> HistoryFragment()
                R.id.menu_farm_history -> FarmHistoryFragment()
                R.id.menu_about -> AboutUsFragment()
                R.id.menu_logout -> {

                    val prefs = getSharedPreferences("KrishiSession", MODE_PRIVATE)
                    prefs.edit().clear().apply()

                    startActivity(Intent(this, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()

                    null
                }
                else -> null
            }
            fragment?.let { f -> loadFragment(f, addToBackStack = true) }
            drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
    }

    private fun setupBackPressed() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        drawerLayout.isDrawerOpen(GravityCompat.START) -> drawerLayout.closeDrawer(GravityCompat.START)
                        supportFragmentManager.backStackEntryCount > 0 -> {
                            supportFragmentManager.popBackStack()
                            // After popping, the activeFragment (the tab) will be shown again automatically
                            // because it was hidden in loadFragment
                        }
                        currentSelectedNavId != R.id.nav_home_container -> handleTabClick(R.id.nav_home_container)
                        else -> {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )
    }

    private fun fetchUserProfile() {
        val prefs = getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val name = prefs.getString("name", "Farmer") ?: "Farmer"
        val email = prefs.getString("email", "") ?: ""
        
        tvNameHeader.text = name
        tvEmailHeader.text = email
    }

    fun loadFragment(fragment: Fragment, addToBackStack: Boolean = true) {
        if (isDestroyed || isFinishing) return
        val transaction = supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                R.anim.slide_in_right,
                R.anim.slide_out_left,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )

        // Hide current active tab fragment if it exists to prevent overlap
        activeFragment?.let { transaction.hide(it) }

        transaction.add(R.id.fragmentContainer, fragment)
        if (addToBackStack) transaction.addToBackStack(null)
        transaction.commit()
    }

    fun switchTab(navItemId: Int) { handleTabClick(navItemId) }

    fun navigateToAIAsk(disease: String) {
        sharedViewModel.pendingDisease = disease
        handleTabClick(R.id.nav_ai_container)
    }

    fun navigateToNews(type: String) {
        val fragment = NewsFragment().apply { arguments = Bundle().apply { putString("type", type) } }
        loadFragment(fragment, addToBackStack = true)
    }

    /**
     * Opens the AR Live camera scanner pre-filtered to the selected crop.
     * Called by CropSelectFragment after the user picks a crop.
     * The ARLiveFragment is pushed onto the back stack so pressing Back
     * returns to the crop selection screen.
     */
    @OptIn(ExperimentalGetImage::class)
    fun openARWithCrop(cropName: String) {
        val arFragment = ARLiveFragment.newInstance(cropName)
        loadFragment(arFragment, addToBackStack = true)
    }

    /**
     * Opens the AnalyzeFragment scanner pre-filtered to the selected crop (if provided).
     * Called by UploadCropSelectFragment after the user picks a crop or clicks No Idea.
     */
    fun openAnalyzeWithCrop(cropName: String?) {
        val analyzeFragment = AnalyzeFragment.newInstance(cropName)
        loadFragment(analyzeFragment, addToBackStack = true)
    }
}