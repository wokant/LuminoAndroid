package com.wokant.luminostudy.studentdashboard.data

import com.wokant.luminostudy.offline.OfflineContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import java.text.Normalizer
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A null context deliberately disables academic persistence and offline reads. */
fun interface OfflineAcademicContextResolver {
    suspend fun currentFor(request: StudentDashboardContext): OfflineContext?
    suspend fun isOfflineOnly(request: StudentDashboardContext): Boolean = false
}

class DisabledOfflineAcademicContextResolver : OfflineAcademicContextResolver {
    override suspend fun currentFor(request: StudentDashboardContext): OfflineContext? = null
}

@Serializable
internal data class CachedSubjects(val items: List<CachedSubject>)

@Serializable
internal data class CachedSubject(
    val id: String,
    val name: String,
    val code: String?,
    val assignmentId: String,
    val classroom: CachedClassroom,
    val classroomId: String,
    val academicYear: CachedAcademicYear,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
internal data class CachedClassroom(val id: String, val name: String, val gradeLevel: String?)

@Serializable
internal data class CachedAcademicYear(val id: String, val name: String)

@Serializable
internal data class CachedSchedule(val items: List<CachedScheduleEntry>)

@Serializable
internal data class CachedScheduleEntry(
    val id: String,
    val dayOfWeek: Int,
    val startsAt: String,
    val endsAt: String,
    val room: String? = null,
    val teachingAssignment: CachedTeachingAssignment,
)

@Serializable
internal data class CachedTeachingAssignment(val id: String, val subject: CachedScheduleSubject)

@Serializable
internal data class CachedScheduleSubject(val id: String, val name: String, val iconKey: String? = null, val colorKey: String? = null)

@Serializable
internal data class CachedGrades(
    val version: Int,
    val periods: List<CachedGradePeriod>,
    val items: List<CachedGradeItem>,
    val summaries: List<CachedGradeSummary>,
)

@Serializable
internal data class CachedGradePeriod(
    val id: String,
    val name: String,
    val startsOn: String,
    val endsOn: String,
    val isClosed: Boolean,
)

@Serializable
internal data class CachedGradeItem(
    val id: String,
    val score: String?,
    val assessmentId: String,
    val maxScore: String?,
    val periodId: String,
    val periodName: String,
    val subjectId: String,
    val subjectName: String,
    val subjectCode: String?,
)

@Serializable
internal data class CachedGradeSummary(val periodId: String, val period: String, val weightedAverage: String)

@Serializable
internal data class CachedAttendance(
    val version: Int,
    val periods: List<CachedAttendancePeriod>,
    val items: List<CachedAttendanceItem>,
    val summary: CachedAttendanceSummary,
)

@Serializable
internal data class CachedAttendancePeriod(
    val id: String,
    val name: String,
    val startsOn: String,
    val endsOn: String,
    val isClosed: Boolean,
)

@Serializable
internal data class CachedAttendanceItem(
    val id: String,
    val attendanceDate: String,
    val status: String,
    val subjectId: String,
    val subjectName: String,
)

@Serializable
internal data class CachedAttendanceSummary(
    val total: Double,
    val present: Double,
    val absent: Double,
    val late: Double,
    val justified: Double,
    val attendancePercentage: Double?,
)

internal object OfflineAcademicSnapshotCodec {
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }
    private fun visualIcon(value: String?) = value?.takeIf { it in setOf("book-open", "calculator", "flask", "globe", "music", "palette", "code", "dumbbell", "leaf", "monitor") }
    private fun visualColor(value: String?) = value?.takeIf { it in setOf("slate", "blue", "teal", "violet", "amber", "rose", "green", "yellow", "indigo") }
    private val canonicalUuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
    private val backendCivilTime = Regex("^1970-01-01T([01][0-9]|2[0-3]):([0-5][0-9]):([0-5][0-9])\\.000Z$")
    private val forbiddenCodePoints = setOf(0x061c, 0x200e, 0x200f, 0x202a, 0x202b, 0x202c, 0x202d, 0x202e, 0x2066, 0x2067, 0x2068, 0x2069)
    private val allowedAttendanceStatuses = setOf("PRESENT", "ABSENT", "LATE", "JUSTIFIED")

    fun encodeSubjects(items: List<com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectResponseDto>): ByteArray =
        json.encodeToString(CachedSubjects(items.map { item ->
            CachedSubject(
                id = uuid(item.id),
                name = bounded(item.name, 120),
                code = item.code?.let { bounded(it, 30) },
                assignmentId = uuid(item.assignmentId),
                classroom = CachedClassroom(
                    id = uuid(item.classroom.id),
                    name = bounded(item.classroom.name, 100),
                    gradeLevel = item.classroom.gradeLevel?.let { bounded(it, 50) },
                ),
                classroomId = uuid(item.classroomId),
                academicYear = CachedAcademicYear(uuid(item.academicYear.id), bounded(item.academicYear.name, 30)),
                iconKey = visualIcon(item.iconKey), colorKey = visualColor(item.colorKey),
            )
        })).toByteArray(Charsets.UTF_8)

    fun decodeSubjects(bytes: ByteArray): List<com.wokant.luminostudy.studentdashboard.domain.DashboardSubject> =
        json.decodeFromString<CachedSubjects>(bytes.decodeToString()).items.map {
            com.wokant.luminostudy.studentdashboard.domain.DashboardSubject(
                id = it.id,
                assignmentId = it.assignmentId,
                name = it.name,
                classroom = it.classroom.name,
                teacherName = "",
                iconKey = visualIcon(it.iconKey), colorKey = visualColor(it.colorKey),
            )
        }

    fun encodeSchedule(items: List<com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleDto>): ByteArray =
        json.encodeToString(CachedSchedule(items.map { item ->
            CachedScheduleEntry(
                id = uuid(item.id),
                dayOfWeek = item.dayOfWeek.toInt().also { day -> require(item.dayOfWeek == day.toDouble() && day in 1..7) },
                startsAt = civilTime(item.startsAt),
                endsAt = civilTime(item.endsAt),
                room = item.room?.let { bounded(it, 80) },
                teachingAssignment = CachedTeachingAssignment(
                    id = uuid(item.teachingAssignment.id),
                    subject = CachedScheduleSubject(uuid(item.teachingAssignment.subject.id), bounded(item.teachingAssignment.subject.name, 120),
                        visualIcon(item.teachingAssignment.subject.iconKey), visualColor(item.teachingAssignment.subject.colorKey)),
                ),
            )
        })).toByteArray(Charsets.UTF_8)

    fun decodeSchedule(bytes: ByteArray): List<com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem> =
        json.decodeFromString<CachedSchedule>(bytes.decodeToString()).items.map {
            com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem(
                dayOfWeek = it.dayOfWeek,
                startsAt = it.startsAt,
                endsAt = it.endsAt,
                subject = it.teachingAssignment.subject.name,
                classroom = "",
                teacherName = "",
                room = it.room,
                iconKey = visualIcon(it.teachingAssignment.subject.iconKey), colorKey = visualColor(it.teachingAssignment.subject.colorKey),
            )
        }

    fun encodeGrades(
        response: com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradesResponseDto,
        selectedPeriodId: String,
        selectedYearId: String?,
    ): ByteArray {
        val periodId = uuid(selectedPeriodId).lowercase()
        val yearId = selectedYearId?.let { uuid(it).lowercase() }
        val responseYear = response.academicYear?.id ?: response.enrollment?.academicYear?.id
        if (yearId != null && responseYear != null && uuid(responseYear).lowercase() != yearId) {
            throw IllegalArgumentException("Grades snapshot context mismatch")
        }
        val selectedPeriods = response.periods.filter { uuid(it.id).lowercase() == periodId }
        require(selectedPeriods.size == 1) { "Grades period scope is ambiguous" }
        val period = selectedPeriods.single()
        val rawItems = response.items.filter { uuid(it.assessment.academicPeriod.id).lowercase() == periodId }
        val rawSummaries = response.summary.filter { uuid(it.periodId).lowercase() == periodId }
        val periods = listOf(CachedGradePeriod(
            id = periodId,
            name = bounded(period.name, 50),
            startsOn = civilDate(period.startsOn),
            endsOn = civilDate(period.endsOn),
            isClosed = period.isClosed,
        ))
        val items = rawItems.map { item ->
            val subject = item.assessment.teachingAssignment.subject
            CachedGradeItem(
                id = uuid(item.id).lowercase(),
                score = item.score?.let { decimal(it, 8, 2) },
                assessmentId = uuid(item.assessment.id).lowercase(),
                maxScore = item.assessment.maxScore?.let { decimal(it, 8, 2) },
                periodId = periodId,
                periodName = bounded(period.name, 50),
                subjectId = uuid(subject.id).lowercase(),
                subjectName = bounded(subject.name, 120),
                subjectCode = item.assessment.teachingAssignment.subject.code?.let { bounded(it, 30) },
            )
        }
        val summaries = rawSummaries.map { item ->
            CachedGradeSummary(
                periodId = uuid(item.periodId).lowercase(),
                period = bounded(item.period, 50),
                weightedAverage = decimal(item.weightedAverage, 8, 2),
            )
        }
        require(items.all { it.periodId == periodId } && summaries.all { it.periodId == periodId })
        return json.encodeToString(CachedGrades(1, periods, items, summaries)).toByteArray(Charsets.UTF_8)
    }

    fun decodeGrades(bytes: ByteArray, expectedPeriodId: String): com.wokant.luminostudy.studentdashboard.domain.StudentGrades {
        val cached = json.decodeFromString<CachedGrades>(bytes.decodeToString())
        val periodId = uuid(expectedPeriodId).lowercase()
        require(cached.version == 1 && cached.periods.size == 1 && cached.periods.single().id == periodId)
        val period = cached.periods.single()
        val items = cached.items.map { item ->
            require(uuid(item.id).lowercase() == item.id && uuid(item.assessmentId).lowercase() == item.assessmentId)
            require(uuid(item.periodId).lowercase() == periodId && uuid(item.subjectId).lowercase() == item.subjectId)
            com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem(
                id = item.id,
                score = item.score?.let { decimal(it, 8, 2) },
                maxScore = item.maxScore?.let { decimal(it, 8, 2) },
                assessmentName = "",
                periodName = bounded(item.periodName, 50),
                subjectName = bounded(item.subjectName, 120),
                classroomName = "",
                teacherName = "",
                createdAt = "",
                comment = null,
            )
        }
        val summaries = cached.summaries.map { item ->
            require(uuid(item.periodId).lowercase() == periodId)
            com.wokant.luminostudy.studentdashboard.domain.StudentGradeSummary(
                item.periodId, bounded(item.period, 50), decimal(item.weightedAverage, 8, 2),
            )
        }
        return com.wokant.luminostudy.studentdashboard.domain.StudentGrades(
            hasActiveEnrollment = true,
            academicYearName = null,
            periods = listOf(com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod(
                period.id, bounded(period.name, 50), period.isClosed,
            )),
            items = items,
            summaries = summaries,
        )
    }

    fun encodeAttendance(
        response: com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceResponseDto,
        selectedPeriodId: String?,
        selectedYearId: String?,
    ): ByteArray {
        val periodId = selectedPeriodId?.let { uuid(it).lowercase() }
        val yearId = selectedYearId?.let { uuid(it).lowercase() }
        val responseYear = response.academicYear?.id ?: response.enrollment?.academicYear?.id
        if (yearId != null && responseYear != null && uuid(responseYear).lowercase() != yearId) {
            throw IllegalArgumentException("Attendance snapshot context mismatch")
        }
        val rawPeriods = response.periods.filter { periodId == null || uuid(it.id).lowercase() == periodId }
        require(rawPeriods.size == 1) { "Attendance period scope is ambiguous" }
        val period = rawPeriods.single()
        val cachedPeriod = CachedAttendancePeriod(
            id = uuid(period.id).lowercase(),
            name = bounded(period.name, 50),
            startsOn = civilDate(period.startsOn),
            endsOn = civilDate(period.endsOn),
            isClosed = period.isClosed,
        )
        require(cachedPeriod.startsOn <= cachedPeriod.endsOn)
        val items = response.items.map { item ->
            require(allowedAttendanceStatuses.contains(item.status))
            val attendanceDate = attendanceCivilDate(item.attendanceDate)
            require(attendanceDate in cachedPeriod.startsOn..cachedPeriod.endsOn)
            CachedAttendanceItem(
                id = uuid(item.id).lowercase(),
                attendanceDate = attendanceDate,
                status = item.status,
                subjectId = uuid(item.teachingAssignment.subject.id).lowercase(),
                subjectName = bounded(item.teachingAssignment.subject.name, 120),
            )
        }
        val summary = response.summary
        val counts = listOf(summary.total, summary.present, summary.absent, summary.late, summary.justified)
        require(counts.all { it.isFinite() && it >= 0.0 })
        require(summary.attendancePercentage == null || (summary.attendancePercentage.isFinite() && summary.attendancePercentage in 0.0..100.0))
        return json.encodeToString(CachedAttendance(
            version = 1,
            periods = listOf(cachedPeriod),
            items = items,
            summary = CachedAttendanceSummary(
                summary.total,
                summary.present,
                summary.absent,
                summary.late,
                summary.justified,
                summary.attendancePercentage,
            ),
        )).toByteArray(Charsets.UTF_8)
    }

    fun decodeAttendance(
        bytes: ByteArray,
        expectedPeriodId: String?,
    ): com.wokant.luminostudy.studentdashboard.domain.StudentAttendance {
        val cached = json.decodeFromString<CachedAttendance>(bytes.decodeToString())
        require(cached.version == 1 && cached.periods.size == 1)
        val period = cached.periods.single()
        require(uuid(period.id).lowercase() == period.id)
        val periodStart = civilDate(period.startsOn)
        val periodEnd = civilDate(period.endsOn)
        require(periodStart <= periodEnd)
        if (expectedPeriodId != null) require(uuid(expectedPeriodId).lowercase() == period.id)
        val items = cached.items.map { item ->
            require(uuid(item.id).lowercase() == item.id && uuid(item.subjectId).lowercase() == item.subjectId)
            require(allowedAttendanceStatuses.contains(item.status))
            val attendanceDate = civilDate(item.attendanceDate)
            require(attendanceDate in periodStart..periodEnd)
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem(
                id = item.id,
                attendanceDate = attendanceDate,
                status = item.status,
                note = null,
                subjectName = bounded(item.subjectName, 120),
                teacherName = "",
            )
        }
        val counts = listOf(cached.summary.total, cached.summary.present, cached.summary.absent, cached.summary.late, cached.summary.justified)
        require(counts.all { it.isFinite() && it >= 0.0 })
        require(cached.summary.attendancePercentage == null ||
            (cached.summary.attendancePercentage.isFinite() && cached.summary.attendancePercentage in 0.0..100.0))
        return com.wokant.luminostudy.studentdashboard.domain.StudentAttendance(
            hasActiveEnrollment = true,
            academicYearName = null,
            periods = listOf(com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod(
                period.id, bounded(period.name, 50), period.isClosed,
            )),
            items = items,
            summary = com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary(
                cached.summary.total,
                cached.summary.present,
                cached.summary.absent,
                cached.summary.late,
                cached.summary.justified,
                cached.summary.attendancePercentage,
            ),
        )
    }

    private fun civilTime(value: String): String {
        val match = backendCivilTime.matchEntire(value) ?: throw IllegalArgumentException("Schedule wire time is not canonical")
        return "${match.groupValues[1]}:${match.groupValues[2]}:${match.groupValues[3]}"
    }

    private fun uuid(value: String): String = value.also {
        require(canonicalUuid.matches(it))
        UUID.fromString(it)
    }

    private fun bounded(value: String, maximumCharacters: Int): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(value.isNotEmpty() && value.length <= maximumCharacters && bytes.size <= maximumCharacters * 4)
        require(Normalizer.isNormalized(value, Normalizer.Form.NFC))
        require(value.none { char ->
            val point = char.code
            Character.isISOControl(char) || point == 0 || point in forbiddenCodePoints
        })
        return value
    }

    private fun civilDate(value: String): String = value.also {
        require(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(it))
        LocalDate.parse(it)
    }

    private fun attendanceCivilDate(value: String): String {
        if (Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(value)) {
            return LocalDate.parse(value).toString()
        }
        val timestamp = OffsetDateTime.parse(value)
        require(timestamp.offset == ZoneOffset.UTC && timestamp.toLocalTime() == java.time.LocalTime.MIDNIGHT)
        return timestamp.toLocalDate().toString()
    }

    private fun decimal(value: String, precision: Int, scale: Int): String = value.also {
        val parsed = BigDecimal(it)
        require(parsed.signum() >= 0 && parsed.precision() <= precision && parsed.scale().coerceAtLeast(0) <= scale)
    }
}


