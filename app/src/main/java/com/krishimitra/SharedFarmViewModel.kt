package com.krishimitra

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

class SharedFarmViewModel : ViewModel() {
    var selectedFarmId: String? = null
    var selectedFarmName: String? = null
    var selectedFarmLocation: String? = null
    val selectedCropName = MutableLiveData<String?>()
    var currentLanguageCode: String = "en"
    var pendingDisease: String? = null
}
