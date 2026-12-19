package com.wokant.luminostudy.studentdashboard.data.remote

import com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment
import com.wokant.luminostudy.studentdashboard.domain.DashboardEvent
import com.wokant.luminostudy.studentdashboard.domain.DashboardGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.DashboardGrade
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardTask
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades

internal fun ApiStudentDashboardResponseDto.toDomain() = StudentDashboard(
    news = news.map { com.wokant.luminostudy.studentdashboard.domain.DashboardNews(it.id, it.title, it.content, it.publishedAt) },
    studentName = listOf(student.firstName, student.lastName).filter(String::isNotBlank).joinToString(" "),
    enrollments = enrollments.map { DashboardEnrollment(it.academicYear.name, it.classroom.name) },
    subjects = subjects.map {
        it.toDomain()
    },
    schedule = schedule.map {
        DashboardScheduleItem(
            it.dayOfWeek.toInt(), it.startsAt, it.endsAt, it.teachingAssignment.subject.name,
            it.classroom.name, "${it.teachingAssignment.teacher.user.firstName} ${it.teachingAssignment.teacher.user.lastName}".trim(), it.room
        )
    },
    tasks = tasks.map {
        DashboardTask(
            it.id, it.title, it.description, it.dueAt, it.studentStatus,
            it.teachingAssignment.subject.name, it.teachingAssignment.classroom.name
        )
    },
    events = events.map { DashboardEvent(it.id, it.title, it.description, it.startsAt, it.endsAt, it.location) },
    gradeSummaries = summary.map { DashboardGradeSummary(it.period, it.weightedAverage) },
    grades = grades.map {
        DashboardGrade(
            id = it.id,
            score = it.score,
            assessmentName = it.assessment.name,
            maxScore = it.assessment.maxScore,
            period = it.assessment.academicPeriod.name,
            subject = it.assessment.teachingAssignment.subject.name
        )
    }
)

internal fun ApiStudentDashboardSubjectDto.toDomain() = DashboardSubject(
    id = id,
    assignmentId = assignmentId,
    name = name,
    classroom = classroom.name,
    teacherName = "${teacher.firstName} ${teacher.lastName}".trim(),
    iconKey = iconKey, colorKey = colorKey
)

internal fun ApiStudentSubjectResponseDto.toDomain() = DashboardSubject(
    id = id,
    assignmentId = assignmentId,
    name = name,
    classroom = classroom.name,
    teacherName = "${teacher.firstName} ${teacher.lastName}".trim(),
    iconKey = iconKey, colorKey = colorKey
)

internal fun ApiStudentScheduleDto.toScheduleDomain() = DashboardScheduleItem(
    dayOfWeek = dayOfWeek.toInt(),
    startsAt = startsAt,
    endsAt = endsAt,
    subject = teachingAssignment.subject.name,
    classroom = classroom.name,
    teacherName = "${teachingAssignment.teacher.user.firstName} ${teachingAssignment.teacher.user.lastName}".trim(),
    room = room,
    iconKey = teachingAssignment.subject.iconKey, colorKey = teachingAssignment.subject.colorKey
)

internal fun ApiStudentSubjectDetailDto.toDomain() = com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail(
    name = subject.name,
    code = subject.code,
    classroomName = classroom.name,
    gradeLevel = classroom.gradeLevel,
    teacherName = "${teacher.firstName} ${teacher.lastName}".trim(),
    academicYearName = academicYear.name,
    startsOn = academicYear.startsOn,
    endsOn = academicYear.endsOn,
    schedule = scheduleEntries.map {
        com.wokant.luminostudy.studentdashboard.domain.StudentSubjectScheduleEntry(it.dayOfWeek.toInt(), it.startsAt, it.endsAt, it.room)
    },
    publishedTasks = tasks.filter { it.status == "PUBLISHED" }.map {
        com.wokant.luminostudy.studentdashboard.domain.StudentSubjectTask(it.title, it.dueAt, it.maxScore)
    }
)

internal fun ApiStudentGradesResponseDto.toDomain() = StudentGrades(
    hasActiveEnrollment = enrollment != null,
    academicYearName = academicYear?.name ?: enrollment?.academicYear?.name,
    periods = periods.map { StudentAcademicPeriod(it.id, it.name, it.isClosed) },
    items = items.map { item ->
        StudentGradeItem(
            id = item.id,
            score = item.score,
            maxScore = item.assessment.maxScore,
            assessmentName = item.assessment.name,
            periodName = item.assessment.academicPeriod.name,
            subjectName = item.assessment.teachingAssignment.subject.name,
            classroomName = item.assessment.teachingAssignment.classroom.name,
            teacherName = "${item.assessment.teachingAssignment.teacher.user.firstName} ${item.assessment.teachingAssignment.teacher.user.lastName}".trim(),
            createdAt = item.assessment.createdAt,
            comment = item.comment
        )
    },
    summaries = summary.map { StudentGradeSummary(it.periodId, it.period, it.weightedAverage) }
)

internal fun ApiStudentAttendanceResponseDto.toDomain() = StudentAttendance(
    hasActiveEnrollment = enrollment != null,
    academicYearName = academicYear?.name ?: enrollment?.academicYear?.name,
    periods = periods.map { StudentAcademicPeriod(it.id, it.name, it.isClosed) },
    items = items.map { item ->
        StudentAttendanceItem(
            id = item.id,
            attendanceDate = item.attendanceDate,
            status = item.status,
            note = item.note,
            subjectName = item.teachingAssignment.subject.name,
            teacherName = "${item.teachingAssignment.teacher.user.firstName} ${item.teachingAssignment.teacher.user.lastName}".trim()
        )
    },
    summary = StudentAttendanceSummary(
        total = summary.total,
        present = summary.present,
        absent = summary.absent,
        late = summary.late,
        justified = summary.justified,
        attendancePercentage = summary.attendancePercentage
    )
)
