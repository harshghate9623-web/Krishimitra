package com.krishimitra

data class AddFarmRequest(
    val userUid: Long,
    val name: String,
    val size: String,
    val location: String,
    val currentCrop: String,
    val soilN: Double,
    val soilP: Double,
    val soilK: Double,
    val progress: Int = 0
)