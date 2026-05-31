package com.krishimitra

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class ProfileFragment : Fragment() {

    private lateinit var advisoryViewModel: AdvisoryViewModel

    private var etName: TextInputEditText? = null
    private var etEmail: TextInputEditText? = null
    private var etPhone: TextInputEditText? = null
    private var btnUpdate: MaterialButton? = null
    private var btnAddFarm: MaterialButton? = null
    private var farmsContainer: LinearLayout? = null
    private var progressBar: ProgressBar? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_profile, container, false)

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        advisoryViewModel =
            ViewModelProvider(requireActivity())[AdvisoryViewModel::class.java]

        etName = view.findViewById(R.id.etProfileName)
        etEmail = view.findViewById(R.id.etProfileEmail)
        etPhone = view.findViewById(R.id.etProfilePhone)
        btnUpdate = view.findViewById(R.id.btnUpdateProfile)
        btnAddFarm = view.findViewById(R.id.btnAddFarmProfile)
        farmsContainer = view.findViewById(R.id.profileFarmsContainer)
        progressBar = view.findViewById(R.id.progressBarProfile)

        fetchUserData()

        btnUpdate?.setOnClickListener {
            updateProfile()
        }

        btnAddFarm?.setOnClickListener {
            showAddFarmDialog()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()

        etName = null
        etEmail = null
        etPhone = null
        btnUpdate = null
        btnAddFarm = null
        farmsContainer = null
        progressBar = null
    }

    private fun fetchUserData() {

        val prefs = requireContext()
            .getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)

        val uid = prefs.getLong("uid", -1)

        if (uid == -1L) return

        setLoading(true)

        RetrofitClient.api.getUser(uid)
            .enqueue(object : Callback<UserResponse> {

                override fun onResponse(
                    call: Call<UserResponse>,
                    response: Response<UserResponse>
                ) {

                    if (!isAdded) return

                    if (response.isSuccessful &&
                        response.body() != null
                    ) {

                        val user = response.body()!!

                        etName?.setText(user.name)
                        etEmail?.setText(user.email)
                        etPhone?.setText(user.phone)

                        loadFarms(uid)

                    } else {
                        setLoading(false)
                        showToast("Failed to load profile")
                    }
                }

                override fun onFailure(
                    call: Call<UserResponse>,
                    t: Throwable
                ) {
                    if (!isAdded) return

                    setLoading(false)
                    showToast(t.message ?: "Failed to load profile")
                }
            })
    }

    private fun loadFarms(uid: Long) {

        RetrofitClient.api.getUserFarms(uid)
            .enqueue(object : Callback<List<FarmResponse>> {

                override fun onResponse(
                    call: Call<List<FarmResponse>>,
                    response: Response<List<FarmResponse>>
                ) {

                    setLoading(false)

                    if (response.isSuccessful &&
                        response.body() != null
                    ) {
                        displayFarms(response.body()!!, uid)
                    }
                }

                override fun onFailure(
                    call: Call<List<FarmResponse>>,
                    t: Throwable
                ) {
                    setLoading(false)
                    showToast("Failed to load farms")
                }
            })
    }

    private fun displayFarms(
        farms: List<FarmResponse>,
        uid: Long
    ) {

        val container = farmsContainer ?: return

        container.removeAllViews()

        val inflater = LayoutInflater.from(requireContext())

        farms.forEachIndexed { index, farm ->

            val farmView = inflater.inflate(
                R.layout.item_farm_input,
                container,
                false
            )

            farmView.tag = farm.id

            farmView.findViewById<TextView>(R.id.tvFarmLabel).text =
                getString(R.string.label_farm_num, index + 1)

            farmView.findViewById<TextInputEditText>(R.id.etFarmName)
                .setText(farm.name)

            farmView.findViewById<TextInputEditText>(R.id.etFarmSize)
                .setText(farm.size)

            farmView.findViewById<TextInputEditText>(R.id.etFarmLocation)
                .setText(farm.location)

            farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop)
                .setText(farm.currentCrop)

            farmView.findViewById<TextInputEditText>(R.id.etSoilN)
                .setText(farm.soilN.toString())

            farmView.findViewById<TextInputEditText>(R.id.etSoilP)
                .setText(farm.soilP.toString())

            farmView.findViewById<TextInputEditText>(R.id.etSoilK)
                .setText(farm.soilK.toString())

            farmView.findViewById<MaterialButton>(R.id.btnEditFarmIndividual).setOnClickListener {
                updateSingleFarm(farmView)
            }

            farmView.findViewById<MaterialButton>(R.id.btnDeleteFarmIndividual).setOnClickListener {
                confirmDeleteFarm(farm.id, farm.name, uid)
            }

            container.addView(farmView)
        }
    }

    private fun updateProfile() {

        val prefs = requireContext()
            .getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)

        val uid = prefs.getLong("uid", -1)

        if (uid == -1L) return

        val newName = etName?.text.toString().trim()
        val newPhone = etPhone?.text.toString().trim()
        val email = etEmail?.text.toString().trim()

        if (newName.isEmpty()) {
            showToast("Enter name")
            return
        }

        setLoading(true)

        RetrofitClient.api.updateUser(
            uid,
            UserResponse(
                uid = uid,
                name = newName,
                email = email,
                phone = newPhone
            )
        ).enqueue(object : Callback<String> {

            override fun onResponse(
                call: Call<String>,
                response: Response<String>
            ) {
                setLoading(false)
                if (response.isSuccessful) {
                    showToast("Profile Updated")
                } else {
                    showToast("Update failed")
                }
            }

            override fun onFailure(
                call: Call<String>,
                t: Throwable
            ) {
                setLoading(false)
                showToast("Update failed")
            }
        })
    }

    private fun updateSingleFarm(farmView: View) {
        val farmId = farmView.tag.toString().toLong()

        val name = farmView.findViewById<TextInputEditText>(R.id.etFarmName)
            .text.toString().trim()
        val size = farmView.findViewById<TextInputEditText>(R.id.etFarmSize)
            .text.toString().trim()
        val location = farmView.findViewById<TextInputEditText>(R.id.etFarmLocation)
            .text.toString().trim()
        val crop = farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop)
            .text.toString().trim()
        val soilN = farmView.findViewById<TextInputEditText>(R.id.etSoilN)
            .text.toString().toDoubleOrNull() ?: 0.0
        val soilP = farmView.findViewById<TextInputEditText>(R.id.etSoilP)
            .text.toString().toDoubleOrNull() ?: 0.0
        val soilK = farmView.findViewById<TextInputEditText>(R.id.etSoilK)
            .text.toString().toDoubleOrNull() ?: 0.0

        setLoading(true)

        RetrofitClient.api.updateFarm(
            farmId,
            FarmUpdateRequest(
                name = name,
                size = size,
                location = location,
                currentCrop = crop,
                soilN = soilN,
                soilP = soilP,
                soilK = soilK,
                progress = 0
            )
        ).enqueue(object : Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) {
                setLoading(false)
                if (response.isSuccessful) {
                    showToast("Farm updated successfully")

                    // Invalidate advisory cache so new crop triggers fresh plan
                    invalidateAdvisoryCache(farmId, name)

                    // Clear task completion prefs for this farm
                    requireContext()
                        .getSharedPreferences("AdvisoryTasks", Context.MODE_PRIVATE)
                        .edit()
                        .remove("advisory_tasks_$farmId")
                        .apply()
                } else {
                    showToast("Farm update error: ${response.code()}")
                }
            }

            override fun onFailure(call: Call<String>, t: Throwable) {
                setLoading(false)
                showToast(t.message ?: "Network error")
            }
        })
    }

    /**
     * Clears the cached advisory plan for a farm so the Advisory tab
     * will fetch fresh data and regenerate the plan on next visit.
     */
    private fun invalidateAdvisoryCache(farmId: Long, farmName: String) {
        // Remove from AdvisoryViewModel so next fetchFarmsAndSetup creates fresh FarmContext
        advisoryViewModel.farmData.remove(farmName)

        // If this was the currently selected farm, force re-generation
        val idx = advisoryViewModel.farms.indexOfFirst { it.id == farmId }
        if (idx != -1) {
            advisoryViewModel.farms.removeAt(idx)
            if (advisoryViewModel.selectedFarmIndex >= advisoryViewModel.farms.size) {
                advisoryViewModel.selectedFarmIndex = -1
            }
            advisoryViewModel.isInitialized = false
        }
    }

    private fun showAddFarmDialog() {
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        if (uid == -1L) return

        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.item_farm_input, null)
        dialogView.findViewById<View>(R.id.btnEditFarmIndividual).visibility = View.GONE
        dialogView.findViewById<View>(R.id.btnDeleteFarmIndividual).visibility = View.GONE
        dialogView.findViewById<TextView>(R.id.tvFarmLabel).text = getString(R.string.farm_details_label)

        val etFarmName = dialogView.findViewById<TextInputEditText>(R.id.etFarmName)
        val etFarmSize = dialogView.findViewById<TextInputEditText>(R.id.etFarmSize)
        val etFarmLocation = dialogView.findViewById<TextInputEditText>(R.id.etFarmLocation)
        val etCurrentCrop = dialogView.findViewById<TextInputEditText>(R.id.etCurrentCrop)
        val etSoilN = dialogView.findViewById<TextInputEditText>(R.id.etSoilN)
        val etSoilP = dialogView.findViewById<TextInputEditText>(R.id.etSoilP)
        val etSoilK = dialogView.findViewById<TextInputEditText>(R.id.etSoilK)

        android.app.AlertDialog.Builder(requireContext())
            .setTitle("Add New Farm")
            .setView(dialogView)
            .setPositiveButton("Add") { _, _ ->
                val name = etFarmName.text.toString().trim()
                if (name.isEmpty()) {
                    showToast("Farm name is required")
                    return@setPositiveButton
                }

                setLoading(true)

                RetrofitClient.api.addFarm(
                    AddFarmRequest(
                        userUid = uid,
                        name = name,
                        size = etFarmSize.text.toString().trim(),
                        location = etFarmLocation.text.toString().trim(),
                        currentCrop = etCurrentCrop.text.toString().trim(),
                        soilN = etSoilN.text.toString().toDoubleOrNull() ?: 0.0,
                        soilP = etSoilP.text.toString().toDoubleOrNull() ?: 0.0,
                        soilK = etSoilK.text.toString().toDoubleOrNull() ?: 0.0
                    )
                ).enqueue(object : Callback<String> {
                    override fun onResponse(call: Call<String>, response: Response<String>) {
                        if (response.isSuccessful) {
                            showToast("Farm added successfully")
                            // Invalidate advisory cache so Advisory tab re-fetches all farms
                            advisoryViewModel.isInitialized = false
                            loadFarms(uid) // Refresh the list
                        } else {
                            setLoading(false)
                            showToast("Failed to add farm")
                        }
                    }

                    override fun onFailure(call: Call<String>, t: Throwable) {
                        setLoading(false)
                        showToast(t.message ?: "Failed to add farm")
                    }
                })
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteFarm(farmId: Long, farmName: String, uid: Long) {
        android.app.AlertDialog.Builder(requireContext())
            .setTitle("Delete Farm")
            .setMessage("Are you sure you want to delete the farm \"$farmName\"?")
            .setPositiveButton("Delete") { _, _ ->
                deleteFarm(farmId, farmName, uid)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteFarm(farmId: Long, farmName: String, uid: Long) {
        setLoading(true)
        RetrofitClient.api.deleteFarm(farmId).enqueue(object : Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) {
                if (!isAdded) return
                setLoading(false)
                if (response.isSuccessful) {
                    showToast("Farm deleted successfully")
                    invalidateAdvisoryCache(farmId, farmName)
                    
                    // Clear task completion prefs for this farm
                    requireContext()
                        .getSharedPreferences("AdvisoryTasks", Context.MODE_PRIVATE)
                        .edit()
                        .remove("advisory_tasks_$farmId")
                        .apply()
                        
                    loadFarms(uid)
                } else {
                    showToast("Failed to delete farm")
                }
            }

            override fun onFailure(call: Call<String>, t: Throwable) {
                if (!isAdded) return
                setLoading(false)
                showToast(t.message ?: "Failed to delete farm")
            }
        })
    }

    private fun setLoading(
        loading: Boolean
    ) {
        btnUpdate?.isEnabled = !loading
        progressBar?.visibility =
            if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(
        msg: String
    ) {
        if (isAdded) {
            Toast.makeText(
                requireContext().applicationContext,
                msg,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}