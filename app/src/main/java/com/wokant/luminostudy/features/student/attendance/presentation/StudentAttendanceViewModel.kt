package com.wokant.luminostudy.features.student.attendance.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class StudentAttendanceViewModel @Inject constructor(
    source: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
) : ViewModel() {
    private var activeContext: MobileContext? = null
    private var activeUserId: String? = null
    private var verifiedNetworkRevision = connectivity.network.value.lossRevision
    private var handledNetworkLossRevision = connectivity.network.value.lossRevision
    private val feature = StudentAttendancePresenter(source, connectivity, viewModelScope, ::needsOnlineVerification)
    val state: StateFlow<StudentAttendanceUiState> = feature.state

    init {
        viewModelScope.launch {
            connectivity.network.collect { network ->
                feature.recheckAuthorization()
                if (network.offline && network.lossRevision != handledNetworkLossRevision) {
                    handledNetworkLossRevision = network.lossRevision
                    activeContext?.let { feature.onNetworkLoss(it, network.lossRevision) }
                }
            }
        }
    }

    fun confirmOnlineContext(lossRevision: Long): Boolean {
        if (connectivity.isKnownOffline() || lossRevision != connectivity.network.value.lossRevision) return false
        verifiedNetworkRevision = lossRevision
        return true
    }

    fun load(context: MobileContext, periodId: String? = null, userId: String? = null) =
        load(context, StudentAttendanceFilters(academicPeriodId = periodId), userId)

    fun load(context: MobileContext, filters: StudentAttendanceFilters, userId: String? = null) {
        activeContext = context
        activeUserId = userId
        feature.load(context, filters, userId)
    }

    fun refresh(context: MobileContext, userId: String?) {
        if (activeContext == context && activeUserId == userId) feature.refresh(context, userId)
    }

    fun clear() {
        feature.clear()
        activeContext = null
        activeUserId = null
    }

    fun recheckOfflineSnapshotAccess() = feature.recheckAuthorization()

    private fun needsOnlineVerification(): Boolean = connectivity.network.value.let {
        it.offline || it.lossRevision != verifiedNetworkRevision
    }
}
