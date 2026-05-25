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
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import android.content.Context

/**
 * Fragment for editing soil NPK values.
 */
class SoilEditFragment : Fragment() {

    // Firebase removed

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
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        if (uid == -1L) return

        setLoading(true)
        RetrofitClient.api.getUserFarms(uid).enqueue(object : Callback<List<FarmResponse>> {
            override fun onResponse(call: Call<List<FarmResponse>>, response: Response<List<FarmResponse>>) {
                if (!isAdded) return
                setLoading(false)
                val farms = response.body() ?: emptyList()
                val targetFarmId = farmId?.toLongOrNull()
                val farm = farms.find { it.id == targetFarmId }
                if (farm != null) {
                    etN?.setText(farm.soilN.toInt().toString())
                    etP?.setText(farm.soilP.toInt().toString())
                    etK?.setText(farm.soilK.toInt().toString())
                } else {
                    showToast(getString(R.string.error_load_failed))
                }
            }

            override fun onFailure(call: Call<List<FarmResponse>>, t: Throwable) {
                if (!isAdded) return
                setLoading(false)
                showToast(getString(R.string.error_load_failed))
            }
        })
    }

    private fun saveSoilData() {
        val prefs = requireContext().getSharedPreferences("KrishiSession", Context.MODE_PRIVATE)
        val uid = prefs.getLong("uid", -1)
        val targetFarmId = farmId?.toLongOrNull()
        if (uid == -1L || targetFarmId == null) return

        val n = etN?.text.toString().toIntOrNull()
        val p = etP?.text.toString().toIntOrNull()
        val k = etK?.text.toString().toIntOrNull()

        if (n == null || p == null || k == null || n < 0 || p < 0 || k < 0 || n > 500 || p > 500 || k > 500) {
            showToast(getString(R.string.error_load_failed))
            return
        }

        setLoading(true)

        // Fetch farm first to get other details required for update
        RetrofitClient.api.getUserFarms(uid).enqueue(object : Callback<List<FarmResponse>> {
            override fun onResponse(call: Call<List<FarmResponse>>, response: Response<List<FarmResponse>>) {
                if (!isAdded) return
                val farms = response.body() ?: emptyList()
                val farm = farms.find { it.id == targetFarmId }
                
                if (farm == null) {
                    setLoading(false)
                    showToast(getString(R.string.error_load_failed))
                    return
                }

                val request = FarmUpdateRequest(
                    name = farm.name,
                    size = farm.size,
                    location = farm.location,
                    currentCrop = farm.currentCrop,
                    soilN = n.toDouble(),
                    soilP = p.toDouble(),
                    soilK = k.toDouble(),
                    progress = farm.progress
                )

                RetrofitClient.api.updateFarm(targetFarmId, request).enqueue(object : Callback<String> {
                    override fun onResponse(call: Call<String>, response: Response<String>) {
                        if (!isAdded) return
                        setLoading(false)
                        showToast(getString(R.string.profile_updated_toast))
                        parentFragmentManager.popBackStack()
                    }
                    override fun onFailure(call: Call<String>, t: Throwable) {
                        if (!isAdded) return
                        setLoading(false)
                        showToast(getString(R.string.error_load_failed))
                    }
                })
            }

            override fun onFailure(call: Call<List<FarmResponse>>, t: Throwable) {
                if (!isAdded) return
                setLoading(false)
                showToast(getString(R.string.error_load_failed))
            }
        })
    }

    private fun setLoading(loading: Boolean) {
        if (!isAdded) return
        btnSave?.isEnabled = !loading
        progressBar?.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showToast(msg: String) {
        if (isAdded) Toast.makeText(requireContext().applicationContext, msg, Toast.LENGTH_SHORT).show()
    }
}