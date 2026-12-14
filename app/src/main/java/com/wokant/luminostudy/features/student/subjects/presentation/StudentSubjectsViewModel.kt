package com.wokant.luminostudy.features.student.subjects.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class StudentSubjectsViewModel @Inject constructor(
    source: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
) : ViewModel() {
    private var activeContext: MobileContext? = null
    private var activeUserId: String? = null
    private var verifiedNetworkRevision = connectivity.network.value.lossRevision
    private var handledNetworkLossRevision = connectivity.network.value.lossRevision
    private val feature = StudentSubjectsPresenter(
        source, connectivity, viewModelScope, ::needsOnlineVerification, ::isCurrentContext,
    )
    val state: StateFlow<StudentSubjectsUiState> = feature.state
    val detailState: StateFlow<StudentSubjectDetailUiState> = feature.detailState

    init {
        viewModelScope.launch {
            connectivity.network.collect { network ->
                feature.recheckAuthorization()
                if (network.offline && network.lossRevision != handledNetworkLossRevision) {
                    handledNetworkLossRevision = network.lossRevision
                    activeContext?.let { feature.onNetworkLoss(it, activeUserId) }
                }
            }
        }
    }

    fun confirmOnlineContext(lossRevision: Long): Boolean {
        if (connectivity.isKnownOffline() || lossRevision != connectivity.network.value.lossRevision) return false
        verifiedNetworkRevision = lossRevision
        return true
    }

    fun load(context: MobileContext, userId: String?) {
        activeContext = context
        activeUserId = userId
        feature.load(context, userId)
    }

    fun loadDetail(context: MobileContext, assignmentId: String, userId: String?) {
        activeContext = context
        activeUserId = userId
        feature.loadDetail(context, assignmentId, userId)
    }

    fun refresh(context: MobileContext, userId: String?) {
        if (isCurrentContext(context, userId)) feature.load(context, userId, storedOnly = false)
    }

    fun clearDetail() = feature.clearDetail()

    fun clear() {
        feature.clear()
        activeContext = null
        activeUserId = null
    }

    fun recheckOfflineSnapshotAccess() = feature.recheckAuthorization()

    private fun isCurrentContext(context: MobileContext, userId: String?): Boolean =
        activeContext == context && activeUserId == userId

    private fun needsOnlineVerification(): Boolean = connectivity.network.value.let {
        it.offline || it.lossRevision != verifiedNetworkRevision
    }
}
