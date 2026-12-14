@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.ai.VideoClient
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.timeAgo
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.MediaItem
import com.codexironman.aiplus.data.ProviderType
import com.codexironman.aiplus.data.VideoJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun AddImageTile(onGallery: () -> Unit, onCamera: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)).clickable(onClick = onGallery),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.AddPhotoAlternate, "Gallery") }
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)).clickable(onClick = onCamera),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.PhotoCamera, "Camera") }
    }
}

// ============================ IMAGE STUDIO ============================

@Composable
fun ImageStudioScreen(nav: NavController) {
    val ctx = LocalContext.current
    val st = AppGraph.imageStudio
    val settings = AppGraph.settings
    val model = AppGraph.providers.model(settings["imageModel"])
    val provider = model?.let { AppGraph.providers.get(it.providerId) }
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<String?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            st.inputs.addAll(withContext(Dispatchers.IO) { uris.mapNotNull { Media.importImage(ctx, it, 2048)?.absolutePath } })
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) scope.launch {
            withContext(Dispatchers.IO) { Media.importImage(ctx, Uri.fromFile(f), 2048)?.absolutePath }?.let { st.inputs.add(it) }
        }
    }
    val images = AppGraph.media.items.filter { it.type == "image" }
    val isOpenAi = provider?.type == ProviderType.OPENAI || provider?.type == ProviderType.OPENAI_COMPAT

    ScreenScaffold(
        title = "Image Studio",
        actions = { IconButton(onClick = { nav.navigate("gallery") }) { Icon(Icons.Filled.PhotoLibrary, "Gallery") } },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp,
                top = pad.calculateTopPadding() + 6.dp, bottom = pad.calculateBottomPadding() + 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModelButton(model, "Image model chuno 🎨") { picker = true }
                    OutlinedTextField(
                        value = st.prompt, onValueChange = { st.prompt = it },
                        label = { Text("Kya banana hai? (Hindi/English)") },
                        minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { st.enhance { toast(ctx, it) } }, enabled = !st.enhancing && st.prompt.isNotBlank()) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (st.enhancing) "Behtar ho raha hai…" else "AI se prompt behtar karo")
                    }
                    Text(
                        "Reference / edit ke liye image (optional)", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(st.inputs.toList()) { a ->
                            Thumb(a, Modifier.size(72.dp), onClick = { view = a }, onRemove = { st.inputs.remove(a) })
                        }
                        item {
                            AddImageTile(
                                onGallery = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                onCamera = {
                                    val f = Media.newCameraFile(ctx)
                                    cameraFile = f
                                    try {
                                        camera.launch(Media.uriFor(ctx, f))
                                    } catch (e: Exception) {
                                        toast(ctx, "Camera nahi khula")
                                    }
                                },
                            )
                        }
                    }
                    ChoiceChips("Aspect ratio", listOf("auto", "1:1", "16:9", "9:16", "4:3", "3:4"), st.aspect, { st.aspect = it }) {
                        if (it == "auto") "Auto" else it
                    }
                    ChoiceChips("Kitni images", listOf("1", "2", "3", "4"), st.count.toString(), { st.count = it.toInt() })
                    if (isOpenAi) ChoiceChips("Quality", listOf("auto", "low", "medium", "high"), st.quality, { st.quality = it })
                    if (st.busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ElapsedText(st.startedAt)
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(onClick = { st.cancel() }) { Text("Cancel") }
                        }
                    } else {
                        Button(onClick = { st.generate(settings["imageModel"]) }, modifier = Modifier.fillMaxWidth(), enabled = model != null) {
                            Icon(Icons.Filled.Brush, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (st.inputs.isEmpty()) "Generate" else "Edit / Generate")
                        }
                    }
                    st.error?.let { ErrorBox(it) }
                    st.info?.let { InfoBox(it) }
                    if (images.isNotEmpty()) Text("Banayi gayi images (${images.size})", style = MaterialTheme.typography.titleSmall)
                }
            }
            items(images, key = { it.id }) { item ->
                Thumb(item.path, Modifier.fillMaxWidth().aspectRatio(1f), onClick = { view = item.path })
            }
        }
    }

    if (picker) {
        ModelPickerDialog(
            title = "Image model 🎨",
            filter = { it.imageOut },
            onDismiss = { picker = false },
            onPick = {
                settings["imageModel"] = it.key
                picker = false
            },
            onOpenSettings = {
                picker = false
                nav.navigate("settings")
            },
        )
    }
    view?.let { path ->
        ImageViewer(
            path, onDismiss = { view = null },
            actions = listOf(
                UiAction("Edit karo") { if (!st.inputs.contains(path)) st.inputs.add(path) },
                UiAction("Video banao") {
                    AppGraph.videoStudio.image = path
                    nav.navigate("video")
                },
                UiAction("Delete") { scope.launch { AppGraph.media.deletePath(path) } },
            ),
        )
    }
}

