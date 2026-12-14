package com.codexironman.aiplus.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.CallRef
import com.codexironman.aiplus.core.stripFence
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One-shot AI helpers (prompt improve, AI file edit, commit message, release notes...). */
object AiTasks {
    suspend fun complete(system: String, user: String, images: List<String> = emptyList(), modelKey: String = AppGraph.settings["chatModel"]): String {
        val m = AppGraph.providers.model(modelKey)
            ?: throw IllegalStateException("Settings → Default models mein Chat model chuno")
        val p = AppGraph.providers.get(m.providerId) ?: throw IllegalStateException("Provider nahi mila")
        val sb = StringBuilder()
        ChatClient.stream(p, m, system, listOf(Turn("user", user, images)), ChatOptions(), CallRef()) { ev ->
            if (ev is ChatEvent.Text) synchronized(sb) { sb.append(ev.t) }
        }
        return sb.toString().trim()
    }

    suspend fun improvePrompt(idea: String, forVideo: Boolean): String = stripFence(
        complete(
            "You improve prompts for AI ${if (forVideo) "video" else "image"} generation. Rewrite the user's idea " +
                "(it may be Hindi/Hinglish) as ONE detailed English prompt: subject, style, lighting, camera, mood" +
                (if (forVideo) ", motion and camera movement" else "") + ". Output only the prompt.",
            idea,
        )
    ).trim('"')
}

class ImageStudioState {
    var prompt by mutableStateOf("")
    val inputs = mutableStateListOf<String>()
    var aspect by mutableStateOf("auto")
    var count by mutableIntStateOf(1)
    var quality by mutableStateOf("auto")
    var busy by mutableStateOf(false)
    var enhancing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var info by mutableStateOf<String?>(null)
    var startedAt by mutableLongStateOf(0L)
    val lastResults = mutableStateListOf<String>()
    private var job: Job? = null
    private var ref: CallRef? = null

    fun generate(modelKey: String) {
        error = null
        info = null
        val m = AppGraph.providers.model(modelKey)
        if (m == null) {
            error = "Pehle image model chuno"
            return
        }
        val p = AppGraph.providers.get(m.providerId) ?: return
        if (prompt.isBlank()) {
            error = "Prompt likho"
            return
        }
        busy = true
        startedAt = System.currentTimeMillis()
        val r = CallRef()
        ref = r
        val params = ImageParams(prompt.trim(), count, aspect, quality, inputs.toList())
        job = AppGraph.scope.launch {
            try {
                val res = ImageClient.generate(p, m, params, r)
                lastResults.clear()
                for ((mime, bytes) in res.images) lastResults.add(AppGraph.media.addImage(bytes, mime, params.prompt, m.name).path)
                if (res.images.isEmpty()) error = res.text.ifBlank { "Koi image nahi aayi" }
                else if (res.text.isNotBlank()) info = res.text.take(500)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            } finally {
                busy = false
            }
        }
    }

    fun cancel() {
        ref?.cancel()
        job?.cancel()
        busy = false
    }

    fun enhance(onError: (String) -> Unit) {
        if (prompt.isBlank() || enhancing) return
        enhancing = true
        AppGraph.scope.launch {
            try {
                prompt = AiTasks.improvePrompt(prompt, false).ifBlank { prompt }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: e.toString())
            } finally {
                enhancing = false
            }
        }
    }
}

class VideoStudioState {
    var prompt by mutableStateOf("")
    var image by mutableStateOf<String?>(null)
    var aspect by mutableStateOf("16:9")
    var duration by mutableIntStateOf(8)
    var resolution by mutableStateOf("720p")
    var audio by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var enhancing by mutableStateOf(false)

    fun submit(modelKey: String) {
        error = null
        val m = AppGraph.providers.model(modelKey)
        if (m == null) {
            error = "Pehle video model chuno"
            return
        }
        val p = AppGraph.providers.get(m.providerId) ?: return
        if (prompt.isBlank() && image == null) {
            error = "Prompt likho (ya start image do)"
            return
        }
        error = AppGraph.videos.submit(p, m, VideoParams(prompt.trim(), image, aspect, duration, resolution, audio))
    }

    fun enhance(onError: (String) -> Unit) {
        if (prompt.isBlank() || enhancing) return
        enhancing = true
        AppGraph.scope.launch {
            try {
                prompt = AiTasks.improvePrompt(prompt, true).ifBlank { prompt }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: e.toString())
            } finally {
                enhancing = false
            }
        }
    }
}
