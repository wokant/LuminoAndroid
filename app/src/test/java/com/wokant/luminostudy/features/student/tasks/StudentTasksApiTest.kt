package com.wokant.luminostudy.features.student.tasks

import com.wokant.luminostudy.features.student.tasks.data.ConfiguredStudentTasksApi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Protocol
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.inject.Provider

class StudentTasksApiTest {
    @Test fun detailUsesTaskPathAndAcademicYearQuery() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/student-portal/mobile/task-details/task", request.url.encodedPath)
            assertEquals("year", request.url.queryParameter("academicYearId"))
            assertEquals("school", request.header("X-School-Id"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("""{"id":"task","title":"Task","subjectName":"Subject","status":"PUBLISHED","periodClosed":false}""".toResponseBody()).build()
        }.build()
        val api = ConfiguredStudentTasksApi("http://localhost/", Json { ignoreUnknownKeys = true }, Provider { client })
        api.detail("school", "task", "year")
        Unit
    }
}
