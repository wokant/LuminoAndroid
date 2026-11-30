package com.wokant.luminostudy.auth.presentation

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            Text("Verificando tu acceso", style = MaterialTheme.typography.bodyLarge)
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
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LuminoLogo(Modifier.size(width = 78.dp, height = 62.dp))
            Text("Selecciona tu institución", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Solo aparecen instituciones vinculadas a tu cuenta.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("${user.firstName} ${user.lastName}", style = MaterialTheme.typography.bodyMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                items(institutions, key = SchoolMembership::schoolId) { institution ->
                    Card(
                        modifier = Modifier.fillMaxWidth().height(72.dp).clickable(onClick = { onSelect(institution.schoolId) })
                            .semantics(mergeDescendants = true) { },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(institution.schoolName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    institution.roles.joinToString(" · ") { it.displayName() },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Cerrar sesión")
            }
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
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LuminoLogo(Modifier.size(width = 78.dp, height = 62.dp))
            Text("Selecciona tu espacio", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(institution.schoolName, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${user.firstName} ${user.lastName}", style = MaterialTheme.typography.bodyMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                items(institution.roles.sortedBy(MobileRole::name)) { role ->
                    Card(
                        modifier = Modifier.fillMaxWidth().height(64.dp).clickable(onClick = { onSelect(role) })
                            .semantics(mergeDescendants = true) { },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Portal ${role.displayName()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            OutlinedButton(onClick = onChangeInstitution, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Cambiar institución")
            }
            TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Cerrar sesión") }
        }
    }
}

@Composable
fun ContextUnavailableScreen(
    message: String,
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
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Acceso restringido", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            if (retryable) {
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Reintentar") }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Cerrar sesión") }
        }
    }
}

@Composable
fun NoAuthorizedContextScreen(onLogout: () -> Unit) {
    ContextUnavailableScreen(
        message = "No hay una institución activa ni un perfil móvil autorizado para esta cuenta.",
        retryable = false,
        onRetry = {},
        onLogout = onLogout
    )
}

private data class PortalDestination(val label: String)

@Composable
fun RolePortalScreen(
    user: SessionUser,
    context: MobileContext,
    institution: SchoolMembership,
    loginViewModel: LoginViewModel,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit
) {
    val primaryDestinations = remember(context.role) {
        when (context.role) {
            MobileRole.STUDENT -> listOf("Inicio", "Horario", "Asignaturas", "Tareas", "Más")
            MobileRole.GUARDIAN -> listOf("Inicio", "Horarios", "Calificaciones", "Asistencia", "Más")
            MobileRole.TEACHER -> listOf("Inicio", "Asignaturas", "Calificaciones", "Asistencia", "Más")
        }
    }
    val moreDestinations = remember(context.role) {
        when (context.role) {
            MobileRole.STUDENT -> listOf("Calificaciones", "Boletines", "Asistencia", "Mensajes", "Notificaciones", "Eventos", "Mi perfil", "Configuración")
            MobileRole.GUARDIAN -> listOf("Estudiante", "Asignaturas", "Tareas", "Boletines", "Mensajes", "Eventos", "Noticias", "Notificaciones", "Tesorería", "Matrículas", "Documentos", "Mi perfil", "Configuración")
            MobileRole.TEACHER -> listOf("Horario", "Mensajes", "Notificaciones", "Reportes académicos", "Eventos", "Ajustes")
        }
    }
    var currentDestination by remember(context) { mutableStateOf("Inicio") }
    var showLogoutAllConfirmation by remember { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                primaryDestinations.forEach { destination ->
                    NavigationBarItem(
                        selected = currentDestination == destination,
                        onClick = {
                            if (destination == "Más") currentDestination = "Más" else currentDestination = destination
                        },
                        icon = {},
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        label = {
                            Text(
                                text = destination,
                                maxLines = 2,
                                softWrap = true,
                                textAlign = TextAlign.Center,
                                fontSize = 11.sp,
                                lineHeight = 13.sp
                            )
                        },
                        modifier = Modifier.semantics { selected = currentDestination == destination }
                    )
                }
            }
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(contentPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LuminoLogo(Modifier.size(width = 68.dp, height = 54.dp))
            Text(currentDestination, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(institution.schoolName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Portal ${context.role.displayName()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${user.firstName} ${user.lastName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (currentDestination == "Más") {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    items(moreDestinations, key = { it }) { destination ->
                        TextButton(
                            onClick = { currentDestination = destination },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text(destination, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(currentDestination, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "La información académica autorizada se mostrará aquí.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onChangeInstitution, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Institución", maxLines = 1, fontSize = 12.sp)
                }
                OutlinedButton(onClick = onChangeRole, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Cambiar portal", maxLines = 1, fontSize = 12.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = loginViewModel::logout, modifier = Modifier.weight(1f).height(48.dp)) { Text("Cerrar sesión") }
                TextButton(onClick = { showLogoutAllConfirmation = true }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Cerrar todas")
                }
            }
            loginViewModel.state.collectAsState().value.logoutMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (showLogoutAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutAllConfirmation = false },
            title = { Text("Cerrar todas las sesiones") },
            text = { Text("Esta acción revoca las sesiones activas de tu cuenta. ¿Deseas continuar?") },
            confirmButton = {
                TextButton(onClick = { showLogoutAllConfirmation = false; loginViewModel.logoutAll() }) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { showLogoutAllConfirmation = false }) { Text("Cancelar") } }
        )
    }
}

private fun MobileRole.displayName(): String = when (this) {
    MobileRole.STUDENT -> "Estudiante"
    MobileRole.GUARDIAN -> "Acudiente"
    MobileRole.TEACHER -> "Profesor"
}
