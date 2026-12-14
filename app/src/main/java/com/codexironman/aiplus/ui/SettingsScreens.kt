@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.codexironman.aiplus.ai.AiTasks
import com.codexironman.aiplus.ai.Auth
import com.codexironman.aiplus.ai.Friendly
import com.codexironman.aiplus.ai.ModelDefaults
import com.codexironman.aiplus.ai.PRESETS
import com.codexironman.aiplus.ai.Preset
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.compareVersions
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.str
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.core.uid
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
    var addSheet by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<ModelKind?>(null) }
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
                    toast(ctx, "Aap latest version par ho (${BuildConfig.VERSION_NAME})")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(ctx, Friendly.explain(e).first)
            } finally {
                checking = false
            }
        }
    }

    ScreenScaffold(title = "Settings", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item { SectionHeader("AI keys") }
            items(prov.providers, key = { it.id }) { p ->
                val n = prov.models[p.id]?.size ?: 0
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = {
                        Text(
                            when {
                                p.type == ProviderType.POLLINATIONS -> "Free · $n image models"
                                p.apiKey.isBlank() && p.type != ProviderType.OPENAI_COMPAT -> "Key nahi daali"
                                else -> "$n models"
                            },
                            color = if (p.apiKey.isBlank() && p.type != ProviderType.POLLINATIONS && p.type != ProviderType.OPENAI_COMPAT)
                                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.VpnKey, null) },
                    trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
                    modifier = Modifier.clickable { nav.navigate("provider/${p.id}") },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("Key / provider jodo") },
                    supportingContent = { Text("Gemini, OpenAI, OpenRouter, Claude, Grok, koi bhi URL, ya free images") },
                    leadingContent = { Icon(Icons.Filled.Add, null) },
                    modifier = Modifier.clickable { addSheet = true },
                )
            }

            item { SectionHeader("Default models") }
            item { DefaultModelRow("Chat", "chat") { pick = ModelKind.CHAT } }
            item { DefaultModelRow("Image", "image") { pick = ModelKind.IMAGE } }
            item { DefaultModelRow("Video", "video") { pick = ModelKind.VIDEO } }

            item { SectionHeader("GitHub") }
            item {
                ListItem(
                    headlineContent = { Text(if (gh.token.isBlank()) "Connect nahi hai" else "@${gh.login}") },
                    supportingContent = { Text("Repo, files, commit, push, release, Actions") },
                    leadingContent = { Icon(Icons.Filled.Code, null) },
                    trailingContent = {
                        if (gh.token.isNotBlank()) TextButton(onClick = { gh.logout() }) { Text("Logout") }
                        else TextButton(onClick = { nav.navigate("github") }) { Text("Connect") }
                    },
                )
            }

            item { SectionHeader("Theme") }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    OptionRow(null, listOf("system", "light", "dark"), st["theme"].ifBlank { "system" }, { st["theme"] = it }) {
                        when (it) {
                            "light" -> "Light"
                            "dark" -> "Dark"
                            else -> "Phone jaisa"
                        }
                    }
                }
            }

            item { SectionHeader("Data") }
            item {
                ListItem(
                    headlineContent = { Text("Saari chats delete karo") },
                    leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
                    modifier = Modifier.clickable { confirmClear = "chats" },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("Banayi images/videos delete karo") },
                    supportingContent = { Text("Phone gallery mein save ki hui files safe rahengi") },
                    leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
                    modifier = Modifier.clickable { confirmClear = "media" },
                )
            }

            item { SectionHeader("About") }
            item {
                ListItem(
                    headlineContent = { Text("AI Plus ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("github.com/codex-ironman/Aiplus") },
                    leadingContent = { Icon(Icons.Filled.Info, null) },
                    trailingContent = {
                        TextButton(onClick = { checkUpdate() }, enabled = !checking) { Text(if (checking) "…" else "Update check") }
                    },
                    modifier = Modifier.clickable { uri.openUri(REPO_URL) },
                )
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (addSheet) {
        PresetSheet(onDismiss = { addSheet = false }) { preset ->
            addSheet = false
            if (preset.type == ProviderType.POLLINATIONS) {
                AppGraph.useFreeImages()
                toast(ctx, "Free images jud gaye")
            } else {
                val p = Provider(uid(), preset.name, preset.type, preset.baseUrl, "", preset.videoStyle)
                prov.upsert(p)
                nav.navigate("provider/${p.id}")
            }
        }
    }
    pick?.let { kind ->
        val settingKey = when (kind) {
            ModelKind.CHAT -> "chat"
            ModelKind.IMAGE -> "image"
            ModelKind.VIDEO -> "video"
        }
        ModelSheet(
            kind = kind,
            currentKey = AppGraph.resolveModelKey(settingKey),
            onDismiss = { pick = null },
            onPick = {
                st[settingKey + "Model"] = it.key
                pick = null
            },
            onManageKeys = { pick = null },
        )
    }
    update?.let { u ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("Naya version ${u.tag}") },
            text = { Text(u.notes.take(1500).ifBlank { "Naya update available hai." }, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    uri.openUri(u.apkUrl ?: u.pageUrl)
                    update = null
                }) { Text(if (u.apkUrl != null) "APK download" else "Kholo") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("Baad mein") } },
        )
    }
    confirmClear?.let { what ->
        ConfirmDialog(
            if (what == "chats") "Saari chats delete?" else "Saari banayi files delete?",
            "Ye wapas nahi aayengi.",
            onDismiss = { confirmClear = null },
        ) {
            confirmClear = null
            if (what == "chats") AppGraph.chats.clearAll() else scope.launch { AppGraph.media.clearAll() }
        }
    }
}

