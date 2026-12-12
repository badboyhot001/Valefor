package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/** Texto no vacío o null (org.json devuelve "null" como texto si el valor es JSON null). */
internal fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