// ============================ VIDEO STUDIO ============================

@Composable
fun VideoStudioScreen(nav: NavController) {
    val ctx = LocalContext.current
    val st = AppGraph.videoStudio
    val settings = AppGraph.settings
    val model = AppGraph.providers.model(settings["videoModel"])
    val provider = model?.let { AppGraph.providers.get(it.providerId) }
    val api = provider?.let { VideoClient.apiFor(it) }
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf(false) }
    var play by remember { mutableStateOf<String?>(null) }
    var viewImage by remember { mutableStateOf<String?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    val durations = model?.durations?.takeIf { it.isNotEmpty() } ?: VideoClient.durations(api)
    val resolutions = model?.resolutions?.takeIf { it.isNotEmpty() } ?: VideoClient.resolutions(api)
    val aspects = model?.aspects?.takeIf { it.isNotEmpty() } ?: VideoClient.aspects(api)
    LaunchedEffect(model?.key) {
        if (st.duration !in durations) st.duration = durations.firstOrNull { it >= 6 } ?: durations.last()
        if (st.resolution !in resolutions) st.resolution = resolutions.first()
        if (st.aspect !in aspects) st.aspect = aspects.first()
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            st.image = withContext(Dispatchers.IO) { Media.importImage(ctx, uri, 1920)?.absolutePath }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) scope.launch {
            st.image = withContext(Dispatchers.IO) { Media.importImage(ctx, Uri.fromFile(f), 1920)?.absolutePath }
        }
    }
    val jobs = AppGraph.videos.jobs

    ScreenScaffold(
        title = "Video Studio",
        actions = { IconButton(onClick = { nav.navigate("gallery") }) { Icon(Icons.Filled.VideoLibrary, "Gallery") } },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp,
                top = pad.calculateTopPadding() + 6.dp, bottom = pad.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModelButton(model, "Video model chuno 🎬") { picker = true }
                    if (model != null && api == null) {
                        ErrorBox("Is provider ka video API set nahi hai. Settings → provider → 'Video API style' chuno.")
                    }
                    OutlinedTextField(
                        value = st.prompt, onValueChange = { st.prompt = it },
                        label = { Text("Video ka scene likho (Hindi/English)") },
                        minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { st.enhance { toast(ctx, it) } }, enabled = !st.enhancing && st.prompt.isNotBlank()) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (st.enhancing) "Behtar ho raha hai…" else "AI se prompt behtar karo")
                    }
                    Text("Start image (optional — image se video)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val img = st.image
                        if (img != null) Thumb(img, Modifier.size(72.dp), onClick = { viewImage = img }, onRemove = { st.image = null })
                        AddImageTile(
                            onGallery = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            onCamera = {
                                val f = Media.newCameraFile(ctx)
                                cameraFile = f
                                try {
                                    camera.launch(Media.uriFor(ctx, f))
                                } catch (e: Exception) {
                                    toast(ctx, "Camera nahi khula")
                                }
                            },
                        )
                    }
                    ChoiceChips("Aspect ratio", aspects, st.aspect, { st.aspect = it })
                    ChoiceChips("Duration (sec)", durations.map { it.toString() }, st.duration.toString(), { st.duration = it.toInt() })
                    ChoiceChips("Resolution", resolutions, st.resolution, { st.resolution = it })
                    if (VideoClient.hasAudioToggle(api)) CheckRow("🔊 Audio bhi banao", st.audio) { st.audio = it }
                    Button(onClick = { st.submit(settings["videoModel"]) }, modifier = Modifier.fillMaxWidth(), enabled = model != null) {
                        Icon(Icons.Filled.Movie, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Video banao")
                    }
                    Text(
                        "Video banne mein 1–5 min lagte hain. Aap dusre tab pe ja sakte ho, ye background mein chalta rahega.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    st.error?.let { ErrorBox(it) }
                    if (jobs.isNotEmpty()) Text("Videos", style = MaterialTheme.typography.titleSmall)
                }
            }
            items(jobs, key = { it.id }) { job ->
                JobCard(
                    job,
                    onPlay = { play = it },
                    onRetry = { AppGraph.videos.retry(job)?.let { e -> toast(ctx, e) } },
                    onDelete = {
                        AppGraph.videos.delete(job)
                        job.path?.let { p -> scope.launch { AppGraph.media.deletePath(p) } }
                    },
                )
            }
        }
    }

    if (picker) {
        ModelPickerDialog(
            title = "Video model 🎬",
            filter = { it.videoOut },
            onDismiss = { picker = false },
            onPick = {
                settings["videoModel"] = it.key
                picker = false
            },
            onOpenSettings = {
                picker = false
                nav.navigate("settings")
            },
        )
    }
    play?.let { VideoViewer(it) { play = null } }
    viewImage?.let { ImageViewer(it, onDismiss = { viewImage = null }) }
}

