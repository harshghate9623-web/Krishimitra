package com.krishimitra

data class LoginResponse(
    val message: String,
    val uid: Long,
    val name: String,
    val email: String
)