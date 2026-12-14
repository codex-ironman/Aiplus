@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.BuildConfig
import com.codexironman.aiplus.ai.PRESETS
import com.codexironman.aiplus.ai.Preset
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.compareVersions
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.core.uid
import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import com.codexironman.aiplus.data.VideoStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val REPO_URL = "https://github.com/codex-ironman/Aiplus"

private data class UpdateInfo(val tag: String, val notes: String, val apkUrl: String?, val pageUrl: String)

@Composable
fun SettingsScreen(nav: NavController) {
    val prov = AppGraph.providers
    val st = AppGraph.settings
    val gh = AppGraph.github
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var addDialog by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf<String?>(null) }

    fun checkUpdate() {
        scope.launch {
            checking = true
            try {
                val o = Http.getJson(
                    "https://api.github.com/repos/codex-ironman/Aiplus/releases/latest",
                    mapOf("Accept" to "application/vnd.github+json", "User-Agent" to "AIPlus-Android"),
                )
                val tag = o.optString("tag_name")
                if (tag.isNotBlank() && compareVersions(tag, BuildConfig.VERSION_NAME) > 0) {
                    val apk = o.optJSONArray("assets").objects().firstOrNull { it.optString("name").endsWith(".apk") }
                    update = UpdateInfo(tag, o.optString("body"), apk?.str("browser_download_url"), o.optString("html_url"))
                } else {
                    toast(ctx, "Aap latest version par ho ✓ (${BuildConfig.VERSION_NAME})")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(ctx, e.message ?: "Update check failed")
            } finally {
                checking = false
            }
        }
    }

    ScreenScaffold(title = "Settings") { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { SectionHeader("🔑 AI providers / API keys") }
            if (prov.providers.isEmpty()) {
                item {
                    Text(
                        "Bahar se mila koi bhi AI token yahan add karo. Ek se zyada provider bhi rakh sakte ho.",
                        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(prov.providers, key = { it.id }) { p ->
                val list = prov.models[p.id] ?: emptyList()
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = {
                        Text(
                            "${p.type.label} · " + (if (p.apiKey.isBlank()) "⚠️ key nahi" else "key …" + p.apiKey.takeLast(4)) +
                                " · ${list.size} models" +
                                (if (list.any { it.caps.imageOut }) " · 🎨" else "") +
                                (if (list.any { it.caps.videoOut }) " · 🎬" else ""),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.VpnKey, null) },
                    trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
                    modifier = Modifier.clickable { nav.navigate("provider/${p.id}") },
                )
            }
            item {
                OutlinedButton(onClick = { addDialog = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Icon(Icons.Filled.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Provider / token add karo")
                }
            }

            item { SectionHeader("🤖 Default models") }
            item { DefaultModelRow("Chat (aur AI helpers)", st["chatModel"]) { pick = "chat" } }
            item { DefaultModelRow("Image", st["imageModel"]) { pick = "image" } }
            item { DefaultModelRow("Video", st["videoModel"]) { pick = "video" } }

            item { SectionHeader("🐙 GitHub") }
            item {
                ListItem(
                    headlineContent = { Text(if (gh.token.isBlank()) "Connected nahi" else "@${gh.login}") },
                    supportingContent = { Text("Repo, files, commit, push, release, Actions") },
                    leadingContent = { Icon(Icons.Filled.Code, null) },
                    trailingContent = {
                        if (gh.token.isNotBlank()) TextButton(onClick = { gh.logout() }) { Text("Logout") }
                        else TextButton(onClick = { nav.navigate("github") }) { Text("Connect") }
                    },
                )
            }

            item { SectionHeader("🎨 Theme") }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    ChoiceChips("App theme", listOf("system", "light", "dark"), st["theme"].ifBlank { "system" }, { st["theme"] = it }) {
                        when (it) {
                            "light" -> "Light"
                            "dark" -> "Dark"
                            else -> "Phone jaisa"
                        }
                    }
                }
            }

            item { SectionHeader("🗂 Data") }
            item {
                ListItem(
                    headlineContent = { Text("Saari chats delete karo") },
                    leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
                    modifier = Modifier.clickable { confirmClear = "chats" },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("Banayi gayi images/videos delete karo") },
                    supportingContent = { Text("Gallery mein save ki hui files safe rahengi") },
                    leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
                    modifier = Modifier.clickable { confirmClear = "media" },
                )
            }

            item { SectionHeader("ℹ️ About") }
            item {
                ListItem(
                    headlineContent = { Text("AI Plus v${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Source: github.com/codex-ironman/Aiplus") },
                    leadingContent = { Icon(Icons.Filled.Info, null) },
                    modifier = Modifier.clickable { uri.openUri(REPO_URL) },
                )
            }
            item {
                Button(onClick = { checkUpdate() }, enabled = !checking, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Icon(Icons.Filled.SystemUpdate, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (checking) "Check ho raha hai…" else "Update check karo")
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (addDialog) {
        AddProviderDialog(onDismiss = { addDialog = false }) { preset ->
            addDialog = false
            val p = Provider(uid(), preset.name, preset.type, preset.baseUrl, "", preset.videoStyle)
            prov.upsert(p)
            nav.navigate("provider/${p.id}")
        }
    }
    pick?.let { kind ->
        val filter: (Caps) -> Boolean = when (kind) {
            "image" -> { c -> c.imageOut }
            "video" -> { c -> c.videoOut }
            else -> { c -> c.chat }
        }
        ModelPickerDialog(
            title = "Default $kind model",
            filter = filter,
            onDismiss = { pick = null },
            onPick = {
                st[kind + "Model"] = it.key
                pick = null
            },
            onOpenSettings = { pick = null },
        )
    }
    update?.let { u ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("Naya version ${u.tag} 🎉") },
            text = { Text(u.notes.take(1500).ifBlank { "Naya update available hai." }, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    uri.openUri(u.apkUrl ?: u.pageUrl)
                    update = null
                }) { Text(if (u.apkUrl != null) "APK download" else "Open") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("Baad mein") } },
        )
    }
    confirmClear?.let { what ->
        ConfirmDialog(
            if (what == "chats") "Saari chats delete?" else "Saari generated files delete?",
            "Ye wapas nahi aayengi.",
            onDismiss = { confirmClear = null },
        ) {
            confirmClear = null
            if (what == "chats") AppGraph.chats.clearAll() else scope.launch { AppGraph.media.clearAll() }
        }
    }
}

@Composable
private fun DefaultModelRow(label: String, key: String, onClick: () -> Unit) {
    val m = AppGraph.providers.model(key)
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(m?.name ?: "Chuna nahi gaya", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(Icons.Filled.SmartToy, null) },
        trailingContent = { if (m != null) CapIcons(m.caps) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun AddProviderDialog(onDismiss: () -> Unit, onPick: (Preset) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Provider chuno") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PRESETS.forEach { p ->
                    ListItem(
                        headlineContent = { Text(p.name) },
                        supportingContent = { Text(p.note) },
                        modifier = Modifier.clickable { onPick(p) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun ProviderEditScreen(id: String, nav: NavController) {
    val prov = AppGraph.providers
    val p0 = prov.get(id)
    if (p0 == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var name by remember(id) { mutableStateOf(p0.name) }
    var base by remember(id) { mutableStateOf(p0.baseUrl) }
    var key by remember(id) { mutableStateOf(p0.apiKey) }
    var headers by remember(id) { mutableStateOf(p0.extraHeaders) }
    var vstyle by remember(id) { mutableStateOf(p0.videoStyle) }
    var showKey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(true) }
    var confirmDel by remember { mutableStateOf(false) }
    val preset = PRESETS.firstOrNull { it.baseUrl == p0.baseUrl } ?: PRESETS.firstOrNull { it.type == p0.type }

    fun current(): Provider = p0.copy(
        name = name.trim().ifBlank { p0.type.label },
        baseUrl = base.trim().trimEnd('/'),
        apiKey = key.replace(Regex("\\s"), ""),
        extraHeaders = headers.trim(),
        videoStyle = vstyle,
    )

    fun saveAndTest() {
        val p = current()
        prov.upsert(p)
        scope.launch {
            busy = true
            result = null
            try {
                val n = prov.refresh(p)
                ok = true
                result = "✓ Connected — $n models mile"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ok = false
                result = e.message ?: e.toString()
            } finally {
                busy = false
            }
        }
    }

    BackHandler {
        prov.upsert(current())
        nav.popBackStack()
    }

    ScreenScaffold(
        title = name.ifBlank { "Provider" },
        subtitle = p0.type.label,
        onBack = {
            prov.upsert(current())
            nav.popBackStack()
        },
        actions = { IconButton(onClick = { confirmDel = true }) { Icon(Icons.Filled.Delete, "Delete") } },
    ) { pad ->
        ScrollColumn(pad) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = base, onValueChange = { base = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = key, onValueChange = { key = it }, singleLine = true,
                label = { Text("API key / token") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            val keyUrl = preset?.keyUrl ?: ""
            if (keyUrl.isNotBlank()) TextButton(onClick = { uri.openUri(keyUrl) }) { Text("API key kahan milegi? →") }
            if (p0.type == ProviderType.OPENAI_COMPAT) {
                Text("Video API style (agar ye provider video banata hai)", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VideoStyle.entries.forEach { s ->
                        FilterChip(selected = vstyle == s, onClick = { vstyle = s }, label = { Text(s.label) })
                    }
                }
            }
            OutlinedTextField(
                value = headers, onValueChange = { headers = it },
                label = { Text("Extra headers (optional) — har line: Name: value") },
                minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { saveAndTest() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Sync, null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "Check ho raha hai…" else "Save & models laao")
            }
            result?.let { if (ok) InfoBox(it) else ErrorBox(it) }

            val models = prov.models[p0.id] ?: emptyList()
            if (models.isNotEmpty()) {
                Text("Models (${models.size})", style = MaterialTheme.typography.titleSmall)
                Text(
                    "💬 ${models.count { it.caps.chat }}   👁 ${models.count { it.caps.vision }}   " +
                        "🎨 ${models.count { it.caps.imageOut }}   🎬 ${models.count { it.caps.videoOut }}",
                    style = MaterialTheme.typography.bodySmall,
                )
                models.take(60).forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        CapIcons(m.caps, 14.dp)
                    }
                }
                if (models.size > 60) Text("… aur ${models.size - 60}", style = MaterialTheme.typography.bodySmall)
            }
            InfoBox("Key phone mein encrypted save hoti hai aur sirf isi provider ko bheji jaati hai.")
        }
    }

    if (confirmDel) {
        ConfirmDialog("Provider delete karein?", p0.name, onDismiss = { confirmDel = false }) {
            confirmDel = false
            nav.popBackStack()
            prov.delete(p0.id)
        }
    }
}
