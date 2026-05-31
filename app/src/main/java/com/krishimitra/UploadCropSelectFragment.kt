package com.krishimitra

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import java.io.IOException

/**
 * Crop selection screen shown before the Upload/Analyze fragment.
 *
 * The user picks a crop from a dropdown (auto-populated from labels.txt)
 * and taps "Let's Analyze" to open the image analyzer filtered to that crop,
 * or taps "No Idea" to perform a general unfiltered multi-crop analysis.
 */
class UploadCropSelectFragment : Fragment() {

    private var tilCropSelect: TextInputLayout? = null
    private var actvCropSelect: AutoCompleteTextView? = null
    private var btnLetsAnalyze: MaterialButton? = null
    private var btnNoIdea: MaterialButton? = null
    private var tvCropCount: TextView? = null

    private var selectedCrop: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_upload_crop_select, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tilCropSelect = view.findViewById(R.id.tilCropSelect)
        actvCropSelect = view.findViewById(R.id.actvCropSelect)
        btnLetsAnalyze = view.findViewById(R.id.btnLetsAnalyze)
        btnNoIdea = view.findViewById(R.id.btnNoIdea)
        tvCropCount = view.findViewById(R.id.tvCropCount)

        val cropNames = loadCropNamesFromLabels()
        setupDropdown(cropNames)
        setupButtons()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        tilCropSelect = null
        actvCropSelect = null
        btnLetsAnalyze = null
        btnNoIdea = null
        tvCropCount = null
    }

    /**
     * Reads labels.txt from assets and extracts unique crop names.
     * Each label is in "Crop - Disease" format; we take everything before " - ".
     */
    private fun loadCropNamesFromLabels(): List<String> {
        return try {
            requireContext().assets.open("labels.txt")
                .bufferedReader()
                .readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { line ->
                    val separatorIndex = line.indexOf(" - ")
                    if (separatorIndex > 0) line.substring(0, separatorIndex).trim() else null
                }
                .distinct()
                .sorted()
        } catch (e: IOException) {
            emptyList()
        }
    }

    private fun setupDropdown(cropNames: List<String>) {
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            cropNames
        )
        actvCropSelect?.setAdapter(adapter)

        actvCropSelect?.setOnItemClickListener { _, _, position, _ ->
            selectedCrop = adapter.getItem(position)
            btnLetsAnalyze?.isEnabled = true
            btnLetsAnalyze?.alpha = 1.0f
        }

        // Also handle manual text changes (in case user types and selects)
        actvCropSelect?.setOnDismissListener {
            val text = actvCropSelect?.text?.toString()?.trim()
            if (text != null && cropNames.contains(text)) {
                selectedCrop = text
                btnLetsAnalyze?.isEnabled = true
                btnLetsAnalyze?.alpha = 1.0f
            }
        }

        tvCropCount?.text = "${cropNames.size} crops supported"
    }

    private fun setupButtons() {
        btnLetsAnalyze?.setOnClickListener {
            val crop = selectedCrop
            if (crop.isNullOrBlank()) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.select_crop_first),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            // Navigate to AnalyzeFragment with the selected crop
            (activity as? MainActivity)?.openAnalyzeWithCrop(crop)
        }

        btnNoIdea?.setOnClickListener {
            // Navigate to AnalyzeFragment without a crop filter (unfiltered multi-crop)
            (activity as? MainActivity)?.openAnalyzeWithCrop(null)
        }
    }
}
