package com.krishimitra

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Login screen for KrishiMitra.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var etEmail: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var btnLogin: MaterialButton
    private lateinit var progressBar: ProgressBar

    private val TAG = "LoginActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ── Persistent login: skip to MainActivity if already logged in ──
        val prefs = getSharedPreferences("KrishiSession", MODE_PRIVATE)
        if (prefs.getBoolean("isLoggedIn", false) && prefs.getLong("uid", -1) != -1L) {
            goToMain()
            return
        }

        setContentView(R.layout.login_activity)


        tilEmail = findViewById(R.id.tilEmail)
        tilPassword = findViewById(R.id.tilPassword)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        progressBar = findViewById(R.id.progressBarLogin)

        findViewById<TextView>(R.id.tvForgot).setOnClickListener {
            val email = etEmail.text.toString().trim()
            if (email.isEmpty()) {
                tilEmail.error = getString(R.string.email_hint)
                return@setOnClickListener
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                tilEmail.error = getString(R.string.error_invalid_email)
                return@setOnClickListener
            }
            tilEmail.error = null

            // TODO: Call your Spring Boot /auth/forgot-password endpoint here
            showToast("Password reset will be available soon.")
        }

        findViewById<TextView>(R.id.tvRegister).setOnClickListener {
            startActivity(Intent(this, SignupActivity::class.java))
        }

        btnLogin.setOnClickListener {
            try {
                val username = etEmail.text.toString().trim()
                val password = etPassword.text.toString()

                if (!validateLoginInputs(username, password)) return@setOnClickListener

                setLoading(true)
                Log.d(TAG, "Attempting login for: $username")

                val loginRequest = LoginRequest(username, password)

                try {
                    val call = RetrofitClient.api.login(loginRequest)

                    call.enqueue(object : retrofit2.Callback<LoginResponse> {
                        override fun onResponse(
                            call: retrofit2.Call<LoginResponse>,
                            response: retrofit2.Response<LoginResponse>
                        ) {
                            if (isFinishing || isDestroyed) return
                            setLoading(false)
                            Log.d(TAG, "Response received: ${response.code()}")

                            if (response.isSuccessful && response.body() != null) {
                                val user = response.body()!!
                                Log.d(TAG, "Login successful for user: ${user.name}")

                                val prefs = getSharedPreferences("KrishiSession", MODE_PRIVATE)
                                prefs.edit()
                                    .putBoolean("isLoggedIn", true)
                                    .putLong("uid", user.uid)
                                    .putString("name", user.name)
                                    .putString("email", user.email)
                                    .apply()

                                showToast("Welcome ${user.name}")
                                goToMain()
                            } else {
                                val errorMsg = "Invalid credentials or server error (${response.code()})"
                                Log.e(TAG, errorMsg)
                                showToast(errorMsg)
                            }
                        }

                        override fun onFailure(
                            call: retrofit2.Call<LoginResponse>,
                            t: Throwable
                        ) {
                            if (isFinishing || isDestroyed) return
                            setLoading(false)
                            Log.e(TAG, "Login failed: ${t.message}", t)
                            showToast("Connection failed: ${t.localizedMessage}")
                        }
                    })
                } catch (e: Exception) {
                    setLoading(false)
                    Log.e(TAG, "Failed to create API call: ${e.message}", e)
                    showToast("Connection error: ${e.message}")
                }
            } catch (e: Exception) {
                setLoading(false)
                Log.e(TAG, "Crash in Login Button Click: ${e.message}", e)
                showToast("An error occurred: ${e.message}")
            }
        }
    }

    private fun validateLoginInputs(email: String, password: String): Boolean {
        var isValid = true
        
        if (email.isEmpty()) {
            tilEmail.error = getString(R.string.email_hint)
            isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.error = getString(R.string.error_invalid_email)
            isValid = false
        } else {
            tilEmail.error = null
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
        
        return isValid
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    private fun setLoading(loading: Boolean) {
        btnLogin.isEnabled = !loading
        btnLogin.text = if (loading) getString(R.string.btn_logging_in) else getString(R.string.btn_login)
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
    }
}