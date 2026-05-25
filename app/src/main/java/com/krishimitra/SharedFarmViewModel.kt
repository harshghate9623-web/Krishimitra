package com.krishimitra

import androidx.lifecycle.ViewModel

class SharedFarmViewModel : ViewModel() {
    var selectedFarmId: String? = null
    var selectedFarmName: String? = null
    var selectedFarmLocation: String? = null
    var selectedCropName: String? = null
    var currentLanguageCode: String = "en"
    var pendingDisease: String? = null
}