/** Resolves cache scope only while the authenticated in-process user matches a verified grant. */
class GrantBoundOfflineAcademicContextResolver(
    private val sessionUser: () -> com.wokant.luminostudy.auth.domain.model.SessionUser?,
    private val selectedContext: (String) -> com.wokant.luminostudy.auth.domain.model.MobileContext?,
) : OfflineAcademicContextResolver {
    @Volatile private var binding: GrantBinding? = null

    @Synchronized
    fun activate(
        userId: String,
        schoolId: String,
        role: com.wokant.luminostudy.auth.domain.model.MobileRole,
        verifiedContext: OfflineContext,
    ) {
        require(role == com.wokant.luminostudy.auth.domain.model.MobileRole.STUDENT)
        require(verifiedContext.userId == userId && verifiedContext.institutionId == schoolId && verifiedContext.role == role.name)
        binding = GrantBinding(userId, schoolId, role, verifiedContext)
    }

    @Synchronized
    fun clear() { binding = null }

    override suspend fun currentFor(request: StudentDashboardContext): OfflineContext? {
        val current = binding ?: return null
        val user = sessionUser() ?: return null
        val selected = selectedContext(current.userId) ?: return null
        if (request.schoolId != current.schoolId || user.id != current.userId || selected.schoolId != current.schoolId ||
            selected.role != current.role || !user.allows(selected) ||
            current.verifiedContext.userId != user.id || current.verifiedContext.institutionId != request.schoolId
        ) return null
        return current.verifiedContext
    }

    override suspend fun isOfflineOnly(request: StudentDashboardContext): Boolean {
        val user = sessionUser() ?: return false
        if (!user.offlineOnly) return false
        val current = binding ?: return true
        val selected = selectedContext(user.id)
        return user.id == current.userId && request.schoolId == current.schoolId &&
            selected == com.wokant.luminostudy.auth.domain.model.MobileContext(current.schoolId, current.role)
    }

    private data class GrantBinding(
        val userId: String,
        val schoolId: String,
        val role: com.wokant.luminostudy.auth.domain.model.MobileRole,
        val verifiedContext: OfflineContext,
    )
}
