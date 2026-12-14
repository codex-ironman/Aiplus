package com.codexironman.aiplus.data

import com.codexironman.aiplus.core.ints
import com.codexironman.aiplus.core.jarr
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.core.strings
import com.codexironman.aiplus.core.uid
import org.json.JSONObject

enum class ProviderType(val label: String) {
    OPENAI("OpenAI"),
    GEMINI("Google Gemini"),
    ANTHROPIC("Anthropic Claude"),
    OPENROUTER("OpenRouter"),
    XAI("xAI Grok"),
    OPENAI_COMPAT("OpenAI-compatible"),
    POLLINATIONS("Free images (Pollinations)"),
}

/** How a custom (OpenAI-compatible) provider exposes video generation. */
enum class VideoStyle(val label: String) {
    NONE("No video"),
    OPENAI("/videos (Sora style)"),
    OPENROUTER("/videos (OpenRouter style)"),
    XAI("/videos/generations (xAI style)"),
}

data class Provider(
    val id: String,
    val name: String,
    val type: ProviderType,
    val baseUrl: String,
    val apiKey: String = "",
    val videoStyle: VideoStyle = VideoStyle.NONE,
    val extraHeaders: String = "",
)

/** What a model can do. The UI shows/hides features from these flags. */
data class Caps(
    val chat: Boolean = true,
    val vision: Boolean = false,
    val imageOut: Boolean = false,
    val videoOut: Boolean = false,
)

data class ModelInfo(
    val providerId: String,
    val id: String,
    val name: String = id,
    val caps: Caps = Caps(),
    val manual: Boolean = false,
    val durations: List<Int> = emptyList(),
    val resolutions: List<String> = emptyList(),
    val aspects: List<String> = emptyList(),
) {
    val key: String get() = "$providerId|$id"
}

data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val images: List<String> = emptyList(),
    val reasoning: String = "",
    val error: String? = null,
    val model: String = "",
    val time: Long = System.currentTimeMillis(),
    val pending: Boolean = false,
    val errorDetail: String? = null,
)

data class Chat(
    val id: String,
    val title: String,
    val modelKey: String,
    val system: String = "",
    val temperature: Float? = null,
    val maxTokens: Int? = null,
    val messages: List<ChatMessage> = emptyList(),
    val updated: Long = System.currentTimeMillis(),
)

data class MediaItem(
    val id: String,
    val type: String,
    val path: String,
    val prompt: String,
    val model: String,
    val created: Long,
)

data class VideoJob(
    val id: String,
    val providerId: String,
    val modelId: String,
    val modelName: String,
    val prompt: String,
    val api: String,
    val params: String = "{}",
    val remoteId: String = "",
    val status: String = "starting",
    val progress: Int = -1,
    val error: String? = null,
    val path: String? = null,
    val created: Long = System.currentTimeMillis(),
)

// ---------- JSON ----------

fun Caps.toJson(): JSONObject = jobj("chat" to chat, "vision" to vision, "image" to imageOut, "video" to videoOut)

fun capsFrom(o: JSONObject?): Caps =
    if (o == null) Caps()
    else Caps(o.optBoolean("chat", true), o.optBoolean("vision"), o.optBoolean("image"), o.optBoolean("video"))

fun ModelInfo.toJson(): JSONObject = jobj(
    "p" to providerId, "id" to id, "name" to name, "caps" to caps.toJson(), "manual" to manual,
    "dur" to jarr(durations), "res" to jarr(resolutions), "asp" to jarr(aspects),
)

fun modelFrom(o: JSONObject): ModelInfo = ModelInfo(
    providerId = o.optString("p"),
    id = o.optString("id"),
    name = o.optString("name", o.optString("id")),
    caps = capsFrom(o.optJSONObject("caps")),
    manual = o.optBoolean("manual"),
    durations = o.optJSONArray("dur").ints(),
    resolutions = o.optJSONArray("res").strings(),
    aspects = o.optJSONArray("asp").strings(),
)

fun ChatMessage.toJson(): JSONObject = jobj(
    "id" to id, "role" to role, "text" to text, "images" to jarr(images), "reasoning" to reasoning,
    "error" to error, "model" to model, "time" to time, "errorDetail" to errorDetail,
)

fun messageFrom(o: JSONObject): ChatMessage = ChatMessage(
    id = o.optString("id", uid()),
    role = o.optString("role", "user"),
    text = o.optString("text"),
    images = o.optJSONArray("images").strings(),
    reasoning = o.optString("reasoning"),
    error = o.str("error"),
    model = o.optString("model"),
    time = o.optLong("time"),
    errorDetail = o.str("errorDetail"),
)

fun Chat.toJson(): JSONObject = jobj(
    "id" to id, "title" to title, "model" to modelKey, "system" to system,
    "temp" to temperature?.toDouble(), "max" to maxTokens, "updated" to updated,
    "messages" to jarr(messages.map { it.toJson() }),
)

fun chatFrom(o: JSONObject): Chat = Chat(
    id = o.getString("id"),
    title = o.optString("title", "Chat"),
    modelKey = o.optString("model"),
    system = o.optString("system"),
    temperature = if (o.has("temp")) o.optDouble("temp").toFloat() else null,
    maxTokens = if (o.has("max")) o.optInt("max") else null,
    messages = o.optJSONArray("messages").objects().map { messageFrom(it) },
    updated = o.optLong("updated"),
)

fun MediaItem.toJson(): JSONObject =
    jobj("id" to id, "type" to type, "path" to path, "prompt" to prompt, "model" to model, "created" to created)

fun mediaFrom(o: JSONObject): MediaItem = MediaItem(
    o.optString("id"), o.optString("type", "image"), o.optString("path"), o.optString("prompt"),
    o.optString("model"), o.optLong("created"),
)

fun VideoJob.toJson(): JSONObject = jobj(
    "id" to id, "pid" to providerId, "mid" to modelId, "mname" to modelName, "prompt" to prompt, "api" to api,
    "params" to params, "rid" to remoteId, "status" to status, "progress" to progress, "error" to error,
    "path" to path, "created" to created,
)

fun jobFrom(o: JSONObject): VideoJob = VideoJob(
    id = o.optString("id"),
    providerId = o.optString("pid"),
    modelId = o.optString("mid"),
    modelName = o.optString("mname"),
    prompt = o.optString("prompt"),
    api = o.optString("api"),
    params = o.optString("params", "{}"),
    remoteId = o.optString("rid"),
    status = o.optString("status", "failed"),
    progress = o.optInt("progress", -1),
    error = o.str("error"),
    path = o.str("path"),
    created = o.optLong("created"),
)
