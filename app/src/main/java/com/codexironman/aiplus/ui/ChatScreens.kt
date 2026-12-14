@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.extractCode
import com.codexironman.aiplus.core.timeAgo
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.Chat
import com.codexironman.aiplus.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class QuickTool(val emoji: String, val title: String, val system: String)

val QUICK_TOOLS = listOf(
    QuickTool("🌐", "Translate", "You are a translator. Translate the user's text between Hindi and English (detect the direction yourself). Keep meaning, tone and formatting. Output only the translation."),
    QuickTool("📝", "Summary", "Summarize the user's text, document or image clearly in short bullet points. Reply in the user's language."),
    QuickTool("🔎", "Image → Text", "Extract ALL text from the user's image(s) exactly as written (keep Hindi in Devanagari), preserving line breaks and tables. Then give a one-line summary."),
    QuickTool("💻", "Code helper", "You are an expert software engineer (Android/Kotlin, Python, web, Git). Give complete, working code with short explanations. Use markdown code blocks."),
    QuickTool("🐞", "Error fix", "The user will paste an error, log or screenshot. Find the root cause and give exact step-by-step fix (commands/code)."),
    QuickTool("✉️", "Letter / Email", "Write formal letters, emails, office notes and applications in Hindi or English (as the user asks), in proper official format with subject line."),
    QuickTool("🧒", "Simple samjhao", "Explain anything in very simple Hinglish with real-life examples, short paragraphs."),
    QuickTool("🎨", "Prompt writer", "Turn the user's idea into detailed prompts for AI image and video generation (subject, style, lighting, camera, motion). Give 2 options."),
)

