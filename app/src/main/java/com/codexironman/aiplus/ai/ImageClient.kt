package com.codexironman.aiplus.ai

import com.codexironman.aiplus.core.ApiException
import com.codexironman.aiplus.core.B64
import com.codexironman.aiplus.core.CallRef
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.jarr
import com.codexironman.aiplus.core.jarrOf
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ImageParams(
    val prompt: String,
    val count: Int = 1,
    val aspect: String = "auto",
    val quality: String = "auto",
    val inputs: List<String> = emptyList(),
)

data class ImageResult(val images: List<Pair<String, ByteArray>>, val text: String = "")

/** Text-to-image and image editing for every provider type. */
object ImageClient {
    private val MD_IMAGE = Regex("!\\[[^\\]]*\\]\\(([^)\\s]+)\\)")

    suspend fun generate(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult =
        withContext(Dispatchers.IO) {
            when (p.type) {
                ProviderType.GEMINI -> if (m.id.startsWith("imagen")) imagen(p, m, ip, ref) else gemini(p, m, ip, ref)
                ProviderType.POLLINATIONS -> pollinations(p, m, ip)
                ProviderType.OPENROUTER -> try {
                    openRouterImages(p, m, ip, ref)
                } catch (e: ApiException) {
                    if (e.code == 404 || e.code == 405 || e.code == 400) chatImage(p, m, ip, ref) else throw e
                }
                ProviderType.XAI -> xai(p, m, ip, ref)
                ProviderType.ANTHROPIC -> throw ApiException(400, "Claude images nahi banata. Koi image model chuno.")
                ProviderType.OPENAI -> if (ip.inputs.isEmpty()) openAiGenerate(p, m, ip, ref) else openAiEdit(p, m, ip, ref)
                ProviderType.OPENAI_COMPAT -> try {
                    if (ip.inputs.isEmpty()) openAiGenerate(p, m, ip, ref) else openAiEdit(p, m, ip, ref)
                } catch (e: ApiException) {
                    // Many gateways only offer image models through /chat/completions.
                    if (e.code in listOf(400, 404, 405, 415, 422, 500)) chatImage(p, m, ip, ref) else throw e
                }
            }
        }

    private fun postJson(p: Provider, url: String, body: JSONObject, ref: CallRef): JSONObject =
        Http.json(Http.request(url, Auth.headers(p)).post(body.toString().toRequestBody(Http.JSON)).build(), ref)

    /** Reads OpenAI-style {"data":[{"b64_json"|"url"}]} answers. */
    private suspend fun parseData(o: JSONObject): List<Pair<String, ByteArray>> {
        val out = ArrayList<Pair<String, ByteArray>>()
        for (item in o.optJSONArray("data").objects()) {
            val b64 = item.str("b64_json") ?: item.str("b64")
            if (b64 != null) {
                val bytes = B64.decode(b64)
                if (bytes.isNotEmpty()) out.add((item.str("media_type") ?: item.str("mime_type") ?: Media.sniffMime(bytes)) to bytes)
                continue
            }
            val url = item.str("url") ?: continue
            fetchImage(url)?.let { out.add(it) }
        }
        return out
    }

    private suspend fun fetchImage(url: String): Pair<String, ByteArray>? {
        Media.decodeDataUrl(url)?.let { return it }
        if (!url.startsWith("http")) return null
        val bytes = Http.bytes(url, emptyMap())
        return if (Media.isImage(bytes)) Media.sniffMime(bytes) to bytes else null
    }

    private fun openAiSize(model: String, aspect: String): String? {
        val dalle3 = model.contains("dall-e-3")
        val dalle2 = model.contains("dall-e-2")
        return when (aspect) {
            "1:1" -> "1024x1024"
            "16:9", "4:3", "3:2" -> if (dalle3) "1792x1024" else if (dalle2) "1024x1024" else "1536x1024"
            "9:16", "3:4", "2:3" -> if (dalle3) "1024x1792" else if (dalle2) "1024x1024" else "1024x1536"
            else -> if (dalle2 || dalle3) null else "auto"
        }
    }

    private suspend fun openAiGenerate(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val isDalle = m.id.contains("dall-e")
        val body = jobj("model" to m.id, "prompt" to ip.prompt, "n" to (if (m.id.contains("dall-e-3")) 1 else ip.count))
        if (p.type == ProviderType.OPENAI || ip.aspect != "auto") openAiSize(m.id, ip.aspect)?.let { body.put("size", it) }
        if (isDalle) body.put("response_format", "b64_json")
        if (ip.quality != "auto" && m.id.contains("gpt-image")) body.put("quality", ip.quality)
        val imgs = parseData(postJson(p, Auth.url(p, "/images/generations"), body, ref))
        if (imgs.isEmpty()) throw ApiException(500, "No image in /images/generations answer")
        return ImageResult(imgs)
    }

    private suspend fun openAiEdit(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val multi = m.id.contains("gpt-image")
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", m.id)
            .addFormDataPart("prompt", ip.prompt)
            .addFormDataPart("n", ip.count.toString())
        if (ip.aspect != "auto") openAiSize(m.id, ip.aspect)?.let { mb.addFormDataPart("size", it) }
        if (ip.quality != "auto" && multi) mb.addFormDataPart("quality", ip.quality)
        for (path in if (multi) ip.inputs else ip.inputs.take(1)) {
            val f = File(path)
            mb.addFormDataPart(if (multi) "image[]" else "image", f.name, f.asRequestBody(Media.mimeOf(path).toMediaType()))
        }
        val req = Http.request(Auth.url(p, "/images/edits"), Auth.headers(p)).post(mb.build()).build()
        val imgs = parseData(Http.json(req, ref))
        if (imgs.isEmpty()) throw ApiException(500, "No image in /images/edits answer")
        return ImageResult(imgs)
    }

    private suspend fun xai(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val body = jobj("model" to m.id, "prompt" to ip.prompt, "n" to ip.count, "response_format" to "b64_json")
        if (ip.aspect != "auto") body.put("aspect_ratio", ip.aspect)
        val path = if (ip.inputs.isEmpty()) "/images/generations" else "/images/edits"
        if (ip.inputs.isNotEmpty()) body.put("image", jobj("type" to "image_url", "url" to Media.dataUrl(ip.inputs.first())))
        val o = try {
            postJson(p, Auth.url(p, path), body, ref)
        } catch (e: ApiException) {
            if (e.code != 400 && e.code != 422) throw e
            body.remove("response_format")
            body.remove("aspect_ratio")
            postJson(p, Auth.url(p, path), body, ref)
        }
        return ImageResult(parseData(o))
    }

    private suspend fun openRouterImages(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val body = jobj("model" to m.id, "prompt" to ip.prompt, "n" to ip.count)
        if (ip.aspect != "auto") body.put("aspect_ratio", ip.aspect)
        if (ip.inputs.isNotEmpty()) {
            body.put("input_references", jarr(ip.inputs.map { jobj("type" to "image_url", "image_url" to jobj("url" to Media.dataUrl(it))) }))
        }
        val imgs = parseData(postJson(p, Auth.url(p, "/images"), body, ref))
        if (imgs.isEmpty()) throw ApiException(404, "No images from /images")
        return ImageResult(imgs)
    }

    /** Image models used through /chat/completions (OpenRouter + most gateways). */
    private suspend fun chatImage(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val content = JSONArray()
        content.put(jobj("type" to "text", "text" to ip.prompt))
        for (img in ip.inputs) content.put(jobj("type" to "image_url", "image_url" to jobj("url" to Media.dataUrl(img))))
        val body = jobj(
            "model" to m.id,
            "messages" to jarrOf(jobj("role" to "user", "content" to content)),
            "modalities" to (if (m.caps.chat) jarrOf("image", "text") else jarrOf("image")),
        )
        if (ip.aspect != "auto") body.put("image_config", jobj("aspect_ratio" to ip.aspect))
        val o = postJson(p, Auth.url(p, "/chat/completions"), body, ref)
        val msg = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val out = ArrayList<Pair<String, ByteArray>>()
        for (im in msg?.optJSONArray("images").objects()) {
            val url = im.optJSONObject("image_url")?.str("url") ?: im.str("url") ?: continue
            fetchImage(url)?.let { out.add(it) }
        }
        var text = msg?.str("content") ?: ""
        // Some gateways put the picture in the text as ![image](data:... or https://...)
        for (match in MD_IMAGE.findAll(text)) fetchImage(match.groupValues[1])?.let { out.add(it) }
        text = text.replace(MD_IMAGE, "").trim()
        if (out.isEmpty()) throw ApiException(500, text.ifBlank { "Model ne image nahi bheji" })
        return ImageResult(out, text)
    }

    /** Free Pollinations image API (no key; ~1 request / 15 s). */
    private suspend fun pollinations(p: Provider, m: ModelInfo, ip: ImageParams): ImageResult {
        val (w, h) = when (ip.aspect) {
            "16:9" -> 1344 to 768
            "9:16" -> 768 to 1344
            "4:3" -> 1152 to 864
            "3:4" -> 864 to 1152
            else -> 1024 to 1024
        }
        val out = ArrayList<Pair<String, ByteArray>>()
        val n = ip.count.coerceIn(1, 4)
        for (i in 0 until n) {
            if (i > 0) delay(16_000)
            val builder = if (p.apiKey.isBlank()) {
                "https://image.pollinations.ai".toHttpUrl().newBuilder().addPathSegment("prompt").addPathSegment(ip.prompt)
            } else {
                "https://gen.pollinations.ai".toHttpUrl().newBuilder().addPathSegment("image").addPathSegment(ip.prompt)
            }
            val url = builder
                .addQueryParameter("width", "$w")
                .addQueryParameter("height", "$h")
                .addQueryParameter("model", m.id)
                .addQueryParameter("seed", (1..999_999).random().toString())
                .addQueryParameter("nologo", "true")
                .build()
            val bytes = Http.bytes(url.toString(), Auth.headers(p))
            if (!Media.isImage(bytes)) throw ApiException(500, "Image nahi aayi: " + String(bytes).take(200))
            out.add(Media.sniffMime(bytes) to bytes)
        }
        return ImageResult(out)
    }

    private fun geminiOnce(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val parts = JSONArray()
        parts.put(jobj("text" to ip.prompt))
        for (img in ip.inputs) parts.put(jobj("inline_data" to jobj("mime_type" to Media.mimeOf(img), "data" to Media.b64(img))))
        val gen = jobj("responseModalities" to jarrOf("TEXT", "IMAGE"))
        if (ip.aspect != "auto") gen.put("imageConfig", jobj("aspectRatio" to ip.aspect))
        val body = jobj("contents" to jarrOf(jobj("role" to "user", "parts" to parts)), "generationConfig" to gen)
        val o = postJson(p, Auth.url(p, "/models/${m.id}:generateContent"), body, ref)
        o.optJSONObject("promptFeedback")?.str("blockReason")?.let { throw ApiException(400, "Prompt blocked: $it") }
        val out = ArrayList<Pair<String, ByteArray>>()
        val text = StringBuilder()
        val cand = o.optJSONArray("candidates")?.optJSONObject(0)
        for (part in cand?.optJSONObject("content")?.optJSONArray("parts").objects()) {
            val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
            if (inline != null) {
                val bytes = B64.decode(inline.str("data") ?: "")
                if (bytes.isNotEmpty()) out.add((inline.str("mimeType") ?: inline.str("mime_type") ?: Media.sniffMime(bytes)) to bytes)
            } else if (!part.optBoolean("thought", false)) {
                part.str("text")?.let { text.append(it) }
            }
        }
        if (out.isEmpty() && text.isEmpty()) {
            text.append("Koi image nahi aayi (finishReason: ${cand?.str("finishReason") ?: "?"})")
        }
        return ImageResult(out, text.toString())
    }

    private fun gemini(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val all = ArrayList<Pair<String, ByteArray>>()
        var text = ""
        repeat(ip.count.coerceIn(1, 4)) {
            val r = geminiOnce(p, m, ip, ref)
            all.addAll(r.images)
            if (r.text.isNotBlank()) text = r.text
        }
        return ImageResult(all, text)
    }

    private fun imagen(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val params = jobj("sampleCount" to ip.count)
        if (ip.aspect != "auto") params.put("aspectRatio", ip.aspect)
        val body = jobj("instances" to jarrOf(jobj("prompt" to ip.prompt)), "parameters" to params)
        val o = postJson(p, Auth.url(p, "/models/${m.id}:predict"), body, ref)
        val out = o.optJSONArray("predictions").objects().mapNotNull { pr ->
            val b = pr.str("bytesBase64Encoded") ?: return@mapNotNull null
            val bytes = B64.decode(b)
            (pr.str("mimeType") ?: Media.sniffMime(bytes)) to bytes
        }
        return ImageResult(out)
    }
}
