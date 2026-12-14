package com.wokant.luminostudy.features.guardian.contextselection

import com.wokant.luminostudy.features.guardian.contextselection.data.GuardianChildDto
import com.wokant.luminostudy.features.guardian.contextselection.data.GuardianInstitutionDto
import com.wokant.luminostudy.features.guardian.contextselection.data.GuardianMobileContextApi
import com.wokant.luminostudy.features.guardian.contextselection.data.GuardianMobileContextDto
import com.wokant.luminostudy.features.guardian.contextselection.data.RemoteGuardianContextRepository
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

class RemoteGuardianContextRepositoryTest {
    @Test
    fun mapsOnlyInstitutionAndAuthorizedChildAllowlist() = runBlocking {
        val api = FakeGuardianContextApi(GuardianMobileContextDto(
            institution = GuardianInstitutionDto("school-a", "Synthetic School"),
            children = listOf(GuardianChildDto("child-a", "Synthetic", "Child")),
        ))
        val result = RemoteGuardianContextRepository(api).load("school-a")
        assertEquals("school-a", api.requestedSchoolId)
        assertEquals("child-a", result.children.single().studentId)
        assertEquals("Synthetic Child", result.children.single().displayName)
    }

    @Test
    fun rejectsResponseForDifferentInstitutionAndDuplicateChildIds() {
        val mismatched = FakeGuardianContextApi(GuardianMobileContextDto(
            GuardianInstitutionDto("school-b", "Synthetic School"), emptyList(),
        ))
        assertThrows(ApiFailure.InvalidResponse::class.java) { runBlocking { RemoteGuardianContextRepository(mismatched).load("school-a") } }

        val duplicates = FakeGuardianContextApi(GuardianMobileContextDto(
            GuardianInstitutionDto("school-a", "Synthetic School"),
            listOf(
                GuardianChildDto("child-a", "Synthetic", "One"),
                GuardianChildDto("child-a", "Synthetic", "Two"),
            ),
        ))
        assertThrows(ApiFailure.InvalidResponse::class.java) { runBlocking { RemoteGuardianContextRepository(duplicates).load("school-a") } }
    }

    private class FakeGuardianContextApi(private val responseBody: GuardianMobileContextDto) : GuardianMobileContextApi {
        var requestedSchoolId: String? = null
        override suspend fun context(schoolId: String): Response<GuardianMobileContextDto> {
            requestedSchoolId = schoolId
            return Response.success(responseBody)
        }
    }
}
