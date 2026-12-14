package com.codexironman.aiplus

import android.app.Application
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.codexironman.aiplus.ai.ChatEngine
import com.codexironman.aiplus.ai.ImageStudioState
import com.codexironman.aiplus.ai.VideoJobManager
import com.codexironman.aiplus.ai.VideoStudioState
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.SecureStore
import com.codexironman.aiplus.data.ChatRepo
import com.codexironman.aiplus.data.MediaRepo
import com.codexironman.aiplus.data.ProviderRepo
import com.codexironman.aiplus.data.SettingsRepo
import com.codexironman.aiplus.github.GitHubState
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.linkify.LinkifyPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class AiPlusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}

/** App-wide singletons (simple manual DI). Everything with UI state lives on the main thread. */
object AppGraph {
    lateinit var app: Application
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var secure: SecureStore
        private set
    lateinit var settings: SettingsRepo
        private set
    lateinit var providers: ProviderRepo
        private set
    lateinit var chats: ChatRepo
        private set
    lateinit var media: MediaRepo
        private set
    lateinit var videos: VideoJobManager
        private set
    lateinit var engine: ChatEngine
        private set
    lateinit var github: GitHubState
        private set

    val imageStudio = ImageStudioState()
    val videoStudio = VideoStudioState()

    /** Text/images to pre-fill a chat input (from share sheet, GitHub "Ask AI"...). */
    val drafts = HashMap<String, Pair<String, List<String>>>()

    /** Route the UI should open next (set from outside Compose). */
    var navRequest by mutableStateOf<String?>(null)

    private var markwonInst: Markwon? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    fun init(a: Application) {
        app = a
        secure = SecureStore()
        settings = SettingsRepo(a)
        providers = ProviderRepo(a, secure)
        chats = ChatRepo(a) { settings["chatModel"] }
        media = MediaRepo(a)
        videos = VideoJobManager(a, scope)
        engine = ChatEngine(scope)
        github = GitHubState(a, secure)
        videos.resume()
    }

    fun consumeDraft(chatId: String): Pair<String, List<String>>? = drafts.remove(chatId)

    fun receiveShare(text: String, uris: List<Uri>) {
        scope.launch {
            val imgs = withContext(Dispatchers.IO) { uris.mapNotNull { Media.importImage(app, it)?.absolutePath } }
            val chat = chats.create()
            drafts[chat.id] = text to imgs
            navRequest = "chat/${chat.id}"
        }
    }

    fun markwon(ctx: Context): Markwon {
        markwonInst?.let { return it }
        val m = Markwon.builder(ctx.applicationContext)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(ctx.applicationContext))
            .usePlugin(LinkifyPlugin.create())
            .usePlugin(object : AbstractMarkwonPlugin() {
                override fun configureTheme(builder: MarkwonTheme.Builder) {
                    builder.codeBackgroundColor(0x33888888)
                        .codeBlockBackgroundColor(0x22888888)
                        .codeTypeface(Typeface.MONOSPACE)
                        .codeBlockTypeface(Typeface.MONOSPACE)
                }
            })
            .build()
        markwonInst = m
        return m
    }

    fun speak(text: String) {
        val clean = text
            .replace(Regex("```[\\s\\S]*?```"), " (code) ")
            .replace(Regex("[*#`>_~|]"), " ")
        val hindi = clean.any { it in 'ऀ'..'ॿ' }
        val t = tts
        if (t != null && ttsReady) {
            speakNow(t, clean, hindi)
            return
        }
        tts = TextToSpeech(app) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            val engine = tts
            if (ttsReady && engine != null) speakNow(engine, clean, hindi)
        }
    }

    private fun speakNow(t: TextToSpeech, text: String, hindi: Boolean) {
        try {
            t.language = if (hindi) Locale("hi", "IN") else Locale.getDefault()
        } catch (e: Exception) {
        }
        t.stop()
        text.chunked(3500).forEachIndexed { i, c ->
            t.speak(c, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "u$i")
        }
    }

    fun stopSpeaking() {
        tts?.stop()
    }
}
