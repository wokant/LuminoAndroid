package com.wokant.luminostudy.studentdashboard.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Path

interface StudentDashboardApi {
    @GET("student-portal/dashboard")
    suspend fun dashboard(
        @Header("X-School-Id") schoolId: String,
        @Query("academicYearId") academicYearId: String? = null
    ): Response<ApiStudentDashboardResponseDto>

    @GET("student-portal/subjects/{assignmentId}")
    suspend fun subjectDetail(
        @Header("X-School-Id") schoolId: String,
        @Path("assignmentId") assignmentId: String
    ): Response<ApiStudentSubjectDetailDto>

    @GET("student-portal/subjects")
    suspend fun subjects(
        @Header("X-School-Id") schoolId: String,
        @Query("academicYearId") academicYearId: String? = null
    ): Response<List<ApiStudentSubjectResponseDto>>

    @GET("student-portal/schedule")
    suspend fun schedule(
        @Header("X-School-Id") schoolId: String,
        @Query("academicYearId") academicYearId: String? = null
    ): Response<List<ApiStudentScheduleDto>>

    @GET("student-portal/grades")
    suspend fun grades(
        @Header("X-School-Id") schoolId: String,
        @Query("academicYearId") academicYearId: String? = null,
        @Query("academicPeriodId") academicPeriodId: String? = null
    ): Response<ApiStudentGradesResponseDto>

    @GET("student-portal/attendance")
    suspend fun attendance(
        @Header("X-School-Id") schoolId: String,
        @Query("academicYearId") academicYearId: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("academicPeriodId") academicPeriodId: String? = null,
        @Query("subjectId") subjectId: String? = null,
        @Query("status") status: String? = null
    ): Response<ApiStudentAttendanceResponseDto>
}
