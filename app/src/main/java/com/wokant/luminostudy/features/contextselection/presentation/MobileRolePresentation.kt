package com.wokant.luminostudy.features.contextselection.presentation

import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.designsystem.components.ContextIcon

internal fun MobileRole.stringRes(): Int = when (this) {
    MobileRole.STUDENT -> R.string.profile_student
    MobileRole.GUARDIAN -> R.string.profile_guardian
    MobileRole.TEACHER -> R.string.profile_teacher
}

internal fun MobileRole.icon(): ContextIcon = when (this) {
    MobileRole.STUDENT -> ContextIcon.Student
    MobileRole.GUARDIAN -> ContextIcon.Guardian
    MobileRole.TEACHER -> ContextIcon.Teacher
}
