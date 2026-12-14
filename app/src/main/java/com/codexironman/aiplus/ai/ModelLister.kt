package com.codexironman.aiplus.ai

import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.ints
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.core.strings
import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import org.json.JSONArray
import org.json.JSONObject

/** Fetches the live model list from each provider, with capability flags. */
object ModelLister {

    suspend fun list(p: Provider): List<ModelInfo> = when (p.type) {
        ProviderType.GEMINI -> gemini(p)
        ProviderType.ANTHROPIC -> anthropic(p)
        ProviderType.OPENROUTER -> openRouter(p)
        ProviderType.POLLINATIONS -> pollinations(p)
        ProviderType.XAI -> merge(
            openAiLike(p),
            extra(p, "/image-generation-models", Caps(chat = false, imageOut = true)),
            extra(p, "/video-generation-models", Caps(chat = false, videoOut = true)),
        )
        else -> openAiLike(p)
    }

    private suspend fun openAiLike(p: Provider): List<ModelInfo> {
        val o = Http.getJson(Auth.url(p, "/models"), Auth.headers(p))
        val arr = o.optJSONArray("data") ?: o.optJSONArray("models") ?: JSONArray()
        return arr.objects().mapNotNull { m ->
            val id = m.str("id") ?: m.str("name") ?: return@mapNotNull null
            val display = m.str("display_name") ?: id
            ModelInfo(p.id, id, display, CapDetect.detect(p.type, id))
        }.sortedBy { it.name.lowercase() }
    }

    /** Free image models; falls back to a fixed list if the list endpoint is down. */
    suspend fun pollinations(p: Provider): List<ModelInfo> {
        val names = try {
            val arr = Http.getJson("https://image.pollinations.ai/models", emptyMap()).optJSONArray("data") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                when (val v = arr.opt(i)) {
                    is String -> v
                    is JSONObject -> v.str("name") ?: v.str("id")
                    else -> null
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
        return names.ifEmpty { listOf("flux", "turbo") }.distinct().map {
            ModelInfo(p.id, it, it.replaceFirstChar { c -> c.uppercase() } + " (free)", Caps(chat = false, imageOut = true))
        }
    }

    private suspend fun extra(p: Provider, path: String, caps: Caps): List<ModelInfo> = try {
        val o = Http.getJson(Auth.url(p, path), Auth.headers(p))
        val arr = o.optJSONArray("models") ?: o.optJSONArray("data") ?: JSONArray()
        arr.objects().mapNotNull { m -> m.str("id")?.let { ModelInfo(p.id, it, it, caps) } }
    } catch (e: Exception) {
        emptyList()
    }

    private suspend fun gemini(p: Provider): List<ModelInfo> {
        val out = ArrayList<ModelInfo>()
        var token: String? = null
        var pages = 0
        do {
            val url = Auth.url(p, "/models") + "?pageSize=1000" + (token?.let { "&pageToken=$it" } ?: "")
            val o = Http.getJson(url, Auth.headers(p))
            for (m in o.optJSONArray("models").objects()) {
                val id = (m.str("name") ?: "").removePrefix("models/")
                if (id.isBlank()) continue
                val methods = m.optJSONArray("supportedGenerationMethods").strings()
                val caps = when {
                    methods.contains("predictLongRunning") -> Caps(chat = false, videoOut = true)
                    methods.contains("predict") && id.startsWith("imagen") -> Caps(chat = false, imageOut = true)
                    methods.contains("generateContent") -> {
                        val c = CapDetect.detect(ProviderType.GEMINI, id)
                        if (id.contains("image")) c.copy(chat = true, vision = true, imageOut = true) else c
                    }
                    else -> null
                }
                if (caps != null) out.add(ModelInfo(p.id, id, m.str("displayName") ?: id, caps))
            }
            token = o.str("nextPageToken")
            pages++
        } while (!token.isNullOrBlank() && pages < 5)
        return out.sortedBy { it.name.lowercase() }
    }

    private suspend fun anthropic(p: Provider): List<ModelInfo> {
        val o = Http.getJson(Auth.url(p, "/models") + "?limit=1000", Auth.headers(p))
        return o.optJSONArray("data").objects().mapNotNull { m ->
            val id = m.str("id") ?: return@mapNotNull null
            ModelInfo(p.id, id, m.str("display_name") ?: id, CapDetect.detect(ProviderType.ANTHROPIC, id))
        }
    }

    private suspend fun openRouter(p: Provider): List<ModelInfo> {
        val main = Http.getJson(Auth.url(p, "/models"), Auth.headers(p))
            .optJSONArray("data").objects().mapNotNull { orModel(p, it, false, false) }
        val images = try {
            Http.getJson(Auth.url(p, "/images/models"), Auth.headers(p))
                .optJSONArray("data").objects().mapNotNull { orModel(p, it, true, false) }
        } catch (e: Exception) {
            emptyList()
        }
        val videos = try {
            Http.getJson(Auth.url(p, "/videos/models"), Auth.headers(p))
                .optJSONArray("data").objects().mapNotNull { orModel(p, it, false, true) }
        } catch (e: Exception) {
            emptyList()
        }
        return merge(main, images, videos)
    }

    private fun orModel(p: Provider, m: JSONObject, forceImage: Boolean, forceVideo: Boolean): ModelInfo? {
        val id = m.str("id") ?: return null
        val arch = m.optJSONObject("architecture")
        val inputs = arch?.optJSONArray("input_modalities").strings()
        val outputs = arch?.optJSONArray("output_modalities").strings()
        val caps = if (arch == null && !forceImage && !forceVideo) {
            CapDetect.detect(ProviderType.OPENROUTER, id)
        } else {
            Caps(
                chat = !forceVideo && (outputs.contains("text") || (outputs.isEmpty() && !forceImage)),
                vision = inputs.contains("image"),
                imageOut = forceImage || outputs.contains("image"),
                videoOut = forceVideo || outputs.contains("video"),
            )
        }
        return ModelInfo(
            p.id, id, m.str("name") ?: id, caps,
            durations = m.optJSONArray("supported_durations").ints(),
            resolutions = m.optJSONArray("supported_resolutions").strings(),
            aspects = m.optJSONArray("supported_aspect_ratios").strings(),
        )
    }

    /** Joins lists by model id; later (specialised) lists add image/video flags and params. */
    private fun merge(vararg lists: List<ModelInfo>): List<ModelInfo> {
        val map = LinkedHashMap<String, ModelInfo>()
        for (list in lists) for (m in list) {
            val old = map[m.id]
            map[m.id] = if (old == null) m else old.copy(
                caps = Caps(
                    chat = if (m.caps.videoOut) false else old.caps.chat,
                    vision = old.caps.vision || m.caps.vision,
                    imageOut = old.caps.imageOut || m.caps.imageOut,
                    videoOut = old.caps.videoOut || m.caps.videoOut,
                ),
                durations = m.durations.ifEmpty { old.durations },
                resolutions = m.resolutions.ifEmpty { old.resolutions },
                aspects = m.aspects.ifEmpty { old.aspects },
            )
        }
        return map.values.sortedBy { it.name.lowercase() }
    }
}
