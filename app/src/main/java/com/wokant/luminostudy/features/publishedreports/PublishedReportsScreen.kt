package com.wokant.luminostudy.features.publishedreports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import com.wokant.luminostudy.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

@HiltViewModel
class PublishedReportsViewModel @Inject constructor(
    val repository: PublishedReportsRepository,
    val binary: PrivateBinaryTransport,
) : ViewModel()

private data class Destination(val kind: String = "list", val id: String = "", val page: Int = 1)

private tailrec fun activityFor(context: Context): ComponentActivity = when (context) {
    is ComponentActivity -> context
    is ContextWrapper -> activityFor(context.baseContext)
    else -> error("Published reports require an activity")
}

@Composable
private fun publishedReportsViewModel(): PublishedReportsViewModel {
    val activity = activityFor(LocalContext.current)
    return remember(activity) { ViewModelProvider(activity)[PublishedReportsViewModel::class.java] }
}

@Composable
fun PublishedReportsRoute(user: String, school: String, student: String?, onBack: () -> Unit,
    model: PublishedReportsViewModel = publishedReportsViewModel()) {
    var destination by remember(user, school, student) { mutableStateOf(Destination()) }
    var data by remember(user, school, student, destination) { mutableStateOf<Any?>(null) }
    var failed by remember(user, school, student, destination) { mutableStateOf(false) }
    var retry by remember(user, school, student, destination) { mutableIntStateOf(0) }
    val back = {
        when (destination.kind) {
            "pdf" -> destination = Destination("detail", destination.id)
            "image" -> destination = Destination("history", destination.id.substringBeforeLast('|'))
            "history" -> destination = Destination("documents", destination.id.substringBefore('|'))
            "list" -> onBack()
            else -> destination = Destination()
        }
    }
    BackHandler(onBack = back)
    if (destination.kind == "pdf" || destination.kind == "image") {
        val parts = destination.id.split('|')
        val segments = if (destination.kind == "pdf") {
            if (student == null) listOf("academic-reports", "me", "publications", parts[0], "pdf")
            else listOf("academic-reports", "wards", student, "publications", parts[0], "pdf")
        } else {
            if (parts.size != 3) { back(); return }
            listOf("secure-documents", "documents", parts[1], "versions", parts[2], "download")
        }
        PrivateReportViewer(model.binary, school, segments, destination.kind == "pdf", onBack = back)
        return
    }
    LaunchedEffect(user, school, student, destination, retry) {
        try {
            require(user.isNotBlank() && school.isNotBlank())
            val result: Any = when (destination.kind) {
                "detail" -> model.repository.detail(school, student, destination.id)
                "documents" -> model.repository.documents(school, destination.id, destination.page)
                "history" -> model.repository.history(school, destination.id.substringAfter('|'), destination.page)
                else -> {
                    val reports = model.repository.reports(school, student, destination.page)
                    val enrollments = student?.let { model.repository.enrollments(school, it) } ?: emptyList()
                    reports to enrollments
                }
            }
            data = result
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = back) { Text(stringResource(R.string.published_reports_back)) }
        Text(stringResource(R.string.published_reports_title), style = MaterialTheme.typography.headlineSmall)
        when {
            failed -> Column {
                Text(stringResource(R.string.published_reports_error))
                Button(onClick = { retry++ }) { Text(stringResource(R.string.published_reports_retry)) }
            }
            data == null -> CircularProgressIndicator()
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val value = data) {
                    is Pair<*, *> -> {
                        val reports = value.first as ReportPage
                        @Suppress("UNCHECKED_CAST") val enrollments = value.second as List<EnrollmentReference>
                        if (reports.items.isEmpty()) item { Text(stringResource(R.string.published_reports_empty)) }
                        items(reports.items) { report ->
                            Button(onClick = { destination = Destination("detail", report.id) }, modifier = Modifier.fillMaxWidth()) {
                                Text("${report.period.name} · ${report.academicYear.name} · ${stringResource(R.string.published_reports_version)} ${report.version}")
                            }
                        }
                        if (reports.page > 1) item { Button(onClick = { destination = Destination(page = reports.page - 1) }) { Text(stringResource(R.string.published_reports_previous)) } }
                        if (reports.page < reports.pages) item { Button(onClick = { destination = Destination(page = reports.page + 1) }) { Text(stringResource(R.string.published_reports_next)) } }
                        items(enrollments.filter { it.status == "ACTIVE" }) { enrollment ->
                            Button(onClick = { destination = Destination("documents", enrollment.id) }) {
                                Text("${stringResource(R.string.published_reports_documents)} · ${enrollment.academicYear.name}")
                            }
                        }
                    }
                    is ReportDetail -> {
                        item { Text("${value.content.period.name} · ${stringResource(R.string.published_reports_version)} ${value.version}") }
                        item { Button(onClick = { destination = Destination("pdf", value.id) }) { Text(stringResource(R.string.published_reports_open_pdf)) } }
                        items(value.content.subjects) { Row { Text("${it.subject.name} · ${it.average}") } }
                    }
                    is DocumentPage -> {
                        if (value.items.isEmpty()) item { Text(stringResource(R.string.published_reports_empty)) }
                        items(value.items) { document ->
                            Button(onClick = { destination = Destination("history", "${destination.id}|${document.id}") }) {
                                Text(document.requirementAssignment?.frozenName ?: document.requirement?.name ?: stringResource(R.string.published_reports_documents))
                            }
                        }
                        if (value.nextPage != null) item { Button(onClick = { destination = destination.copy(page = value.nextPage) }) { Text(stringResource(R.string.published_reports_next)) } }
                    }
                    is DocumentHistory -> {
                        items(value.versions) { version ->
                            Column {
                                Text("${stringResource(R.string.published_reports_version)} ${version.version} · ${version.declaredMime} · ${version.reviewState} · ${version.securityState} · ${version.availability}")
                                if (version.reviewState == "APPROVED" && version.securityState == "CLEAN" &&
                                    version.availability == "AVAILABLE" && version.declaredMime.lowercase() in setOf("image/jpeg", "image/png")) {
                                    Button(onClick = { destination = Destination("image", "${destination.id}|${version.id}") }) {
                                        Text(stringResource(R.string.published_reports_open_image))
                                    }
                                }
                            }
                        }
                        if (value.nextPage != null) item { Button(onClick = { destination = destination.copy(page = value.nextPage) }) { Text(stringResource(R.string.published_reports_next)) } }
                    }
                }
            }
        }
    }
}

@Composable
fun StudentPublishedReportsEntry(user: String, school: String, content: @Composable () -> Unit) {
    var open by remember(user, school) { mutableStateOf(false) }
    if (open) PublishedReportsRoute(user, school, null, onBack = { open = false })
    else Column {
        Button(onClick = { open = true }) { Text(stringResource(R.string.published_reports_title)) }
        content()
    }
}