@Composable
private fun JobCard(job: VideoJob, onPlay: (String) -> Unit, onRetry: () -> Unit, onDelete: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(job.prompt.ifBlank { "(image se video)" }, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("${job.modelName} · ${timeAgo(job.created)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (job.status) {
                "done" -> {
                    val path = job.path
                    if (path != null && File(path).exists()) {
                        VideoThumb(path, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).clickable { onPlay(path) })
                    } else {
                        Text("File nahi mili (delete ho gayi?)")
                    }
                }
                "failed" -> ErrorBox(job.error ?: "Failed")
                else -> {
                    if (job.progress in 1..100) {
                        LinearProgressIndicator(progress = { job.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (job.status == "starting") "Shuru ho raha hai…" else "Ban raha hai…" + if (job.progress > 0) " ${job.progress}%" else "",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.weight(1f))
                        ElapsedText(job.created)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (job.status == "failed") TextButton(onClick = onRetry) { Text("Retry") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "Delete") }
            }
        }
    }
}

// ============================ GALLERY ============================

@Composable
fun GalleryScreen(nav: NavController) {
    val all = AppGraph.media.items
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("all") }
    var viewImage by remember { mutableStateOf<String?>(null) }
    var play by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<MediaItem?>(null) }
    val shown = all.filter { filter == "all" || it.type == filter }

    ScreenScaffold(title = "Gallery", subtitle = "${all.size} items", onBack = { nav.popBackStack() }) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 8.dp, end = 8.dp,
                top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ChoiceChips("Filter", listOf("all", "image", "video"), filter, { filter = it }) {
                    when (it) {
                        "image" -> "Images"
                        "video" -> "Videos"
                        else -> "Sab"
                    }
                }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(Icons.Filled.PhotoLibrary, "Abhi kuch nahi", "Image / Video Studio se kuch banao.")
                }
            }
            items(shown, key = { it.id }) { m ->
                Box {
                    if (m.type == "video") {
                        VideoThumb(m.path, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable { play = m.path })
                    } else {
                        Thumb(m.path, Modifier.fillMaxWidth().aspectRatio(1f), onClick = { viewImage = m.path })
                    }
                    IconButton(onClick = { confirm = m }, modifier = Modifier.align(Alignment.TopEnd).size(32.dp)) {
                        Icon(Icons.Filled.DeleteOutline, "Delete", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
    viewImage?.let { path ->
        ImageViewer(
            path, onDismiss = { viewImage = null },
            actions = listOf(
                UiAction("Edit karo") {
                    AppGraph.imageStudio.inputs.add(path)
                    nav.navigate("image")
                },
                UiAction("Video banao") {
                    AppGraph.videoStudio.image = path
                    nav.navigate("video")
                },
            ),
        )
    }
    play?.let { VideoViewer(it) { play = null } }
    confirm?.let { m ->
        ConfirmDialog("Delete karein?", m.prompt.take(100), onDismiss = { confirm = null }) {
            scope.launch { AppGraph.media.delete(m) }
            confirm = null
        }
    }
}
