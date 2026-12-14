package com.codexironman.aiplus.ai

import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.ProviderType

/**
 * Guesses what a model can do from its id when the provider does not say.
 * The user can always override these flags in the model picker.
 */
object CapDetect {
    private val nonChat = listOf(
        "embed", "whisper", "tts", "transcribe", "moderation", "rerank", "realtime", "speech",
        "davinci", "babbage", "aqa", "native-audio", "-audio", "live-",
    )
    private val imageWords = listOf(
        "gpt-image", "dall-e", "imagen", "-image", "image-", "flux", "stable-diffusion", "sdxl", "sd3",
        "seedream", "recraft", "ideogram", "midjourney", "hidream", "kolors", "qwen-image", "nano-banana",
        "imagine-image",
    )
    private val videoWords = listOf(
        "sora", "veo", "video", "kling", "hailuo", "seedance", "runway", "luma", "pika", "wan2", "wan-2",
        "ltx", "mochi", "vidu", "pixverse",
    )
    private val visionWords = listOf(
        "vision", "-vl", "vl-", "gpt-4o", "gpt-4.1", "gpt-4.5", "gpt-5", "gpt-6", "chatgpt", "gemini",
        "gemma-3", "claude", "llava", "pixtral", "llama-4", "llama-3.2-11b", "llama-3.2-90b", "grok-4",
        "grok-2-vision", "minicpm-v", "glm-4v", "glm-4.5v", "qwen2.5-vl", "qwen3-vl", "qvq", "omni",
        "multimodal", "mistral-medium", "mistral-small-3", "phi-4-multimodal", "kimi-vl", "internvl",
    )
    private val openAiVision = Regex("^(o\\d|gpt-4o|gpt-4\\.1|gpt-4\\.5|gpt-5|gpt-6|gpt-7|chatgpt|computer-use)")
    private val oSeries = Regex("(^|/)o\\d")

    fun detect(type: ProviderType, id: String): Caps {
        val m = id.lowercase()
        if (videoWords.any { m.contains(it) }) return Caps(chat = false, videoOut = true)
        if (imageWords.any { m.contains(it) }) {
            val chatty = m.contains("gemini") || m.contains("gpt-5-image")
            return Caps(chat = chatty, vision = chatty, imageOut = true)
        }
        if (nonChat.any { m.contains(it) }) return Caps(chat = false)
        val vision = when (type) {
            ProviderType.ANTHROPIC -> !m.startsWith("claude-2") && !m.contains("instant")
            ProviderType.GEMINI -> m.startsWith("gemini") || (m.contains("gemma-3") && !m.contains("1b"))
            ProviderType.OPENAI -> openAiVision.containsMatchIn(m)
            else -> visionWords.any { m.contains(it) } || oSeries.containsMatchIn(m)
        }
        return Caps(chat = true, vision = vision)
    }
}
