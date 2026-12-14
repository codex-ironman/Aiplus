package com.codexironman.aiplus.ai

import android.util.Base64
import com.codexironman.aiplus.core.ApiException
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
import kotlinx.coroutines.withContext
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

    suspend fun generate(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult =
        withContext(Dispatchers.IO) {
            when (p.type) {
                ProviderType.GEMINI -> if (m.id.startsWith("imagen")) imagen(p, m, ip, ref) else gemini(p, m, ip, ref)
                ProviderType.OPENROUTER -> try {
                    openRouterImages(p, m, ip, ref)
                } catch (e: ApiException) {
                    if (e.code == 404 || e.code == 405 || e.code == 400) openRouterChat(p, m, ip, ref) else throw e
                }
                ProviderType.XAI -> xai(p, m, ip, ref)
                ProviderType.ANTHROPIC -> throw ApiException(400, "Claude images nahi banata. Koi image model chuno (🎨 wala).")
                ProviderType.OPENAI, ProviderType.OPENAI_COMPAT ->
                    if (ip.inputs.isEmpty()) openAiGenerate(p, m, ip, ref) else openAiEdit(p, m, ip, ref)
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
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                out.add((item.str("media_type") ?: item.str("mime_type") ?: Media.sniffMime(bytes)) to bytes)
                continue
            }
            val url = item.str("url") ?: continue
            val d = Media.decodeDataUrl(url)
            if (d != null) {
                out.add(d)
            } else {
                val bytes = Http.bytes(url, emptyMap())
                out.add(Media.sniffMime(bytes) to bytes)
            }
        }
        return out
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
        if (p.type == ProviderType.OPENAI) openAiSize(m.id, ip.aspect)?.let { body.put("size", it) }
        else if (ip.aspect != "auto") openAiSize(m.id, ip.aspect)?.let { body.put("size", it) }
        if (isDalle) body.put("response_format", "b64_json")
        if (ip.quality != "auto" && m.id.contains("gpt-image")) body.put("quality", ip.quality)
        val o = postJson(p, Auth.url(p, "/images/generations"), body, ref)
        return ImageResult(parseData(o))
    }

    private suspend fun openAiEdit(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val multi = m.id.contains("gpt-image")
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", m.id)
            .addFormDataPart("prompt", ip.prompt)
            .addFormDataPart("n", ip.count.toString())
        if (ip.aspect != "auto") openAiSize(m.id, ip.aspect)?.let { mb.addFormDataPart("size", it) }
        if (ip.quality != "auto" && multi) mb.addFormDataPart("quality", ip.quality)
        val files = if (multi) ip.inputs else ip.inputs.take(1)
        for (path in files) {
            val f = File(path)
            mb.addFormDataPart(if (multi) "image[]" else "image", f.name, f.asRequestBody(Media.mimeOf(path).toMediaType()))
        }
        val req = Http.request(Auth.url(p, "/images/edits"), Auth.headers(p)).post(mb.build()).build()
        return ImageResult(parseData(Http.json(req, ref)))
    }

    private suspend fun xai(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
        val body = jobj("model" to m.id, "prompt" to ip.prompt, "n" to ip.count, "response_format" to "b64_json")
        if (ip.aspect != "auto") body.put("aspect_ratio", ip.aspect)
        val path = if (ip.inputs.isEmpty()) "/images/generations" else "/images/edits"
        if (ip.inputs.isNotEmpty()) {
            body.put("image", jobj("type" to "image_url", "url" to Media.dataUrl(ip.inputs.first())))
        }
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
        val o = postJson(p, Auth.url(p, "/images"), body, ref)
        val imgs = parseData(o)
        if (imgs.isEmpty()) throw ApiException(404, "No images from /images")
        return ImageResult(imgs)
    }

    private suspend fun openRouterChat(p: Provider, m: ModelInfo, ip: ImageParams, ref: CallRef): ImageResult {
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
            val url = im.optJSONObject("image_url")?.str("url") ?: continue
            val d = Media.decodeDataUrl(url)
            if (d != null) out.add(d) else if (url.startsWith("http")) {
                val b = Http.bytes(url, emptyMap())
                out.add(Media.sniffMime(b) to b)
            }
        }
        return ImageResult(out, msg?.str("content") ?: "")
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
                val bytes = Base64.decode(inline.str("data") ?: "", Base64.DEFAULT)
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
            val bytes = Base64.decode(b, Base64.DEFAULT)
            (pr.str("mimeType") ?: Media.sniffMime(bytes)) to bytes
        }
        return ImageResult(out)
    }
}
