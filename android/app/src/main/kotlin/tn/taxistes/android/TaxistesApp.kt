package tn.taxistes.android

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class TaxistesApp : Application() {

    lateinit var container: AppContainer
        private set

    /** Work that outlives a screen (warming up attestation, refreshing the gazetteer). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        MapLibre.getInstance(this)
        scope.launch {
            runCatching { container.integrity.prepare() }
            container.gazetteer.load()
            container.gazetteer.refresh()
            if (container.outbox.all().isNotEmpty()) container.outbox.schedule()
        }
    }
}
