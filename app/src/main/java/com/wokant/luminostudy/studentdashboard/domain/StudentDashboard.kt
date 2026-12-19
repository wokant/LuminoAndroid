package com.wokant.luminostudy.studentdashboard.domain

import com.wokant.luminostudy.offline.OfflineSnapshotDisplayAuthorization

data class DashboardNews(val id: String, val title: String, val content: String, val publishedAt: String?)

data class StudentDashboard(
    val studentName: String,
    val enrollments: List<DashboardEnrollment>,
    val subjects: List<DashboardSubject>,
    val schedule: List<DashboardScheduleItem>,
    val tasks: List<DashboardTask>,
    val events: List<DashboardEvent>,
    val gradeSummaries: List<DashboardGradeSummary>,
    val news: List<DashboardNews> = emptyList(),
    val grades: List<DashboardGrade> = emptyList(),
    val isPartialOfflineSnapshot: Boolean = false,
    val offlineSnapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
)

data class DashboardEnrollment(val academicYear: String, val classroom: String)
data class DashboardSubject(val id: String, val assignmentId: String, val name: String, val classroom: String, val teacherName: String, val iconKey: String? = null, val colorKey: String? = null)
data class StudentSubjectDetail(
    val name: String,
    val code: String?,
    val classroomName: String,
    val gradeLevel: String?,
    val teacherName: String,
    val academicYearName: String,
    val startsOn: String,
    val endsOn: String,
    val schedule: List<StudentSubjectScheduleEntry>,
    val publishedTasks: List<StudentSubjectTask>
)
data class StudentSubjectScheduleEntry(val dayOfWeek: Int, val startsAt: String, val endsAt: String, val room: String?)
data class StudentSubjectTask(val title: String, val dueAt: String?, val maxScore: String)
data class DashboardScheduleItem(
    val dayOfWeek: Int, val startsAt: String, val endsAt: String, val subject: String,
    val classroom: String, val teacherName: String, val room: String?,
    val iconKey: String? = null, val colorKey: String? = null
)
data class DashboardTask(
    val id: String, val title: String, val description: String?, val dueAt: String?,
    val status: String, val subject: String, val classroom: String
)
data class DashboardEvent(
    val id: String, val title: String, val description: String?, val startsAt: String,
    val endsAt: String, val location: String?
)
data class DashboardGradeSummary(val period: String, val weightedAverage: String)
data class DashboardGrade(
    val id: String,
    val score: String?,
    val assessmentName: String,
    val maxScore: String?,
    val period: String,
    val subject: String
)

data class StudentAcademicPeriod(val id: String, val name: String, val isClosed: Boolean)
data class StudentGrades(
    val hasActiveEnrollment: Boolean,
    val academicYearName: String?,
    val periods: List<StudentAcademicPeriod>,
    val items: List<StudentGradeItem>,
    val summaries: List<StudentGradeSummary>
)
data class StudentGradeItem(
    val id: String,
    val score: String?,
    val maxScore: String?,
    val assessmentName: String,
    val periodName: String,
    val subjectName: String,
    val classroomName: String,
    val teacherName: String,
    val createdAt: String,
    val comment: String? = null
)
data class StudentGradeSummary(val periodId: String, val period: String, val weightedAverage: String)
data class StudentAttendance(
    val hasActiveEnrollment: Boolean,
    val academicYearName: String?,
    val periods: List<StudentAcademicPeriod>,
    val items: List<StudentAttendanceItem>,
    val summary: StudentAttendanceSummary
)
data class StudentAttendanceFilters(
    val from: String? = null,
    val to: String? = null,
    val academicPeriodId: String? = null,
    val subjectId: String? = null,
    val status: String? = null
)
data class StudentAttendanceItem(
    val id: String,
    val attendanceDate: String,
    val status: String,
    val note: String?,
    val subjectName: String,
    val teacherName: String
)
data class StudentAttendanceSummary(
    val total: Double,
    val present: Double,
    val absent: Double,
    val late: Double,
    val justified: Double,
    val attendancePercentage: Double?
)

data class StudentDashboardContext(val schoolId: String, val academicYearId: String? = null)

sealed interface StudentDashboardFailure {
    data object Unauthorized : StudentDashboardFailure
    data object Forbidden : StudentDashboardFailure
    data object InvalidResponse : StudentDashboardFailure
    data object NetworkUnavailable : StudentDashboardFailure
    data object RequestFailed : StudentDashboardFailure
}

data class AcademicSnapshotStatus(
    val offline: Boolean = false,
    val stale: Boolean = false,
    val lastUpdatedEpochMillis: Long? = null,
    internal val displayAuthorization: OfflineSnapshotDisplayAuthorization? = null,
)

data class AcademicSnapshotResult<T>(val value: T, val status: AcademicSnapshotStatus)

