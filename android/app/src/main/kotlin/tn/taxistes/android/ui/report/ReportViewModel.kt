package tn.taxistes.android.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tn.taxistes.android.AppContainer
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.data.isPositive
import tn.taxistes.android.net.call
import tn.taxistes.api.models.IncidentTypeDto
import tn.taxistes.api.models.ReportCreatedResponse
import java.time.LocalDateTime

data class ReportUi(
    /** Praise for a good taxi rather than a problem. */
    val positive: Boolean = false,
    val step: Int = 1,
    val draft: ReportDraft = ReportDraft(),
    val types: List<IncidentTypeDto> = emptyList(),
    val typesError: Throwable? = null,
    val showErrors: Boolean = false,
    val sending: Boolean = false,
    val error: Throwable? = null,
    val created: ReportCreatedResponse? = null,
    /** No network: the report waits in the outbox and is sent automatically. */
    val queued: Boolean = false,
    /** Evidence picked on the last step (Phase 14), uploaded once the report exists. */
    val attachments: List<Attachment> = emptyList(),
) {
    val canAttachMore: Boolean get() = attachments.size < EvidenceLimits.MAX_FILES
    val attachmentProblem: Boolean get() = attachments.any { it.tooLong || it.tooLarge }
    val uploading: Boolean get() = attachments.any { it.state == Attachment.State.PREPARING || it.state == Attachment.State.UPLOADING }
    val uploadFailed: Boolean get() = attachments.any { it.state == Attachment.State.FAILED }

    /** The types of the chosen kind (problems or praise) that apply to the chosen vehicle. */
    val shownTypes: List<IncidentTypeDto>
        get() = types.filter { t ->
            t.isPositive == positive && (t.vehicleKinds == null || t.vehicleKinds!!.any { it.value == draft.vehicle.name })
        }
    /** Praise only counts for an identified taxi (the server also wants a place with a number alone). */
    val taxiMissing: Boolean get() = positive && draft.plate.isEmpty() && draft.taxiNumber.isBlank()
    val needsDescription: Boolean get() = draft.incidentType == "OTHER"
    val typeMissing: Boolean get() = draft.incidentType == null
    val whenInFuture: Boolean get() = draft.occurredAt.isAfter(LocalDateTime.now().plusMinutes(5))
    val descriptionMissing: Boolean get() = needsDescription && draft.description.isBlank()

    companion object {
        const val STEPS = 4
    }
}

class ReportViewModel(private val c: AppContainer, positive: Boolean) : ViewModel() {

    private val _ui = MutableStateFlow(ReportUi(positive = positive))
    val ui: StateFlow<ReportUi> = _ui.asStateFlow()

    val signedIn: Boolean get() = c.session.signedIn

    init {
        loadTypes()
    }

    fun loadTypes() {
        viewModelScope.launch {
            runCatching { c.incidentTypes.get() }
                .onSuccess { t -> _ui.update { it.copy(types = t, typesError = null) } }
                .onFailure { e -> _ui.update { it.copy(typesError = e) } }
        }
    }

    fun edit(f: (ReportDraft) -> ReportDraft) = _ui.update { it.copy(draft = f(it.draft)) }

    fun next() = _ui.update { ui ->
        val blocked = when (ui.step) {
            1 -> ui.taxiMissing
            2 -> ui.typeMissing
            3 -> ui.whenInFuture
            else -> false
        }
        if (blocked) ui.copy(showErrors = true) else ui.copy(step = (ui.step + 1).coerceAtMost(ReportUi.STEPS), showErrors = false)
    }

    fun back() = _ui.update { it.copy(step = (it.step - 1).coerceAtLeast(1), showErrors = false) }

