package com.wokant.luminostudy.offline

import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

interface OfflineGrantCoordinator {
    /** Obtains and verifies a fresh, server-issued grant for the already authenticated student context. */
    suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean
    suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?): Boolean = false
    fun clearContext()
}

class DisabledOfflineGrantCoordinator : OfflineGrantCoordinator {
    override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean = false
    override suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?) = false
    override fun clearContext() = Unit
}

@Singleton
class BackendOfflineGrantCoordinator @Inject constructor(
    private val api: OfflineGrantApi,
    private val trust: BackendOfflineGrantTrust,
    private val deviceKeys: AndroidOfflineKeyStore,
    private val snapshotStore: OfflineSnapshotStore,
    private val contextResolver: GrantBoundOfflineAcademicContextResolver,
    private val contextStore: MobileContextStore,
) : OfflineGrantCoordinator {
    @Volatile private var currentGrant: CurrentGrant? = null

    override fun clearContext() {
        currentGrant = null
        contextResolver.clear()
    }

    override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
        if (role != MobileRole.STUDENT) return false
        return try {
            if (!revalidateCurrentGrant(userId, schoolId)) return false
            val authorizationGeneration = snapshotStore.captureWriteGeneration()
            val jwks = trust.refresh() ?: return false
            val deviceKey = deviceKeys.devicePublicJwk()
            val challengeResponse = api.challenge(
                schoolId,
                OfflineGrantChallengeRequestDto(
                    devicePublicKey = OfflineGrantDevicePublicJwkDto(deviceKey.kty, deviceKey.crv, deviceKey.x, deviceKey.y),
                    modules = listOf(OfflineModule.SUBJECTS.wireValue, OfflineModule.SCHEDULE.wireValue),
                ),
            )
            if (!challengeResponse.isSuccessful) {
                blockForAuthorizationResponse(challengeResponse.code())
                return false
            }
            val challenge = challengeResponse.body() ?: return false
            if (challenge.deviceThumbprint != deviceKey.thumbprint || challenge.payloadToSign.length !in 1..4096 ||
                !challenge.nonce.matches(BASE64URL_32) || Instant.parse(challenge.expiresAt).isBefore(Instant.now())
            ) return false

            val issueResponse = api.issue(
                schoolId,
                OfflineGrantIssueRequestDto(challenge.challengeId, deviceKeys.signDeviceChallenge(challenge.payloadToSign)),
            )
            if (!issueResponse.isSuccessful) {
                blockForAuthorizationResponse(issueResponse.code())
                return false
            }
            val issue = issueResponse.body() ?: return false
            if (issue.maxOfflineSeconds != MAX_OFFLINE_SECONDS || issue.grant.isBlank()) return false
            val accepted = snapshotStore.acceptAndStoreIssuedGrant(
                compactJws = issue.grant,
                trustedJwks = jwks,
                expectedUserId = userId,
                expectedInstitutionId = schoolId,
                expectedRole = role.name,
                expectedDeviceThumbprint = deviceKey.thumbprint,
                expectedModules = SUBJECTS_AND_SCHEDULE,
                expectedGeneration = authorizationGeneration,
            )
            contextResolver.activate(userId, schoolId, role, accepted.context)
            currentGrant = CurrentGrant(userId, schoolId, accepted.grant.verified.claims.jti)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: OfflinePersistenceUnavailableException) {
            throw failure
        } catch (_: IOException) {
            false
        } catch (failure: HttpException) {
            blockForAuthorizationResponse(failure.code())
            false
        } catch (_: ApiFailure) {
            false
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun authorizeOnlineScope(
        context: OfflineContext,
        module: OfflineModule,
        academicPeriodId: String?,
    ): Boolean {
        val supportedScope = when (module) {
            OfflineModule.GRADES, OfflineModule.ATTENDANCE -> academicPeriodId != null
            OfflineModule.DASHBOARD -> academicPeriodId == null
            else -> false
        }
        if (!supportedScope || context.role != MobileRole.STUDENT.name ||
            contextStore.read(context.userId) != MobileContext(context.institutionId, MobileRole.STUDENT) ||
            deviceKeys.devicePublicJwk().thumbprint != context.deviceThumbprint
        ) return false
        val session = currentGrant ?: return false
        if (session.userId != context.userId || session.schoolId != context.institutionId) return false
        val partition = OfflinePartition(context, module, academicPeriodId)
        return try {
            partition.canonical()
            if (!revalidateCurrentGrant(context.userId, context.institutionId)) return false
            val existingJti = snapshotStore.authorizedGrantId(partition)
            if (existingJti != null) {
                val status = api.status(context.institutionId, OfflineGrantStatusRequestDto(existingJti))
                if (!status.isSuccessful) {
                    blockForAuthorizationResponse(status.code())
                    return false
                }
                if (status.body()?.active == true) return snapshotStore.activateFromStoredGrant(partition)
                snapshotStore.invalidateScope(partition)
                return false
            }

            val authorizationGeneration = snapshotStore.captureWriteGeneration()
            val jwks = trust.refresh() ?: return false
            val deviceKey = deviceKeys.devicePublicJwk()
            if (deviceKey.thumbprint != context.deviceThumbprint) return false
            val challengeResponse = api.challenge(
                context.institutionId,
                OfflineGrantChallengeRequestDto(
                    devicePublicKey = OfflineGrantDevicePublicJwkDto(deviceKey.kty, deviceKey.crv, deviceKey.x, deviceKey.y),
                    modules = listOf(module.wireValue),
                    filters = academicPeriodId?.let(::OfflineGrantChallengeFiltersDto),
                ),
            )
            if (!challengeResponse.isSuccessful) {
                blockForAuthorizationResponse(challengeResponse.code())
                return false
            }
            val challenge = challengeResponse.body() ?: return false
            if (challenge.deviceThumbprint != deviceKey.thumbprint || challenge.payloadToSign.length !in 1..4096 ||
                !challenge.nonce.matches(BASE64URL_32) || Instant.parse(challenge.expiresAt).isBefore(Instant.now())
            ) return false
            val issueResponse = api.issue(
                context.institutionId,
                OfflineGrantIssueRequestDto(challenge.challengeId, deviceKeys.signDeviceChallenge(challenge.payloadToSign)),
            )
            if (!issueResponse.isSuccessful) {
                blockForAuthorizationResponse(issueResponse.code())
                return false
            }
            val issue = issueResponse.body() ?: return false
            if (issue.maxOfflineSeconds != MAX_OFFLINE_SECONDS || issue.grant.isBlank()) return false
            val accepted = snapshotStore.acceptAndStoreIssuedGrant(
                compactJws = issue.grant,
                trustedJwks = jwks,
                expectedUserId = context.userId,
                expectedInstitutionId = context.institutionId,
                expectedRole = context.role,
                expectedDeviceThumbprint = context.deviceThumbprint,
                expectedModules = setOf(module),
                expectedGeneration = authorizationGeneration,
                expectedAcademicPeriodId = academicPeriodId,
                expectedContext = context,
                replacePriorIssuedContexts = false,
            )
            if (accepted.context != context) return false
            snapshotStore.activateFromStoredGrant(partition)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: OfflinePersistenceUnavailableException) {
            throw failure
        } catch (_: IOException) {
            false
        } catch (failure: HttpException) {
            blockForAuthorizationResponse(failure.code())
            false
        } catch (_: ApiFailure) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun revalidateCurrentGrant(userId: String, schoolId: String): Boolean {
        val existing = currentGrant ?: return true
        if (existing.userId != userId || existing.schoolId != schoolId) return true
        val response = api.status(schoolId, OfflineGrantStatusRequestDto(existing.jti))
        if (response.isSuccessful) {
            if (response.body()?.active == true) return true
            snapshotStore.blockAfterContextChange()
            snapshotStore.invalidateAll()
            clearContext()
            return true
        }
        when (response.code()) {
            UNAUTHORIZED -> {
                snapshotStore.blockAfterUnauthorizedDurably()
                clearContext()
            }
            FORBIDDEN -> {
                snapshotStore.blockAfterContextChange()
                snapshotStore.invalidateAll()
                clearContext()
            }
            else -> throw IOException("Grant status could not be revalidated")
        }
        return false
    }

    private suspend fun blockForAuthorizationResponse(statusCode: Int) {
        when (statusCode) {
            UNAUTHORIZED -> {
                snapshotStore.blockAfterUnauthorizedDurably()
                clearContext()
            }
            FORBIDDEN -> {
                snapshotStore.blockAfterContextChange()
                snapshotStore.invalidateAll()
                clearContext()
            }
        }
    }

    private data class CurrentGrant(val userId: String, val schoolId: String, val jti: String)

    private companion object {
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val MAX_OFFLINE_SECONDS = 8 * 60 * 60L
        val BASE64URL_32 = Regex("^[A-Za-z0-9_-]{43}$")
        val SUBJECTS_AND_SCHEDULE = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
    }
}
