package com.wokant.luminostudy.features.guardian.notifications.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.notifications.domain.*
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GuardianNotificationsState(val loading: Boolean = false, val items: List<GuardianNotification> = emptyList(),
    val count: Int = 0, val next: String? = null, val preferences: GuardianPreferences? = null,
    val error: Boolean = false, val offline: Boolean = false)

@HiltViewModel
class GuardianNotificationsViewModel @Inject constructor(private val repository: GuardianNotificationsRepository) : ViewModel() {
    private val mutable = MutableStateFlow(GuardianNotificationsState())
    val state = mutable.asStateFlow()
    private var scope: Scope? = null
    private var generation = 0L
    private var job: Job? = null
    private data class Scope(val user: String, val school: String)

    fun clear() { generation++; job?.cancel(); job = null; scope = null; mutable.value = GuardianNotificationsState() }
    fun stateFor(user: String, school: String) = if (scope == Scope(user, school)) mutable.value else GuardianNotificationsState(loading = true)

    fun load(user: String, school: String, preferences: Boolean = false) {
        clear()
        if (user.isBlank() || school.isBlank()) return
        scope = Scope(user, school)
        runRequest {
            if (preferences) GuardianNotificationsState(preferences = repository.preferences(school))
            else {
                val page = repository.notifications(school)
                GuardianNotificationsState(items = page.items, count = repository.unreadCount(school),
                    next = if (page.hasNext) page.nextCursor else null)
            }
        }
    }

    fun nextPage() {
        val school = scope?.school ?: return
        val previous = mutable.value
        val cursor = previous.next ?: return
        runRequest {
            val page = repository.notifications(school, cursor)
            previous.copy(loading = false, items = (previous.items + page.items).distinctBy { it.id },
                next = if (page.hasNext) page.nextCursor else null)
        }
    }

    fun markRead(id: String) {
        val current = scope ?: return
        if (mutable.value.items.none { it.id == id }) return
        runRequest {
            repository.markRead(current.school, id)
            val page = repository.notifications(current.school)
            GuardianNotificationsState(items = page.items, count = repository.unreadCount(current.school),
                next = if (page.hasNext) page.nextCursor else null)
        }
    }

    fun save(value: GuardianPreferences) {
        val school = scope?.school ?: return
        if (mutable.value.preferences == null) return
        runRequest { GuardianNotificationsState(preferences = repository.updatePreferences(school, value)) }
    }

    private fun runRequest(block: suspend () -> GuardianNotificationsState) {
        job?.cancel()
        val version = ++generation
        mutable.value = mutable.value.copy(loading = true, error = false, offline = false)
        job = viewModelScope.launch {
            try {
                val result = block()
                if (generation == version) mutable.value = result
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: ApiFailure.Transport) {
                if (generation == version) mutable.value = GuardianNotificationsState(offline = true)
            } catch (_: Exception) {
                if (generation == version) mutable.value = GuardianNotificationsState(error = true)
            }
        }
    }
}
