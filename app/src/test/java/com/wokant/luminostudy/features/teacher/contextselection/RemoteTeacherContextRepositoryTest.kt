package com.wokant.luminostudy.features.teacher.contextselection

import com.wokant.luminostudy.features.teacher.contextselection.data.RemoteTeacherContextRepository
import com.wokant.luminostudy.features.teacher.contextselection.data.TeacherAssignmentDto
import com.wokant.luminostudy.features.teacher.contextselection.data.TeacherContextApi
import com.wokant.luminostudy.features.teacher.contextselection.data.TeacherReferenceDto
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

class RemoteTeacherContextRepositoryTest {
    private val reference = TeacherReferenceDto("ref", "Synthetic")
    private val assignment = TeacherAssignmentDto("assignment", reference, reference, reference)

    @Test fun mapsAuthorizedAssignmentsAndSchoolHeader() = runBlocking {
        val api = FakeApi(listOf(assignment))
        val result = RemoteTeacherContextRepository(api).load("school")
        assertEquals("school", api.school)
        assertEquals("assignment", result.single().id)
        assertEquals("Synthetic", result.single().subject.name)
    }

    @Test fun rejectsDuplicateOrIncompleteAssignments() {
        val duplicate = RemoteTeacherContextRepository(FakeApi(listOf(assignment, assignment)))
        assertThrows(ApiFailure.InvalidResponse::class.java) { runBlocking { duplicate.load("school") } }
        val incomplete = RemoteTeacherContextRepository(FakeApi(listOf(assignment.copy(subject = reference.copy(id = "")))))
        assertThrows(ApiFailure.InvalidResponse::class.java) { runBlocking { incomplete.load("school") } }
    }

    private class FakeApi(private val assignments: List<TeacherAssignmentDto>) : TeacherContextApi {
        var school: String? = null
        override suspend fun assignments(schoolId: String): Response<List<TeacherAssignmentDto>> {
            school = schoolId
            return Response.success(assignments)
        }
    }
}
