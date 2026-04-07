package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class ProfileFragment : Fragment() {

    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth
    private lateinit var advisoryViewModel: AdvisoryViewModel

    private var etName: TextInputEditText? = null
    private var etEmail: TextInputEditText? = null
    private var etPhone: TextInputEditText? = null
    private var btnUpdate: MaterialButton? = null
    private var farmsContainer: LinearLayout? = null
    private var progressBar: ProgressBar? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_profile, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
        advisoryViewModel = ViewModelProvider(requireActivity())[AdvisoryViewModel::class.java]

        etName = view.findViewById(R.id.etProfileName)
        etEmail = view.findViewById(R.id.etProfileEmail)
        etPhone = view.findViewById(R.id.etProfilePhone)
        btnUpdate = view.findViewById(R.id.btnUpdateProfile)
        farmsContainer = view.findViewById(R.id.profileFarmsContainer)
        progressBar = view.findViewById(R.id.progressBarProfile)

        fetchUserData()
        btnUpdate?.setOnClickListener { updateProfile() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        etName = null
        etEmail = null
        etPhone = null
        btnUpdate = null
        farmsContainer = null
        progressBar = null
    }

    private fun fetchUserData() {
        val userId = auth.currentUser?.uid ?: return
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { db.collection("users").document(userId).get().await() }
                if (!isAdded) return@launch
                setLoading(false)
                etName?.setText(doc.getString("name") ?: "")
                etEmail?.setText(auth.currentUser?.email ?: doc.getString("email") ?: "")
                etPhone?.setText(doc.getString("phone") ?: "")
                @Suppress("UNCHECKED_CAST")
                val farms = doc.get("farms") as? List<Map<String, Any>> ?: emptyList()
                displayFarms(farms)
            } catch (e: Exception) {
                if (!isAdded) return@launch
                setLoading(false)
                showToast(getString(R.string.failed_to_load_profile))
            }
        }
    }

    private fun displayFarms(farms: List<Map<String, Any>>) {
        if (!isAdded) return
        val container = farmsContainer ?: return
        container.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        farms.forEachIndexed { index, farm ->
            val farmView = inflater.inflate(R.layout.item_farm_input, container, false)
            farmView.findViewById<TextView>(R.id.tvFarmLabel).text = getString(R.string.label_farm_num, index + 1)
            farmView.findViewById<TextInputEditText>(R.id.etFarmName).setText(farm["name"] as? String ?: "")
            farmView.findViewById<TextInputEditText>(R.id.etFarmSize).setText(farm["size"] as? String ?: "")
            farmView.findViewById<TextInputEditText>(R.id.etFarmLocation).setText(farm["location"] as? String ?: "")
            farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop).setText(farm["currentCrop"] as? String ?: "")
            farmView.findViewById<View>(R.id.tvSoilLabel).visibility = View.GONE
            farmView.findViewById<View>(R.id.layoutSoilNPK).visibility = View.GONE
            container.addView(farmView)
        }
    }

    private fun updateProfile() {
        val userId = auth.currentUser?.uid ?: return
        val newName = etName?.text.toString().trim()
        if (newName.isEmpty()) {
            showToast(getString(R.string.name_empty_error))
            return
        }
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { db.collection("users").document(userId).get().await() }
                if (!isAdded) return@launch
                @Suppress("UNCHECKED_CAST")
                val currentFarms = (doc.get("farms") as? List<Map<String, Any>>)?.map { it.toMutableMap() }?.toMutableList() ?: mutableListOf()
                val container = farmsContainer ?: return@launch
                if (container.childCount != currentFarms.size) {
                    setLoading(false)
                    showToast(getString(R.string.data_mismatch_error))
                    return@launch
                }
                var resetAdvisory = false
                val updatedFarms = mutableListOf<Map<String, Any>>()
                for (i in 0 until container.childCount) {
                    val farmView = container.getChildAt(i)
                    val farmData = currentFarms[i].toMutableMap()
                    val newFarmName = farmView.findViewById<TextInputEditText>(R.id.etFarmName).text.toString().trim()
                    val newCrop = farmView.findViewById<TextInputEditText>(R.id.etCurrentCrop).text.toString().trim()
                    val newLocation = farmView.findViewById<TextInputEditText>(R.id.etFarmLocation).text.toString().trim()
                    val oldFarmName = (farmData["name"] as? String ?: "").trim()
                    val oldCrop = (farmData["currentCrop"] as? String ?: "").trim()
                    val oldLocation = (farmData["location"] as? String ?: "").trim()
                    if (newCrop.lowercase() != oldCrop.lowercase() || newLocation.lowercase() != oldLocation.lowercase() || newFarmName != oldFarmName) {
                        farmData["progress"] = 0L
                        resetAdvisory = true
                        if (oldFarmName == advisoryViewModel.currentFarm) advisoryViewModel.currentFarm = newFarmName
                    }
                    farmData["name"] = newFarmName
                    farmData["currentCrop"] = newCrop
                    farmData["location"] = newLocation
                    farmData["size"] = farmView.findViewById<TextInputEditText>(R.id.etFarmSize).text.toString().trim()
                    updatedFarms.add(farmData)
                }
                withContext(Dispatchers.IO) { db.collection("users").document(userId).update(mapOf("name" to newName, "farms" to updatedFarms)).await() }
                if (!isAdded) return@launch
                if (resetAdvisory) {
                    advisoryViewModel.isInitialized = false
                    advisoryViewModel.farmData.clear()
                    showToast(getString(R.string.profile_updated_toast))
                } else showToast(getString(R.string.profile_updated_toast))
                setLoading(false)
            } catch (e: Exception) {
                if (!isAdded) return@launch
                setLoading(false)
                showToast(getString(R.string.error_load_failed))
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        if (!isAdded) return
        btnUpdate?.isEnabled = !loading
        progressBar?.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(msg: String) {
        if (isAdded) Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }
}