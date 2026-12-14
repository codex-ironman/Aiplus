@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.ai.Friendly
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.extractCode
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.Chat
import com.codexironman.aiplus.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The home screen: ChatGPT-style chat with a side drawer. */
@Composable
fun MainScreen(nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var chatId by rememberSaveable { mutableStateOf<String?>(null) }

    val pending = AppGraph.openChatId
    LaunchedEffect(pending) {
        if (pending != null) {
            chatId = pending
            AppGraph.openChatId = null
            drawer.close()
        }
    }

    val chat = chatId?.let { AppGraph.chats.get(it) }
    val modelKey = chat?.modelKey?.takeIf { it.isNotBlank() } ?: AppGraph.resolveModelKey("chat")
    val model = AppGraph.providers.model(modelKey)
    val noKeys = AppGraph.providers.providers.none { it.type != com.codexironman.aiplus.data.ProviderType.POLLINATIONS }
    val busy = chatId?.let { AppGraph.engine.isBusy(it) } ?: false

    var input by rememberSaveable { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<String>() }
    var showModels by remember { mutableStateOf(false) }
    var viewImage by remember { mutableStateOf<String?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var renameChat by remember { mutableStateOf<Chat?>(null) }
    var deleteChat by remember { mutableStateOf<Chat?>(null) }

    LaunchedEffect(chatId) {
        val id = chatId ?: return@LaunchedEffect
        AppGraph.consumeDraft(id)?.let { (t, imgs) ->
            if (t.isNotBlank()) input = t
            attachments.addAll(imgs)
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            attachments.addAll(withContext(Dispatchers.IO) { uris.mapNotNull { Media.importImage(ctx, it)?.absolutePath } })
        }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) scope.launch {
            withContext(Dispatchers.IO) { Media.importImage(ctx, Uri.fromFile(f))?.absolutePath }?.let { attachments.add(it) }
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) input = if (input.isBlank()) text else "$input $text"
    }

    val canSee = model?.caps?.vision == true

    fun newChat() {
        chatId = null
        input = ""
        attachments.clear()
    }

    fun send() {
        val t = input.trim()
        if (busy || (t.isEmpty() && attachments.isEmpty())) return
        if (model == null) {
            if (noKeys) nav.navigate("settings") else showModels = true
            return
        }
        if (attachments.isNotEmpty() && !canSee) {
            toast(ctx, "Ye model photo nahi samajhta — upar se doosra model chuno")
            return
        }
        val existing = chatId?.let { AppGraph.chats.get(it) }
        if (existing != null && existing.modelKey != modelKey) AppGraph.chats.update(existing.copy(modelKey = modelKey))
        val id = existing?.id ?: AppGraph.chats.create(modelKey = modelKey).id.also { chatId = it }
        if (AppGraph.settings["chatModel"] != modelKey) AppGraph.settings["chatModel"] = modelKey
        AppGraph.engine.send(id, t, attachments.toList())
        input = ""
        attachments.clear()
    }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && chatId != null) { newChat() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            AppDrawer(
                currentChatId = chatId,
                onNewChat = {
                    newChat()
                    scope.launch { drawer.close() }
                },
                onOpenChat = { id ->
                    chatId = id
                    input = ""
                    attachments.clear()
                    scope.launch { drawer.close() }
                },
                onNavigate = { route ->
                    scope.launch { drawer.close() }
                    nav.navigate(route)
                },
                onRename = { renameChat = it },
                onDelete = { deleteChat = it },
            )
        },
    ) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, "Menu") }
                    },
                    title = {
                        ModelTitle(model?.name ?: if (noKeys) "AI Plus" else "Model chuno") {
                            if (noKeys) nav.navigate("settings") else showModels = true
                        }
                    },
                    actions = {
                        IconButton(onClick = { newChat() }) { Icon(Icons.Outlined.Edit, "New chat") }
                    },
                )
            },
            bottomBar = {
                PromptBar(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "Message likho…",
                    busy = busy,
                    onSend = { send() },
                    onStop = { chatId?.let { AppGraph.engine.stop(it) } },
                    attachments = attachments,
                    onRemoveAttachment = { attachments.remove(it) },
                    onViewAttachment = { viewImage = it },
                    onPickGallery = {
                        if (canSee) pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        else toast(ctx, "Ye model photo nahi samajhta — upar se doosra model chuno")
                    },
                    onCamera = {
                        if (!canSee) {
                            toast(ctx, "Ye model photo nahi samajhta — upar se doosra model chuno")
                        } else {
                            try {
                                val f = Media.newCameraFile(ctx)
                                cameraFile = f
                                takePicture.launch(Media.uriFor(ctx, f))
                            } catch (e: Exception) {
                                toast(ctx, "Camera nahi khula")
                            }
                        }
                    },
                    onMic = {
                        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        try {
                            speech.launch(i)
                        } catch (e: ActivityNotFoundException) {
                            toast(ctx, "Voice input is phone par nahi hai")
                        }
                    },
                )
            },
        ) { pad ->
            val msgs = chat?.messages ?: emptyList()
            if (msgs.isEmpty()) {
                Welcome(pad, noKeys, model?.caps?.vision == true) { nav.navigate("settings") }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 8.dp),
                ) {
                    val reversed = msgs.asReversed()
                    val lastId = msgs.last().id
                    items(reversed, key = { it.id }) { m ->
                        if (m.role == "user") {
                            UserMessage(m) { viewImage = it }
                        } else {
                            AssistantMessage(
                                m = m,
                                isLast = m.id == lastId,
                                busy = busy,
                                onRetry = { chatId?.let { AppGraph.engine.regenerate(it) } },
                                onView = { viewImage = it },
                                onChangeModel = { showModels = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showModels) {
        ModelSheet(
            kind = ModelKind.CHAT,
            currentKey = modelKey,
            onDismiss = { showModels = false },
            onPick = { m ->
                chat?.let { AppGraph.chats.update(it.copy(modelKey = m.key)) }
                AppGraph.settings["chatModel"] = m.key
                showModels = false
            },
            onManageKeys = {
                showModels = false
                nav.navigate("settings")
            },
        )
    }
    renameChat?.let { c ->
        TextInputDialog("Chat ka naam", initial = c.title, label = "Naam", onDismiss = { renameChat = null }) {
            AppGraph.chats.update(c.copy(title = it.trim()))
            renameChat = null
        }
    }
    deleteChat?.let { c ->
        ConfirmDialog("Chat delete karein?", c.title, onDismiss = { deleteChat = null }) {
            AppGraph.engine.stop(c.id)
            if (chatId == c.id) newChat()
            AppGraph.chats.delete(c.id)
            deleteChat = null
        }
    }
    viewImage?.let { path ->
        ImageViewer(
            path, onDismiss = { viewImage = null },
            actions = listOf(
                UiAction("Edit karo") {
                    if (!AppGraph.imageStudio.inputs.contains(path)) AppGraph.imageStudio.inputs.add(path)
                    nav.navigate("image")
                },
                UiAction("Video banao") {
                    AppGraph.videoStudio.image = path
                    nav.navigate("video")
                },
            ),
        )
    }
}

@Composable
private fun Welcome(pad: PaddingValues, noKeys: Boolean, canSee: Boolean, onAddKey: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(pad).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (noKeys) {
            Text("AI Plus", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(10.dp))
            Text(
                "Shuru karne ke liye apni AI key jodo — Gemini, OpenAI, OpenRouter ya koi bhi.",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            Button(onClick = onAddKey) { Text("API key jodo") }
        } else {
            Text("Kaise madad karun?", style = MaterialTheme.typography.headlineSmall)
            if (canSee) {
                Spacer(Modifier.height(8.dp))
                Text("+ se photo bhi bhej sakte ho", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun UserMessage(m: ChatMessage, onView: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = 56.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        if (m.images.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                m.images.forEach { p -> Thumb(p, Modifier.size(110.dp), onClick = { onView(p) }) }
            }
        }
        if (m.text.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(22.dp)) {
                SelectionContainer {
                    Text(m.text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    m: ChatMessage,
    isLast: Boolean,
    busy: Boolean,
    onRetry: () -> Unit,
    onView: (String) -> Unit,
    onChangeModel: () -> Unit,
) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var showThinking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (m.reasoning.isNotBlank()) {
            Text(
                if (showThinking) "Soch ▴" else "Soch ▾",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showThinking = !showThinking }.padding(vertical = 4.dp),
            )
            if (showThinking) {
                Text(m.reasoning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (m.text.isNotBlank()) MarkdownText(m.text, Modifier.fillMaxWidth())
        else if (m.pending) TypingDots()
        if (m.images.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                m.images.forEach { p -> Thumb(p, Modifier.size(200.dp), onClick = { onView(p) }) }
            }
        }
        m.error?.let { err ->
            val detail = m.errorDetail
            ErrorCard(
                message = err,
                detail = detail,
                onRetry = if (isLast && !busy) onRetry else null,
                extra = if (detail != null && Friendly.isModelProblem(detail)) UiAction("Model badlo", onChangeModel) else null,
            )
        }
        if (!m.pending && m.text.isNotBlank()) {
            Row(Modifier.offset(x = (-10).dp)) {
                SmallAction(Icons.Outlined.ContentCopy, "Copy") {
                    clip.setText(AnnotatedString(m.text))
                    toast(ctx, "Copy ho gaya")
                }
                if (m.text.contains("```")) {
                    SmallAction(Icons.Outlined.Code, "Code copy") {
                        clip.setText(AnnotatedString(extractCode(m.text)))
                        toast(ctx, "Code copy ho gaya")
                    }
                }
                SmallAction(Icons.Outlined.VolumeUp, "Sunao") { AppGraph.speak(m.text) }
                SmallAction(Icons.Outlined.Share, "Share") { Media.shareText(ctx, m.text) }
                if (isLast && !busy) SmallAction(Icons.Outlined.Refresh, "Dobara") { onRetry() }
            }
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        Icon(icon, desc, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AppDrawer(
    currentChatId: String?,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onRename: (Chat) -> Unit,
    onDelete: (Chat) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val chats = AppGraph.chats.chats
        .filter { it.messages.isNotEmpty() }
        .filter { q.isBlank() || it.title.contains(q, true) }
        .sortedByDescending { it.updated }
    ModalDrawerSheet(Modifier.width(310.dp)) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp)) {
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp)) {
                        if (q.isEmpty()) Text("Chats dhoondo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.foundation.text.BasicTextField(
                            value = q, onValueChange = { q = it }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            DrawerRow(Icons.Outlined.Edit, "New chat", onNewChat)
            DrawerRow(Icons.Outlined.Image, "Images banao") { onNavigate("image") }
            DrawerRow(Icons.Outlined.Movie, "Video banao") { onNavigate("video") }
            DrawerRow(Icons.Outlined.Code, "GitHub") { onNavigate("github") }
            DrawerRow(Icons.Outlined.PhotoLibrary, "Gallery") { onNavigate("gallery") }
            SectionLabel("Chats", Modifier.padding(start = 12.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (chats.isEmpty()) {
                    item { Text("Abhi koi chat nahi", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(chats, key = { it.id }) { c ->
                    ChatRow(c, c.id == currentChatId, onClick = { onOpenChat(c.id) }, onRename = { onRename(c) }, onDelete = { onDelete(c) })
                }
            }
            HorizontalDivider()
            DrawerRow(Icons.Outlined.Settings, "Settings") { onNavigate("settings") }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun DrawerRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ChatRow(c: Chat, selected: Boolean, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val bg = if (selected) MaterialTheme.colorScheme.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent
    Surface(color = bg, shape = RoundedCornerShape(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(c.title, Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (AppGraph.engine.isBusy(c.id)) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreHoriz, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Naam badlo") }, onClick = {
                        menu = false
                        onRename()
                    })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = {
                        menu = false
                        onDelete()
                    })
                }
            }
        }
    }
}
