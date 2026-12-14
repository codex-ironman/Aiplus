package com.codexironman.aiplus.ai

import com.codexironman.aiplus.core.ApiException
import com.codexironman.aiplus.core.B64
import com.codexironman.aiplus.core.CallRef
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.jarrOf
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.looksLikeSse
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.readSse
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

data class Turn(val role: String, val text: String, val images: List<String> = emptyList())

/**
 * Joins back-to-back turns of the same role (e.g. two user messages after a failed reply)
 * and makes sure the conversation starts with the user — Gemini, DeepSeek and others require it.
 */
fun mergeTurns(list: List<Turn>): List<Turn> {
    val out = ArrayList<Turn>()
    for (t in list) {
        if (t.text.isBlank() && t.images.isEmpty()) continue
        val last = out.lastOrNull()
        if (last != null && last.role == t.role) {
            val text = listOf(last.text, t.text).filter { it.isNotBlank() }.joinToString("\n\n")
            out[out.size - 1] = Turn(t.role, text, last.images + t.images)
        } else {
            out.add(t)
        }
    }
    while (out.isNotEmpty() && out.first().role != "user") out.removeAt(0)
    return out
}

data class ChatOptions(val temperature: Float? = null, val maxTokens: Int? = null)

sealed class ChatEvent {
    data class Text(val t: String) : ChatEvent()
    data class Reasoning(val t: String) : ChatEvent()
    class Image(val mime: String, val data: ByteArray) : ChatEvent()
}

/** One streaming chat API for every provider type. Events are delivered on the IO thread. */
object ChatClient {
    private val responsesOnly = HashSet<String>()

