package com.krishimitra

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class SignupActivity : AppCompatActivity() {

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.signup_activity)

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

            if (!validateSignupInputs(name, email, phone, password, numFarmsStr))
                return@setOnClickListener

            val farms = collectFarmData() ?: return@setOnClickListener

            setLoading(true)

            RetrofitClient.api.register(
                RegisterRequest(
                    name = name,
                    email = email,
                    phone = phone,
                    password = password,
                    farms = farms
                )
            ).enqueue(object : Callback<MessageResponse> {

                override fun onResponse(
                    call: Call<MessageResponse>,
                    response: Response<MessageResponse>
                ) {
                    setLoading(false)

                    if (response.isSuccessful && response.body() != null) {

                        showToast(response.body()!!.message)

                        startActivity(
                            Intent(
                                this@SignupActivity,
                                LoginActivity::class.java
                            )
                        )
                        finish()

                    } else {
                        showToast("Registration failed")
                    }
                }

                override fun onFailure(
                    call: Call<MessageResponse>,
                    t: Throwable
                ) {
                    setLoading(false)
                    showToast(t.message ?: "Connection failed")
                }
            })
        }
    }

    private fun validateSignupInputs(
        name: String,
        email: String,
        phone: String,
        password: String,
        numFarmsStr: String
    ): Boolean {

        var isValid = true

        if (name.isEmpty()) {
            tilFullName.error = getString(R.string.error_field_required)
            isValid = false
        } else {
            tilFullName.error = null
        }

        if (email.isEmpty()) {
            tilEmail.error = getString(R.string.error_field_required)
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
            tilPassword.error = getString(R.string.error_field_required)
            isValid = false
        } else if (password.length < 6) {
            tilPassword.error = getString(R.string.error_password_too_short)
            isValid = false
        } else {
            tilPassword.error = null
        }

        val numFarms = numFarmsStr.toIntOrNull() ?: 0

        if (numFarms <= 0 || numFarms > maxFarms) {
            tilNumFarms.error = getString(R.string.error_num_farms_invalid)
            isValid = false
        } else {
            tilNumFarms.error = null
        }

        return isValid
    }

    private fun collectFarmData(): List<FarmRequest>? {

        val farms = mutableListOf<FarmRequest>()

        for (i in 0 until farmDetailsContainer.childCount) {

            val farmView = farmDetailsContainer.getChildAt(i)

            val farmName = farmView.findViewById<TextInputEditText>(R.id.etFarmName)
                .text.toString().trim()

            val farmSize = farmView.findViewById<TextInputEditText>(R.id.etFarmSize)
                .text.toString().trim()

            val farmLocation = farmView.findViewById<TextInputEditText>(R.id.etFarmLocation)
                .text.toString().trim()

            val currentCrop = farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop)
                .text.toString().trim()

            val soilN = farmView.findViewById<TextInputEditText>(R.id.etSoilN)
                .text.toString().toDoubleOrNull() ?: 0.0

            val soilP = farmView.findViewById<TextInputEditText>(R.id.etSoilP)
                .text.toString().toDoubleOrNull() ?: 0.0

            val soilK = farmView.findViewById<TextInputEditText>(R.id.etSoilK)
                .text.toString().toDoubleOrNull() ?: 0.0

            if (
                farmName.isEmpty() ||
                farmSize.isEmpty() ||
                farmLocation.isEmpty() ||
                currentCrop.isEmpty()
            ) {
                showToast(getString(R.string.farm_name_empty_error, i + 1))
                return null
            }

            farms.add(
                FarmRequest(
                    name = farmName,
                    size = farmSize,
                    location = farmLocation,
                    currentCrop = currentCrop,
                    soilN = soilN,
                    soilP = soilP,
                    soilK = soilK,
                    progress = 0
                )
            )
        }

        return farms
    }

    private fun updateFarmInputFields(count: Int) {

        farmDetailsContainer.removeAllViews()

        val inflater = LayoutInflater.from(this)

        for (i in 1..count) {

            val farmView = inflater.inflate(
                R.layout.item_farm_input,
                farmDetailsContainer,
                false
            )

            farmView.findViewById<TextView>(R.id.tvFarmLabel).text =
                getString(R.string.label_farm_num, i)

            farmDetailsContainer.addView(farmView)
        }
    }

    private fun setLoading(loading: Boolean) {
        btnSignup.isEnabled = !loading

        btnSignup.text =
            if (loading) getString(R.string.btn_creating_account)
            else getString(R.string.btn_create_account)

        progressBar.visibility =
            if (loading) View.VISIBLE
            else View.GONE
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
    }
}