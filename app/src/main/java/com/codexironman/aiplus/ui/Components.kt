@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.Caps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

data class UiAction(val label: String, val run: () -> Unit)

@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val mod = if (onTitleClick != null) Modifier.clickable { onTitleClick() } else Modifier
                    Column(mod) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        if (subtitle != null) {
                            Text(
                                subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
                actions = actions,
            )
        },
        floatingActionButton = fab,
        bottomBar = bottomBar,
        content = content,
    )
}

/** "Model name ▾" button for top bars (like ChatGPT). */
@Composable
fun ModelTitle(text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 230.dp),
        )
        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CircleIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc) }
}

@Composable
fun SendButton(busy: Boolean, enabled: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    val active = busy || enabled
    val bg = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(bg).clickable(enabled = active) { if (busy) onStop() else onSend() },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(3.dp)))
        else Icon(Icons.Filled.ArrowUpward, "Send", tint = MaterialTheme.colorScheme.surface)
    }
}

/** The rounded message box at the bottom (chat, image and video screens share it). */
@Composable
fun PromptBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    busy: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    attachments: List<String> = emptyList(),
    onRemoveAttachment: (String) -> Unit = {},
    onViewAttachment: (String) -> Unit = {},
    onPickGallery: (() -> Unit)? = null,
    onCamera: (() -> Unit)? = null,
    onMic: (() -> Unit)? = null,
    topContent: (@Composable () -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)
        ) {
            topContent?.invoke()
            if (attachments.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    items(attachments) { a ->
                        Thumb(a, Modifier.size(64.dp), onClick = { onViewAttachment(a) }, onRemove = { onRemoveAttachment(a) })
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                if (onPickGallery != null || onCamera != null) {
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        CircleIconButton(Icons.Filled.Add, "Photo jodo") { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (onPickGallery != null) {
                                DropdownMenuItem(
                                    text = { Text("Photo") },
                                    leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                    onClick = {
                                        menu = false
                                        onPickGallery()
                                    },
                                )
                            }
                            if (onCamera != null) {
                                DropdownMenuItem(
                                    text = { Text("Camera") },
                                    leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) },
                                    onClick = {
                                        menu = false
                                        onCamera()
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
                        Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
                            if (value.isEmpty()) {
                                Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            }
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                                maxLines = 6,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (onMic != null && value.isEmpty() && !busy) {
                            IconButton(onClick = onMic, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Mic, "Bol ke likho", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                SendButton(busy = busy, enabled = value.isNotBlank() || attachments.isNotEmpty(), onSend = onSend, onStop = onStop)
            }
        }
    }
}

/** Small horizontally scrolling row of choice chips. */
@Composable
fun OptionRow(label: String?, options: List<String>, selected: String, onSelect: (String) -> Unit, display: (String) -> String = { it }) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        options.forEach { o ->
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(display(o)) })
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 14.dp, bottom = 4.dp),
    )
}

@Composable
fun CapIcons(c: Caps, size: Dp = 15.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = MaterialTheme.colorScheme.onSurfaceVariant
        if (c.vision) Icon(Icons.Filled.Visibility, "vision", Modifier.size(size), tint = tint)
        if (c.imageOut) Icon(Icons.Filled.Brush, "image", Modifier.size(size), tint = tint)
        if (c.videoOut) Icon(Icons.Filled.Movie, "video", Modifier.size(size), tint = tint)
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
fun CapsEditor(c: Caps, onChange: (Caps) -> Unit) {
    Column {
        CheckRow("Chat (text)", c.chat) { onChange(c.copy(chat = it)) }
        CheckRow("Photo samajhta hai (vision)", c.vision) { onChange(c.copy(vision = it)) }
        CheckRow("Image banata hai", c.imageOut) { onChange(c.copy(imageOut = it)) }
        CheckRow("Video banata hai", c.videoOut) { onChange(c.copy(videoOut = it)) }
    }
}

@Composable
fun Thumb(path: String, modifier: Modifier, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)
    ) {
        AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (onRemove != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape)
                    .background(Color(0x99000000)).clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, "remove", tint = Color.White, modifier = Modifier.size(14.dp)) }
        }
    }
}