    suspend fun stream(
        p: Provider,
        m: ModelInfo,
        system: String,
        turns: List<Turn>,
        opts: ChatOptions,
        ref: CallRef,
        onEvent: suspend (ChatEvent) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            when (p.type) {
                ProviderType.ANTHROPIC -> anthropic(p, m, system, turns, opts, ref, onEvent)
                ProviderType.GEMINI -> gemini(p, m, system, turns, opts, ref, onEvent)
                ProviderType.OPENAI -> {
                    if (responsesOnly.contains(m.key)) {
                        responses(p, m, system, turns, opts, ref, onEvent)
                    } else {
                        try {
                            openAi(p, m, system, turns, opts, ref, onEvent)
                        } catch (e: ApiException) {
                            val msg = e.message ?: ""
                            if (msg.contains("v1/responses", true) || msg.contains("Responses API", true)) {
                                responsesOnly.add(m.key)
                                responses(p, m, system, turns, opts, ref, onEvent)
                            } else {
                                throw e
                            }
                        }
                    }
                }
                else -> openAi(p, m, system, turns, opts, ref, onEvent)
            }
        }
    }

    private fun post(p: Provider, url: String, body: JSONObject, ref: CallRef): Response {
        val req = Http.request(url, Auth.headers(p)).post(body.toString().toRequestBody(Http.JSON)).build()
        val resp = Http.execute(req, ref)
        if (!resp.isSuccessful) {
            val t = resp.body?.string() ?: ""
            resp.close()
            throw ApiException(resp.code, Http.errorMessage(resp.code, t))
        }
        return resp
    }

    private suspend fun imageFrom(o: JSONObject): ChatEvent.Image? {
        val url = o.optJSONObject("image_url")?.str("url") ?: o.str("url") ?: return null
        Media.decodeDataUrl(url)?.let { return ChatEvent.Image(it.first, it.second) }
        if (url.startsWith("http")) {
            val b = Http.bytes(url, emptyMap())
            return ChatEvent.Image(Media.sniffMime(b), b)
        }
        return null
    }

    // ---------------- OpenAI-compatible /chat/completions ----------------
    private suspend fun openAi(
        p: Provider, m: ModelInfo, system: String, turns: List<Turn>, opts: ChatOptions, ref: CallRef,
        onEvent: suspend (ChatEvent) -> Unit,
    ) {
        val msgs = JSONArray()
        if (system.isNotBlank()) msgs.put(jobj("role" to "system", "content" to system))
        for (t in turns) {
            if (t.role == "user" && t.images.isNotEmpty()) {
                val parts = JSONArray()
                if (t.text.isNotBlank()) parts.put(jobj("type" to "text", "text" to t.text))
                for (img in t.images) parts.put(jobj("type" to "image_url", "image_url" to jobj("url" to Media.dataUrl(img))))
                msgs.put(jobj("role" to "user", "content" to parts))
            } else {
                msgs.put(jobj("role" to t.role, "content" to t.text))
            }
        }
        val body = jobj("model" to m.id, "messages" to msgs, "stream" to true)
        opts.temperature?.let { body.put("temperature", it.toDouble()) }
        opts.maxTokens?.let { body.put(if (p.type == ProviderType.OPENAI) "max_completion_tokens" else "max_tokens", it) }
        if (p.type == ProviderType.OPENROUTER && m.caps.imageOut) body.put("modalities", jarrOf("image", "text"))

        post(p, Auth.url(p, "/chat/completions"), body, ref).use { resp ->
            if (!looksLikeSse(resp)) {
                val raw = resp.body?.string() ?: ""
                val o = try {
                    JSONObject(raw.trim().ifEmpty { "{}" })
                } catch (e: Exception) {
                    throw ApiException(resp.code, "Unexpected response: " + raw.take(300))
                }
                o.optJSONObject("error")?.let { throw ApiException(500, it.str("message") ?: it.toString()) }
                val msg = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                msg?.str("reasoning_content")?.let { onEvent(ChatEvent.Reasoning(it)) }
                msg?.str("content")?.let { onEvent(ChatEvent.Text(it)) }
                for (im in msg?.optJSONArray("images").objects()) imageFrom(im)?.let { onEvent(it) }
                return
            }
            readSse(resp) { _, data ->
                if (data.trim() == "[DONE]") return@readSse false
                val o = try {
                    JSONObject(data)
                } catch (e: Exception) {
                    return@readSse true
                }
                o.optJSONObject("error")?.let { throw ApiException(500, it.str("message") ?: it.toString()) }
                val d = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: return@readSse true
                d.str("reasoning_content")?.let { if (it.isNotEmpty()) onEvent(ChatEvent.Reasoning(it)) }
                d.str("reasoning")?.let { if (it.isNotEmpty()) onEvent(ChatEvent.Reasoning(it)) }
                d.str("content")?.let { if (it.isNotEmpty()) onEvent(ChatEvent.Text(it)) }
                for (im in d.optJSONArray("images").objects()) imageFrom(im)?.let { onEvent(it) }
                true
            }
        }
    }

    // ---------------- OpenAI /responses (for models that need it) ----------------
    private suspend fun responses(
        p: Provider, m: ModelInfo, system: String, turns: List<Turn>, opts: ChatOptions, ref: CallRef,
        onEvent: suspend (ChatEvent) -> Unit,
    ) {
        val input = JSONArray()
        for (t in turns) {
            if (t.role == "user") {
                val parts = JSONArray()
                if (t.text.isNotBlank()) parts.put(jobj("type" to "input_text", "text" to t.text))
                for (img in t.images) parts.put(jobj("type" to "input_image", "image_url" to Media.dataUrl(img)))
                if (parts.length() > 0) input.put(jobj("role" to "user", "content" to parts))
            } else if (t.text.isNotBlank()) {
                input.put(jobj("role" to "assistant", "content" to t.text))
            }
        }
        val body = jobj("model" to m.id, "input" to input, "stream" to true, "store" to false)
        if (system.isNotBlank()) body.put("instructions", system)
        opts.temperature?.let { body.put("temperature", it.toDouble()) }
        opts.maxTokens?.let { body.put("max_output_tokens", it) }

        post(p, Auth.url(p, "/responses"), body, ref).use { resp ->
            readSse(resp) { event, data ->
                val o = try {
                    JSONObject(data)
                } catch (e: Exception) {
                    return@readSse true
                }
                when (o.str("type") ?: event) {
                    "response.output_text.delta" -> o.str("delta")?.let { onEvent(ChatEvent.Text(it)) }
                    "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                        o.str("delta")?.let { onEvent(ChatEvent.Reasoning(it)) }
                    "response.failed" -> throw ApiException(
                        500, o.optJSONObject("response")?.optJSONObject("error")?.str("message") ?: "Response failed",
                    )
                    "error" -> throw ApiException(500, o.str("message") ?: o.optJSONObject("error")?.str("message") ?: data)
                    "response.completed", "response.incomplete" -> return@readSse false
                }
                true
            }
        }
    }

    // ---------------- Anthropic /messages ----------------
    private fun claudeMax(id: String): Int = when {
        id.contains("claude-3-5") || id.contains("claude-3-7") -> 8192
        id.contains("claude-3") -> 4096
        else -> 16000
    }

    private suspend fun anthropic(
        p: Provider, m: ModelInfo, system: String, turns: List<Turn>, opts: ChatOptions, ref: CallRef,
        onEvent: suspend (ChatEvent) -> Unit,
    ) {
        val msgs = JSONArray()
        for (t in turns) {
            val content = JSONArray()
            if (t.role == "user") for (img in t.images) {
                content.put(
                    jobj("type" to "image", "source" to jobj("type" to "base64", "media_type" to Media.mimeOf(img), "data" to Media.b64(img)))
                )
            }
            if (t.text.isNotBlank()) content.put(jobj("type" to "text", "text" to t.text))
            if (content.length() == 0) continue
            msgs.put(jobj("role" to t.role, "content" to content))
        }
        val body = jobj("model" to m.id, "max_tokens" to (opts.maxTokens ?: claudeMax(m.id)), "stream" to true, "messages" to msgs)
        if (system.isNotBlank()) body.put("system", system)
        opts.temperature?.let { body.put("temperature", it.toDouble().coerceAtMost(1.0)) }

        post(p, Auth.url(p, "/messages"), body, ref).use { resp ->
            readSse(resp) { _, data ->
                val o = try {
                    JSONObject(data)
                } catch (e: Exception) {
                    return@readSse true
                }
                when (o.str("type")) {
                    "content_block_delta" -> {
                        val d = o.optJSONObject("delta")
                        when (d?.str("type")) {
                            "text_delta" -> d.str("text")?.let { onEvent(ChatEvent.Text(it)) }
                            "thinking_delta" -> d.str("thinking")?.let { onEvent(ChatEvent.Reasoning(it)) }
                        }
                    }
                    "error" -> throw ApiException(500, o.optJSONObject("error")?.str("message") ?: data)
                    "message_stop" -> return@readSse false
                }
                true
            }
        }
    }

    // ---------------- Google Gemini streamGenerateContent ----------------
    private suspend fun gemini(
        p: Provider, m: ModelInfo, system: String, turns: List<Turn>, opts: ChatOptions, ref: CallRef,
        onEvent: suspend (ChatEvent) -> Unit,
    ) {
        val contents = JSONArray()
        for (t in turns) {
            val parts = JSONArray()
            if (t.role == "user") for (img in t.images) {
                parts.put(jobj("inline_data" to jobj("mime_type" to Media.mimeOf(img), "data" to Media.b64(img))))
            }
            if (t.text.isNotBlank()) parts.put(jobj("text" to t.text))
            if (parts.length() == 0) continue
            contents.put(jobj("role" to (if (t.role == "assistant") "model" else "user"), "parts" to parts))
        }
        val body = jobj("contents" to contents)
        if (system.isNotBlank() && !m.caps.imageOut) {
            body.put("systemInstruction", jobj("parts" to jarrOf(jobj("text" to system))))
        }
        val gen = JSONObject()
        opts.temperature?.let { gen.put("temperature", it.toDouble()) }
        opts.maxTokens?.let { gen.put("maxOutputTokens", it) }
        if (m.caps.imageOut) gen.put("responseModalities", jarrOf("TEXT", "IMAGE"))
        if (gen.length() > 0) body.put("generationConfig", gen)

        val url = Auth.url(p, "/models/${m.id}:streamGenerateContent") + "?alt=sse"
        post(p, url, body, ref).use { resp ->
            readSse(resp) { _, data ->
                val o = try {
                    JSONObject(data)
                } catch (e: Exception) {
                    return@readSse true
                }
                o.optJSONObject("error")?.let { throw ApiException(500, it.str("message") ?: data) }
                o.optJSONObject("promptFeedback")?.str("blockReason")?.let { throw ApiException(400, "Prompt blocked: $it") }
                val cand = o.optJSONArray("candidates")?.optJSONObject(0)
                for (part in cand?.optJSONObject("content")?.optJSONArray("parts").objects()) {
                    val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                    val text = part.str("text")
                    if (inline != null) {
                        val mime = inline.str("mimeType") ?: inline.str("mime_type") ?: "image/png"
                        val bytes = B64.decode(inline.str("data") ?: "")
                        if (bytes.isNotEmpty()) onEvent(ChatEvent.Image(mime, bytes))
                    } else if (text != null) {
                        if (part.optBoolean("thought", false)) onEvent(ChatEvent.Reasoning(text)) else onEvent(ChatEvent.Text(text))
                    }
                }
                val finish = cand?.str("finishReason")
                if (finish != null && finish !in setOf("STOP", "MAX_TOKENS", "FINISH_REASON_UNSPECIFIED")) {
                    onEvent(ChatEvent.Text("\n\n⚠️ Ruk gaya: $finish"))
                }
                true
            }
        }
    }
}
