package com.codexironman.aiplus.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.jarr
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.uid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/** Everything the app generated (images + videos), newest first. Call from the main thread. */
class MediaRepo(ctx: Context) {
    private val dir = File(ctx.filesDir, "generated").apply { mkdirs() }
    private val index = File(ctx.filesDir, "media.json")

    val items = mutableStateListOf<MediaItem>()

    init {
        try {
            if (index.exists()) {
                JSONArray(index.readText()).objects().map { mediaFrom(it) }
                    .filter { File(it.path).exists() }
                    .forEach { items.add(it) }
            }
        } catch (e: Exception) {
        }
    }

    private suspend fun persist() {
        val text = jarr(items.map { it.toJson() }).toString()
        withContext(Dispatchers.IO) {
            try {
                index.writeText(text)
            } catch (e: Exception) {
            }
        }
    }

    suspend fun addImage(bytes: ByteArray, mime: String, prompt: String, model: String): MediaItem {
        val f = File(dir, "img_${System.currentTimeMillis()}_${uid().take(4)}.${Media.extForMime(mime)}")
        withContext(Dispatchers.IO) { f.writeBytes(bytes) }
        val item = MediaItem(uid(), "image", f.absolutePath, prompt, model, System.currentTimeMillis())
        items.add(0, item)
        persist()
        return item
    }

    fun newVideoFile(): File = File(dir, "vid_${System.currentTimeMillis()}_${uid().take(4)}.mp4")

    suspend fun addVideo(f: File, prompt: String, model: String): MediaItem {
        val item = MediaItem(uid(), "video", f.absolutePath, prompt, model, System.currentTimeMillis())
        items.add(0, item)
        persist()
        return item
    }

    suspend fun delete(item: MediaItem) {
        items.removeAll { it.id == item.id }
        withContext(Dispatchers.IO) { File(item.path).delete() }
        persist()
    }

    suspend fun deletePath(path: String) {
        items.firstOrNull { it.path == path }?.let { delete(it) }
    }

    suspend fun clearAll() {
        val paths = items.map { it.path }
        items.clear()
        withContext(Dispatchers.IO) { paths.forEach { File(it).delete() } }
        persist()
    }
}
