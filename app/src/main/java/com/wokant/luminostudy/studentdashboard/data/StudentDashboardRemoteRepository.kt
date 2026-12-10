package com.wokant.luminostudy.studentdashboard.data

import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.toScheduleDomain
import com.wokant.luminostudy.studentdashboard.data.remote.toDomain
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.offline.OfflineModule
import com.wokant.luminostudy.offline.OfflinePartition
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.offline.OfflineGrantCoordinator
import com.wokant.luminostudy.offline.DisabledOfflineGrantCoordinator
import kotlinx.coroutines.CancellationException
import java.io.IOException
import javax.inject.Inject

class StudentDashboardRemoteRepository @Inject constructor(
    private val api: StudentDashboardApi,
    private val offlineSnapshotStore: OfflineSnapshotStore?,
    private val offlineContextResolver: OfflineAcademicContextResolver = DisabledOfflineAcademicContextResolver(),
    private val offlineGrantCoordinator: OfflineGrantCoordinator = DisabledOfflineGrantCoordinator(),
) : StudentDashboardRepository {
    constructor(api: StudentDashboardApi) : this(api, null, DisabledOfflineAcademicContextResolver(), DisabledOfflineGrantCoordinator())
    override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?) =
        loadGradesSnapshot(context, academicPeriodId).map { it.value }

    override suspend fun loadGradesSnapshot(
        context: StudentDashboardContext,
        academicPeriodId: String?,
    ): Result<AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentGrades>> {
        val offlineOnly = offlineContextResolver.isOfflineOnly(context)
        val verifiedContext = offlineContextResolver.currentFor(context)
        val requestedPeriod = academicPeriodId ?: if (offlineOnly) {
            verifiedContext?.let { offlineSnapshotStore?.uniqueAuthorizedPeriod(it, OfflineModule.GRADES) }
        } else null
        if (offlineOnly) {
            if (requestedPeriod == null) return Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
            val scope = cacheScope(context, OfflineModule.GRADES, requestedPeriod)
            return readOfflineGrades(context, requestedPeriod, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        }
        if (academicPeriodId != null && verifiedContext != null) {
            try {
                offlineGrantCoordinator.authorizeOnlineScope(verifiedContext, OfflineModule.GRADES, academicPeriodId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Online Grades remain available; no new snapshot is written without a valid grant.
            }
        }
        val scope = academicPeriodId?.let { cacheScope(context, OfflineModule.GRADES, it) }
        return try {
            val response = api.grades(context.schoolId, context.academicYearId, academicPeriodId)
            when {
                response.isSuccessful -> response.body()?.let { body ->
                    val value = body.toDomain()
                    scope?.let { saveGrades(it, body, requireNotNull(academicPeriodId), context.academicYearId) }
                    Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus()))
                } ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 401 -> {
                    offlineSnapshotStore?.blockAfterUnauthorizedDurably()
                    Result.failure(StudentDashboardFailure.Unauthorized.asException())
                }
                response.code() == 403 -> {
                    try {
                        scope?.let { offlineSnapshotStore?.invalidateForbidden(it.partition) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        return Result.failure(failure)
                    }
                    Result.failure(StudentDashboardFailure.Forbidden.asException())
                }
                response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 429 || response.code() in 500..599 ->
                    readOfflineGrades(context, academicPeriodId, scope)
                        ?: Result.failure(StudentDashboardFailure.RequestFailed.asException())
                else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiFailure.NotConfigured) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        } catch (_: IOException) {
            readOfflineGrades(context, academicPeriodId, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        } catch (_: Exception) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    }

    override suspend fun readStoredGrades(
        context: StudentDashboardContext,
        academicPeriodId: String,
    ): AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentGrades>? {
        if (academicPeriodId.isBlank()) return null
        val verifiedContext = runCatching { offlineContextResolver.currentFor(context) }.getOrNull() ?: return null
        if (verifiedContext.institutionId != context.schoolId || verifiedContext.role != "STUDENT") return null
        val partition = OfflinePartition(verifiedContext, OfflineModule.GRADES, academicPeriodId)
        return readOfflineGrades(context, academicPeriodId, CacheScope(partition, 0L))?.getOrNull()
    }

    override suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters) =
        loadAttendanceSnapshot(context, filters).map { it.value }

    override suspend fun readStoredAttendance(
        context: StudentDashboardContext,
        filters: StudentAttendanceFilters,
    ): AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentAttendance>? {
        if (filters.from != null || filters.to != null || filters.subjectId != null || filters.status != null) return null
        val verifiedContext = runCatching { offlineContextResolver.currentFor(context) }.getOrNull() ?: return null
        if (verifiedContext.institutionId != context.schoolId || verifiedContext.role != "STUDENT") return null
        val periodId = filters.academicPeriodId ?: runCatching {
            offlineSnapshotStore?.uniqueAuthorizedPeriod(verifiedContext, OfflineModule.ATTENDANCE)
        }.getOrNull() ?: return null
        val exactFilters = filters.copy(academicPeriodId = periodId)
        val scope = cacheScope(context, OfflineModule.ATTENDANCE, periodId) ?: return null
        return readOfflineAttendance(context, exactFilters, cacheableFilters = true, initialScope = scope)?.getOrNull()
    }

    override suspend fun loadAttendanceSnapshot(
        context: StudentDashboardContext,
        filters: StudentAttendanceFilters,
    ): Result<AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentAttendance>> {
        val cacheableFilters = filters.from == null && filters.to == null && filters.subjectId == null && filters.status == null
        val offlineOnly = offlineContextResolver.isOfflineOnly(context)
        val verifiedContext = offlineContextResolver.currentFor(context)
        val requestedPeriod = filters.academicPeriodId ?: if (offlineOnly && cacheableFilters) {
            verifiedContext?.let { offlineSnapshotStore?.uniqueAuthorizedPeriod(it, OfflineModule.ATTENDANCE) }
        } else null
        val effectiveFilters = filters.copy(academicPeriodId = requestedPeriod)
        if (offlineOnly) {
            if (!cacheableFilters || requestedPeriod == null) {
                return Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
            }
            val scope = cacheScope(context, OfflineModule.ATTENDANCE, requestedPeriod)
            return readOfflineAttendance(context, effectiveFilters, cacheableFilters, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        }
        // Grants bind ATTENDANCE to the exact signed academicPeriodId. Additional API filters
        // are intentionally not persisted because the current contract does not sign them.
        val scopeAuthorized = if (cacheableFilters && requestedPeriod != null && verifiedContext != null) {
            try {
                offlineGrantCoordinator.authorizeOnlineScope(verifiedContext, OfflineModule.ATTENDANCE, requestedPeriod)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        } else false
        val scope = if (scopeAuthorized) cacheScope(context, OfflineModule.ATTENDANCE, requestedPeriod) else null
        return try {
            val response = api.attendance(
                schoolId = context.schoolId,
                academicYearId = context.academicYearId,
                from = effectiveFilters.from,
                to = effectiveFilters.to,
                academicPeriodId = effectiveFilters.academicPeriodId,
                subjectId = effectiveFilters.subjectId,
                status = effectiveFilters.status,
            )
            when {
                response.isSuccessful -> response.body()?.let { body ->
                    val value = body.toDomain()
                    if (scope != null && requestedPeriod != null && cacheableFilters) {
                        saveAttendance(scope, body, requestedPeriod, context.academicYearId)
                    }
                    Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus()))
                } ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 401 -> {
                    offlineSnapshotStore?.blockAfterUnauthorizedDurably()
                    Result.failure(StudentDashboardFailure.Unauthorized.asException())
                }
                response.code() == 403 -> {
                    try {
                        if (verifiedContext != null) {
                            if (requestedPeriod != null) {
                                offlineSnapshotStore?.invalidateForbidden(
                                    OfflinePartition(verifiedContext, OfflineModule.ATTENDANCE, requestedPeriod),
                                )
                            } else {
                                // A denied unscoped request has no exact period partition to retain safely.
                                offlineSnapshotStore?.invalidateAll()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        return Result.failure(failure)
                    }
                    Result.failure(StudentDashboardFailure.Forbidden.asException())
                }
                response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 429 || response.code() in 500..599 ->
                    readOfflineAttendance(context, effectiveFilters, cacheableFilters, scope)
                        ?: Result.failure(StudentDashboardFailure.RequestFailed.asException())
                else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiFailure.NotConfigured) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        } catch (_: IOException) {
            readOfflineAttendance(context, effectiveFilters, cacheableFilters, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        } catch (_: Exception) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    }

    override suspend fun loadSchedule(context: StudentDashboardContext): Result<List<DashboardScheduleItem>> =
        loadScheduleSnapshot(context).map { it.value }

    override suspend fun loadScheduleSnapshot(context: StudentDashboardContext): Result<AcademicSnapshotResult<List<DashboardScheduleItem>>> {
        val scope = cacheScope(context, OfflineModule.SCHEDULE)
        if (offlineContextResolver.isOfflineOnly(context)) {
            return readOfflineSchedule(context, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        }
        return try {
        val response = api.schedule(context.schoolId, context.academicYearId)
        when {
            response.isSuccessful -> response.body()?.let { body ->
                val value = body.map { entry -> entry.toScheduleDomain() }
                scope?.let { cache -> saveSchedule(cache, body) }
                Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus()))
            } ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> {
                offlineSnapshotStore?.blockAfterUnauthorizedDurably()
                Result.failure(StudentDashboardFailure.Unauthorized.asException())
            }
            response.code() == 403 -> {
                try {
                    scope?.let { offlineSnapshotStore?.invalidateForbidden(it.partition) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    return Result.failure(failure)
                }
                Result.failure(StudentDashboardFailure.Forbidden.asException())
            }
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 429 || response.code() in 500..599 ->
                readOfflineSchedule(context, scope)
                    ?: Result.failure(StudentDashboardFailure.RequestFailed.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiFailure.NotConfigured) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        } catch (_: IOException) {
            readOfflineSchedule(context, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        } catch (_: Exception) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    }

    override suspend fun loadSubjects(context: StudentDashboardContext): Result<List<DashboardSubject>> =
        loadSubjectsSnapshot(context).map { it.value }

    override suspend fun loadSubjectsSnapshot(context: StudentDashboardContext): Result<AcademicSnapshotResult<List<DashboardSubject>>> {
        val scope = cacheScope(context, OfflineModule.SUBJECTS)
        if (offlineContextResolver.isOfflineOnly(context)) {
            return readOfflineSubjects(context, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        }
        return try {
        val response = api.subjects(context.schoolId, context.academicYearId)
        when {
            response.isSuccessful -> response.body()?.let { body ->
                val value = body.map { subject -> subject.toDomain() }
                scope?.let { cache -> saveSubjects(cache, body) }
                Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus()))
            } ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> {
                offlineSnapshotStore?.blockAfterUnauthorizedDurably()
                Result.failure(StudentDashboardFailure.Unauthorized.asException())
            }
            response.code() == 403 -> {
                try {
                    scope?.let { offlineSnapshotStore?.invalidateForbidden(it.partition) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    return Result.failure(failure)
                }
                Result.failure(StudentDashboardFailure.Forbidden.asException())
            }
            response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 429 || response.code() in 500..599 ->
                readOfflineSubjects(context, scope)
                    ?: Result.failure(StudentDashboardFailure.RequestFailed.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiFailure.NotConfigured) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        } catch (_: IOException) {
            readOfflineSubjects(context, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        } catch (_: Exception) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    }

    override suspend fun loadSubjectDetail(context: StudentDashboardContext, assignmentId: String) = if (
        offlineContextResolver.isOfflineOnly(context)
    ) Result.failure(StudentDashboardFailure.NetworkUnavailable.asException()) else try {
        val response = api.subjectDetail(context.schoolId, assignmentId)
        when {
            response.isSuccessful -> response.body()?.let { Result.success(it.toDomain()) }
                ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            response.code() == 401 -> Result.failure(StudentDashboardFailure.Unauthorized.asException())
            response.code() == 403 -> Result.failure(StudentDashboardFailure.Forbidden.asException())
            response.code() == 404 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
            else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: ApiFailure.NotConfigured) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    } catch (_: IOException) {
        Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
    } catch (_: Exception) {
        Result.failure(StudentDashboardFailure.RequestFailed.asException())
    }

    override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> =
        loadSnapshot(context).map { it.value }

    override suspend fun loadSnapshot(
        context: StudentDashboardContext,
    ): Result<AcademicSnapshotResult<StudentDashboard>> {
        val globalDashboard = context.academicYearId == null
        val offlineOnly = offlineContextResolver.isOfflineOnly(context)
        val verifiedContext = offlineContextResolver.currentFor(context)
        if (offlineOnly) {
            if (!globalDashboard) return Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
            val scope = cacheScope(context, OfflineModule.DASHBOARD)
            return readOfflineDashboard(context, scope)
                ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        }
        val scopeAuthorized = if (globalDashboard && verifiedContext != null) {
            try {
                offlineGrantCoordinator.authorizeOnlineScope(verifiedContext, OfflineModule.DASHBOARD, null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        } else false
        val scope = if (scopeAuthorized) cacheScope(context, OfflineModule.DASHBOARD) else null
        return try {
            val response = api.dashboard(context.schoolId, context.academicYearId)
            when {
                response.isSuccessful -> response.body()?.let { body ->
                    val value = body.toDomain()
                    scope?.let { saveDashboard(it, body, context.academicYearId) }
                    Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus()))
                } ?: Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 401 -> {
                    offlineSnapshotStore?.blockAfterUnauthorizedDurably()
                    Result.failure(StudentDashboardFailure.Unauthorized.asException())
                }
                response.code() == 403 -> {
                    try {
                        verifiedContext?.let {
                            offlineSnapshotStore?.invalidateForbidden(OfflinePartition(it, OfflineModule.DASHBOARD))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        return Result.failure(failure)
                    }
                    Result.failure(StudentDashboardFailure.Forbidden.asException())
                }
                response.code() == 400 -> Result.failure(StudentDashboardFailure.InvalidResponse.asException())
                response.code() == 429 || response.code() in 500..599 ->
                    if (globalDashboard) {
                        readOfflineDashboard(context, scope)
                            ?: Result.failure(StudentDashboardFailure.RequestFailed.asException())
                    } else Result.failure(StudentDashboardFailure.RequestFailed.asException())
                else -> Result.failure(StudentDashboardFailure.RequestFailed.asException())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ApiFailure.NotConfigured) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        } catch (_: IOException) {
            if (globalDashboard) {
                readOfflineDashboard(context, scope)
                    ?: Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
            } else Result.failure(StudentDashboardFailure.NetworkUnavailable.asException())
        } catch (_: Exception) {
            Result.failure(StudentDashboardFailure.RequestFailed.asException())
        }
    }

    private fun StudentDashboardFailure.asException() = StudentDashboardException(this)

    private data class CacheScope(val partition: OfflinePartition, val writeGeneration: Long)

    private suspend fun saveGrades(
        scope: CacheScope,
        body: com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradesResponseDto,
        academicPeriodId: String,
        academicYearId: String?,
    ) {
        runCatching {
            val payload = OfflineAcademicSnapshotCodec.encodeGrades(body, academicPeriodId, academicYearId)
            offlineSnapshotStore?.save(scope.partition, payload, System.currentTimeMillis(), scope.writeGeneration)
        }
    }

    private suspend fun cacheScope(
        context: StudentDashboardContext,
        module: OfflineModule,
        academicPeriodId: String? = null,
    ): CacheScope? =
        runCatching {
            val store = offlineSnapshotStore ?: return null
            val offlineContext = offlineContextResolver.currentFor(context) ?: return null
            if (offlineContext.institutionId != context.schoolId || offlineContext.role != "STUDENT") return null
            val partition = OfflinePartition(offlineContext, module, academicPeriodId = academicPeriodId)
            if (!store.activateAuthorizedPartition(partition)) return null
            CacheScope(partition, store.captureWriteGeneration())
        }.getOrNull()

    private suspend fun saveSubjects(
        scope: CacheScope,
        body: List<com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectResponseDto>,
    ) {
        runCatching {
            val payload = OfflineAcademicSnapshotCodec.encodeSubjects(body)
            offlineSnapshotStore?.save(scope.partition, payload, System.currentTimeMillis(), scope.writeGeneration)
        }
    }

    private suspend fun saveSchedule(
        scope: CacheScope,
        body: List<com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleDto>,
    ) {
        runCatching {
            val payload = OfflineAcademicSnapshotCodec.encodeSchedule(body)
            offlineSnapshotStore?.save(scope.partition, payload, System.currentTimeMillis(), scope.writeGeneration)
        }
    }

    override suspend fun readStoredSubjects(context: StudentDashboardContext) = readOfflineSubjects(context, null)?.getOrNull()

    override suspend fun readStoredSchedule(context: StudentDashboardContext) = readOfflineSchedule(context, null)?.getOrNull()

    private suspend fun saveAttendance(
        scope: CacheScope,
        body: com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceResponseDto,
        academicPeriodId: String?,
        academicYearId: String?,
    ) {
        runCatching {
            val payload = OfflineAcademicSnapshotCodec.encodeAttendance(body, academicPeriodId, academicYearId)
            offlineSnapshotStore?.save(scope.partition, payload, System.currentTimeMillis(), scope.writeGeneration)
        }
    }

    private suspend fun saveDashboard(
        scope: CacheScope,
        body: com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentDashboardResponseDto,
        academicYearId: String?,
    ) {
        runCatching {
            val payload = OfflineDashboardSnapshotCodec.encode(body, academicYearId)
            offlineSnapshotStore?.save(scope.partition, payload, System.currentTimeMillis(), scope.writeGeneration)
        }
    }

    private suspend fun readOfflineSubjects(
        context: StudentDashboardContext,
        initialScope: CacheScope?,
    ): Result<AcademicSnapshotResult<List<DashboardSubject>>>? {
        val scope = initialScope ?: cacheScope(context, OfflineModule.SUBJECTS) ?: return null
        val snapshot = runCatching { offlineSnapshotStore?.read(scope.partition) }.getOrNull() ?: return null
        val value = runCatching { OfflineAcademicSnapshotCodec.decodeSubjects(snapshot.allowlistedPayload) }.getOrNull() ?: return null
        return Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus(true, snapshot.stale, snapshot.lastUpdatedEpochMillis, snapshot.displayAuthorization)))
    }

    private suspend fun readOfflineSchedule(
        context: StudentDashboardContext,
        initialScope: CacheScope?,
    ): Result<AcademicSnapshotResult<List<DashboardScheduleItem>>>? {
        val scope = initialScope ?: cacheScope(context, OfflineModule.SCHEDULE) ?: return null
        val snapshot = runCatching { offlineSnapshotStore?.read(scope.partition) }.getOrNull() ?: return null
        val value = runCatching { OfflineAcademicSnapshotCodec.decodeSchedule(snapshot.allowlistedPayload) }.getOrNull() ?: return null
        return Result.success(AcademicSnapshotResult(value, AcademicSnapshotStatus(true, snapshot.stale, snapshot.lastUpdatedEpochMillis, snapshot.displayAuthorization)))
    }

    private suspend fun readOfflineGrades(
        context: StudentDashboardContext,
        academicPeriodId: String?,
        initialScope: CacheScope?,
    ): Result<AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentGrades>>? {
        val periodId = academicPeriodId ?: return null
        val scope = initialScope ?: cacheScope(context, OfflineModule.GRADES, periodId) ?: return null
        val snapshot = runCatching { offlineSnapshotStore?.read(scope.partition) }.getOrNull() ?: return null
        val value = runCatching {
            OfflineAcademicSnapshotCodec.decodeGrades(snapshot.allowlistedPayload, periodId)
        }.getOrNull() ?: return null
        return Result.success(AcademicSnapshotResult(
            value,
            AcademicSnapshotStatus(true, snapshot.stale, snapshot.lastUpdatedEpochMillis, snapshot.displayAuthorization),
        ))
    }
    private suspend fun readOfflineAttendance(
        context: StudentDashboardContext,
        filters: StudentAttendanceFilters,
        cacheableFilters: Boolean,
        initialScope: CacheScope?,
    ): Result<AcademicSnapshotResult<com.wokant.luminostudy.studentdashboard.domain.StudentAttendance>>? {
        if (!cacheableFilters) return null
        val scope = initialScope ?: cacheScope(context, OfflineModule.ATTENDANCE, filters.academicPeriodId) ?: return null
        val snapshot = runCatching { offlineSnapshotStore?.read(scope.partition) }.getOrNull() ?: return null
        val value = runCatching {
            OfflineAcademicSnapshotCodec.decodeAttendance(snapshot.allowlistedPayload, filters.academicPeriodId)
        }.getOrNull() ?: return null
        return Result.success(AcademicSnapshotResult(
            value,
            AcademicSnapshotStatus(
                offline = true,
                stale = snapshot.stale,
                lastUpdatedEpochMillis = snapshot.lastUpdatedEpochMillis,
                displayAuthorization = snapshot.displayAuthorization,
            ),
        ))
    }

    private suspend fun readOfflineDashboard(
        context: StudentDashboardContext,
        initialScope: CacheScope?,
    ): Result<AcademicSnapshotResult<StudentDashboard>>? {
        val scope = initialScope ?: cacheScope(context, OfflineModule.DASHBOARD) ?: return null
        val snapshot = runCatching { offlineSnapshotStore?.read(scope.partition) }.getOrNull() ?: return null
        val value = runCatching { OfflineDashboardSnapshotCodec.decode(snapshot.allowlistedPayload) }.getOrNull() ?: return null
        val status = AcademicSnapshotStatus(true, snapshot.stale, snapshot.lastUpdatedEpochMillis)
        return Result.success(AcademicSnapshotResult(value.copy(offlineSnapshotStatus = status), status))
    }
}

class StudentDashboardException(val failure: StudentDashboardFailure) : Exception("Student dashboard request failed")
