package tn.taxistes.android.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tn.taxistes.android.net.call
import tn.taxistes.api.apis.TaxonomyApi
import tn.taxistes.api.models.IncidentTypeDto

/** Praise for a good taxi rather than a problem. */
val IncidentTypeDto.isPositive: Boolean get() = polarity == IncidentTypeDto.Polarity.POSITIVE

/**
 * The report types, problems and praise, labelled by the server in the app language (new types need no app release).
 */
class IncidentTypes(private val api: TaxonomyApi, private val language: () -> String) {
    private val mutex = Mutex()
    private var cached: Pair<String, List<IncidentTypeDto>>? = null

    suspend fun get(): List<IncidentTypeDto> = mutex.withLock {
        val lang = language()
        cached?.takeIf { it.first == lang }?.second ?: call { api.incidentTypes(polarity = "ALL", vehicleKind = "ALL") }.also { cached = lang to it }
    }
}
