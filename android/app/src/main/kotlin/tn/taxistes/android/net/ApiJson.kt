package tn.taxistes.android.net

import kotlinx.serialization.json.Json
import tn.taxistes.api.infrastructure.Serializer

/** JSON of every API call: tolerant of new fields, and blank optional fields are left out of requests. */
val apiJson: Json = Json(Serializer.kotlinxSerializationJson) {
    ignoreUnknownKeys = true
    explicitNulls = false
}
