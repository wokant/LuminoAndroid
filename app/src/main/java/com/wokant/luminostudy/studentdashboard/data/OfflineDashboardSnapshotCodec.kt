package com.wokant.luminostudy.studentdashboard.data

import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentDashboardResponseDto
import com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment
import com.wokant.luminostudy.studentdashboard.domain.DashboardEvent
import com.wokant.luminostudy.studentdashboard.domain.DashboardGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.DashboardTask
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import java.math.BigDecimal
import java.text.Normalizer
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Partial Dashboard schema: no student profile, free text, teacher, schedule, subject or grade details. */
@Serializable
private data class CachedDashboard(
    val version: Int,
    val enrollments: List<CachedDashboardEnrollment>,
    val tasks: List<CachedDashboardTask>,
    val events: List<CachedDashboardEvent>,
    val summaries: List<CachedDashboardSummary>,
)

@Serializable
private data class CachedDashboardEnrollment(
    val academicYearId: String,
    val academicYearName: String,
    val classroomName: String,
    val gradeLevel: String?,
)

@Serializable
private data class CachedDashboardTask(
    val id: String,
    val dueAt: String?,
    val status: String,
    val studentStatus: String,
    val academicPeriodId: String,
    val academicPeriodName: String,
)

@Serializable
private data class CachedDashboardEvent(val id: String, val startsAt: String, val endsAt: String)

@Serializable
private data class CachedDashboardSummary(val periodId: String, val period: String, val weightedAverage: String)

internal object OfflineDashboardSnapshotCodec {
    private const val SCHEMA_VERSION = 1
    private const val MAX_SNAPSHOT_BYTES = 1024 * 1024
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }
    private val uuidPattern = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
    private val statusPattern = Regex("^[A-Z][A-Z0-9_]{0,31}$")
    private val decimalPattern = Regex("^-?[0-9]{1,6}(?:\\.[0-9]{1,2})?$")
    private val forbiddenCodePoints = setOf(0x061c, 0x200e, 0x200f, 0x202a, 0x202b, 0x202c, 0x202d, 0x202e, 0x2066, 0x2067, 0x2068, 0x2069)

    fun encode(response: ApiStudentDashboardResponseDto, selectedYearId: String?): ByteArray {
        val selectedYear = selectedYearId?.let(::uuid)
        val enrollments = response.enrollments
            .filter { selectedYear == null || uuid(it.academicYear.id).equals(selectedYear, ignoreCase = true) }
            .map { enrollment ->
                CachedDashboardEnrollment(
                    academicYearId = uuid(enrollment.academicYear.id).lowercase(),
                    academicYearName = bounded(enrollment.academicYear.name, 30),
                    classroomName = bounded(enrollment.classroom.name, 100),
                    gradeLevel = enrollment.classroom.gradeLevel?.let { bounded(it, 50) },
                )
            }
        val tasks = response.tasks.map { task ->
            CachedDashboardTask(
                id = uuid(task.id).lowercase(),
                dueAt = task.dueAt?.let(::instant),
                status = status(task.status),
                studentStatus = status(task.studentStatus),
                academicPeriodId = uuid(task.academicPeriod.id).lowercase(),
                academicPeriodName = bounded(task.academicPeriod.name, 50),
            )
        }
        val events = response.events.map { event ->
            val startsAt = instant(event.startsAt)
            val endsAt = instant(event.endsAt)
            require(OffsetDateTime.parse(startsAt).toInstant() <= OffsetDateTime.parse(endsAt).toInstant())
            CachedDashboardEvent(uuid(event.id).lowercase(), startsAt, endsAt)
        }
        val summaries = response.summary.map { summary ->
            CachedDashboardSummary(
                periodId = uuid(summary.periodId).lowercase(),
                period = bounded(summary.period, 50),
                weightedAverage = decimal(summary.weightedAverage),
            )
        }
        val bytes = json.encodeToString(CachedDashboard(SCHEMA_VERSION, enrollments, tasks, events, summaries))
            .toByteArray(Charsets.UTF_8)
        require(bytes.size in 1..MAX_SNAPSHOT_BYTES)
        return bytes
    }

    fun decode(bytes: ByteArray): StudentDashboard {
        require(bytes.size in 1..MAX_SNAPSHOT_BYTES)
        val cached = json.decodeFromString<CachedDashboard>(bytes.decodeToString())
        require(cached.version == SCHEMA_VERSION)
        val enrollments = cached.enrollments.map {
            val yearId = uuid(it.academicYearId).lowercase()
            require(yearId == it.academicYearId)
            it.gradeLevel?.let { gradeLevel -> bounded(gradeLevel, 50) }
            DashboardEnrollment(bounded(it.academicYearName, 30), bounded(it.classroomName, 100))
        }
        val tasks = cached.tasks.map { row ->
            status(row.status)
            val studentStatus = status(row.studentStatus)
            uuid(row.academicPeriodId)
            bounded(row.academicPeriodName, 50)
            DashboardTask(
                id = uuid(row.id).lowercase(),
                title = "",
                description = null,
                dueAt = row.dueAt?.let(::instant),
                status = studentStatus,
                subject = "",
                classroom = "",
            )
        }
        val events = cached.events.map {
            DashboardEvent(
                id = uuid(it.id).lowercase(),
                title = "",
                description = null,
                startsAt = instant(it.startsAt),
                endsAt = instant(it.endsAt),
                location = null,
            ).also { event ->
                require(OffsetDateTime.parse(event.startsAt).toInstant() <= OffsetDateTime.parse(event.endsAt).toInstant())
            }
        }
        val summaries = cached.summaries.map {
            uuid(it.periodId)
            DashboardGradeSummary(bounded(it.period, 50), decimal(it.weightedAverage))
        }
        return StudentDashboard(
            studentName = "",
            enrollments = enrollments,
            subjects = emptyList(),
            schedule = emptyList(),
            tasks = tasks,
            events = events,
            gradeSummaries = summaries,
            grades = emptyList(),
            isPartialOfflineSnapshot = true,
        )
    }

    private fun uuid(value: String): String = value.also { require(uuidPattern.matches(it)); UUID.fromString(it) }
    private fun status(value: String): String = value.also { require(statusPattern.matches(it)) }
    private fun instant(value: String): String = value.also { OffsetDateTime.parse(it).toInstant() }
    private fun decimal(value: String): String = value.also {
        require(decimalPattern.matches(it))
        val parsed = BigDecimal(it)
        require(parsed.precision() <= 8 && parsed.scale().coerceAtLeast(0) <= 2)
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
