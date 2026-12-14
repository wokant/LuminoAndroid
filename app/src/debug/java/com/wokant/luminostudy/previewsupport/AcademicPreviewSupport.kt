package com.wokant.luminostudy.previewsupport
import com.wokant.luminostudy.features.contextselection.presentation.MobileContextLoadingScreen
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.features.contextselection.presentation.ContextUnavailableScreen
import com.wokant.luminostudy.features.contextselection.presentation.NoAuthorizedContextScreen
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.features.contextselection.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.features.contextselection.presentation.ContextUnavailableScreen
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.MobileContextLoadingScreen
import com.wokant.luminostudy.features.contextselection.presentation.NoAuthorizedContextScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment
import com.wokant.luminostudy.studentdashboard.domain.DashboardEvent
import com.wokant.luminostudy.studentdashboard.domain.DashboardGrade
import com.wokant.luminostudy.studentdashboard.domain.DashboardGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardTask
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectScheduleEntry
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectTask
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesScreen
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleScreen
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import com.wokant.luminostudy.R
import java.time.LocalDate

/** Local display-only fixtures. They contain no credentials, sessions, network or storage clients. */
object AcademicPreviewFixtures {
    val institution = SchoolMembership(
        schoolId = "preview-school",
        schoolName = "Institución de ejemplo",
        roles = setOf(MobileRole.STUDENT, MobileRole.GUARDIAN),
    )
    val otherInstitution = SchoolMembership(
        schoolId = "preview-school-2",
        schoolName = "Colegio de ejemplo",
        roles = setOf(MobileRole.TEACHER),
    )
    val user = SessionUser(
        id = "preview-user",
        email = "estudiante@example.invalid",
        firstName = "Alex",
        lastName = "Estudiante",
        memberships = listOf(institution, otherInstitution),
    )

    val grades = StudentGrades(
        hasActiveEnrollment = true,
        academicYearName = "Año académico de ejemplo",
        periods = listOf(StudentAcademicPeriod("period-1", "Primer periodo", isClosed = false)),
        items = listOf(
            StudentGradeItem(
                id = "grade-1", score = "4.5", maxScore = "5.0",
                assessmentName = "Evaluación de ejemplo", periodName = "Primer periodo",
                subjectName = "Matemáticas", classroomName = "Grado 9",
                teacherName = "Docente de ejemplo", createdAt = "2026-12-01T09:00:00Z",
            ),
        ),
        summaries = emptyList(),
    )
    val subjectDetail = StudentSubjectDetail(
        name = "Matemáticas",
        code = "MAT-9",
        classroomName = "Grado 9",
        gradeLevel = "9",
        teacherName = "Docente de ejemplo",
        academicYearName = "2026",
        startsOn = "2026-01-01",
        endsOn = "2026-12-31",
        schedule = listOf(StudentSubjectScheduleEntry(LocalDate.now().dayOfWeek.value, "08:00", "09:00", "Aula 9A")),
        publishedTasks = listOf(StudentSubjectTask("Actividad de ejemplo", null, "5")),
    )
    val attendance = StudentAttendance(
        hasActiveEnrollment = true,
        academicYearName = "Año académico de ejemplo",
        periods = listOf(StudentAcademicPeriod("period-1", "Primer periodo", isClosed = false)),
        items = listOf(
            StudentAttendanceItem(
                id = "attendance-1", attendanceDate = "2026-12-01", status = "PRESENT",
                note = null, subjectName = "Matemáticas", teacherName = "Docente de ejemplo",
            ),
        ),
        summary = StudentAttendanceSummary(1.0, 1.0, 0.0, 0.0, 0.0, 100.0),
    )
    val snapshotStatus = AcademicSnapshotStatus(
        offline = true,
        stale = true,
        lastUpdatedEpochMillis = 1_797_000_000_000,
    )
    val dashboard = StudentDashboard(
        studentName = "Alex Estudiante",
        enrollments = listOf(DashboardEnrollment("2026", "Grado 9")),
        subjects = listOf(DashboardSubject("subject-1", "assignment-1", "Matemáticas", "Grado 9", "Docente de ejemplo")),
        schedule = listOf(DashboardScheduleItem(LocalDate.now().dayOfWeek.value, "08:00", "09:00", "Matemáticas", "Grado 9", "Docente de ejemplo", "Aula 9A")),
        tasks = listOf(DashboardTask("task-1", "Actividad de ejemplo", null, null, "PUBLISHED", "Matemáticas", "Grado 9")),
        events = listOf(DashboardEvent("event-1", "Evento de ejemplo", null, "2026-12-10T09:00:00Z", "2026-12-10T10:00:00Z", null)),
        gradeSummaries = listOf(DashboardGradeSummary("Primer periodo", "4.5")),
        grades = listOf(DashboardGrade("grade-1", "4.5", "Evaluación", "5.0", "Primer periodo", "Matemáticas")),
        offlineSnapshotStatus = snapshotStatus,
    )
}

@Composable
fun PreviewFrame(content: @Composable () -> Unit) {
    LuminoStudyTheme(darkTheme = isSystemInDarkTheme()) {
        Surface(modifier = Modifier.fillMaxSize()) { content() }
    }
}
