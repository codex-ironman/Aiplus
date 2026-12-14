package com.codexironman.aiplus.ai

import com.codexironman.aiplus.core.ApiException
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.jarrOf
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.core.strings
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import com.codexironman.aiplus.data.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

enum class VideoApi { GEMINI, OPENROUTER, XAI, OPENAI }

data class VideoParams(
    val prompt: String,
    val image: String? = null,
    val aspect: String = "16:9",
    val duration: Int = 8,
    val resolution: String = "720p",
    val audio: Boolean = true,
) {
    fun toJson(): JSONObject = jobj(
        "prompt" to prompt, "image" to image, "aspect" to aspect, "duration" to duration,
        "res" to resolution, "audio" to audio,
    )

    companion object {
        fun from(o: JSONObject) = VideoParams(
            o.optString("prompt"), o.str("image"), o.optString("aspect", "16:9"), o.optInt("duration", 8),
            o.optString("res", "720p"), o.optBoolean("audio", true),
        )
    }
}

data class PollResult(
    val done: Boolean = false,
    val failed: Boolean = false,
    val progress: Int = -1,
    val error: String? = null,
    val url: String? = null,
    val auth: Boolean = false,
)

/** Async video generation: start a job, poll it, download the mp4. */
object VideoClient {

    fun apiFor(p: Provider): VideoApi? = when (p.type) {
        ProviderType.GEMINI -> VideoApi.GEMINI
        ProviderType.OPENROUTER -> VideoApi.OPENROUTER
        ProviderType.XAI -> VideoApi.XAI
        ProviderType.OPENAI -> VideoApi.OPENAI
        ProviderType.ANTHROPIC, ProviderType.POLLINATIONS -> null
        ProviderType.OPENAI_COMPAT -> when (p.videoStyle) {
            VideoStyle.OPENAI -> VideoApi.OPENAI
            VideoStyle.OPENROUTER -> VideoApi.OPENROUTER
            VideoStyle.XAI -> VideoApi.XAI
            VideoStyle.NONE -> null
        }
    }

    fun durations(api: VideoApi?): List<Int> = when (api) {
        VideoApi.GEMINI -> listOf(4, 6, 8)
        VideoApi.XAI -> listOf(5, 8, 10, 15)
        VideoApi.OPENAI -> listOf(4, 8, 12)
        VideoApi.OPENROUTER -> listOf(4, 6, 8, 10)
        null -> listOf(8)
    }

    fun resolutions(api: VideoApi?): List<String> = when (api) {
        VideoApi.GEMINI -> listOf("720p", "1080p")
        VideoApi.XAI -> listOf("480p", "720p", "1080p")
        VideoApi.OPENROUTER -> listOf("720p", "1080p")
        VideoApi.OPENAI -> listOf("720p")
        null -> listOf("720p")
    }

    fun aspects(api: VideoApi?): List<String> = when (api) {
        VideoApi.GEMINI, VideoApi.OPENAI -> listOf("16:9", "9:16")
        else -> listOf("16:9", "9:16", "1:1")
    }

    fun hasAudioToggle(api: VideoApi?): Boolean = api == VideoApi.OPENROUTER || api == VideoApi.XAI

    private fun postJson(p: Provider, url: String, body: JSONObject): JSONObject =
        Http.json(Http.request(url, Auth.headers(p)).post(body.toString().toRequestBody(Http.JSON)).build())

    private fun getJson(p: Provider, url: String): JSONObject = Http.json(Http.request(url, Auth.headers(p)).get().build())

    suspend fun start(p: Provider, m: ModelInfo, api: VideoApi, vp: VideoParams): String = withContext(Dispatchers.IO) {
        when (api) {
            VideoApi.GEMINI -> geminiStart(p, m, vp)
            VideoApi.OPENROUTER -> openRouterStart(p, m, vp)
            VideoApi.XAI -> xaiStart(p, m, vp)
            VideoApi.OPENAI -> soraStart(p, m, vp)
        }
    }

    private fun geminiStart(p: Provider, m: ModelInfo, vp: VideoParams): String {
        val inst = jobj("prompt" to vp.prompt)
        vp.image?.let { inst.put("image", jobj("inlineData" to jobj("mimeType" to Media.mimeOf(it), "data" to Media.b64(it)))) }
        var dur = listOf(4, 6, 8).minByOrNull { abs(it - vp.duration) } ?: 8
        if (vp.resolution != "720p" || vp.image != null) dur = 8
        val aspect = if (vp.aspect == "9:16") "9:16" else "16:9"
        val full = jobj(
            "instances" to jarrOf(inst),
            "parameters" to jobj("aspectRatio" to aspect, "resolution" to vp.resolution, "durationSeconds" to dur),
        )
        val url = Auth.url(p, "/models/${m.id}:predictLongRunning")
        val res = try {
            postJson(p, url, full)
        } catch (e: ApiException) {
            if (e.code != 400) throw e
            // older Veo models reject resolution/duration: retry with the basics
            postJson(p, url, jobj("instances" to jarrOf(inst), "parameters" to jobj("aspectRatio" to aspect)))
        }
        return res.str("name") ?: throw ApiException(500, "Operation name nahi mila: ${res.toString().take(300)}")
    }

