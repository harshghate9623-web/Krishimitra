package com.krishimitra

data class RegisterRequest(
    val name: String,
    val email: String,
    val phone: String,
    val password: String,
    val farms: List<FarmRequest>
)