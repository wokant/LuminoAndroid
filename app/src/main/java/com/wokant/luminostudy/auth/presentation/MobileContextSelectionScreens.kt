package com.wokant.luminostudy.auth.presentation
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.preview.AcademicPreviewFixtures
import com.wokant.luminostudy.preview.PreviewFrame

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.School
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.designsystem.brand.LuminoLogo

@Composable
fun MobileContextLoadingScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.context_verifying_access), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun InstitutionSelectionScreen(
    user: SessionUser,
    institutions: List<SchoolMembership>,
    onSelect: (String) -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { LuminoLogo(Modifier.size(width = 88.dp, height = 70.dp)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.select_institution_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.select_institution_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.profile_full_name, user.firstName, user.lastName),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(institutions, key = SchoolMembership::schoolId) { institution ->
                InstitutionOption(institution = institution, onSelect = { onSelect(institution.schoolId) })
            }
            item {
                OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.SignOut, Modifier.size(20.dp), MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.sign_out), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun InstitutionOption(institution: SchoolMembership, onSelect: () -> Unit) {
    val androidContext = LocalContext.current
    val roles = institution.roles.sortedBy(MobileRole::name)
        .joinToString(" · ") { androidContext.getString(it.stringRes()) }
    val accessLabel = stringResource(R.string.institution_option_accessibility, institution.schoolName, roles)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = SemanticsRole.Button, onClick = onSelect)
            .semantics(mergeDescendants = true) {
                this.role = SemanticsRole.Button
                contentDescription = accessLabel
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconBadge(ContextIcon.Institution)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    institution.schoolName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(roles, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ContextGlyph(ContextIcon.Chevron, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun RoleSelectionScreen(
    user: SessionUser,
    institution: SchoolMembership,
    onSelect: (MobileRole) -> Unit,
    onChangeInstitution: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp).testTag("role-selector-list"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { LuminoLogo(Modifier.size(width = 88.dp, height = 70.dp)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.select_profile_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        institution.schoolName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.select_profile_description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.profile_full_name, user.firstName, user.lastName),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(institution.roles.sortedBy(MobileRole::name), key = MobileRole::name) { role ->
                RoleOption(role = role, onSelect = { onSelect(role) })
            }
            item {
                OutlinedButton(onClick = onChangeInstitution, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.Institution, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.change_institution), modifier = Modifier.padding(start = 8.dp))
                }
            }
            item {
                OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    ContextGlyph(ContextIcon.SignOut, Modifier.size(20.dp), MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.sign_out), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun RoleOption(role: MobileRole, onSelect: () -> Unit) {
    val displayName = stringResource(role.stringRes())
    val accessLabel = stringResource(R.string.role_option_accessibility, displayName.lowercase())
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = SemanticsRole.Button, onClick = onSelect)
            .semantics(mergeDescendants = true) {
                        this.role = SemanticsRole.Button
                contentDescription = accessLabel
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconBadge(role.icon())
            Text(
                displayName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            ContextGlyph(ContextIcon.Chevron, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ConnectionRequiredScreen(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.connection_required_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.connection_required_message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.retry_connection))
        }
    }
}

@Composable
fun ContextUnavailableScreen(
    message: Int,
    retryable: Boolean,
    onRetry: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ContextGlyph(ContextIcon.AccessDenied, Modifier.size(44.dp), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.context_access_restricted), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(message), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(24.dp))
            if (retryable) {
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.retry))
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.sign_out))
            }
        }
    }
}

@Composable
fun NoAuthorizedContextScreen(onLogout: () -> Unit) {
    ContextUnavailableScreen(
        message = R.string.no_authorized_mobile_context,
        retryable = false,
        onRetry = {},
        onLogout = onLogout
    )
}

@Preview(name = "Contexto · verificando acceso", locale = "es", showBackground = true)
@Composable
private fun ContextLoadingPreview() = PreviewFrame { MobileContextLoadingScreen() }

@Preview(name = "Contexto · instituciones · claro · ES", locale = "es", showBackground = true)
@Preview(name = "Contexto · instituciones · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun InstitutionSelectionPreview() = PreviewFrame {
    InstitutionSelectionScreen(AcademicPreviewFixtures.user, AcademicPreviewFixtures.user.memberships, {}, {})
}

@Preview(name = "Contexto · roles", locale = "en", showBackground = true)
@Composable
private fun RoleSelectionPreview() = PreviewFrame {
    RoleSelectionScreen(AcademicPreviewFixtures.user, AcademicPreviewFixtures.institution, {}, {}, {})
}

@Preview(name = "Contexto · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun ContextConnectionRequiredPreview() = PreviewFrame { ConnectionRequiredScreen({}) }

@Preview(name = "Contexto · sin acceso autorizado", locale = "en", showBackground = true)
@Composable
private fun NoAuthorizedContextPreview() = PreviewFrame { NoAuthorizedContextScreen({}) }

@Preview(name = "Contexto · acceso restringido", locale = "es", showBackground = true)
@Composable
private fun ContextErrorPreview() = PreviewFrame { ContextUnavailableScreen(R.string.error_context_forbidden, retryable = true, onRetry = {}, onLogout = {}) }
