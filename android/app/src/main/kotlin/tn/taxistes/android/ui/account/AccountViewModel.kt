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
import tn.taxistes.api.models.EmailConfirmRequest
import tn.taxistes.api.models.EmailRequest
import tn.taxistes.api.models.IdentityDocumentRequest
import tn.taxistes.api.models.UpdateMeRequest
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
    /** A verification code was sent to this address; the next step is to type it. */
    val emailPending: String? = null,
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

    /** Step 1 of a verified e-mail (recovery, and a better reliability): a code goes to the address. */
    fun startEmail(email: String) = run {
        call { c.meApi.startEmail(EmailRequest(email.trim())) }
        _ui.update { it.copy(emailPending = email.trim()) }
    }

    fun confirmEmail(code: String) = run {
        val email = _ui.value.emailPending ?: return@run
        call { c.meApi.confirmEmail(EmailConfirmRequest(email, code.trim())) }
        _ui.update { it.copy(emailPending = null) }
        c.session.loadMe()
    }

    fun cancelEmail() = _ui.update { it.copy(emailPending = null) }

    fun removeEmail() = run {
        call { c.meApi.removeEmail() }
        c.session.loadMe()
    }

    /** A pseudonym of the user's choice; the server tidies it up, or refuses it when unfit or taken. Blank: back to the generated one. */
    fun choosePseudonym(name: String) = run {
        call { c.meApi.update(UpdateMeRequest(pseudonym = name.trim())) }
        c.session.loadMe()
    }

    fun drawPseudonym() = run {
        call { c.meApi.update(UpdateMeRequest(regeneratePseudonym = true)) }
        c.session.loadMe()
    }

    /** Only a keyed hash of the number reaches the database; it is never shown again. */
    fun declareIdentityDocument(type: IdentityDocumentRequest.Type, number: String) = run {
        call { c.meApi.declareIdentityDocument(IdentityDocumentRequest(type, number.trim())) }
        c.session.loadMe()
        refresh()
    }

    fun removeIdentityDocument() = run {
        call { c.meApi.removeIdentityDocument() }
        c.session.loadMe()
        refresh()
    }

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
