package com.krishimitra

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Fragment for editing soil NPK values.
 */
class SoilEditFragment : Fragment() {

    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    private var etN: TextInputEditText? = null
    private var etP: TextInputEditText? = null
    private var etK: TextInputEditText? = null
    private var btnSave: MaterialButton? = null
    private var tvFarmName: TextView? = null
    private var progressBar: ProgressBar? = null

    private var farmId: String? = null
    private var farmName: String? = null

    private val TAG = "SoilEditFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_soil_edit, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        etN = view.findViewById(R.id.etSoilNEdit)
        etP = view.findViewById(R.id.etSoilPEdit)
        etK = view.findViewById(R.id.etSoilKEdit)
        btnSave = view.findViewById(R.id.btnSaveSoil)
        tvFarmName = view.findViewById(R.id.tvFarmNameSoil)
        progressBar = view.findViewById(R.id.progressBarSoil)

        farmId = arguments?.getString("farm_id")
        farmName = arguments?.getString("farm_name")

        if (farmId.isNullOrBlank()) {
            showToast(getString(R.string.error_load_failed))
            parentFragmentManager.popBackStack()
            return
        }

        tvFarmName?.text = farmName?.let { getString(R.string.farm_label_format, it) } ?: getString(R.string.unnamed_farm)

        fetchSoilData()
        btnSave?.setOnClickListener { saveSoilData() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        etN = null
        etP = null
        etK = null
        btnSave = null
        tvFarmName = null
        progressBar = null
    }

    private fun fetchSoilData() {
        val userId = auth.currentUser?.uid ?: return
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { db.collection("users").document(userId).get().await() }
                if (!isAdded) return@launch
                setLoading(false)
                @Suppress("UNCHECKED_CAST")
                val farms = doc.get("farms") as? List<Map<String, Any>> ?: emptyList()
                val farm = farms.find { it["id"] == farmId }
                if (farm != null) {
                    etN?.setText((farm["soilN"] as? Long ?: 0L).toString())
                    etP?.setText((farm["soilP"] as? Long ?: 0L).toString())
                    etK?.setText((farm["soilK"] as? Long ?: 0L).toString())
                } else {
                    showToast(getString(R.string.error_load_failed))
                }
            } catch (e: Exception) {
                if (!isAdded) return@launch
                setLoading(false)
                showToast(getString(R.string.error_load_failed))
            }
        }
    }

    private fun saveSoilData() {
        val userId = auth.currentUser?.uid ?: return
        val n = etN?.text.toString().toIntOrNull()
        val p = etP?.text.toString().toIntOrNull()
        val k = etK?.text.toString().toIntOrNull()

        if (n == null || p == null || k == null || n < 0 || p < 0 || k < 0 || n > 500 || p > 500 || k > 500) {
            showToast(getString(R.string.error_load_failed))
            return
        }

        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { db.collection("users").document(userId).get().await() }
                if (!isAdded) return@launch
                @Suppress("UNCHECKED_CAST")
                val farms = (doc.get("farms") as? List<Map<String, Any>>)?.map { it.toMutableMap() }?.toMutableList() ?: run {
                    setLoading(false)
                    showToast(getString(R.string.error_load_failed))
                    return@launch
                }
                val index = farms.indexOfFirst { it["id"] == farmId }
                if (index == -1) {
                    setLoading(false)
                    showToast(getString(R.string.error_load_failed))
                    return@launch
                }
                farms[index]["soilN"] = n
                farms[index]["soilP"] = p
                farms[index]["soilK"] = k
                withContext(Dispatchers.IO) { db.collection("users").document(userId).update("farms", farms).await() }
                if (!isAdded) return@launch
                setLoading(false)
                showToast(getString(R.string.profile_updated_toast))
                parentFragmentManager.popBackStack()
            } catch (e: Exception) {
                if (!isAdded) return@launch
                setLoading(false)
                showToast(getString(R.string.error_load_failed))
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        if (!isAdded) return
        btnSave?.isEnabled = !loading
        progressBar?.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(msg: String) {
        if (isAdded) Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }
}