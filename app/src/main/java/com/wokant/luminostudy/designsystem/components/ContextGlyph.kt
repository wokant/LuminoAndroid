package com.wokant.luminostudy.designsystem.components

import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal enum class ContextIcon {
    Institution, Student, Guardian, Teacher, Home, Calendar, Subjects, Tasks, Grades, Attendance, More,
    Reports, Messages, Notifications, Events, Profile, Settings, News, Treasury, Enrollments, Documents,
    SignOut, SignOutAll, Chevron, AccessDenied
}

@Composable
internal fun ContextGlyph(
    icon: ContextIcon,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(imageVector = icon.imageVector(), contentDescription = null, modifier = modifier, tint = tint)
}

@Composable
internal fun IconBadge(icon: ContextIcon) {
    Surface(
        modifier = Modifier.size(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
        contentColor = MaterialTheme.colorScheme.secondary
    ) {
        Box(contentAlignment = Alignment.Center) {
            ContextGlyph(icon, Modifier.size(26.dp), MaterialTheme.colorScheme.secondary)
        }
    }
}

private fun ContextIcon.imageVector(): ImageVector = when (this) {
    ContextIcon.Institution -> Icons.Outlined.Business
    ContextIcon.Student -> Icons.Outlined.School
    ContextIcon.Guardian -> Icons.Outlined.People
    ContextIcon.Teacher -> Icons.Outlined.AccountCircle
    ContextIcon.Home -> Icons.Outlined.Home
    ContextIcon.Calendar -> Icons.Outlined.CalendarMonth
    ContextIcon.Subjects -> Icons.AutoMirrored.Outlined.MenuBook
    ContextIcon.Tasks -> Icons.AutoMirrored.Outlined.Assignment
    ContextIcon.Grades -> Icons.Outlined.BarChart
    ContextIcon.Attendance -> Icons.Outlined.CheckCircle
    ContextIcon.More -> Icons.Outlined.MoreHoriz
    ContextIcon.Reports -> Icons.Outlined.Assessment
    ContextIcon.Messages -> Icons.Outlined.ChatBubbleOutline
    ContextIcon.Notifications -> Icons.Outlined.NotificationsNone
    ContextIcon.Events -> Icons.Outlined.Event
    ContextIcon.Profile -> Icons.Outlined.AccountCircle
    ContextIcon.Settings -> Icons.Outlined.Settings
    ContextIcon.News -> Icons.Outlined.Newspaper
    ContextIcon.Treasury -> Icons.Outlined.AccountBalanceWallet
    ContextIcon.Enrollments -> Icons.Outlined.HowToReg
    ContextIcon.Documents -> Icons.Outlined.Description
    ContextIcon.SignOut, ContextIcon.SignOutAll -> Icons.AutoMirrored.Outlined.Logout
    ContextIcon.Chevron -> Icons.Outlined.ChevronRight
    ContextIcon.AccessDenied -> Icons.Outlined.PersonOff
}
