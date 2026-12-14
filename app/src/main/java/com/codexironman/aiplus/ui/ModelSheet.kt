@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.codexironman.aiplus.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.ai.ModelDefaults
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.ModelInfo
import kotlinx.coroutines.launch

enum class ModelKind(val title: String) { CHAT("Chat model"), IMAGE("Image model"), VIDEO("Video model") }

fun ModelKind.accepts(c: Caps): Boolean = when (this) {
    ModelKind.CHAT -> c.chat
    ModelKind.IMAGE -> c.imageOut
    ModelKind.VIDEO -> c.videoOut
}

/** ChatGPT-style model menu: recommended model on top, short list, search, "show all". */
@Composable
fun ModelSheet(
    kind: ModelKind,
    currentKey: String,
    onDismiss: () -> Unit,
    onPick: (ModelInfo) -> Unit,
    onManageKeys: () -> Unit,
) {
    val repo = AppGraph.providers
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var q by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    var editCaps by remember { mutableStateOf<ModelInfo?>(null) }
    var addManual by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    val all = repo.allModels().filter { kind.accepts(it.caps) }
    val recommended = when (kind) {
        ModelKind.CHAT -> ModelDefaults.chat(all)
        ModelKind.IMAGE -> ModelDefaults.image(all)
        ModelKind.VIDEO -> ModelDefaults.video(all)
    }
    val short = all.filter { showAll || q.isNotBlank() || ModelDefaults.isMain(it) || it.key == currentKey || repo.isFav(it.key) }
    val shown = short.filter { q.isBlank() || it.name.contains(q, true) || it.id.contains(q, true) }.sortedBy { it.name.lowercase() }
    val hidden = all.size - short.size
    val groups = shown.groupBy { it.providerId }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(kind.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(enabled = !refreshing && repo.providers.isNotEmpty(), onClick = {
                    scope.launch {
                        refreshing = true
                        var errors = 0
                        for (p in repo.providers.toList()) {
                            try {
                                repo.refresh(p)
                            } catch (e: Exception) {
                                errors++
                            }
                        }
                        refreshing = false
                        toast(ctx, if (errors == 0) "Model list update ho gayi" else "$errors provider mein dikkat")
                    }
                }) {
                    if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Refresh, "Refresh")
                }
            }
            if (repo.providers.isEmpty()) {
                Text("Pehle apni AI API key jodo.", Modifier.padding(vertical = 12.dp))
                Button(onClick = onManageKeys) { Text("API key jodo") }
            } else {
                if (all.size > 8) {
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        placeholder = { Text("Model dhoondo") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 470.dp)) {
                    if (recommended != null && q.isBlank()) {
                        item(key = "rec_label") { SectionLabel("Sabse accha (default)") }
                        item(key = "rec") {
                            ModelRow(recommended, recommended.key == currentKey, onClick = { onPick(recommended) }, onLong = { editCaps = recommended })
                        }
                        item(key = "all_label") { SectionLabel("Saare") }
                    }
                    groups.forEach { (pid, list) ->
                        if (groups.size > 1) item(key = "h_$pid") { SectionLabel(repo.get(pid)?.name ?: pid) }
                        items(list, key = { it.key }) { m ->
                            ModelRow(m, m.key == currentKey, onClick = { onPick(m) }, onLong = { editCaps = m })
                        }
                    }
                    if (shown.isEmpty()) {
                        item(key = "none") {
                            Text(
                                when (kind) {
                                    ModelKind.IMAGE -> "Koi image model nahi. Settings mein 'Free images' ya OpenAI/OpenRouter key jodo."
                                    ModelKind.VIDEO -> "Koi video model nahi. Gemini (paid), Grok ya OpenRouter key chahiye."
                                    ModelKind.CHAT -> "Koi chat model nahi mila. Upar ⟳ dabao."
                                },
                                Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!showAll && hidden > 0 && q.isBlank()) TextButton(onClick = { showAll = true }) { Text("Aur models ($hidden)") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { addManual = true }) { Text("Model ID likho") }
                }
                TextButton(onClick = onManageKeys) { Text("API keys / providers") }
                Text(
                    "Tip: model ko dabaye rakho to uski settings (photo/image/video) badal sakte ho.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    editCaps?.let { m ->
        var caps by remember(m.key) { mutableStateOf(m.caps) }
        AlertDialog(
            onDismissRequest = { editCaps = null },
            title = { Text(m.name) },
            text = { CapsEditor(caps) { caps = it } },
            confirmButton = {
                TextButton(onClick = {
                    repo.setOverride(m.key, caps)
                    editCaps = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editCaps = null }) { Text("Cancel") } },
        )
    }
    if (addManual) {
        AddModelDialog(
            defaultCaps = when (kind) {
                ModelKind.CHAT -> Caps(chat = true)
                ModelKind.IMAGE -> Caps(chat = false, imageOut = true)
                ModelKind.VIDEO -> Caps(chat = false, videoOut = true)
            },
            onDismiss = { addManual = false },
        ) { pid, id, caps ->
            repo.addManual(pid, id, caps)
            addManual = false
        }
    }
}

@Composable
private fun ModelRow(m: ModelInfo, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (m.name != m.id) {
                Text(
                    m.id, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        CapIcons(m.caps)
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Check, "selected", Modifier.size(20.dp))
        }
    }
}

@Composable
fun AddModelDialog(defaultCaps: Caps = Caps(), onDismiss: () -> Unit, onAdd: (String, String, Caps) -> Unit) {
    val providers = AppGraph.providers.providers
    var pid by remember { mutableStateOf(providers.firstOrNull()?.id ?: "") }
    var id by remember { mutableStateOf("") }
    var caps by remember { mutableStateOf(defaultCaps) }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Model ID likho") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menu = true }) {
                        Text(providers.firstOrNull { it.id == pid }?.name ?: "Provider chuno")
                        Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        providers.forEach { p ->
                            DropdownMenuItem(text = { Text(p.name) }, onClick = {
                                pid = p.id
                                menu = false
                            })
                        }
                    }
                }
                OutlinedTextField(
                    value = id, onValueChange = { id = it.trim() }, singleLine = true,
                    label = { Text("Model ID (jaise gemini-flash-latest)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                CapsEditor(caps) { caps = it }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(pid, id, caps) }, enabled = pid.isNotBlank() && id.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
