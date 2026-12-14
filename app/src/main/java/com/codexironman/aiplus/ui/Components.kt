@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.codexironman.aiplus.data.ModelInfo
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
        contentWindowInsets = WindowInsets.navigationBars,
        content = content,
    )
}

@Composable
fun CapIcons(c: Caps, size: Dp = 16.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (c.chat) Icon(Icons.Filled.ChatBubbleOutline, "chat", Modifier.size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.vision) Icon(Icons.Filled.Visibility, "vision", Modifier.size(size), tint = MaterialTheme.colorScheme.primary)
        if (c.imageOut) Icon(Icons.Filled.Brush, "image", Modifier.size(size), tint = Color(0xFFE91E63))
        if (c.videoOut) Icon(Icons.Filled.Movie, "video", Modifier.size(size), tint = Color(0xFFFF9800))
    }
}

@Composable
fun ModelButton(model: ModelInfo?, placeholder: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                model?.name ?: placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 230.dp),
            )
        },
        leadingIcon = { Icon(Icons.Filled.SmartToy, null, Modifier.size(18.dp)) },
        trailingIcon = { if (model != null) CapIcons(model.caps, 14.dp) else Icon(Icons.Filled.ArrowDropDown, null) },
    )
}

@Composable
fun ChoiceChips(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    display: (String) -> String = { it },
) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o ->
                FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(display(o)) })
            }
        }
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
fun CapsEditor(c: Caps, onChange: (Caps) -> Unit) {
    Column {
        CheckRow("💬 Chat (text)", c.chat) { onChange(c.copy(chat = it)) }
        CheckRow("👁 Vision (image samajhta hai)", c.vision) { onChange(c.copy(vision = it)) }
        CheckRow("🎨 Image banata hai", c.imageOut) { onChange(c.copy(imageOut = it)) }
        CheckRow("🎬 Video banata hai", c.videoOut) { onChange(c.copy(videoOut = it)) }
    }
}

@Composable
fun Thumb(path: String, modifier: Modifier, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = File(path), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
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
            ) {
                FilledTonalButton(onClick = {
                    val ok = Media.saveToGallery(ctx, File(path), Media.mimeOf(path))
                    toast(ctx, if (ok) "Gallery mein save ho gaya (Pictures/AIPlus)" else "Save nahi hua")
                }) { Text("Save") }
                FilledTonalButton(onClick = { Media.shareFile(ctx, File(path), Media.mimeOf(path)) }) { Text("Share") }
                actions.forEach { a ->
                    FilledTonalButton(onClick = {
                        onDismiss()
                        a.run()
                    }) { Text(a.label) }
                }
            }
        }
    }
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
                FilledTonalButton(onClick = {
                    val ok = Media.saveToGallery(ctx, File(path), "video/mp4")
                    toast(ctx, if (ok) "Gallery mein save (Movies/AIPlus)" else "Save nahi hua")
                }) { Text("Save") }
                FilledTonalButton(onClick = { Media.shareFile(ctx, File(path), "video/mp4") }) { Text("Share") }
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

@Composable
fun ErrorBox(msg: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp), modifier = modifier.fillMaxWidth()) {
        Text(msg, Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun InfoBox(msg: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp), modifier = modifier.fillMaxWidth()) {
        Text(msg, Modifier.padding(10.dp), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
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
    val link = MaterialTheme.colorScheme.primary.toArgb()
    val markwon = remember { AppGraph.markwon(ctx) }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            TextView(c).apply {
                textSize = 15.5f
                setLineSpacing(0f, 1.15f)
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
fun ElapsedText(start: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val s = ((now - start) / 1000).coerceAtLeast(0)
    Text("⏱ ${s / 60}:${"%02d".format(s % 60)}", style = MaterialTheme.typography.labelSmall)
}

@Composable
fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, action: UiAction? = null) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
