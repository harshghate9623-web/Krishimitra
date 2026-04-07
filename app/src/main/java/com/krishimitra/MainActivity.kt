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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.storage.FirebaseStorage

/**
 * Main Activity for KrishiMitra.
 * Optimized with Show/Hide fragment strategy for zero-latency tab switching.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var spinnerLanguage: Spinner

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val storage: FirebaseStorage by lazy { FirebaseStorage.getInstance() }

    private lateinit var sharedViewModel: SharedFarmViewModel

    private lateinit var ivProfileHeader: ImageView
    private lateinit var tvNameHeader: TextView
    private lateinit var tvEmailHeader: TextView

    private var profileListener: ListenerRegistration? = null

    private var languageUpdateCount = 0
    private val isUpdatingLanguage get() = languageUpdateCount > 0

    private val pickImage = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> uri?.let { saveProfileImage(it) } }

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
        setupLanguageSelector()
        fetchUserProfile()

        if (savedInstanceState == null) {
            initializeFragments()
        } else {
            // Restore active fragment reference after process death
            val currentId = bottomNav.selectedItemId
            val currentTag = getTagByNavId(currentId)
            activeFragment = supportFragmentManager.findFragmentByTag(currentTag)
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun initializeFragments() {
        val homeFragment = HomeFragment()
        val arFragment = ARLiveFragment()
        val aiFragment = AIAskFragment()
        val newsFragment = NewsFragment()
        val advisoryFragment = AdvisoryFragment()

        supportFragmentManager.beginTransaction().apply {
            add(R.id.fragmentContainer, advisoryFragment, TAG_ADVISORY).hide(advisoryFragment)
            add(R.id.fragmentContainer, newsFragment, TAG_MARKET).hide(newsFragment)
            add(R.id.fragmentContainer, aiFragment, TAG_AI).hide(aiFragment)
            add(R.id.fragmentContainer, arFragment, TAG_AR).hide(arFragment)
            add(R.id.fragmentContainer, homeFragment, TAG_HOME)
            commit()
        }
        activeFragment = homeFragment
        bottomNav.selectedItemId = R.id.nav_home
    }

    override fun onStart() {
        super.onStart()
        if (auth.currentUser == null) {
            startActivity(Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        profileListener?.remove()
    }

    private fun initViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        navigationView = findViewById(R.id.navigationView)
        bottomNav = findViewById(R.id.bottomNav)
        spinnerLanguage = findViewById(R.id.spinnerLanguage)

        // Fix for NullPointerException when accessing header
        val headerView = if (navigationView.headerCount > 0) {
            navigationView.getHeaderView(0)
        } else {
            navigationView.inflateHeaderView(R.layout.drawer_header)
        }

        ivProfileHeader = headerView.findViewById(R.id.ivUserProfile)
        tvNameHeader = headerView.findViewById(R.id.tvUserNameDrawer)
        tvEmailHeader = headerView.findViewById(R.id.tvUserEmailDrawer)

        ivProfileHeader.setOnClickListener { pickImage.launch("image/*") }
    }

    private fun setupToolbar() {
        findViewById<MaterialToolbar>(R.id.topBar).setNavigationOnClickListener {
            // Hamburger menu is on the START side (left)
            drawerLayout.openDrawer(GravityCompat.START)
        }
    }

    private fun setupLanguageSelector() {
        val languages = resources.getStringArray(R.array.languages)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, languages)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerLanguage.adapter = adapter

        val prefs = getSharedPreferences("Settings", Context.MODE_PRIVATE)
        val currentLang = prefs.getString("My_Lang", "en") ?: "en"
        sharedViewModel.currentLanguageCode = currentLang

        val selection = when (currentLang) {
            "hi" -> 1
            "mr" -> 2
            else -> 0
        }

        languageUpdateCount++
        spinnerLanguage.setSelection(selection)
        languageUpdateCount--

        spinnerLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (isUpdatingLanguage) return
                val langCode = when (position) {
                    1 -> "hi"
                    2 -> "mr"
                    else -> "en"
                }
                if (langCode != sharedViewModel.currentLanguageCode) setLocale(langCode)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setLocale(langCode: String) {
        val prefs = getSharedPreferences("Settings", Context.MODE_PRIVATE)
        prefs.edit().putString("My_Lang", langCode).apply()
        sharedViewModel.currentLanguageCode = langCode
        val appLocale: LocaleListCompat = LocaleListCompat.forLanguageTags(langCode)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { menuItem ->
            val targetTag = getTagByNavId(menuItem.itemId)
            val targetFragment = supportFragmentManager.findFragmentByTag(targetTag)

            if (targetFragment != null && targetFragment != activeFragment) {
                supportFragmentManager.beginTransaction()
                    .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                    .hide(activeFragment!!)
                    .show(targetFragment)
                    .commit()
                activeFragment = targetFragment
            }
            true
        }
    }

    private fun getTagByNavId(id: Int): String = when (id) {
        R.id.nav_home -> TAG_HOME
        R.id.nav_ar -> TAG_AR
        R.id.nav_ai -> TAG_AI
        R.id.nav_market -> TAG_MARKET
        R.id.nav_advisory -> TAG_ADVISORY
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
                    auth.signOut()
                    startActivity(Intent(this, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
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
                        supportFragmentManager.backStackEntryCount > 0 -> supportFragmentManager.popBackStack()
                        bottomNav.selectedItemId != R.id.nav_home -> bottomNav.selectedItemId = R.id.nav_home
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
        val uid = auth.currentUser?.uid ?: return
        profileListener?.remove()
        profileListener = db.collection("users").document(uid)
            .addSnapshotListener { doc, error ->
                if (error != null || isDestroyed || isFinishing) return@addSnapshotListener
                if (doc != null && doc.exists()) {
                    tvNameHeader.text = doc.getString("name") ?: "Farmer"
                    tvEmailHeader.text = doc.getString("email") ?: ""
                    val imageUrl = doc.getString("profileImage")
                    if (!imageUrl.isNullOrEmpty()) {
                        Glide.with(this).load(imageUrl).circleCrop().into(ivProfileHeader)
                    }
                }
            }
    }

    private fun saveProfileImage(uri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        val storageRef = storage.reference.child("profiles/$uid/avatar.jpg")
        storageRef.putFile(uri)
            .continueWithTask { task ->
                if (!task.isSuccessful) throw task.exception ?: Exception("Upload failed")
                storageRef.downloadUrl
            }
            .addOnSuccessListener { downloadUri ->
                db.collection("users").document(uid).update("profileImage", downloadUri.toString())
                    .addOnSuccessListener {
                        if (!isDestroyed && !isFinishing) {
                            Glide.with(this).load(downloadUri).circleCrop().into(ivProfileHeader)
                            Toast.makeText(this, getString(R.string.profile_updated_toast), Toast.LENGTH_SHORT).show()
                        }
                    }
            }
    }

    fun loadFragment(fragment: Fragment, addToBackStack: Boolean = true) {
        if (isDestroyed || isFinishing) return
        val transaction = supportFragmentManager.beginTransaction()
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
            .add(R.id.fragmentContainer, fragment)
        if (addToBackStack) transaction.addToBackStack(null)
        transaction.commit()
    }

    fun switchTab(navItemId: Int) { bottomNav.selectedItemId = navItemId }

    fun navigateToAIAsk(disease: String) {
        sharedViewModel.pendingDisease = disease
        bottomNav.selectedItemId = R.id.nav_ai
    }

    fun navigateToNews(type: String) {
        val fragment = NewsFragment().apply { arguments = Bundle().apply { putString("type", type) } }
        loadFragment(fragment, addToBackStack = true)
    }
}