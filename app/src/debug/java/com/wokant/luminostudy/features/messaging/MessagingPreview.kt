package com.wokant.luminostudy.features.messaging

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.tooling.preview.Preview

private object MessagingPreviewRepository : MessagingRepository {
    override suspend fun list(role: MessagingRole, school: String, student: String?, page: Int, archived: Boolean) =
        ConversationPage(listOf(ConversationSummary("synthetic", "Synthetic conversation", emptyList(), true)))
    override suspend fun detail(role: MessagingRole, school: String, id: String) = ConversationDetail(id, null, emptyList())
    override suspend fun recipients(role: MessagingRole, school: String, student: String?) = emptyList<MessagePerson>()
    override suspend fun create(role: MessagingRole, school: String, student: String?, recipient: String, subject: String?) =
        ConversationDetail("synthetic", subject, emptyList())
    override suspend fun send(role: MessagingRole, school: String, id: String, body: String, key: String) {}
    override suspend fun archive(school: String, id: String, archived: Boolean) {}
}

@Preview(showBackground = true)
@Composable private fun MessagingPreview() {
    val scope = rememberCoroutineScope()
    val model = remember(scope) { MessagingState(MessagingPreviewRepository, MessagingRole.TEACHER, "synthetic", null, scope) }
    MessagingContent(model, MessagingRole.TEACHER, null)
}
