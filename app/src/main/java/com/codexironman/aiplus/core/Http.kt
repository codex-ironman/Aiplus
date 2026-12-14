package com.codexironman.aiplus.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/** Holds the running OkHttp call so the user can stop it. */
class CallRef {
    @Volatile
    var call: Call? = null
    fun cancel() {
        call?.cancel()
    }
}

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .retryOnConnectionFailure(true)
        .build()

    val JSON = "application/json; charset=utf-8".toMediaType()

    fun request(url: String, headers: Map<String, String>): Request.Builder {
        val b = Request.Builder().url(url)
        for ((k, v) in headers) {
            if (k.isBlank() || v.isEmpty()) continue
            try {
                b.header(k, v)
            } catch (e: IllegalArgumentException) {
                throw ApiException(0, "Header '$k' mein galat character hai (key dobara paste karo)")
            }
        }
        return b
    }

    fun errorMessage(code: Int, body: String): String {
        val t = body.trim()
        val msg = try {
            when {
                t.startsWith("{") -> {
                    val o = JSONObject(t)
                    when (val e = o.opt("error")) {
                        is JSONObject -> e.str("message") ?: e.toString()
                        is String -> e
                        else -> o.str("message") ?: o.str("detail") ?: t
                    }
                }
                t.startsWith("[") -> JSONArray(t).optJSONObject(0)?.optJSONObject("error")?.str("message") ?: t
                else -> t
            }
        } catch (e: Exception) {
            t
        }
        val hint = when (code) {
            401 -> " (API key galat/expired)"
            402 -> " (balance/credits khatam)"
            403 -> " (permission nahi hai)"
            404 -> " (model/endpoint nahi mila)"
            429 -> " (rate limit / quota)"
            else -> ""
        }
        return "HTTP $code$hint: ${msg.take(700)}"
    }

    fun execute(req: Request, ref: CallRef? = null): Response {
        val call = client.newCall(req)
        ref?.call = call
        return call.execute()
    }

    /** Blocking JSON call; run it on Dispatchers.IO. Root arrays come back as {"data": [...]}. */
    fun json(req: Request, ref: CallRef? = null): JSONObject {
        execute(req, ref).use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(resp.code, errorMessage(resp.code, text))
            val t = text.trim()
            if (t.isEmpty()) return JSONObject()
            return if (t.startsWith("[")) JSONObject().put("data", JSONArray(t)) else JSONObject(t)
        }
    }

    suspend fun getJson(url: String, headers: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
        json(request(url, headers).get().build())
    }

    suspend fun postJson(url: String, headers: Map<String, String>, body: JSONObject, ref: CallRef? = null): JSONObject =
        withContext(Dispatchers.IO) {
            json(request(url, headers).post(body.toString().toRequestBody(JSON)).build(), ref)
        }

    suspend fun sendJson(method: String, url: String, headers: Map<String, String>, body: JSONObject?): JSONObject =
        withContext(Dispatchers.IO) {
            val rb = body?.toString()?.toRequestBody(JSON)
            json(request(url, headers).method(method, rb).build())
        }

    suspend fun bytes(url: String, headers: Map<String, String>): ByteArray = withContext(Dispatchers.IO) {
        execute(request(url, headers).get().build()).use { resp ->
            val b = resp.body?.bytes() ?: ByteArray(0)
            if (!resp.isSuccessful) throw ApiException(resp.code, errorMessage(resp.code, String(b)))
            b
        }
    }

    suspend fun download(url: String, headers: Map<String, String>, dest: File) = withContext(Dispatchers.IO) {
        execute(request(url, headers).get().build()).use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, errorMessage(resp.code, resp.body?.string() ?: ""))
            val body = resp.body ?: throw IOException("Empty download")
            dest.parentFile?.mkdirs()
            dest.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
        }
    }
}

/**
 * Reads a streaming response. Each `data:` line is delivered as soon as it arrives
 * (works even when a server forgets the blank line between events). Plain JSON lines
 * (NDJSON) are delivered too. Return false from [onEvent] to stop early.
 */
suspend fun readSse(resp: Response, onEvent: suspend (event: String?, data: String) -> Boolean) {
    val source = resp.body?.source() ?: return
    var event: String? = null
    while (true) {
        val line = source.readUtf8Line() ?: break
        when {
            line.isEmpty() -> event = null
            line.startsWith(":") -> {}
            line.startsWith("event:") -> event = line.substring(6).trim()
            line.startsWith("data:") -> {
                val d = line.substring(5).trim()
                if (d.isNotEmpty() && !onEvent(event, d)) return
            }
            line.trimStart().startsWith("{") -> if (!onEvent(event, line.trim())) return
        }
    }
}

/** True when the body is an SSE stream, even if the server sent a wrong Content-Type. */
fun looksLikeSse(resp: Response): Boolean {
    if ((resp.header("Content-Type") ?: "").contains("event-stream")) return true
    return try {
        val first = resp.body?.source()?.peek()?.readUtf8Line()?.trim() ?: ""
        first.startsWith("data:") || first.startsWith("event:") || first.startsWith(":")
    } catch (e: Exception) {
        false
    }
}
