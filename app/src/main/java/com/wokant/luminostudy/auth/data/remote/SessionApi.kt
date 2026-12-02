package com.wokant.luminostudy.auth.data.remote

import retrofit2.Response
import retrofit2.http.GET

interface SessionApi {
    @GET("auth/me")
    suspend fun me(): Response<AuthMeResponseDto>
}
