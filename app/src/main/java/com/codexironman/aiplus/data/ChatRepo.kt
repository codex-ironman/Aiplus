package com.codexironman.aiplus.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.codexironman.aiplus.core.uid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** Chats are stored one JSON file per chat (images are file paths, not base64). */
class ChatRepo(ctx: Context, private val defaultModel: () -> String) {
    private val dir = File(ctx.filesDir, "chats").apply { mkdirs() }
    private val io = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())

    val chats = mutableStateListOf<Chat>()

    init {
        val list = dir.listFiles()?.filter { it.extension == "json" }?.mapNotNull { f ->
            try {
                chatFrom(JSONObject(f.readText()))
            } catch (e: Exception) {
                null
            }
        } ?: emptyList()
        chats.addAll(list.sortedByDescending { it.updated })
    }

    fun get(id: String): Chat? = chats.firstOrNull { it.id == id }

    fun create(system: String = "", title: String = NEW_TITLE, modelKey: String = defaultModel()): Chat {
        val c = Chat(uid(), title, modelKey, system)
        chats.add(0, c)
        save(c)
        return c
    }

    /** Replaces the chat in memory; writes to disk when [persist] is true. */
    fun update(c: Chat, persist: Boolean = true) {
        val i = chats.indexOfFirst { it.id == c.id }
        if (i >= 0) chats[i] = c else chats.add(0, c)
        if (persist) save(c)
    }

    private fun save(c: Chat) {
        val text = c.toJson().toString()
        io.launch {
            try {
                File(dir, "${c.id}.json").writeText(text)
            } catch (e: Exception) {
            }
        }
    }

    fun delete(id: String) {
        chats.removeAll { it.id == id }
        io.launch { File(dir, "$id.json").delete() }
    }

    fun clearAll() {
        val ids = chats.map { it.id }
        chats.clear()
        io.launch { ids.forEach { File(dir, "$it.json").delete() } }
    }

    companion object {
        const val NEW_TITLE = "New chat"
    }
}
