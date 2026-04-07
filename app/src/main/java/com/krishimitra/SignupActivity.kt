package com.krishimitra

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.UUID

/**
 * Signup screen for KrishiMitra.
 */
class SignupActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    
    private lateinit var tilFullName: TextInputLayout
    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPhone: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var tilNumFarms: TextInputLayout
    
    private lateinit var etFullName: TextInputEditText
    private lateinit var etEmail: TextInputEditText
    private lateinit var etPhone: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var etNumFarms: TextInputEditText
    
    private lateinit var farmDetailsContainer: LinearLayout
    private lateinit var btnSignup: MaterialButton
    private lateinit var progressBar: ProgressBar

    private val maxFarms = 10
    private val TAG = "SignupActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.signup_activity)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tilFullName = findViewById(R.id.tilFullName)
        tilEmail = findViewById(R.id.tilEmail)
        tilPhone = findViewById(R.id.tilPhone)
        tilPassword = findViewById(R.id.tilPassword)
        tilNumFarms = findViewById(R.id.tilNumFarms)

        etFullName = findViewById(R.id.etFullName)
        etEmail = findViewById(R.id.etEmail)
        etPhone = findViewById(R.id.etPhone)
        etPassword = findViewById(R.id.etPassword)
        etNumFarms = findViewById(R.id.etNumFarms)
        
        farmDetailsContainer = findViewById(R.id.farmDetailsContainer)
        btnSignup = findViewById(R.id.btnSignup)
        progressBar = findViewById(R.id.progressBarSignup)

        if (auth.currentUser != null) {
            goToMain()
            return
        }

        findViewById<TextView>(R.id.tvLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        etNumFarms.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val numFarms = (s.toString().toIntOrNull() ?: 0).coerceIn(0, maxFarms)
                updateFarmInputFields(numFarms)
            }
        })

        btnSignup.setOnClickListener {
            val name = etFullName.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val phone = etPhone.text.toString().trim()
            val password = etPassword.text.toString()
            val numFarmsStr = etNumFarms.text.toString().trim()
            val numFarms = numFarmsStr.toIntOrNull() ?: 0

            if (!validateSignupInputs(name, email, phone, password, numFarmsStr)) return@setOnClickListener
            val farms = collectFarmData() ?: return@setOnClickListener

            setLoading(true)
            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener { authTask ->
                    if (authTask.isSuccessful) {
                        val userId = auth.currentUser?.uid ?: return@addOnCompleteListener
                        val userData = mapOf(
                            "uid" to userId,
                            "name" to name,
                            "email" to email,
                            "phone" to phone,
                            "profileImage" to "",
                            "numFarms" to numFarms,
                            "farms" to farms
                        )
                        
                        db.collection("users").document(userId).set(userData)
                            .addOnSuccessListener {
                                setLoading(false)
                                showToast(getString(R.string.toast_account_created))
                                goToMain()
                            }
                            .addOnFailureListener { e ->
                                setLoading(false)
                                // If database write fails, we should ideally delete the auth user
                                // to allow them to try signing up again with the same email.
                                auth.currentUser?.delete()
                                val errorMsg = "Database Error: ${e.localizedMessage}"
                                showToast(errorMsg)
                                Log.e(TAG, "Firestore write failed: $errorMsg", e)
                            }
                    } else {
                        setLoading(false)
                        val errorMsg = authTask.exception?.localizedMessage ?: getString(R.string.connection_failed)
                        showToast(errorMsg)
                        Log.e(TAG, "Auth signup failed: $errorMsg", authTask.exception)
                    }
                }
        }
    }

    private fun validateSignupInputs(name: String, email: String, phone: String, password: String, numFarmsStr: String): Boolean {
        var isValid = true
        
        if (name.isEmpty()) {
            tilFullName.error = getString(R.string.error_field_required)
            isValid = false
        } else {
            tilFullName.error = null
        }

        if (email.isEmpty()) {
            tilEmail.error = getString(R.string.email_hint)
            isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.error = getString(R.string.error_invalid_email)
            isValid = false
        } else {
            tilEmail.error = null
        }

        if (phone.isEmpty()) {
            tilPhone.error = getString(R.string.error_field_required)
            isValid = false
        } else {
            tilPhone.error = null
        }

        if (password.isEmpty()) {
            tilPassword.error = getString(R.string.password_hint)
            isValid = false
        } else if (password.length < 6) {
            tilPassword.error = getString(R.string.error_password_too_short)
            isValid = false
        } else {
            tilPassword.error = null
        }

        val numFarms = numFarmsStr.toIntOrNull() ?: 0
        if (numFarmsStr.isEmpty() || numFarms <= 0 || numFarms > maxFarms) {
            tilNumFarms.error = getString(R.string.error_num_farms_invalid)
            isValid = false
        } else {
            tilNumFarms.error = null
        }
        
        return isValid
    }

    private fun collectFarmData(): List<Map<String, Any>>? {
        val farms = mutableListOf<Map<String, Any>>()
        for (i in 0 until farmDetailsContainer.childCount) {
            val farmView = farmDetailsContainer.getChildAt(i)
            val etFarmName = farmView.findViewById<TextInputEditText>(R.id.etFarmName)
            val etFarmSize = farmView.findViewById<TextInputEditText>(R.id.etFarmSize)
            val etFarmLocation = farmView.findViewById<TextInputEditText>(R.id.etFarmLocation)
            val etCurrentCrop = farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop)
            
            val farmName = etFarmName.text.toString().trim()
            val farmSize = etFarmSize.text.toString().trim()
            val farmLocation = etFarmLocation.text.toString().trim()
            val currentCrop = etCurrentCrop.text.toString().trim()
            
            val soilN = farmView.findViewById<TextInputEditText>(R.id.etSoilN).text.toString().toIntOrNull() ?: 0
            val soilP = farmView.findViewById<TextInputEditText>(R.id.etSoilP).text.toString().toIntOrNull() ?: 0
            val soilK = farmView.findViewById<TextInputEditText>(R.id.etSoilK).text.toString().toIntOrNull() ?: 0

            if (farmName.isEmpty() || farmSize.isEmpty() || farmLocation.isEmpty() || currentCrop.isEmpty()) {
                showToast(getString(R.string.farm_name_empty_error, i + 1))
                return null
            }
            farms.add(mapOf(
                "id" to UUID.randomUUID().toString(),
                "name" to farmName,
                "size" to farmSize,
                "location" to farmLocation,
                "currentCrop" to currentCrop,
                "soilN" to soilN,
                "soilP" to soilP,
                "soilK" to soilK,
                "progress" to 0
            ))
        }
        return farms
    }

    private fun updateFarmInputFields(count: Int) {
        farmDetailsContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (i in 1..count) {
            val farmView = inflater.inflate(R.layout.item_farm_input, farmDetailsContainer, false)
            farmView.findViewById<TextView>(R.id.tvFarmLabel).text = getString(R.string.label_farm_num, i)
            farmDetailsContainer.addView(farmView)
        }
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    private fun setLoading(loading: Boolean) {
        btnSignup.isEnabled = !loading
        btnSignup.text = if (loading) getString(R.string.btn_creating_account) else getString(R.string.btn_create_account)
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}