@Composable
private fun DefaultModelRow(label: String, kind: String, onClick: () -> Unit) {
    val m = AppGraph.providers.model(AppGraph.resolveModelKey(kind))
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(m?.name ?: "Koi nahi", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(Icons.Filled.SmartToy, null) },
        trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun PresetSheet(onDismiss: () -> Unit, onPick: (Preset) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Kaunsi key jodni hai?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            items(PRESETS) { p ->
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = { Text(p.note) },
                    modifier = Modifier.clickable { onPick(p) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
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
    var advanced by remember { mutableStateOf(p0.type == ProviderType.OPENAI_COMPAT) }
    var busy by remember { mutableStateOf(false) }
    var okMsg by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var errDetail by remember { mutableStateOf<String?>(null) }
    var confirmDel by remember { mutableStateOf(false) }
    val preset = PRESETS.firstOrNull { it.baseUrl == p0.baseUrl } ?: PRESETS.firstOrNull { it.type == p0.type }
    val needsKey = p0.type != ProviderType.POLLINATIONS

    fun current(): Provider = p0.copy(
        name = name.trim().ifBlank { p0.type.label },
        baseUrl = Auth.normalizeBase(p0.type, base),
        apiKey = key.replace(Regex("\\s"), ""),
        extraHeaders = headers.trim(),
        videoStyle = vstyle,
    )

    fun saveAndTest() {
        val p = current()
        prov.upsert(p)
        base = p.baseUrl
        scope.launch {
            busy = true
            okMsg = null
            errMsg = null
            errDetail = null
            try {
                val n = prov.refresh(p)
                val chatModel = ModelDefaults.chat(prov.models[p.id] ?: emptyList())
                if (chatModel != null && chatModel.caps.chat) {
                    try {
                        AiTasks.complete("", "Reply with just: OK", modelKey = chatModel.key)
                        okMsg = "Sab theek! $n models mile. Chat test pass (${chatModel.name})."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val (f, raw) = Friendly.explain(e)
                        okMsg = "$n models mile, lekin chat test fail (${chatModel.name}):"
                        errMsg = f
                        errDetail = raw
                    }
                } else {
                    okMsg = "Jud gaya. $n models mile."
                }
                AppGraph.ensureDefaults()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val (f, raw) = Friendly.explain(e)
                errMsg = f
                errDetail = raw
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
        actions = { IconButton(onClick = { confirmDel = true }) { Icon(Icons.Filled.DeleteOutline, "Delete") } },
    ) { pad ->
        ScrollColumn(pad) {
            if (needsKey) {
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, singleLine = true,
                    label = { Text("API key") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Dikhao")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                val keyUrl = preset?.keyUrl ?: ""
                if (keyUrl.isNotBlank()) TextButton(onClick = { uri.openUri(keyUrl) }) { Text("Key kahan milegi? →") }
            } else {
                InfoBox("Is provider ko key nahi chahiye. Free hai, thoda dheere chalta hai (1 image / 15 sec).")
            }
            if (p0.type == ProviderType.GEMINI) {
                InfoBox(
                    "Gemini free key par: Flash / Flash-Lite chat chalte hain. Pro, image (Nano Banana) aur video (Veo) " +
                        "ke liye AI Studio mein billing on karni padti hai. Free image ke liye 'Free images' jodo."
                )
            }
            Button(onClick = { saveAndTest() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(10.dp))
                    Text("Check ho raha hai…")
                } else {
                    Text("Save & check karo")
                }
            }
            okMsg?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
            errMsg?.let { ErrorCard(it, errDetail) }

            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Advanced chhupao" else "Advanced (naam, URL…)") }
            if (advanced) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = base, onValueChange = { base = it }, label = { Text("Base URL") }, singleLine = true,
                    supportingText = { if (p0.type == ProviderType.OPENAI_COMPAT) Text("Jaise https://api.example.com/v1") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (p0.type == ProviderType.OPENAI_COMPAT) {
                    Text("Video API (agar ye provider video banata hai)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VideoStyle.entries.forEach { s ->
                            FilterChip(selected = vstyle == s, onClick = { vstyle = s }, label = { Text(s.label) })
                        }
                    }
                }
                OutlinedTextField(
                    value = headers, onValueChange = { headers = it },
                    label = { Text("Extra headers (har line: Name: value)") },
                    minLines = 2, modifier = Modifier.fillMaxWidth(),
                )
            }

            val models = prov.models[p0.id] ?: emptyList()
            if (models.isNotEmpty()) {
                Text(
                    "${models.size} models · chat ${models.count { it.caps.chat }} · image ${models.count { it.caps.imageOut }} · video ${models.count { it.caps.videoOut }}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Key phone mein encrypted rehti hai aur sirf isi provider ko bheji jaati hai.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