    fun send() {
        val ui = _ui.value
        if (ui.sending) return
        if (ui.taxiMissing || ui.typeMissing || ui.descriptionMissing || ui.whenInFuture || ui.attachmentProblem) {
            _ui.update { it.copy(showErrors = true) }
            return
        }
        _ui.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            val request = ui.draft.toRequest()
            try {
                // the integrity token is fetched by the Attestation interceptor at send time, never at draft time
                val created = call { c.reportsApi.create(request) }
                _ui.update { it.copy(sending = false, created = created) }
                uploadAttachments()
            } catch (e: ApiError) {
                if (e.offline) {
                    c.outbox.add(request)
                    _ui.update { it.copy(sending = false, queued = true) }
                } else {
                    _ui.update { it.copy(sending = false, error = e) }
                }
            } catch (e: Exception) {
                _ui.update { it.copy(sending = false, error = e) }
            }
        }
    }

    /** Switching between a problem and praise drops the type picked for the other kind. */
    fun setPositive(positive: Boolean) = _ui.update {
        if (it.positive == positive) it else it.copy(positive = positive, draft = it.draft.copy(incidentType = null), showErrors = false)
    }

    /** A type of another vehicle (a meter in a louage) is dropped when the vehicle changes. */
    fun setVehicle(vehicle: Vehicle) = _ui.update { ui ->
        val moved = ui.copy(draft = ui.draft.copy(vehicle = vehicle))
        if (moved.shownTypes.any { it.code == ui.draft.incidentType }) moved else moved.copy(draft = moved.draft.copy(incidentType = null))
    }

    private var prefilled = false

    /** `123TU4567` → series 123 and number 4567, as the plate fields take it; a taxi number alone otherwise. */
    fun prefillTaxi(plate: String?, taxiNumber: String?, vehicle: String? = null) {
        if (prefilled) return // once: a recreated screen keeps what the user changed since
        prefilled = true
        Vehicle.entries.firstOrNull { it.name == vehicle }?.let(::setVehicle)
        val match = plate?.let { Regex("^(\\d+)TU(\\d+)$").find(it) }
        when {
            match != null -> edit { it.copy(plateSeries = match.groupValues[1], plateNumber = match.groupValues[2], taxiNumber = "") }
            !taxiNumber.isNullOrBlank() -> edit { it.copy(plateSeries = "", plateNumber = "", taxiNumber = taxiNumber) }
        }
    }

    fun reset() = _ui.update { ReportUi(positive = it.positive, types = it.types) }

    // --- evidence (Phase 14) -------------------------------------------------------------

    fun addAttachments(uris: List<android.net.Uri>) {
        viewModelScope.launch {
            val picked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                uris.mapNotNull { describeAttachment(c.appContext, it) }
            }
            _ui.update { ui ->
                val known = ui.attachments.map { it.uri }.toSet()
                ui.copy(attachments = (ui.attachments + picked.filterNot { it.uri in known }).take(EvidenceLimits.MAX_FILES))
            }
        }
    }

    fun removeAttachment(id: String) = _ui.update { ui -> ui.copy(attachments = ui.attachments.filterNot { it.id == id }) }

    /** Sends every file not sent yet, one at a time; failures stay on screen with a retry button. */
    fun uploadAttachments() {
        val created = _ui.value.created ?: return
        val grant = created.evidenceUpload ?: run {
            // a report without upload right (not attested): say so instead of failing silently
            _ui.update { ui -> ui.copy(attachments = ui.attachments.map { it.copy(state = Attachment.State.FAILED) }) }
            return
        }
        if (_ui.value.uploading) return
        viewModelScope.launch {
            for (a in _ui.value.attachments.filter { it.state == Attachment.State.WAITING || it.state == Attachment.State.FAILED }) {
                setState(a.id, Attachment.State.PREPARING, null)
                var prepared: PreparedFile? = null
                try {
                    prepared = prepareAttachment(c.appContext, a)
                    setState(a.id, Attachment.State.UPLOADING, null)
                    uploadEvidence(c.http, c.baseUrl, created.id.toString(), grant, prepared)
                    setState(a.id, Attachment.State.SENT, null)
                } catch (e: ApiError) {
                    setState(a.id, Attachment.State.FAILED, e.message)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    setState(a.id, Attachment.State.FAILED, null)
                } finally {
                    prepared?.file?.delete()
                }
            }
        }
    }

    private fun setState(id: String, state: Attachment.State, error: String?) = _ui.update { ui ->
        ui.copy(attachments = ui.attachments.map { if (it.id == id) it.copy(state = state, error = error) else it })
    }
}
