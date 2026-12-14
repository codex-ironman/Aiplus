@file:OptIn(ExperimentalMaterial3Api::class)

package com.codexironman.aiplus.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.ModelInfo
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext

/** Searchable model list for one capability (chat / image / video), grouped by provider. */
@Composable
fun ModelPickerDialog(
    title: String,
    filter: (Caps) -> Boolean,
    onDismiss: () -> Unit,
    onPick: (ModelInfo) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val repo = AppGraph.providers
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    var editCaps by remember { mutableStateOf<ModelInfo?>(null) }
    var addManual by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    val all = repo.allModels()
    val matching = all.filter { showAll || filter(it.caps) }
    val shown = matching
        .filter { q.isBlank() || it.id.contains(q, true) || it.name.contains(q, true) }
        .sortedWith(compareByDescending<ModelInfo> { repo.isFav(it.key) }.thenBy { it.name.lowercase() })
    val grouped = shown.groupBy { it.providerId }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.88f)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(enabled = !refreshing, onClick = {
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
                            toast(ctx, if (errors == 0) "Models refresh ho gaye" else "$errors provider(s) mein error")
                        }
                    }) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Refresh, "Refresh")
                    }
                }
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Model search karo…") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showAll, onCheckedChange = { showAll = it })
                    Text("Saare models dikhao", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.weight(1f))
                    Text("👁 vision  🎨 image  🎬 video", style = MaterialTheme.typography.labelSmall)
                }
                when {
                    repo.providers.isEmpty() -> EmptyState(
                        Icons.Filled.VpnKey, "Koi API key nahi",
                        "Settings mein OpenAI / Gemini / OpenRouter / koi bhi token add karo.",
                        UiAction("Settings kholo", onOpenSettings),
                    )
                    shown.isEmpty() -> Text(
                        "Koi model nahi mila. Upar ⟳ se refresh karo, 'Saare models' tick karo, ya neeche model ID khud add karo.",
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
                LazyColumn(Modifier.weight(1f)) {
                    grouped.forEach { (pid, list) ->
                        item(key = "h_$pid") {
                            Text(
                                repo.get(pid)?.name ?: pid, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                            )
                        }
                        items(list, key = { it.key }) { m ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (m.name != m.id) {
                                        Text(
                                            m.id, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                CapIcons(m.caps)
                                IconButton(onClick = { repo.toggleFav(m.key) }) {
                                    Icon(if (repo.isFav(m.key)) Icons.Filled.Star else Icons.Filled.StarBorder, "Favourite")
                                }
                                IconButton(onClick = { editCaps = m }) { Icon(Icons.Filled.Tune, "Capabilities") }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { addManual = true }, enabled = repo.providers.isNotEmpty()) { Text("+ Model ID add karo") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }

    editCaps?.let { m ->
        var caps by remember(m.key) { mutableStateOf(m.caps) }
        AlertDialog(
            onDismissRequest = { editCaps = null },
            title = { Text(m.name) },
            text = {
                Column {
                    Text("Ye model kya kar sakta hai? (galat detect hua ho to badlo)", style = MaterialTheme.typography.bodySmall)
                    CapsEditor(caps) { caps = it }
                }
            },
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
        AddModelDialog(onDismiss = { addManual = false }) { pid, id, caps ->
            repo.addManual(pid, id, caps)
            addManual = false
        }
    }
}

@Composable
fun AddModelDialog(onDismiss: () -> Unit, onAdd: (String, String, Caps) -> Unit) {
    val providers = AppGraph.providers.providers
    var pid by remember { mutableStateOf(providers.firstOrNull()?.id ?: "") }
    var id by remember { mutableStateOf("") }
    var caps by remember { mutableStateOf(Caps()) }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Model ID add karo") },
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
                    label = { Text("Model ID (jaise gpt-5, veo-3.1-generate-preview)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                CapsEditor(caps) { caps = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(pid, id, caps) }, enabled = pid.isNotBlank() && id.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
