package com.krishimitra

import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface ApiService {

    @POST("auth/login")
    fun login(@Body request: LoginRequest): Call<LoginResponse>
    @POST("auth/register")
    fun register(
        @Body request: RegisterRequest
    ): Call<MessageResponse>
    @GET("farm/user/{uid}")
    fun getUserFarms(
        @Path("uid") uid: Long
    ): Call<List<FarmResponse>>
    @GET("user/{uid}")
    fun getUser(
        @Path("uid") uid: Long
    ): Call<UserResponse>

    @PUT("user/{uid}")
    fun updateUser(
        @Path("uid") uid: Long,
        @Body request: UserResponse
    ): Call<String>

    @PUT("farm/{id}")
    fun updateFarm(
        @Path("id") id: Long,
        @Body request: FarmUpdateRequest
    ): Call<String>

    @DELETE("farm/{id}")
    fun deleteFarm(
        @Path("id") id: Long
    ): Call<String>

    @POST("farm/add")
    fun addFarm(
        @Body request: AddFarmRequest
    ): Call<String>

    @GET("farm-history/user/{uid}")
    fun getFarmHistory(
        @Path("uid") uid: Long
    ): Call<List<FarmHistoryItem>>

    @POST("farm-history/add/{uid}")
    fun addFarmHistory(
        @Path("uid") uid: Long,
        @Body request: FarmHistoryItem
    ): Call<String>

    @DELETE("farm-history/delete/{id}")
    fun deleteFarmHistory(
        @Path("id") id: Long
    ): Call<String>
}