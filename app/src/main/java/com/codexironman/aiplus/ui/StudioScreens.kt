@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoLibrary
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
import com.codexironman.aiplus.ai.Friendly
import com.codexironman.aiplus.ai.ImageStudioState
import com.codexironman.aiplus.ai.VideoClient
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.timeAgo
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.MediaItem
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import com.codexironman.aiplus.data.VideoJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun StudioTopBar(title: String, onBack: () -> Unit, onTitle: () -> Unit) {
    CenterAlignedTopAppBar(
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        title = { ModelTitle(title, onTitle) },
    )
}

// ============================ IMAGES ============================

@Composable
fun ImageScreen(nav: NavController) {
    val ctx = LocalContext.current
    val st = AppGraph.imageStudio
    val key = AppGraph.resolveModelKey("image")
    val model = AppGraph.providers.model(key)
    val provider = model?.let { AppGraph.providers.get(it.providerId) }
    val scope = rememberCoroutineScope()
    var showModels by remember { mutableStateOf(false) }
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

    Scaffold(
        topBar = { StudioTopBar(model?.name ?: "Image model chuno", onBack = { nav.popBackStack() }, onTitle = { showModels = true }) },
        bottomBar = {
            PromptBar(
                value = st.prompt,
                onValueChange = { st.prompt = it },
                placeholder = if (st.inputs.isEmpty()) "Kya banana hai? likho…" else "Photo mein kya badlun?",
                busy = st.busy,
                onSend = { st.generate(key) },
                onStop = { st.cancel() },
                attachments = st.inputs,
                onRemoveAttachment = { st.inputs.remove(it) },
                onViewAttachment = { view = it },
                onPickGallery = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onCamera = {
                    val f = Media.newCameraFile(ctx)
                    cameraFile = f
                    try {
                        camera.launch(Media.uriFor(ctx, f))
                    } catch (e: Exception) {
                        toast(ctx, "Camera nahi khula")
                    }
                },
                topContent = { ImageOptions(st, provider) },
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.busy) {
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Image ban rahi hai…", Modifier.weight(1f))
                                    ElapsedText(st.startedAt)
                                }
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                    st.error?.let { err ->
                        ErrorCard(
                            message = err,
                            detail = st.errorDetail,
                            onRetry = { st.generate(key) },
                            extra = if (st.suggestFree) {
                                UiAction("Free images use karo") {
                                    val k = AppGraph.useFreeImages()
                                    toast(ctx, "Free image model set ho gaya")
                                    st.generate(k)
                                }
                            } else null,
                        )
                    }
                    st.info?.let { InfoBox(it) }
                    if (images.isEmpty() && !st.busy) {
                        EmptyState(
                            Icons.Outlined.Image, "Image banao",
                            "Neeche likho kya chahiye. + se photo jod ke usme badlav bhi karwa sakte ho.",
                        )
                    }
                }
            }
            items(images, key = { it.id }) { item ->
                Thumb(item.path, Modifier.fillMaxWidth().aspectRatio(1f), onClick = { view = item.path })
            }
        }
    }

    if (showModels) {
        ModelSheet(
            kind = ModelKind.IMAGE,
            currentKey = key,
            onDismiss = { showModels = false },
            onPick = {
                AppGraph.settings["imageModel"] = it.key
                showModels = false
            },
            onManageKeys = {
                showModels = false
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

@Composable
private fun ImageOptions(st: ImageStudioState, provider: Provider?) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = { st.enhance { toast(ctx, it) } },
            enabled = st.prompt.isNotBlank() && !st.enhancing,
            leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp)) },
            label = { Text(if (st.enhancing) "Sudhar raha…" else "Prompt sudharo") },
        )
        listOf("auto", "1:1", "16:9", "9:16").forEach { a ->
            FilterChip(selected = st.aspect == a, onClick = { st.aspect = a }, label = { Text(if (a == "auto") "Auto" else a) })
        }
        listOf(1, 2, 4).forEach { n ->
            FilterChip(selected = st.count == n, onClick = { st.count = n }, label = { Text("×$n") })
        }
        if (provider?.type == ProviderType.OPENAI || provider?.type == ProviderType.OPENAI_COMPAT) {
            listOf("auto", "low", "high").forEach { q ->
                FilterChip(selected = st.quality == q, onClick = { st.quality = q }, label = { Text("Q: $q") })
            }
        }
    }
}

// ============================ VIDEOS ============================

