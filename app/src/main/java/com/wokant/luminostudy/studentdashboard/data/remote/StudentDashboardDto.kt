package com.wokant.luminostudy.studentdashboard.data.remote

import kotlinx.serialization.Serializable

// DTOs derived from the locally stored OpenAPI R3 contract (origin/develop merge 2f858626).
// Keep decimal values as strings; dashboard responses omit unused personal/free-text data.

@Serializable
data class ApiStudentAcademicYearDto(
    val id: String,
    val name: String,
    val startsOn: String,
    val endsOn: String,
    val isCurrent: Boolean
)

@Serializable
data class ApiStudentAcademicYearNameDto(
    val id: String,
    val name: String
)

@Serializable
data class ApiStudentClassroomAssignmentDto(
    val id: String,
    val subject: ApiStudentSubjectDto,
    val teacher: ApiStudentTeacherDto
)

@Serializable
data class ApiStudentClassroomDto(
    val id: String,
    val name: String,
    val gradeLevel: String?,
    val teachingAssignments: List<ApiStudentClassroomAssignmentDto>
)

@Serializable
data class ApiDashboardNewsDto(val id: String, val title: String, val content: String, val publishedAt: String? = null)

@Serializable
data class ApiStudentDashboardResponseDto(
    val news: List<ApiDashboardNewsDto> = emptyList(),
    val student: ApiStudentProfileDto,
    val enrollments: List<ApiStudentEnrollmentDto>,
    val subjects: List<ApiStudentDashboardSubjectDto>,
    val schedule: List<ApiStudentScheduleDto>,
    val tasks: List<ApiStudentTaskDto>,
    val events: List<ApiStudentEventDto>,
    val grades: List<ApiStudentGradeDto>,
    val summary: List<ApiStudentGradeSummaryDto>
)

@Serializable
data class ApiStudentSubjectDetailDto(
    val id: String,
    val subject: ApiStudentSubjectDto,
    val classroom: ApiStudentSubjectClassroomDto,
    val academicYear: ApiStudentAcademicYearDto,
    val teacher: ApiStudentTeacherUserDto,
    val scheduleEntries: List<ApiStudentSubjectScheduleDto>,
    val tasks: List<ApiStudentSubjectTaskDto>
)

@Serializable
data class ApiStudentSubjectClassroomDto(val id: String, val name: String, val gradeLevel: String?)

@Serializable
data class ApiStudentSubjectScheduleDto(val id: String, val dayOfWeek: Double, val startsAt: String, val endsAt: String, val room: String?)

@Serializable
data class ApiStudentSubjectTaskDto(val id: String, val title: String, val dueAt: String?, val maxScore: String, val status: String)

