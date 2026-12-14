package com.codexironman.aiplus.ai

import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import com.codexironman.aiplus.data.VideoStyle
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class Preset(
    val type: ProviderType,
    val name: String,
    val baseUrl: String,
    val keyUrl: String,
    val note: String,
    val videoStyle: VideoStyle = VideoStyle.NONE,
)

val PRESETS = listOf(
    Preset(ProviderType.OPENAI, "OpenAI", "https://api.openai.com/v1", "https://platform.openai.com/api-keys", "GPT chat, vision, GPT Image"),
    Preset(ProviderType.GEMINI, "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "https://aistudio.google.com/apikey", "Gemini chat, Nano Banana images, Veo video"),
    Preset(ProviderType.POLLINATIONS, "Free images (Pollinations)", "https://image.pollinations.ai", "", "Bina key ke free image banao"),
    Preset(ProviderType.ANTHROPIC, "Anthropic Claude", "https://api.anthropic.com/v1", "https://console.anthropic.com/settings/keys", "Claude chat + vision"),
    Preset(ProviderType.OPENROUTER, "OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys", "Saare models ek key se: chat, image, video"),
    Preset(ProviderType.XAI, "xAI Grok", "https://api.x.ai/v1", "https://console.x.ai", "Grok chat, Grok Imagine image + video"),
    Preset(ProviderType.OPENAI_COMPAT, "DeepSeek", "https://api.deepseek.com/v1", "https://platform.deepseek.com/api_keys", "DeepSeek chat / reasoner"),
    Preset(ProviderType.OPENAI_COMPAT, "Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys", "Bahut fast open models"),
    Preset(ProviderType.OPENAI_COMPAT, "Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys", "Mistral / Pixtral"),
    Preset(ProviderType.OPENAI_COMPAT, "Together AI", "https://api.together.xyz/v1", "https://api.together.ai/settings/api-keys", "Open models + FLUX images"),
    Preset(ProviderType.OPENAI_COMPAT, "Cerebras", "https://api.cerebras.ai/v1", "https://cloud.cerebras.ai", "Fast open models"),
    Preset(ProviderType.OPENAI_COMPAT, "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "https://build.nvidia.com", "NVIDIA hosted models"),
    Preset(ProviderType.OPENAI_COMPAT, "Ollama / LM Studio (local)", "http://192.168.1.10:11434/v1", "", "Apne PC ka local model (IP badlo)"),
    Preset(ProviderType.OPENAI_COMPAT, "Custom (koi bhi OpenAI-compatible)", "https://", "", "Bahar se mila koi bhi token + base URL"),
)

object Auth {
    fun headers(p: Provider): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        when (p.type) {
            ProviderType.GEMINI -> h["x-goog-api-key"] = p.apiKey
            ProviderType.ANTHROPIC -> {
                h["x-api-key"] = p.apiKey
                h["anthropic-version"] = "2023-06-01"
            }
            else -> if (p.apiKey.isNotBlank()) h["Authorization"] = "Bearer ${p.apiKey}"
        }
        if (p.type == ProviderType.OPENROUTER) {
            h["HTTP-Referer"] = "https://github.com/codex-ironman/Aiplus"
            h["X-Title"] = "AI Plus"
        }
        p.extraHeaders.lines().forEach { line ->
            val i = line.indexOf(':')
            if (i > 0) h[line.substring(0, i).trim()] = line.substring(i + 1).trim()
        }
        return h
    }

    fun url(p: Provider, path: String): String = p.baseUrl.trim().trimEnd('/') + path

    /** Cleans a pasted base URL: adds https://, drops /chat/completions, adds /v1 to bare hosts. */
    fun normalizeBase(type: ProviderType, url: String): String {
        var u = url.trim().trimEnd('/')
        if (u.isEmpty()) return u
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        u = u.removeSuffix("/chat/completions").removeSuffix("/completions").trimEnd('/')
        if (type == ProviderType.OPENAI_COMPAT) {
            val path = u.toHttpUrlOrNull()?.encodedPath ?: "/"
            if (path == "/" || path.isEmpty()) u += "/v1"
        }
        return u
    }
}
