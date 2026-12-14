package com.codexironman.aiplus.ai

import androidx.compose.runtime.mutableStateMapOf
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.CallRef
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.uid
import com.codexironman.aiplus.data.ChatMessage
import com.codexironman.aiplus.data.ChatRepo
import com.codexironman.aiplus.data.ProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sends chat messages and streams replies into the chat (keeps running if you switch screens). */
class ChatEngine(private val scope: CoroutineScope) {
    private val busy = mutableStateMapOf<String, Boolean>()
    private val jobs = HashMap<String, Job>()
    private val refs = HashMap<String, CallRef>()

    fun isBusy(chatId: String): Boolean = busy[chatId] == true

    fun send(chatId: String, text: String, images: List<String>) {
        val repo = AppGraph.chats
        val chat = repo.get(chatId) ?: return
        val user = ChatMessage(uid(), "user", text, images)
        val title = if (chat.title == ChatRepo.NEW_TITLE) {
            text.lines().firstOrNull { it.isNotBlank() }?.take(40) ?: if (images.isNotEmpty()) "Photo" else chat.title
        } else chat.title
        repo.update(chat.copy(messages = chat.messages + user, title = title, updated = System.currentTimeMillis()))
        run(chatId)
    }

    fun regenerate(chatId: String) {
        val repo = AppGraph.chats
        val chat = repo.get(chatId) ?: return
        repo.update(chat.copy(messages = chat.messages.dropLastWhile { it.role == "assistant" }))
        run(chatId)
    }

    fun stop(chatId: String) {
        refs[chatId]?.cancel()
        jobs[chatId]?.cancel()
    }

    private fun run(chatId: String) {
        if (isBusy(chatId)) return
        val repo = AppGraph.chats
        val chat = repo.get(chatId) ?: return
        val model = AppGraph.providers.model(chat.modelKey)
        val provider = model?.let { AppGraph.providers.get(it.providerId) }
        val asstId = uid()
        val base = ChatMessage(asstId, "assistant", "", model = model?.name ?: "")
        if (model == null || provider == null) {
            val msg = if (AppGraph.providers.providers.isEmpty()) "Pehle Settings mein API key jodo." else "Upar se model chuno."
            repo.update(chat.copy(messages = chat.messages + base.copy(error = msg)))
            return
        }
        if (provider.apiKey.isBlank() && provider.type != ProviderType.OPENAI_COMPAT) {
            repo.update(chat.copy(messages = chat.messages + base.copy(error = "${provider.name} ki API key missing hai (Settings).")))
            return
        }
        val turns = mergeTurns(
            chat.messages
                .filter { it.error == null && (it.text.isNotBlank() || it.images.isNotEmpty()) }
                .map { Turn(it.role, it.text, if (it.role == "user") it.images else emptyList()) }
        )
        val lastPrompt = chat.messages.lastOrNull { it.role == "user" }?.text ?: ""
        repo.update(chat.copy(messages = chat.messages + base.copy(pending = true)), persist = false)
        busy[chatId] = true
        val ref = CallRef()
        refs[chatId] = ref

        jobs[chatId] = scope.launch {
            val text = StringBuilder()
            val reasoning = StringBuilder()
            val imgs = ArrayList<String>()
            var lastUi = 0L
            fun push(final: Boolean, error: String? = null, detail: String? = null) {
                val c = repo.get(chatId) ?: return
                // Never render huge inline base64 pictures as text while streaming.
                val shown = if (final) text.toString() else text.toString().replace(DATA_URL, "(image…)")
                val msgs = c.messages.map {
                    if (it.id == asstId) it.copy(
                        text = shown, reasoning = reasoning.toString(), images = imgs.toList(),
                        pending = !final, error = error, errorDetail = detail,
                    ) else it
                }
                repo.update(c.copy(messages = msgs, updated = System.currentTimeMillis()), persist = final)
            }
            try {
                ChatClient.stream(provider, model, chat.system, turns, ChatOptions(chat.temperature, chat.maxTokens), ref) { ev ->
                    withContext(Dispatchers.Main) {
                        when (ev) {
                            is ChatEvent.Text -> text.append(ev.t)
                            is ChatEvent.Reasoning -> reasoning.append(ev.t)
                            is ChatEvent.Image -> imgs.add(AppGraph.media.addImage(ev.data, ev.mime, lastPrompt, model.name).path)
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastUi > 70) {
                            lastUi = now
                            push(false)
                        }
                    }
                }
                extractInlineImages(text, imgs, lastPrompt, model.name, model.caps.imageOut)
                if (text.isEmpty() && imgs.isEmpty() && reasoning.isEmpty()) {
                    push(true, "Model ne khaali jawab diya. Dobara try karo ya doosra model chuno.", "Empty response")
                } else {
                    push(true)
                }
            } catch (e: CancellationException) {
                push(true, if (text.isEmpty()) "Rok diya." else null)
                throw e
            } catch (e: Exception) {
                if (!isActive) {
                    push(true, if (text.isEmpty()) "Rok diya." else null)
                } else {
                    val (friendly, raw) = Friendly.explain(e)
                    push(true, friendly, raw)
                }
            } finally {
                busy.remove(chatId)
                jobs.remove(chatId)
                refs.remove(chatId)
            }
        }
    }

    /** Gateways sometimes return pictures inside the text as markdown — save them as real images. */
    private suspend fun extractInlineImages(text: StringBuilder, imgs: MutableList<String>, prompt: String, model: String, imageModel: Boolean) {
        val s = text.toString()
        if (!s.contains("![")) return
        var changed = false
        var out = s
        for (m in MD_IMAGE.findAll(s)) {
            val url = m.groupValues[1]
            val isData = url.startsWith("data:image")
            if (!isData && !imageModel) continue
            val img = try {
                Media.decodeDataUrl(url) ?: if (url.startsWith("http")) {
                    val b = Http.bytes(url, emptyMap())
                    if (Media.isImage(b)) Media.sniffMime(b) to b else null
                } else null
            } catch (e: Exception) {
                null
            } ?: continue
            imgs.add(AppGraph.media.addImage(img.second, img.first, prompt, model).path)
            out = out.replace(m.value, "")
            changed = true
        }
        if (changed) {
            text.setLength(0)
            text.append(out.trim())
        }
    }

    companion object {
        private val DATA_URL = Regex("data:image/[a-zA-Z+.-]+;base64,[A-Za-z0-9+/=\\s]+")
        private val MD_IMAGE = Regex("!\\[[^\\]]*\\]\\(([^)\\s]+)\\)")
    }
}
