package com.codexironman.aiplus.core

import org.json.JSONArray
import org.json.JSONObject

/** Small helpers around org.json (built into Android, no reflection, R8 safe). */

fun JSONObject.str(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null

fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
    return out
}

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>(length())
    for (i in 0 until length()) if (!isNull(i)) out.add(optString(i))
    return out
}

fun JSONArray?.ints(): List<Int> {
    if (this == null) return emptyList()
    val out = ArrayList<Int>(length())
    for (i in 0 until length()) {
        val v = optInt(i, -1)
        if (v > 0) out.add(v)
    }
    return out
}

/** Builds a JSONObject, skipping null values. */
fun jobj(vararg pairs: Pair<String, Any?>): JSONObject {
    val o = JSONObject()
    for ((k, v) in pairs) if (v != null) o.put(k, v)
    return o
}

fun jarr(items: Iterable<Any?>): JSONArray {
    val a = JSONArray()
    for (i in items) a.put(i)
    return a
}

fun jarrOf(vararg items: Any?): JSONArray = jarr(items.asList())