    private fun openRouterStart(p: Provider, m: ModelInfo, vp: VideoParams): String {
        val body = jobj(
            "model" to m.id, "prompt" to vp.prompt, "duration" to vp.duration, "resolution" to vp.resolution,
            "aspect_ratio" to vp.aspect, "generate_audio" to vp.audio,
        )
        vp.image?.let {
            body.put(
                "frame_images",
                jarrOf(jobj("type" to "image_url", "image_url" to jobj("url" to Media.dataUrl(it)), "frame_type" to "first_frame")),
            )
        }
        val o = postJson(p, Auth.url(p, "/videos"), body)
        return o.str("id") ?: throw ApiException(500, "Job id nahi mila: ${o.toString().take(300)}")
    }

    private fun xaiStart(p: Provider, m: ModelInfo, vp: VideoParams): String {
        val body = jobj(
            "model" to m.id, "prompt" to vp.prompt, "duration" to vp.duration,
            "aspect_ratio" to vp.aspect, "resolution" to vp.resolution,
        )
        if (!vp.audio) body.put("generate_audio", false)
        vp.image?.let { body.put("image", jobj("url" to Media.dataUrl(it))) }
        val o = postJson(p, Auth.url(p, "/videos/generations"), body)
        return o.str("request_id") ?: o.str("id") ?: throw ApiException(500, "Request id nahi mila: ${o.toString().take(300)}")
    }

    private fun soraStart(p: Provider, m: ModelInfo, vp: VideoParams): String {
        val secs = listOf(4, 8, 12).minByOrNull { abs(it - vp.duration) } ?: 8
        val size = if (vp.aspect == "9:16") "720x1280" else "1280x720"
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", m.id)
            .addFormDataPart("prompt", vp.prompt)
            .addFormDataPart("seconds", secs.toString())
            .addFormDataPart("size", size)
        vp.image?.let {
            val f = File(it)
            mb.addFormDataPart("input_reference", f.name, f.asRequestBody(Media.mimeOf(it).toMediaType()))
        }
        val o = Http.json(Http.request(Auth.url(p, "/videos"), Auth.headers(p)).post(mb.build()).build())
        return o.str("id") ?: throw ApiException(500, "Video id nahi mila: ${o.toString().take(300)}")
    }

    private fun errText(o: JSONObject): String = when (val e = o.opt("error")) {
        is JSONObject -> e.str("message") ?: e.toString()
        is String -> e
        else -> o.toString().take(300)
    }

    suspend fun poll(p: Provider, api: VideoApi, id: String): PollResult = withContext(Dispatchers.IO) {
        when (api) {
            VideoApi.GEMINI -> {
                val o = getJson(p, p.baseUrl.trim().trimEnd('/') + "/" + id)
                if (!o.optBoolean("done", false)) {
                    PollResult()
                } else {
                    val err = o.optJSONObject("error")
                    if (err != null) {
                        PollResult(failed = true, error = err.str("message") ?: err.toString())
                    } else {
                        val gvr = o.optJSONObject("response")?.optJSONObject("generateVideoResponse")
                        val uri = gvr?.optJSONArray("generatedSamples").objects().firstOrNull()
                            ?.optJSONObject("video")?.str("uri")
                        if (uri != null) {
                            PollResult(done = true, url = uri, auth = true)
                        } else {
                            val reasons = gvr?.optJSONArray("raiMediaFilteredReasons").strings().joinToString()
                            PollResult(failed = true, error = "Video block/empty: " + reasons.ifBlank { o.toString().take(300) })
                        }
                    }
                }
            }
            VideoApi.OPENROUTER -> {
                val o = getJson(p, Auth.url(p, "/videos/$id"))
                when (o.optString("status")) {
                    "completed" -> PollResult(done = true, url = Auth.url(p, "/videos/$id/content?index=0"), auth = true)
                    "failed", "cancelled", "expired" -> PollResult(failed = true, error = errText(o))
                    else -> PollResult(progress = o.optInt("progress", -1))
                }
            }
            VideoApi.XAI -> {
                val o = getJson(p, Auth.url(p, "/videos/$id"))
                when (o.optString("status")) {
                    "done" -> {
                        val u = o.optJSONObject("video")?.str("url")
                        if (u.isNullOrBlank()) PollResult(failed = true, error = "Moderation ne video block kiya")
                        else PollResult(done = true, url = u, auth = false)
                    }
                    "failed", "expired" -> PollResult(failed = true, error = errText(o))
                    else -> PollResult(progress = o.optInt("progress", -1))
                }
            }
            VideoApi.OPENAI -> {
                val o = getJson(p, Auth.url(p, "/videos/$id"))
                when (o.optString("status")) {
                    "completed" -> PollResult(done = true, url = Auth.url(p, "/videos/$id/content"), auth = true)
                    "failed" -> PollResult(failed = true, error = errText(o))
                    else -> PollResult(progress = o.optInt("progress", -1))
                }
            }
        }
    }

    suspend fun download(p: Provider, r: PollResult, dest: File) {
        val url = r.url ?: throw ApiException(500, "Download URL missing")
        Http.download(url, if (r.auth) Auth.headers(p) else emptyMap(), dest)
    }
}
