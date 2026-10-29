package tn.taxistes.android.data

import android.content.Context
import java.util.UUID

/** Small per-install values. Nothing here identifies the person. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /**
     * Random id generated once per install and sent as `X-Install-Id`, so abuse limits apply per device
     * rather than per network. The server only ever stores a keyed hash of it.
     */
    val installId: String by lazy {
        prefs.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_INSTALL_ID, it).apply()
        }
    }

    private companion object {
        const val KEY_INSTALL_ID = "installId"
    }
}