@Composable
fun ChatListScreen(nav: NavController) {
    val chats = AppGraph.chats.chats
    val noProviders = AppGraph.providers.providers.isEmpty()
    var confirmDelete by remember { mutableStateOf<Chat?>(null) }
    var q by remember { mutableStateOf("") }

    fun openNew(system: String = "", title: String = "New chat") {
        val c = AppGraph.chats.create(system = system, title = title)
        nav.navigate("chat/${c.id}")
    }

    ScreenScaffold(
        title = "AI Plus",
        actions = { IconButton(onClick = { nav.navigate("gallery") }) { Icon(Icons.Filled.PhotoLibrary, "Gallery") } },
        fab = {
            ExtendedFloatingActionButton(
                onClick = { openNew() },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("New chat") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            if (noProviders) {
                item {
                    ElevatedCard(Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("👋 Shuru karein", style = MaterialTheme.typography.titleMedium)
                            Text("Apna AI token / API key add karo (OpenAI, Gemini, Claude, OpenRouter, Grok ya koi bhi OpenAI-compatible).")
                            Button(onClick = { nav.navigate("settings") }) { Text("API key add karo") }
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("Quick tools", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QUICK_TOOLS.forEach { t ->
                            AssistChip(onClick = { openNew(t.system, "${t.emoji} ${t.title}") }, label = { Text("${t.emoji} ${t.title}") })
                        }
                    }
                }
            }
            if (chats.size > 6) {
                item {
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        placeholder = { Text("Chats search karo") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
            }
            val visible = chats.filter { q.isBlank() || it.title.contains(q, true) || it.messages.any { m -> m.text.contains(q, true) } }
            if (chats.isEmpty()) {
                item { EmptyState(Icons.Filled.Forum, "Koi chat nahi", "Neeche 'New chat' dabao ya upar koi quick tool chuno.") }
            }
            items(visible, key = { it.id }) { c ->
                val model = AppGraph.providers.model(c.modelKey)
                ListItem(
                    headlineContent = { Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            (c.messages.lastOrNull()?.text?.replace('\n', ' ')?.take(80) ?: "Khaali chat") +
                                (model?.let { "  ·  ${it.name}" } ?: ""),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.ChatBubbleOutline, null) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (AppGraph.engine.isBusy(c.id)) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(timeAgo(c.updated), style = MaterialTheme.typography.labelSmall)
                            IconButton(onClick = { confirmDelete = c }) { Icon(Icons.Filled.DeleteOutline, "Delete") }
                        }
                    },
                    modifier = Modifier.clickable { nav.navigate("chat/${c.id}") },
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    confirmDelete?.let { c ->
        ConfirmDialog("Chat delete karein?", c.title, onDismiss = { confirmDelete = null }) {
            AppGraph.chats.delete(c.id)
            confirmDelete = null
        }
    }
}

fun chatToMarkdown(c: Chat): String = buildString {
    append("# ").append(c.title).append("\n\n")
    c.messages.forEach { m ->
        append(if (m.role == "user") "**You:** " else "**AI (${m.model}):** ")
        append(m.text).append("\n\n")
    }
}

@Composable
fun ChatScreen(chatId: String, nav: NavController) {
    val ctx = LocalContext.current
    val repo = AppGraph.chats
    val chat = repo.get(chatId)
    if (chat == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val model = AppGraph.providers.model(chat.modelKey)
    val provider = model?.let { AppGraph.providers.get(it.providerId) }
    val busy = AppGraph.engine.isBusy(chatId)
    val scope = rememberCoroutineScope()

    var input by rememberSaveable(chatId) { mutableStateOf("") }
    val attachments = remember(chatId) { mutableStateListOf<String>() }
    var showPicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var viewImage by remember { mutableStateOf<String?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(chatId) {
        AppGraph.consumeDraft(chatId)?.let { (t, imgs) ->
            if (t.isNotBlank()) input = t
            attachments.addAll(imgs)
        }
        if (chat.modelKey.isBlank()) showPicker = true
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { Media.importImage(ctx, it)?.absolutePath } }
            attachments.addAll(files)
        }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) scope.launch {
            val path = withContext(Dispatchers.IO) { Media.importImage(ctx, Uri.fromFile(f))?.absolutePath }
            if (path != null) attachments.add(path)
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) input = if (input.isBlank()) text else "$input $text"
    }

    val canSee = model?.caps?.vision == true

    fun send() {
        if (busy) return
        val t = input.trim()
        if (t.isEmpty() && attachments.isEmpty()) return
        if (attachments.isNotEmpty() && !canSee) {
            toast(ctx, "Ye model image nahi samajhta — 👁 wala model chuno")
            return
        }
        AppGraph.engine.send(chatId, t, attachments.toList())
        input = ""
        attachments.clear()
    }

    ScreenScaffold(
        title = chat.title,
        subtitle = model?.let { "${it.name} · ${provider?.name ?: ""}" } ?: "Model chuno →",
        onTitleClick = { showRename = true },
        onBack = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { showPicker = true }) { Icon(Icons.Filled.SmartToy, "Model") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Chat settings (system prompt)") },
                        leadingIcon = { Icon(Icons.Filled.Tune, null) },
                        onClick = {
                            menu = false
                            showSettings = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share chat") },
                        leadingIcon = { Icon(Icons.Filled.Share, null) },
                        onClick = {
                            menu = false
                            Media.shareText(ctx, chatToMarkdown(chat))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Bolna band karo") },
                        leadingIcon = { Icon(Icons.Filled.VolumeOff, null) },
                        onClick = {
                            menu = false
                            AppGraph.stopSpeaking()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Messages clear karo") },
                        leadingIcon = { Icon(Icons.Filled.ClearAll, null) },
                        onClick = {
                            menu = false
                            if (!busy) repo.update(chat.copy(messages = emptyList()))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Chat delete karo") },
                        leadingIcon = { Icon(Icons.Filled.Delete, null) },
                        onClick = {
                            menu = false
                            AppGraph.engine.stop(chatId)
                            nav.popBackStack()
                            repo.delete(chatId)
                        },
                    )
                }
            }
        },
        bottomBar = {
            InputBar(
                input = input,
                onInput = { input = it },
                attachments = attachments,
                onRemove = { attachments.remove(it) },
                busy = busy,
                canSee = canSee,
                onAttach = {
                    if (canSee) pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    else toast(ctx, "Is model mein image support nahi (👁 wala model chuno)")
                },
                onCamera = {
                    if (canSee) {
                        try {
                            val f = Media.newCameraFile(ctx)
                            cameraFile = f
                            takePicture.launch(Media.uriFor(ctx, f))
                        } catch (e: Exception) {
                            toast(ctx, "Camera nahi khula")
                        }
                    } else toast(ctx, "Is model mein image support nahi (👁 wala model chuno)")
                },
                onMic = {
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye…")
                    try {
                        speech.launch(i)
                    } catch (e: ActivityNotFoundException) {
                        toast(ctx, "Voice input is phone par available nahi")
                    }
                },
                onSend = { send() },
                onStop = { AppGraph.engine.stop(chatId) },
                onView = { viewImage = it },
            )
        },
    ) { pad ->
        val msgs = chat.messages
        if (msgs.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).padding(24.dp), verticalArrangement = Arrangement.Center) {
                EmptyState(
                    Icons.Filled.AutoAwesome,
                    model?.name ?: "Model chuno",
                    when {
                        model == null -> "Upar 🤖 button se model chuno."
                        model.caps.imageOut -> "Ye model chat mein images bhi bana sakta hai. Kuch bhi poochho!"
                        model.caps.vision -> "Image attach karke bhi pooch sakte ho (📷 / 🖼)."
                        else -> "Kuch bhi poochho. 🎤 se bol bhi sakte ho."
                    } + if (chat.system.isNotBlank()) "\n\nRole: ${chat.system.take(120)}" else "",
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = pad) {
                val reversed = msgs.asReversed()
                items(reversed, key = { it.id }) { m ->
                    MessageItem(
                        m = m,
                        isLast = m.id == msgs.last().id,
                        busy = busy,
                        onRetry = { AppGraph.engine.regenerate(chatId) },
                        onView = { viewImage = it },
                    )
                }
            }
        }
    }

    if (showPicker) {
        ModelPickerDialog(
            title = "Chat model",
            filter = { it.chat },
            onDismiss = { showPicker = false },
            onPick = { m ->
                repo.update(chat.copy(modelKey = m.key))
                AppGraph.settings["chatModel"] = m.key
                showPicker = false
            },
            onOpenSettings = {
                showPicker = false
                nav.navigate("settings")
            },
        )
    }
    if (showSettings) {
        ChatSettingsDialog(chat, onDismiss = { showSettings = false }) {
            repo.update(it)
            showSettings = false
        }
    }
    if (showRename) {
        TextInputDialog("Chat ka naam", initial = chat.title, label = "Title", onDismiss = { showRename = false }) {
            repo.update(chat.copy(title = it.trim()))
            showRename = false
        }
    }
    viewImage?.let { path ->
        ImageViewer(
            path, onDismiss = { viewImage = null },
            actions = listOf(
                UiAction("Edit (Image Studio)") {
                    AppGraph.imageStudio.inputs.add(path)
                    nav.navigate("image")
                },
                UiAction("Video banao") {
                    AppGraph.videoStudio.image = path
                    nav.navigate("video")
                },
                UiAction("Chat mein lagao") { if (!attachments.contains(path)) attachments.add(path) },
            ),
        )
    }
}

@Composable
private fun InputBar(
    input: String,
    onInput: (String) -> Unit,
    attachments: List<String>,
    onRemove: (String) -> Unit,
    busy: Boolean,
    canSee: Boolean,
    onAttach: () -> Unit,
    onCamera: () -> Unit,
    onMic: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onView: (String) -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            if (attachments.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) {
                    items(attachments) { a ->
                        Thumb(a, Modifier.size(64.dp), onClick = { onView(a) }, onRemove = { onRemove(a) })
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                val tint = if (canSee) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                IconButton(onClick = onAttach) { Icon(Icons.Filled.AddPhotoAlternate, "Image", tint = tint) }
                IconButton(onClick = onCamera) { Icon(Icons.Filled.PhotoCamera, "Camera", tint = tint) }
                OutlinedTextField(
                    value = input,
                    onValueChange = onInput,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message likho…") },
                    maxLines = 6,
                    shape = RoundedCornerShape(22.dp),
                )
                when {
                    busy -> IconButton(onClick = onStop) { Icon(Icons.Filled.StopCircle, "Stop", tint = MaterialTheme.colorScheme.error) }
                    input.isBlank() && attachments.isEmpty() -> IconButton(onClick = onMic) { Icon(Icons.Filled.Mic, "Voice") }
                    else -> IconButton(onClick = onSend) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageItem(m: ChatMessage, isLast: Boolean, busy: Boolean, onRetry: () -> Unit, onView: (String) -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    if (m.role == "user") {
        Column(
            Modifier.fillMaxWidth().padding(start = 48.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.End,
        ) {
            if (m.images.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    m.images.forEach { p -> Thumb(p, Modifier.size(90.dp), onClick = { onView(p) }) }
                }
            }
            if (m.text.isNotBlank()) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp)) {
                    SelectionContainer {
                        Text(m.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
        return
    }

    var showThinking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text(m.model.ifBlank { "AI" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (m.reasoning.isNotBlank()) {
            TextButton(onClick = { showThinking = !showThinking }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showThinking) "🧠 Thinking ▲" else "🧠 Thinking ▼", style = MaterialTheme.typography.labelMedium)
            }
            if (showThinking) {
                Text(m.reasoning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (m.text.isNotBlank()) {
            MarkdownText(m.text, Modifier.fillMaxWidth())
        } else if (m.pending) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Soch raha hai…", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (m.images.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                m.images.forEach { p -> Thumb(p, Modifier.size(170.dp), onClick = { onView(p) }) }
            }
        }
        m.error?.let { ErrorBox(it, Modifier.padding(top = 4.dp)) }
        if (!m.pending) {
            Row {
                if (m.text.isNotBlank()) {
                    IconButton(onClick = {
                        clip.setText(AnnotatedString(m.text))
                        toast(ctx, "Copied")
                    }) { Icon(Icons.Filled.ContentCopy, "Copy", Modifier.size(18.dp)) }
                    if (m.text.contains("```")) {
                        IconButton(onClick = {
                            clip.setText(AnnotatedString(extractCode(m.text)))
                            toast(ctx, "Code copied")
                        }) { Icon(Icons.Filled.Code, "Copy code", Modifier.size(18.dp)) }
                    }
                    IconButton(onClick = { AppGraph.speak(m.text) }) { Icon(Icons.Filled.VolumeUp, "Read aloud", Modifier.size(18.dp)) }
                    IconButton(onClick = { Media.shareText(ctx, m.text) }) { Icon(Icons.Filled.Share, "Share", Modifier.size(18.dp)) }
                }
                if (isLast && !busy) {
                    IconButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, "Regenerate", Modifier.size(18.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ChatSettingsDialog(chat: Chat, onDismiss: () -> Unit, onSave: (Chat) -> Unit) {
    var system by remember { mutableStateOf(chat.system) }
    var useTemp by remember { mutableStateOf(chat.temperature != null) }
    var temp by remember { mutableFloatStateOf(chat.temperature ?: 0.7f) }
    var maxTok by remember { mutableStateOf(chat.maxTokens?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chat settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = system, onValueChange = { system = it },
                    label = { Text("System prompt (AI ka role / instructions)") },
                    minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                )
                CheckRow("Custom temperature", useTemp) { useTemp = it }
                if (useTemp) {
                    Text("Temperature: ${"%.1f".format(temp)} (kam = seedha, zyada = creative)")
                    Slider(value = temp, onValueChange = { temp = it }, valueRange = 0f..2f, steps = 19)
                }
                OutlinedTextField(
                    value = maxTok, onValueChange = { v -> maxTok = v.filter { it.isDigit() } },
                    label = { Text("Max output tokens (khaali = default)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(chat.copy(system = system, temperature = if (useTemp) temp else null, maxTokens = maxTok.toIntOrNull()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
