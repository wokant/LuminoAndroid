package com.wokant.luminostudy.studentdashboard.data

import com.wokant.luminostudy.offline.OfflineContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import java.text.Normalizer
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
internal data class CachedScheduleSubject(val id: String, val name: String)

internal object OfflineAcademicSnapshotCodec {
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }
    private val canonicalUuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
    private val backendCivilTime = Regex("^1970-01-01T([01][0-9]|2[0-3]):([0-5][0-9]):([0-5][0-9])\\.000Z$")
    private val forbiddenCodePoints = setOf(0x061c, 0x200e, 0x200f, 0x202a, 0x202b, 0x202c, 0x202d, 0x202e, 0x2066, 0x2067, 0x2068, 0x2069)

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
                    subject = CachedScheduleSubject(uuid(item.teachingAssignment.subject.id), bounded(item.teachingAssignment.subject.name, 120)),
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
