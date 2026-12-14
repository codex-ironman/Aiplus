package com.codexironman.aiplus.ai

import com.codexironman.aiplus.data.ModelInfo

/** Picks a sensible default model so the user does not have to choose from 50 names. */
object ModelDefaults {
    private val noise = Regex("(-\\d{3,}$)|(\\d{4}-\\d{2}-\\d{2})|(-exp)|(tuning)|(learnlm)|(preview-\\d{2}-\\d{2})|(-\\d{2}-\\d{2}$)")

    /** Hides dated snapshots / experiments from the short list. */
    fun isMain(m: ModelInfo): Boolean = !noise.containsMatchIn(m.id.lowercase())

    private fun version(id: String): Double =
        Regex("(\\d+(?:\\.\\d+)?)").find(id)?.value?.toDoubleOrNull() ?: 0.0

    private fun best(list: List<ModelInfo>, pred: (String) -> Boolean): ModelInfo? =
        list.filter { pred(it.id.lowercase()) }.maxWithOrNull(
            compareBy<ModelInfo>({ version(it.id) }, { if (isMain(it)) 1 else 0 }, { -it.id.length })
        )

    fun chat(models: List<ModelInfo>): ModelInfo? {
        val c = models.filter { it.caps.chat && !it.caps.imageOut && !it.caps.videoOut }
        if (c.isEmpty()) return models.firstOrNull { it.caps.chat }
        return c.firstOrNull { it.id == "gemini-flash-latest" }
            ?: best(c) { Regex("^gemini-[\\d.]+-flash$").matches(it) }
            ?: best(c) { it.startsWith("gemini") && it.contains("flash") && !it.contains("lite") && !it.contains("preview") && !it.contains("thinking") }
            ?: best(c) { it.startsWith("gemini") && it.contains("flash") }
            ?: best(c) { Regex("^gpt-[\\d.]+$").matches(it) }
            ?: best(c) { Regex("^gpt-[\\d.]+-mini$").matches(it) }
            ?: best(c) { it.contains("claude") && it.contains("sonnet") }
            ?: best(c) { it.contains("grok") }
            ?: best(c) { it.contains("deepseek-chat") }
            ?: c.firstOrNull { isMain(it) } ?: c.first()
    }

    fun image(models: List<ModelInfo>): ModelInfo? {
        val c = models.filter { it.caps.imageOut }
        if (c.isEmpty()) return null
        return best(c) { it.contains("flash-image") && !it.contains("lite") }
            ?: best(c) { it.contains("gpt-image") }
            ?: best(c) { it.contains("imagine-image") }
            ?: c.firstOrNull { it.id == "flux" }
            ?: c.firstOrNull { isMain(it) } ?: c.first()
    }

    fun video(models: List<ModelInfo>): ModelInfo? {
        val c = models.filter { it.caps.videoOut }
        if (c.isEmpty()) return null
        return best(c) { it.startsWith("veo") && it.contains("fast") }
            ?: best(c) { it.startsWith("veo") }
            ?: best(c) { it.contains("imagine-video") }
            ?: c.firstOrNull { isMain(it) } ?: c.first()
    }
}
