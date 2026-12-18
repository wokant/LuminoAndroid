package com.wokant.luminostudy.features.guardianfinance

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import com.wokant.luminostudy.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@HiltViewModel
class GuardianFinanceViewModel @Inject constructor(val repository: RemoteGuardianFinanceRepository) : ViewModel()

private tailrec fun activityFor(context: Context): ComponentActivity = when (context) {
    is ComponentActivity -> context
    is ContextWrapper -> activityFor(context.baseContext)
    else -> error("Guardian finance requires an activity")
}

@Composable
fun GuardianFinanceRoute(user: String, school: String, student: String, onBack: () -> Unit) {
    val activity = activityFor(LocalContext.current)
    val model = remember(activity) { ViewModelProvider(activity)[GuardianFinanceViewModel::class.java] }
    key(user, school, student) { GuardianFinanceContent(model.repository, user, school, student, onBack) }
}

@Composable
internal fun GuardianFinanceContent(repo: GuardianFinanceRepository, user: String, school: String, student: String, onBack: () -> Unit) {
    var year by remember { mutableStateOf<String?>(null) }
    var section by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(1) }
    var selected by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf<FinanceSummary?>(null) }
    var obligations by remember { mutableStateOf<FinancePage<FinanceObligation>?>(null) }
    var payments by remember { mutableStateOf<FinancePage<FinancePayment>?>(null) }
    var detail by remember { mutableStateOf<List<String>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var totals by remember { mutableStateOf<List<FinanceCurrencyTotals>>(emptyList()) }
    var totalsFailed by remember { mutableStateOf(false) }
    LaunchedEffect(user, school, student, year, retry) {
        totals = emptyList()
        totalsFailed = false
        try {
            require(user.isNotBlank() && school.isNotBlank() && student.isNotBlank())
            val selectedYear = year ?: repo.summary(school, student, null).academicYear?.id
            if (selectedYear != null) {
                val result = financeCurrencyTotals(repo, school, student, selectedYear)
                currentCoroutineContext().ensureActive()
                totals = result
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { totalsFailed = true }
    }
    val back = { if (selected != null) selected = null else onBack() }
    BackHandler(onBack = back)
    LaunchedEffect(year, section, status, page, selected, retry) {
        failed = false
        obligations = null
        payments = null
        detail = null
        try {
            require(user.isNotBlank() && school.isNotBlank() && student.isNotBlank())
            val id = selected
            if (id != null) {
                val lines = if (section == 0) {
                    val d = repo.obligation(school, student, id)
                    listOf(d.description, "${d.originalAmount} ${d.currency}", "${d.balance} ${d.currency}", d.status)
                } else {
                    val d = repo.payment(school, student, id)
                    listOf("${d.payment.amount} ${d.payment.currency}", d.payment.status, d.payment.paymentDate) +
                        d.allocations.map { "${it.concept} · ${it.amount}" }
                }
                currentCoroutineContext().ensureActive()
                detail = lines
            } else {
                val result = repo.summary(school, student, year)
                currentCoroutineContext().ensureActive()
                summary = result
                val activeYear = year ?: result.academicYear?.id
                if (section == 0) {
                    val data = repo.obligations(school, student, activeYear, status, page)
                    currentCoroutineContext().ensureActive()
                    obligations = data
                } else {
                    val data = repo.payments(school, student, activeYear, status, page)
                    currentCoroutineContext().ensureActive()
                    payments = data
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Button(onClick = back) { Text(stringResource(R.string.finance_back)) } }
        item { Text(stringResource(R.string.guardian_finance_title), style = MaterialTheme.typography.headlineSmall) }
        if (failed) item { Button(onClick = { retry++ }) { Text(stringResource(R.string.finance_retry)) } }
        else if (selected != null) {
            val lines = detail
            if (lines == null) item { CircularProgressIndicator() }
            else items(lines) { Text(it) }
        } else {
            val result = summary
            if (result == null) item { CircularProgressIndicator() }
            else {
                item {
                    Text(stringResource(R.string.finance_year))
                    result.academicYears.forEach { y ->
                        Button(onClick = { year = y.id; page = 1 }, enabled = (year ?: result.academicYear?.id) != y.id) { Text(y.name) }
                    }
                    if (totalsFailed) Text(stringResource(R.string.finance_summary_unavailable))
                    totals.forEach { total ->
                        Text(total.currency, style = MaterialTheme.typography.titleMedium)
                        Text("${stringResource(R.string.finance_obligations)}: ${total.obligations.toPlainString()}")
                        Text("${stringResource(R.string.finance_paid)}: ${total.paid.toPlainString()}")
                        Text("${stringResource(R.string.finance_balance)}: ${total.balance.toPlainString()}")
                        Text("${stringResource(R.string.finance_overdue)}: ${total.overdue.toPlainString()}")
                    }
                    Row {
                        Button(onClick = { section = 0; status = null; page = 1 }) { Text(stringResource(R.string.finance_obligations)) }
                        Button(onClick = { section = 1; status = null; page = 1 }) { Text(stringResource(R.string.finance_payments)) }
                    }
                    val statuses = if (section == 0) listOf("PENDING", "PARTIALLY_PAID", "PAID", "OVERDUE", "CANCELLED") else listOf("CONFIRMED", "REVERSED")
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        Button(onClick = { expanded = true }) { Text(status ?: stringResource(R.string.finance_all)) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            (listOf<String?>(null) + statuses).forEach { value ->
                                DropdownMenuItem(text = { Text(value ?: stringResource(R.string.finance_all)) },
                                    onClick = { status = value; page = 1; expanded = false })
                            }
                        }
                    }
                }
                if (section == 0) {
                    val data = obligations
                    if (data == null) item { CircularProgressIndicator() }
                    else if (data.data.isEmpty()) item { Text(stringResource(R.string.finance_empty)) }
                    else items(data.data) { o -> Button(onClick = { selected = o.id }) { Text("${o.description} · ${o.balance} ${o.currency} · ${o.status}") } }
                } else {
                    val data = payments
                    if (data == null) item { CircularProgressIndicator() }
                    else if (data.data.isEmpty()) item { Text(stringResource(R.string.finance_empty)) }
                    else items(data.data) { p -> Button(onClick = { selected = p.id }) { Text("${p.amount} ${p.currency} · ${p.paymentDate} · ${p.status}") } }
                }
                item {
                    val count = if (section == 0) obligations?.total ?: 0 else payments?.total ?: 0
                    val limit = if (section == 0) obligations?.limit ?: 20 else payments?.limit ?: 20
                    Row {
                        Button(onClick = { page-- }, enabled = page > 1) { Text("‹") }
                        Text(" $page ")
                        Button(onClick = { page++ }, enabled = page * limit < count) { Text("›") }
                    }
                }
            }
        }
    }
}