interface StudentDashboardRepository {
    suspend fun load(context: StudentDashboardContext): Result<StudentDashboard>
    suspend fun loadSnapshot(context: StudentDashboardContext): Result<AcademicSnapshotResult<StudentDashboard>> =
        load(context).map { AcademicSnapshotResult(it, AcademicSnapshotStatus()) }
    suspend fun loadSubjects(context: StudentDashboardContext): Result<List<DashboardSubject>> = load(context).map { it.subjects }
    suspend fun loadSubjectsSnapshot(context: StudentDashboardContext): Result<AcademicSnapshotResult<List<DashboardSubject>>> =
        loadSubjects(context).map { AcademicSnapshotResult(it, AcademicSnapshotStatus()) }
    suspend fun readStoredSubjects(context: StudentDashboardContext): AcademicSnapshotResult<List<DashboardSubject>>? = null
    suspend fun loadSubjectDetail(context: StudentDashboardContext, assignmentId: String): Result<StudentSubjectDetail> =
        Result.failure(UnsupportedOperationException("Student subject detail is unavailable"))
    suspend fun loadSchedule(context: StudentDashboardContext): Result<List<DashboardScheduleItem>> = load(context).map { it.schedule }
    suspend fun loadScheduleSnapshot(context: StudentDashboardContext): Result<AcademicSnapshotResult<List<DashboardScheduleItem>>> =
        loadSchedule(context).map { AcademicSnapshotResult(it, AcademicSnapshotStatus()) }
    suspend fun readStoredSchedule(context: StudentDashboardContext): AcademicSnapshotResult<List<DashboardScheduleItem>>? = null
    suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String? = null): Result<StudentGrades> =
        Result.failure(UnsupportedOperationException("Student grades are unavailable"))
    suspend fun loadGradesSnapshot(context: StudentDashboardContext, academicPeriodId: String?): Result<AcademicSnapshotResult<StudentGrades>> =
        loadGrades(context, academicPeriodId).map { AcademicSnapshotResult(it, AcademicSnapshotStatus()) }
    suspend fun readStoredGrades(context: StudentDashboardContext, academicPeriodId: String): AcademicSnapshotResult<StudentGrades>? = null
    suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters = StudentAttendanceFilters()): Result<StudentAttendance> =
        Result.failure(UnsupportedOperationException("Student attendance is unavailable"))
    suspend fun loadAttendanceSnapshot(
        context: StudentDashboardContext,
        filters: StudentAttendanceFilters = StudentAttendanceFilters(),
    ): Result<AcademicSnapshotResult<StudentAttendance>> =
        loadAttendance(context, filters).map { AcademicSnapshotResult(it, AcademicSnapshotStatus()) }
    suspend fun readStoredAttendance(
        context: StudentDashboardContext,
        filters: StudentAttendanceFilters = StudentAttendanceFilters(),
    ): AcademicSnapshotResult<StudentAttendance>? = null
}

class LoadStudentDashboard(private val repository: StudentDashboardRepository) {
    suspend operator fun invoke(context: StudentDashboardContext) = repository.load(context)
    suspend fun loadSnapshot(context: StudentDashboardContext) = repository.loadSnapshot(context)
    suspend fun loadSubjects(context: StudentDashboardContext) = repository.loadSubjects(context)
    suspend fun loadSubjectsSnapshot(context: StudentDashboardContext) = repository.loadSubjectsSnapshot(context)
    suspend fun readStoredSubjects(context: StudentDashboardContext) = repository.readStoredSubjects(context)
    suspend fun loadSubjectDetail(context: StudentDashboardContext, assignmentId: String) = repository.loadSubjectDetail(context, assignmentId)
    suspend fun loadSchedule(context: StudentDashboardContext) = repository.loadSchedule(context)
    suspend fun loadScheduleSnapshot(context: StudentDashboardContext) = repository.loadScheduleSnapshot(context)
    suspend fun readStoredSchedule(context: StudentDashboardContext) = repository.readStoredSchedule(context)
    suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String? = null) = repository.loadGrades(context, academicPeriodId)
    suspend fun loadGradesSnapshot(context: StudentDashboardContext, academicPeriodId: String?) =
        repository.loadGradesSnapshot(context, academicPeriodId)
    suspend fun readStoredGrades(context: StudentDashboardContext, academicPeriodId: String) =
        repository.readStoredGrades(context, academicPeriodId)
    suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters = StudentAttendanceFilters()) = repository.loadAttendance(context, filters)
    suspend fun loadAttendanceSnapshot(context: StudentDashboardContext, filters: StudentAttendanceFilters = StudentAttendanceFilters()) =
        repository.loadAttendanceSnapshot(context, filters)
    suspend fun readStoredAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters = StudentAttendanceFilters()) =
        repository.readStoredAttendance(context, filters)
}
