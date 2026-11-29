package com.wokant.luminostudy.auth.data.remote

import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** Contract paths from LuminoWeb develop commit 2f858626e15c316f03eb952f32812c2122e6d179. */
interface AuthApi {
    @POST("auth/mobile/login")
    suspend fun mobileLogin(@Body request: LoginRequestDto): Response<MobileLoginResponseDto>

    @POST("auth/refresh")
    fun refresh(@Body request: RefreshRequestDto): Call<RefreshResponseDto>

    @POST("auth/refresh")
    suspend fun refreshSuspend(@Body request: RefreshRequestDto): Response<RefreshResponseDto>

    @POST("auth/logout")
    suspend fun logout(
        @Header("Authorization") authorization: String,
        @Body request: RefreshRequestDto
    ): Response<Unit>

    /** Revokes a MOBILE refresh chain without requiring a possibly expired access token. */
    @POST("auth/mobile/logout")
    suspend fun mobileLogout(@Body request: RefreshRequestDto): Response<Unit>

    @POST("auth/logout-all")
    suspend fun logoutAll(@Header("Authorization") authorization: String): Response<Unit>

}
