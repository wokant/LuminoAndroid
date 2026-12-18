package com.wokant.luminostudy.di

import com.wokant.luminostudy.features.publishedreports.PrivateBinaryTransport

import com.wokant.luminostudy.features.publishedreports.PublishedReportsApi
import com.wokant.luminostudy.features.publishedreports.PublishedReportsRepository
import com.wokant.luminostudy.features.publishedreports.RemotePublishedReportsRepository
import com.wokant.luminostudy.features.publishedreports.createPublishedReportsApi
import com.wokant.luminostudy.features.teacher.tasks.data.*
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTasksRepository

import com.wokant.luminostudy.features.teacher.contextselection.data.ConfiguredTeacherContextApi
import com.wokant.luminostudy.features.teacher.contextselection.data.TeacherContextApi
import com.wokant.luminostudy.features.teacher.contextselection.data.RemoteTeacherContextRepository
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherContextRepository
import com.wokant.luminostudy.features.teacher.studentsschedule.data.ConfiguredTeacherAcademicApi
import com.wokant.luminostudy.features.teacher.studentsschedule.data.TeacherAcademicApi
import com.wokant.luminostudy.features.teacher.studentsschedule.data.RemoteTeacherAcademicRepository
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherAcademicRepository
import com.wokant.luminostudy.features.teacher.grades.data.*
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradesRepository
import com.wokant.luminostudy.features.teacher.attendance.data.*
import com.wokant.luminostudy.features.teacher.attendance.domain.TeacherAttendanceRepository
import com.wokant.luminostudy.BuildConfig
import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.ConfiguredAuthApi
import com.wokant.luminostudy.auth.data.remote.ConfiguredSessionApi
import com.wokant.luminostudy.auth.data.remote.SessionApi
import com.wokant.luminostudy.studentdashboard.data.remote.ConfiguredStudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.features.guardian.contextselection.data.ConfiguredGuardianMobileContextApi
import com.wokant.luminostudy.features.guardian.contextselection.data.GuardianMobileContextApi
import com.wokant.luminostudy.features.guardian.contextselection.data.RemoteGuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.dashboard.data.ConfiguredGuardianMobileDashboardApi
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianMobileDashboardApi
import com.wokant.luminostudy.features.guardian.dashboard.data.RemoteGuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.notifications.domain.GuardianNotificationsRepository
import com.wokant.luminostudy.features.guardian.notifications.data.RemoteGuardianNotificationsRepository
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentRepository
import com.wokant.luminostudy.features.guardian.content.data.RemoteGuardianContentRepository
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianProgressRepository
import com.wokant.luminostudy.features.guardian.progress.data.RemoteGuardianProgressRepository
import com.wokant.luminostudy.features.guardian.academic.data.ConfiguredGuardianAcademicApi
import com.wokant.luminostudy.features.guardian.academic.data.GuardianAcademicApi
import com.wokant.luminostudy.features.guardian.academic.data.RemoteGuardianScheduleRepository
import com.wokant.luminostudy.features.guardian.academic.data.RemoteGuardianSubjectsRepository
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleRepository
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectsRepository
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetailRepository
import com.wokant.luminostudy.network.AuthTokenInterceptor
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.SessionAuthenticator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    @Singleton
    @Named("apiBaseUrl")
    fun apiBaseUrl(): String? = BuildConfig.API_BASE_URL.takeIf(String::isNotBlank)

    @Provides
    @Singleton
    @Named("rawHttp")
    fun rawHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Provides
    @Singleton
    fun authApi(@Named("apiBaseUrl") baseUrl: String?, json: Json, @Named("rawHttp") client: OkHttpClient): AuthApi =
        ConfiguredAuthApi(baseUrl, json, client)

    @Provides
    @Singleton
    @Named("sessionHttp")
    fun sessionHttpClient(
        @Named("rawHttp") raw: OkHttpClient,
        interceptor: AuthTokenInterceptor,
        authenticator: SessionAuthenticator
    ): OkHttpClient = raw.newBuilder()
        .addInterceptor(interceptor)
        .authenticator(authenticator)
        .build()

    @Provides
    @Singleton
    fun sessionApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>
    ): SessionApi = ConfiguredSessionApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun studentDashboardApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>
    ): StudentDashboardApi = ConfiguredStudentDashboardApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun teacherAttendanceApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): TeacherAttendanceApi =
        ConfiguredTeacherAttendanceApi(baseUrl, json, academicWriteClient(client))

    @Provides
    @Singleton
    fun teacherAttendanceRepository(api: TeacherAttendanceApi): TeacherAttendanceRepository = RemoteTeacherAttendanceRepository(api)

    @Provides
    @Singleton
    fun studentTasksApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): com.wokant.luminostudy.features.student.tasks.data.StudentTasksApi =
        com.wokant.luminostudy.features.student.tasks.data.ConfiguredStudentTasksApi(baseUrl, json, academicWriteClient(client))

    @Provides
    @Singleton
    fun studentTasksRepository(api: com.wokant.luminostudy.features.student.tasks.data.StudentTasksApi): com.wokant.luminostudy.features.student.tasks.domain.StudentTasksRepository =
        com.wokant.luminostudy.features.student.tasks.data.RemoteStudentTasksRepository(api)

    @Provides
    @Singleton
    fun teacherTasksApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): TeacherTasksApi =
        ConfiguredTeacherTasksApi(baseUrl, json, academicWriteClient(client))

    @Provides
    @Singleton
    fun teacherTasksRepository(api: TeacherTasksApi): TeacherTasksRepository = RemoteTeacherTasksRepository(api)

    @Provides
    @Singleton
    fun teacherGradesApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): TeacherGradesApi =
        ConfiguredTeacherGradesApi(baseUrl, json, academicWriteClient(client))


    @Provides
    @Singleton
    fun teacherGradesRepository(api: TeacherGradesApi): TeacherGradesRepository = RemoteTeacherGradesRepository(api)

    @Provides
    @Singleton
    fun teacherAcademicApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): TeacherAcademicApi =
        ConfiguredTeacherAcademicApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun teacherAcademicRepository(api: TeacherAcademicApi): TeacherAcademicRepository = RemoteTeacherAcademicRepository(api)

    @Provides
    @Singleton
    fun teacherContextApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>,
    ): TeacherContextApi = ConfiguredTeacherContextApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun teacherContextRepository(api: TeacherContextApi): TeacherContextRepository =
        RemoteTeacherContextRepository(api)

    @Provides
    @Singleton
    fun guardianMobileContextApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>
    ): GuardianMobileContextApi = ConfiguredGuardianMobileContextApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun guardianContextRepository(api: GuardianMobileContextApi): GuardianContextRepository =
        RemoteGuardianContextRepository(api)

    @Provides
    @Singleton
    fun guardianMobileDashboardApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>
    ): GuardianMobileDashboardApi = ConfiguredGuardianMobileDashboardApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun guardianDashboardRepository(api: GuardianMobileDashboardApi): GuardianDashboardRepository =
        RemoteGuardianDashboardRepository(api)

    @Provides
    @Singleton
    fun privateBinaryTransport(@Named("apiBaseUrl") baseUrl: String?,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): PrivateBinaryTransport =
        PrivateBinaryTransport(baseUrl, client.get())

    @Provides
    @Singleton
    fun messagingApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): com.wokant.luminostudy.features.messaging.MessagingApi =
        com.wokant.luminostudy.features.messaging.createMessagingApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun guardianFinanceApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): com.wokant.luminostudy.features.guardianfinance.GuardianFinanceApi =
        com.wokant.luminostudy.features.guardianfinance.createGuardianFinanceApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun publishedReportsApi(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): PublishedReportsApi =
        createPublishedReportsApi(baseUrl, json, client)

    @Provides
    fun publishedReportsRepository(remote: RemotePublishedReportsRepository): PublishedReportsRepository = remote

    @Provides
    @Singleton
    fun guardianAcademicApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>,
    ): GuardianAcademicApi = ConfiguredGuardianAcademicApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun guardianSubjectsRepository(api: GuardianAcademicApi): GuardianSubjectsRepository =
        RemoteGuardianSubjectsRepository(api)

    @Provides
    @Singleton
    fun guardianSubjectDetailRepository(api: GuardianAcademicApi): GuardianSubjectDetailRepository =
        RemoteGuardianSubjectsRepository(api)

    @Provides
    @Singleton
    fun guardianNotificationsRepository(@Named("apiBaseUrl") baseUrl: String?, json: Json,
        @Named("sessionHttp") client: javax.inject.Provider<OkHttpClient>): GuardianNotificationsRepository =
        RemoteGuardianNotificationsRepository(baseUrl, json, client)

    @Provides
    @Singleton
    fun guardianContentRepository(api: GuardianAcademicApi): GuardianContentRepository = RemoteGuardianContentRepository(api)

    @Provides
    @Singleton
    fun guardianProgressRepository(api: GuardianAcademicApi): GuardianProgressRepository =
        RemoteGuardianProgressRepository(api)

    @Provides
    @Singleton
    fun guardianScheduleRepository(api: GuardianAcademicApi): GuardianScheduleRepository =
        RemoteGuardianScheduleRepository(api)
}

internal fun academicWriteClient(client: javax.inject.Provider<OkHttpClient>): javax.inject.Provider<OkHttpClient> =
    javax.inject.Provider {
        // Academic writes must not be replayed by the session authenticator.
        val session = client.get()
        session.newBuilder().authenticator { route, response ->
            if (response.request.method in setOf("GET", "HEAD")) session.authenticator.authenticate(route, response) else null
        }
            .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val body = request.body
                if (request.method !in setOf("POST", "PATCH") || body == null) chain.proceed(request)
                else {
                    val once = object : okhttp3.RequestBody() {
                        override fun contentType() = body.contentType()
                        override fun contentLength() = body.contentLength()
                        override fun isOneShot() = true
                        override fun writeTo(sink: okio.BufferedSink) = body.writeTo(sink)
                    }
                    chain.proceed(request.newBuilder().method(request.method, once).build())
                }
            }.build()
    }