@Composable
fun VideoScreen(nav: NavController) {
    val ctx = LocalContext.current
    val st = AppGraph.videoStudio
    val key = AppGraph.resolveModelKey("video")
    val model = AppGraph.providers.model(key)
    val provider = model?.let { AppGraph.providers.get(it.providerId) }
    val api = provider?.let { VideoClient.apiFor(it) }
    val scope = rememberCoroutineScope()
    var showModels by remember { mutableStateOf(false) }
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
        if (uri != null) scope.launch { st.image = withContext(Dispatchers.IO) { Media.importImage(ctx, uri, 1920)?.absolutePath } }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null) scope.launch { st.image = withContext(Dispatchers.IO) { Media.importImage(ctx, Uri.fromFile(f), 1920)?.absolutePath } }
    }
    val jobs = AppGraph.videos.jobs

    Scaffold(
        topBar = { StudioTopBar(model?.name ?: "Video model chuno", onBack = { nav.popBackStack() }, onTitle = { showModels = true }) },
        bottomBar = {
            PromptBar(
                value = st.prompt,
                onValueChange = { st.prompt = it },
                placeholder = "Video ka scene likho…",
                busy = false,
                onSend = { st.submit(key) },
                onStop = {},
                attachments = listOfNotNull(st.image),
                onRemoveAttachment = { st.image = null },
                onViewAttachment = { viewImage = it },
                onPickGallery = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onCamera = {
                    val f = Media.newCameraFile(ctx)
                    cameraFile = f
                    try {
                        camera.launch(Media.uriFor(ctx, f))
                    } catch (e: Exception) {
                        toast(ctx, "Camera nahi khula")
                    }
                },
                topContent = {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = { st.enhance { toast(ctx, it) } },
                            enabled = st.prompt.isNotBlank() && !st.enhancing,
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp)) },
                            label = { Text(if (st.enhancing) "Sudhar raha…" else "Prompt sudharo") },
                        )
                        aspects.forEach { a -> FilterChip(selected = st.aspect == a, onClick = { st.aspect = a }, label = { Text(a) }) }
                        durations.forEach { d -> FilterChip(selected = st.duration == d, onClick = { st.duration = d }, label = { Text("${d}s") }) }
                        resolutions.forEach { r -> FilterChip(selected = st.resolution == r, onClick = { st.resolution = r }, label = { Text(r) }) }
                        if (VideoClient.hasAudioToggle(api)) {
                            FilterChip(selected = st.audio, onClick = { st.audio = !st.audio }, label = { Text("Awaaz") })
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (model != null && api == null) {
                        ErrorCard("Is provider ka video API set nahi hai. Settings → provider → Advanced → Video API.")
                    }
                    st.error?.let { ErrorCard(it) }
                    if (jobs.isEmpty()) {
                        EmptyState(
                            Icons.Outlined.Movie, "Video banao",
                            "Scene likho ya + se photo do. Video banne mein 1–5 min lagte hain; app band karke bhi aa sakte ho.\n" +
                                "Note: Gemini Veo sirf paid key par chalta hai.",
                        )
                    }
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

    if (showModels) {
        ModelSheet(
            kind = ModelKind.VIDEO,
            currentKey = key,
            onDismiss = { showModels = false },
            onPick = {
                AppGraph.settings["videoModel"] = it.key
                showModels = false
            },
            onManageKeys = {
                showModels = false
                nav.navigate("settings")
            },
        )
    }
    play?.let { VideoViewer(it) { play = null } }
    viewImage?.let { ImageViewer(it, onDismiss = { viewImage = null }) }
}

@Composable
private fun JobCard(job: VideoJob, onPlay: (String) -> Unit, onRetry: () -> Unit, onDelete: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(job.prompt.ifBlank { "Photo se video" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${job.modelName} · ${timeAgo(job.created)}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "Delete") }
            }
            when (job.status) {
                "done" -> {
                    val path = job.path
                    if (path != null && File(path).exists()) {
                        VideoThumb(path, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).clickable { onPlay(path) })
                    } else {
                        Text("File nahi mili", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "failed" -> {
                    val raw = job.error ?: "Failed"
                    ErrorCard(Friendly.text(raw), raw, onRetry = onRetry)
                }
                else -> {
                    if (job.progress in 1..100) {
                        LinearProgressIndicator(progress = { job.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val label = if (job.status == "starting") "Shuru ho raha hai…" else "Ban raha hai…" + (if (job.progress > 0) " ${job.progress}%" else "")
                        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        ElapsedText(job.created)
                    }
                }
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

    ScreenScaffold(title = "Gallery", subtitle = "${all.size} cheezen", onBack = { nav.popBackStack() }) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(120.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                OptionRow(null, listOf("all", "image", "video"), filter, { filter = it }) {
                    when (it) {
                        "image" -> "Images"
                        "video" -> "Videos"
                        else -> "Sab"
                    }
                }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(Icons.Outlined.PhotoLibrary, "Abhi kuch nahi", "Images ya Video screen se kuch banao.")
                }
            }
            items(shown, key = { it.id }) { m ->
                Box {
                    if (m.type == "video") {
                        VideoThumb(m.path, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { play = m.path })
                    } else {
                        Thumb(m.path, Modifier.fillMaxWidth().aspectRatio(1f), onClick = { viewImage = m.path })
                    }
                    IconButton(onClick = { confirm = m }, modifier = Modifier.align(Alignment.TopEnd).size(34.dp)) {
                        Icon(Icons.Filled.DeleteOutline, "Delete", tint = androidx.compose.ui.graphics.Color.White)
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
