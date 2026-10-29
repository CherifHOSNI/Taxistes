package tn.taxistes.android.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.taxistes.android.AppContainer
import tn.taxistes.android.identity.Session
import tn.taxistes.android.net.call
import tn.taxistes.android.ui.AppLanguage
import tn.taxistes.api.models.DeviceDto
import tn.taxistes.api.models.OwnReportDto
import java.util.UUID

data class AccountUi(
    val busy: Boolean = false,
    val error: Throwable? = null,
    val reports: List<OwnReportDto> = emptyList(),
    val devices: List<DeviceDto> = emptyList(),
    /** Incident type labels in the app language, by code. */
    val typeLabels: Map<String, String> = emptyMap(),
    /** A recovery code to show once (after sign-up, recovery or on request). */
    val newCode: String? = null,
)

class AccountViewModel(private val c: AppContainer) : ViewModel() {

    val session: StateFlow<Session.State> = c.session.state
    private val _ui = MutableStateFlow(AccountUi())
    val ui: StateFlow<AccountUi> = _ui.asStateFlow()

    init {
        if (c.session.signedIn) refresh()
    }

    fun refresh() = run {
        c.session.loadMe() ?: return@run
        val reports = call { c.myReportsApi.myReports(0, 50) }.items.orEmpty()
        val devices = call { c.meApi.devices() }.devices.orEmpty()
        val labels = runCatching { c.incidentTypes.get() }.getOrDefault(emptyList())
            .associate { (it.code ?: "") to (it.label ?: it.code ?: "") }
        _ui.update { it.copy(reports = reports, devices = devices, typeLabels = labels) }
    }

    fun register() = run {
        val code = c.session.register(AppLanguage.current())
        _ui.update { it.copy(newCode = code) }
        refresh()
    }

    fun recover(code: String) = run {
        val newCode = c.session.recover(code)
        _ui.update { it.copy(newCode = newCode) }
        refresh()
    }

    fun withdraw(id: UUID) = run {
        call { c.myReportsApi.withdraw(id) }
        refresh()
    }

    fun newRecoveryCode() = run {
        val code = call { c.meApi.newRecoveryCode() }.recoveryCode
        _ui.update { it.copy(newCode = code) }
    }

    fun revoke(id: UUID) = run {
        call { c.meApi.revokeDevice(id) }
        refresh()
    }

    fun signOut() = run { c.session.signOut(); _ui.value = AccountUi() }

    fun erase(withdrawReports: Boolean) = run { c.session.erase(withdrawReports); _ui.value = AccountUi() }

    fun codeShown() = _ui.update { it.copy(newCode = null) }

    private fun run(block: suspend () -> Unit) {
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _ui.update { it.copy(error = e) }
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }
}
