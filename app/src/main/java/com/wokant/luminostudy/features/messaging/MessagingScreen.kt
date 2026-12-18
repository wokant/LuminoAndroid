package com.wokant.luminostudy.features.messaging

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID

@HiltViewModel
class MessagingViewModel @Inject constructor(val repository: RemoteMessagingRepository) : ViewModel()

private tailrec fun messagingActivity(context: Context): ComponentActivity = when (context) {
    is ComponentActivity -> context
    is ContextWrapper -> messagingActivity(context.baseContext)
    else -> error("Messaging requires an activity")
}

@Composable
fun MessagingRoute(role: MessagingRole, user: String, school: String, student: String? = null, onBack: (() -> Unit)? = null) {
    val activity = messagingActivity(LocalContext.current)
    val vm = remember(activity) { ViewModelProvider(activity)[MessagingViewModel::class.java] }
    key(role, user, school, student) {
        if (user.isNotBlank() && school.isNotBlank()) {
            val scope = rememberCoroutineScope()
            val model = remember { MessagingState(vm.repository, role, school, student, scope) }
            MessagingContent(model, role, onBack)
        } else Text(stringResource(R.string.connection_required_message))
    }
}

class MessagingState(private val repo: MessagingRepository, private val role: MessagingRole,
    private val school: String, private val student: String?, private val scope: CoroutineScope) {
    var conversations by mutableStateOf<List<ConversationSummary>>(emptyList())
    var detail by mutableStateOf<ConversationDetail?>(null)
    var recipients by mutableStateOf<List<MessagePerson>>(emptyList())
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var uncertain by mutableStateOf(false)
    var hasNext by mutableStateOf(false)
    var archived by mutableStateOf(false)
    private var page = 1
    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; failed = false
        scope.launch {
            try { block() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    fun list(next: Boolean = false) = run {
        val target = if (next) page + 1 else 1
        val result = repo.list(role, school, student, target, archived)
        currentCoroutineContext().ensureActive()
        conversations = if (next) conversations + result.items else result.items
        page = target; hasNext = result.hasNext
    }
    fun open(id: String) = run {
        val result = repo.detail(role, school, id)
        currentCoroutineContext().ensureActive()
        detail = result; uncertain = false
    }
    fun loadRecipients() = run {
        val result = repo.recipients(role, school, student)
        currentCoroutineContext().ensureActive()
        recipients = result
    }
    fun create(recipient: String, subject: String) = run {
        try {
            val result = repo.create(role, school, student, recipient, subject.ifBlank { null })
            currentCoroutineContext().ensureActive()
            detail = result
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) {
            uncertain = true
            val result = repo.list(role, school, student, 1, false)
            currentCoroutineContext().ensureActive()
            conversations = result.items
        }
    }
    fun send(body: String) {
        val id = detail?.id ?: return
        if (uncertain) return
        run {
            try {
                repo.send(role, school, id, body, UUID.randomUUID().toString())
                val result = repo.detail(role, school, id)
                currentCoroutineContext().ensureActive()
                detail = result
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                uncertain = true
                val result = repo.detail(role, school, id)
                currentCoroutineContext().ensureActive()
                detail = result
            }
        }
    }
    fun archive(id: String) = run {
        if (role != MessagingRole.TEACHER) return@run
        repo.archive(school, id, !archived)
        val result = repo.list(role, school, student, 1, archived)
        currentCoroutineContext().ensureActive()
        detail = null; conversations = result.items
    }
}

@Composable
internal fun MessagingContent(model: MessagingState, role: MessagingRole, onBack: (() -> Unit)?) {
    var draft by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var composing by remember { mutableStateOf(false) }
    LaunchedEffect(model) { model.list() }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.nav_messages), style = MaterialTheme.typography.headlineSmall) }
        if (onBack != null) item { TextButton(onClick = onBack) { Text(stringResource(R.string.messaging_back)) } }
        if (model.busy) item { CircularProgressIndicator() }
        if (model.failed) item { Text(stringResource(R.string.messaging_failed)) }
        if (model.uncertain) item {
            Text(stringResource(R.string.messaging_uncertain))
            Button(onClick = { model.uncertain = false; draft = "" }) { Text(stringResource(R.string.confirm)) }
        }
        val detail = model.detail
        if (detail != null) {
            item { TextButton(onClick = { model.detail = null; draft = ""; model.uncertain = false; model.list() }) {
                Text(stringResource(R.string.nav_messages))
            } }
            items(detail.messages, key = { it.id }) { message ->
                Column {
                    Text(stringResource(if (message.mine) R.string.messaging_you else R.string.messaging_received),
                        style = MaterialTheme.typography.labelSmall)
                    Text(message.body)
                }
            }
            item {
                OutlinedTextField(value = draft, onValueChange = { if (it.length <= 5000) draft = it },
                    label = { Text(stringResource(R.string.messaging_text)) })
                Button(onClick = { val text = draft; draft = ""; model.send(text) },
                    enabled = !model.busy && !model.uncertain && draft.isNotBlank()) { Text(stringResource(R.string.messaging_send)) }
            }
            if (role == MessagingRole.TEACHER) item {
                Button(onClick = { model.archive(detail.id) }, enabled = !model.busy) { Text(stringResource(R.string.messaging_archive)) }
            }
        } else if (composing) {
            item { OutlinedTextField(subject, { if (it.length <= 180) subject = it },
                label = { Text(stringResource(R.string.messaging_subject)) }) }
            items(model.recipients, key = { it.id }) { person ->
                Button(onClick = { composing = false; model.create(person.id, subject); subject = "" },
                    enabled = !model.busy && !model.uncertain) { Text(person.name) }
            }
            item { TextButton(onClick = { composing = false; model.list() }) { Text(stringResource(R.string.cancel)) } }
        } else {
            if (role == MessagingRole.TEACHER) item {
                Row { Checkbox(model.archived, onCheckedChange = {
                    if (!model.busy) { model.archived = it; model.list() }
                }); Text(stringResource(R.string.messaging_archive)) }
            }
            if (role != MessagingRole.STUDENT) item {
                Button(onClick = { composing = true; model.loadRecipients() }, enabled = !model.busy && !model.uncertain) {
                    Text(stringResource(R.string.messaging_new))
                }
            }
            if (model.conversations.isEmpty() && !model.busy) item { Text(stringResource(R.string.messaging_empty)) }
            items(model.conversations, key = { it.id }) { conversation ->
                TextButton(onClick = { model.open(conversation.id) }, enabled = !model.busy) {
                    Text((conversation.subject ?: conversation.participants.joinToString { it.name }) +
                        if (conversation.unread) " •" else "")
                }
            }
            if (model.hasNext) item { Button(onClick = { model.list(true) }, enabled = !model.busy) { Text(stringResource(R.string.messaging_more)) } }
            item { TextButton(onClick = { model.list() }, enabled = !model.busy) { Text(stringResource(R.string.retry)) } }
        }
    }
}