@Serializable
data class ApiStudentDashboardSubjectDto(
    val id: String,
    val name: String,
    val code: String?,
    val assignmentId: String,
    val classroom: ApiStudentClassroomDto,
    val classroomId: String,
    val teacher: ApiStudentTeacherUserDto,
    val academicYear: ApiStudentAcademicYearDto,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class ApiStudentSubjectResponseDto(
    val id: String,
    val name: String,
    val code: String?,
    val assignmentId: String,
    val classroom: ApiStudentSubjectClassroomDto,
    val classroomId: String,
    val teacher: ApiStudentTeacherUserDto,
    val academicYear: ApiStudentAcademicYearNameDto,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class ApiStudentEnrollmentDto(
    val id: String,
    val academicYear: ApiStudentAcademicYearDto,
    val classroom: ApiStudentClassroomDto
)

@Serializable
data class ApiStudentEventAudienceDto(
    val subject: ApiStudentEventSubjectDto,
    val classroom: ApiStudentEventClassroomDto
)

@Serializable
data class ApiStudentEventClassroomDto(
    val name: String
)

@Serializable
data class ApiStudentEventDto(
    val id: String,
    val title: String,
    val description: String?,
    val startsAt: String,
    val endsAt: String,
    val location: String?,
    val audiences: List<ApiStudentEventTeachingAssignmentDto>
)

@Serializable
data class ApiStudentEventSubjectDto(
    val name: String
)

@Serializable
data class ApiStudentEventTeachingAssignmentDto(
    val teachingAssignment: ApiStudentEventAudienceDto
)

@Serializable
data class ApiStudentGradeAssessmentDto(
    val id: String,
    val name: String,
    val createdAt: String,
    val weight: String?,
    val maxScore: String?,
    val academicPeriod: ApiStudentGradeAssessmentPeriodDto,
    val teachingAssignment: ApiStudentTaskTeachingAssignmentDto
)

@Serializable
data class ApiStudentGradeAssessmentPeriodDto(
    val id: String,
    val name: String
)

@Serializable
data class ApiStudentGradeDto(
    val id: String,
    val score: String?,
    val enrollment: ApiStudentGradeEnrollmentDto,
    val assessment: ApiStudentGradeAssessmentDto
)

@Serializable
data class ApiStudentGradeEnrollmentDto(
    val id: String,
    val academicYear: ApiStudentAcademicYearNameDto,
    val classroom: ApiStudentScheduleClassroomDto
)

@Serializable
data class ApiStudentGradeSummaryDto(
    val periodId: String,
    val period: String,
    val weightedAverage: String
)

@Serializable
data class ApiStudentAcademicContextClassroomDto(val id: String, val name: String, val gradeLevel: String?)

@Serializable
data class ApiStudentAcademicContextEnrollmentDto(
    val id: String,
    val academicYear: ApiStudentAcademicYearNameDto,
    val classroom: ApiStudentAcademicContextClassroomDto
)

@Serializable
data class ApiStudentGradeAcademicPeriodDto(
    val id: String,
    val name: String,
    val startsOn: String,
    val endsOn: String,
    val isClosed: Boolean
)

@Serializable
data class ApiStudentGradesResponseDto(
    val enrollment: ApiStudentAcademicContextEnrollmentDto?,
    val academicYear: ApiStudentAcademicYearNameDto?,
    val periods: List<ApiStudentGradeAcademicPeriodDto>,
    val items: List<ApiStudentGradeItemDto>,
    val summary: List<ApiStudentGradeSummaryDto>
)

@Serializable
data class ApiStudentGradeItemDto(
    val id: String,
    val score: String?,
    val comment: String?,
    val enrollment: ApiStudentGradeEnrollmentDto,
    val assessment: ApiStudentGradeAssessmentDto
)

@Serializable
data class ApiStudentAttendanceResponseDto(
    val enrollment: ApiStudentAcademicContextEnrollmentDto?,
    val academicYear: ApiStudentAcademicYearNameDto?,
    val periods: List<ApiStudentGradeAcademicPeriodDto>,
    val items: List<ApiStudentAttendanceItemDto>,
    val summary: ApiStudentAttendanceSummaryDto
)

@Serializable
data class ApiStudentAttendanceItemDto(
    val id: String,
    val attendanceDate: String,
    val status: String,
    val note: String?,
    val teachingAssignment: ApiStudentAttendanceTeachingAssignmentDto
)

@Serializable
data class ApiStudentAttendanceTeachingAssignmentDto(
    val id: String,
    val subject: ApiStudentSubjectDto,
    val teacher: ApiStudentTeacherDto
)

@Serializable
data class ApiStudentAttendanceSummaryDto(
    val total: Double,
    val present: Double,
    val absent: Double,
    val late: Double,
    val justified: Double,
    val attendancePercentage: Double?
)

@Serializable
data class ApiStudentProfileDto(
    val firstName: String,
    val lastName: String,
    val isActive: Boolean,
    val school: ApiStudentSchoolDto
)

@Serializable
data class ApiStudentScheduleClassroomDto(
    val id: String,
    val name: String
)

@Serializable
data class ApiStudentScheduleDto(
    val id: String,
    val dayOfWeek: Double,
    val startsAt: String,
    val endsAt: String,
    val room: String?,
    val classroom: ApiStudentScheduleClassroomDto,
    val teachingAssignment: ApiStudentScheduleTeachingAssignmentDto
)

@Serializable
data class ApiStudentScheduleSubjectDto(
    val id: String,
    val name: String,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class ApiStudentScheduleTeachingAssignmentDto(
    val id: String,
    val subject: ApiStudentScheduleSubjectDto,
    val teacher: ApiStudentTeacherDto
)

@Serializable
data class ApiStudentSchoolDto(
    val name: String
)

@Serializable
data class ApiStudentSubjectDto(
    val id: String,
    val name: String,
    val code: String?,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class ApiStudentTaskAcademicPeriodDto(
    val id: String,
    val name: String,
    val isClosed: Boolean
)

@Serializable
data class ApiStudentTaskDto(
    val id: String,
    val title: String,
    val description: String?,
    val createdAt: String,
    val dueAt: String?,
    val maxScore: String,
    val status: String,
    val studentStatus: String,
    val academicPeriod: ApiStudentTaskAcademicPeriodDto,
    val teachingAssignment: ApiStudentTaskTeachingAssignmentDto,
    val submission: ApiStudentTaskSubmissionDto?
)

@Serializable
data class ApiStudentTaskSubmissionDto(
    val submittedAt: String,
    val status: String
)

@Serializable
data class ApiStudentTaskTeachingAssignmentDto(
    val id: String,
    val subject: ApiStudentSubjectDto,
    val classroom: ApiStudentScheduleClassroomDto,
    val teacher: ApiStudentTeacherDto
)

@Serializable
data class ApiStudentTeacherDto(
    val user: ApiStudentTeacherUserDto
)

@Serializable
data class ApiStudentTeacherUserDto(
    val firstName: String,
    val lastName: String
)