@Composable
fun ImageViewer(path: String, onDismiss: () -> Unit, actions: List<UiAction> = emptyList()) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = File(path), contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Close, "close", tint = Color.White)
            }
            FlowRow(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ViewerButton("Save") {
                    val ok = Media.saveToGallery(ctx, File(path), Media.mimeOf(path))
                    toast(ctx, if (ok) "Gallery mein save ho gaya" else "Save nahi hua")
                }
                ViewerButton("Share") { Media.shareFile(ctx, File(path), Media.mimeOf(path)) }
                actions.forEach { a ->
                    ViewerButton(a.label) {
                        onDismiss()
                        a.run()
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F2F2F), contentColor = Color.White),
    ) { Text(label) }
}

@Composable
fun VideoViewer(path: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { c ->
                    VideoView(c).apply {
                        val mc = MediaController(c)
                        mc.setAnchorView(this)
                        setMediaController(mc)
                        setVideoPath(path)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Close, "close", tint = Color.White)
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ViewerButton("Save") {
                    val ok = Media.saveToGallery(ctx, File(path), "video/mp4")
                    toast(ctx, if (ok) "Gallery mein save ho gaya" else "Save nahi hua")
                }
                ViewerButton("Share") { Media.shareFile(ctx, File(path), "video/mp4") }
            }
        }
    }
}

@Composable
fun VideoThumb(path: String, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                ThumbnailUtils.createVideoThumbnail(File(path), android.util.Size(640, 360), null)
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Icon(Icons.Filled.PlayCircleFilled, "play", tint = Color.White, modifier = Modifier.size(52.dp))
    }
}

/** Friendly error with optional raw details and actions. */
@Composable
fun ErrorCard(message: String, detail: String? = null, onRetry: (() -> Unit)? = null, extra: UiAction? = null, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            if (!detail.isNullOrBlank() && detail != message) {
                Text(
                    if (open) "Details chhupao" else "Details",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.clickable { open = !open }.padding(vertical = 6.dp),
                )
                if (open) {
                    SelectionContainer {
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            Row {
                if (onRetry != null) TextButton(onClick = onRetry) { Text("Dobara try") }
                if (extra != null) TextButton(onClick = extra.run) { Text(extra.label) }
            }
        }
    }
}

@Composable
fun ErrorBox(msg: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Text(msg, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun InfoBox(msg: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Text(msg, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 4.dp),
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    label: String = "",
    multiline: Boolean = false,
    confirm: String = "OK",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = v, onValueChange = { v = it }, label = { Text(label) },
                singleLine = !multiline, minLines = if (multiline) 3 else 1, maxLines = if (multiline) 8 else 1,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(v) }, enabled = v.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Haan", onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Nahi") } },
    )
}

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val link = Color(0xFF2F80ED).toArgb()
    val markwon = remember { AppGraph.markwon(ctx) }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            TextView(c).apply {
                textSize = 16f
                setLineSpacing(0f, 1.2f)
                setTextIsSelectable(true)
            }
        },
        update = { tv ->
            tv.setTextColor(color)
            tv.setLinkTextColor(link)
            markwon.setMarkdown(tv, text)
        },
    )
}

@Composable
fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    val a by t.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "alpha",
    )
    Box(
        Modifier.padding(vertical = 10.dp).size(13.dp).graphicsLayer(alpha = a)
            .background(MaterialTheme.colorScheme.onSurface, CircleShape)
    )
}

@Composable
fun ElapsedText(start: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val s = ((now - start) / 1000).coerceAtLeast(0)
    Text("${s / 60}:${"%02d".format(s % 60)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmptyState(icon: ImageVector?, title: String, text: String, action: UiAction? = null) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) Button(onClick = action.run) { Text(action.label) }
    }
}

@Composable
fun ScrollColumn(pad: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}
