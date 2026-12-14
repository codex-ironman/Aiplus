@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.codexironman.aiplus.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.ai.AiTasks
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.humanSize
import com.codexironman.aiplus.core.isProbablyText
import com.codexironman.aiplus.core.miniDiff
import com.codexironman.aiplus.core.nextVersion
import com.codexironman.aiplus.core.stripFence
import com.codexironman.aiplus.core.timeAgo
import com.codexironman.aiplus.core.toast
import com.codexironman.aiplus.github.Change
import com.codexironman.aiplus.github.GhArtifact
import com.codexironman.aiplus.github.GhCommit
import com.codexironman.aiplus.github.GhItem
import com.codexironman.aiplus.github.GhRelease
import com.codexironman.aiplus.github.GhRun
import com.codexironman.aiplus.github.GhWorkflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ============================ HOME (login + repos) ============================

@Composable
fun GitHubHomeScreen(nav: NavController) {
    val gh = AppGraph.github
    if (gh.token.isBlank()) {
        GitHubLogin()
        return
    }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var newRepo by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            loading = true
            error = null
            try {
                gh.loadRepos()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(gh.token) { if (gh.repos.isEmpty()) load() }

    ScreenScaffold(
        title = "GitHub",
        subtitle = "@${gh.login}",
        actions = {
            IconButton(onClick = { load() }) { Icon(Icons.Filled.Refresh, "Refresh") }
            IconButton(onClick = { confirmLogout = true }) { Icon(Icons.Filled.Logout, "Logout") }
        },
        fab = {
            ExtendedFloatingActionButton(onClick = { newRepo = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New repo") })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Repo search karo") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { ErrorBox(it, Modifier.padding(12.dp)) }
            }
            val repos = gh.repos.filter { q.isBlank() || it.fullName.contains(q, true) || it.description.contains(q, true) }
            items(repos, key = { it.fullName }) { r ->
                ListItem(
                    headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            r.owner + (if (r.description.isNotBlank()) " · ${r.description}" else ""),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingContent = { Icon(if (r.isPrivate) Icons.Filled.Lock else Icons.Filled.Folder, null) },
                    trailingContent = { Text(timeAgo(r.updated), style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.clickable {
                        gh.open(r)
                        nav.navigate("repo")
                    },
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (newRepo) NewRepoDialog(onDismiss = { newRepo = false }) { newRepo = false; load() }
    if (confirmLogout) {
        ConfirmDialog("GitHub se logout?", "Token phone se hata diya jayega.", onDismiss = { confirmLogout = false }) {
            confirmLogout = false
            gh.logout()
        }
    }
}

@Composable
private fun GitHubLogin() {
    val gh = AppGraph.github
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    ScreenScaffold(title = "GitHub connect") { pad ->
        ScrollColumn(pad) {
            Text("GitHub link karne ke liye Personal Access Token chahiye.", style = MaterialTheme.typography.titleSmall)
            Text("Is token se app aapke repos dekh sakta hai, files edit, commit, push, release aur Actions chala sakta hai.")
            OutlinedButton(onClick = {
                uri.openUri("https://github.com/settings/tokens/new?scopes=repo,workflow&description=AI%20Plus%20app")
            }) { Text("1. Token banao (GitHub khulega)") }
            OutlinedTextField(
                value = token, onValueChange = { token = it.trim() }, singleLine = true,
                label = { Text("2. Token paste karo (ghp_… / github_pat_…)") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(enabled = token.isNotBlank() && !busy, onClick = {
                scope.launch {
                    busy = true
                    err = null
                    try {
                        gh.signIn(token)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        err = e.message
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Check ho raha hai…" else "3. Connect") }
            err?.let { ErrorBox(it) }
            InfoBox(
                "Token phone mein encrypted (Android Keystore) save hota hai.\n" +
                    "Fine-grained token ho to: Contents, Actions, Workflows = Read & write; Metadata = Read."
            )
        }
    }
}

@Composable
private fun NewRepoDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var priv by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Naya repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.replace(' ', '-') }, label = { Text("Naam") }, singleLine = true)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                CheckRow("Private repo", priv) { priv = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                scope.launch {
                    busy = true
                    try {
                        AppGraph.github.api.createRepo(name.trim(), desc, priv)
                        toast(ctx, "Repo ban gaya ✓")
                        onDone()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(ctx, e.message ?: "Error")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "…" else "Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ============================ REPO ============================

@Composable
fun RepoScreen(nav: NavController) {
    val gh = AppGraph.github
    val repo = gh.repo
    if (repo == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var branchMenu by remember { mutableStateOf(false) }
    var newBranch by remember { mutableStateOf(false) }
    val staged = gh.stagedHere()

    ScreenScaffold(
        title = repo.name,
        subtitle = "⎇ ${gh.branch}  (badalne ke liye tap)",
        onTitleClick = { branchMenu = true },
        onBack = { nav.popBackStack() },
        actions = {
            Box {
                IconButton(onClick = { branchMenu = true }) { Icon(Icons.Filled.CallSplit, "Branch") }
                DropdownMenu(expanded = branchMenu, onDismissRequest = { branchMenu = false }) {
                    gh.branches.forEach { b ->
                        DropdownMenuItem(
                            text = { Text(b) },
                            leadingIcon = { if (b == gh.branch) Icon(Icons.Filled.Check, null) },
                            onClick = {
                                branchMenu = false
                                gh.switchBranch(b)
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("+ Nayi branch") }, onClick = {
                        branchMenu = false
                        newBranch = true
                    })
                }
            }
            IconButton(onClick = { uri.openUri(repo.htmlUrl) }) { Icon(Icons.Filled.OpenInNew, "Browser") }
        },
        bottomBar = {
            if (staged.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${staged.size} change(s) staged", Modifier.weight(1f))
                        Button(onClick = { nav.navigate("commit") }) {
                            Icon(Icons.Filled.CloudUpload, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Commit & Push")
                        }
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                listOf("Files", "Commits", "Releases", "Actions").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                }
            }
            when (tab) {
                0 -> FilesTab(nav)
                1 -> CommitsTab()
                2 -> ReleasesTab()
                else -> ActionsTab()
            }
        }
    }

    if (newBranch) {
        TextInputDialog("Nayi branch (${gh.branch} se)", label = "Branch name", onDismiss = { newBranch = false }) { name ->
            newBranch = false
            scope.launch {
                try {
                    gh.api.createBranch(repo.owner, repo.name, name.trim(), gh.branch)
                    gh.addBranch(name.trim())
                    toast(ctx, "Branch ban gayi ✓")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "Error")
                }
            }
        }
    }
}

@Composable
private fun FilesTab(nav: NavController) {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<GhItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var newFile by remember { mutableStateOf(false) }
    var uploadUri by remember { mutableStateOf<Uri?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val path = gh.path

    LaunchedEffect(path, gh.branch, repo.fullName, gh.refreshTick, reload) {
        loading = true
        error = null
        try {
            entries = gh.api.list(repo.owner, repo.name, path, gh.branch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            entries = emptyList()
            error = e.message
        } finally {
            loading = false
        }
    }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) uploadUri = u }
    val stagedPaths = gh.stagedHere().map { it.path }.toSet()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "/$path", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { newFile = true }) { Icon(Icons.Filled.NoteAdd, "New file") }
                IconButton(onClick = { upload.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.FileUpload, "Upload") }
                IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorBox(it, Modifier.padding(8.dp)) }
            if (!loading && error == null && entries.isEmpty() && path.isEmpty()) {
                InfoBox("Repo khaali hai. ➕ se file banao ya ⬆ se upload karo, phir Commit & Push.", Modifier.padding(8.dp))
            }
        }
        if (path.isNotEmpty()) {
            item {
                ListItem(
                    headlineContent = { Text("..") },
                    leadingContent = { Icon(Icons.Filled.ArrowUpward, null) },
                    modifier = Modifier.clickable { gh.path = path.substringBeforeLast('/', "") },
                )
            }
        }
        items(entries, key = { it.path }) { f ->
            ListItem(
                headlineContent = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(if (f.type == "dir") "Folder" else humanSize(f.size)) },
                leadingContent = {
                    Icon(
                        if (f.type == "dir") Icons.Filled.Folder else Icons.Filled.Description, null,
                        tint = if (f.type == "dir") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingContent = { if (f.path in stagedPaths) Text("● staged", color = MaterialTheme.colorScheme.tertiary) },
                modifier = Modifier.clickable {
                    if (f.type == "dir") gh.path = f.path
                    else {
                        gh.openFile(f.path)
                        nav.navigate("file")
                    }
                },
            )
        }
        // Staged new files in this folder that are not on GitHub yet
        val pending = gh.stagedHere().filter { it.isNew && it.path.substringBeforeLast('/', "") == path && entries.none { e -> e.path == it.path } }
        items(pending, key = { "new_" + it.path }) { c ->
            ListItem(
                headlineContent = { Text(c.path.substringAfterLast('/')) },
                supportingContent = { Text("Nayi file (staged)") },
                leadingContent = { Icon(Icons.Filled.NoteAdd, null, tint = MaterialTheme.colorScheme.tertiary) },
            )
        }
        item { Spacer(Modifier.height(80.dp)) }
    }

    if (newFile) {
        TextInputDialog("Nayi file", label = "Naam (jaise README.md ya src/main.py)", onDismiss = { newFile = false }) { name ->
            newFile = false
            val full = (if (path.isEmpty()) "" else "$path/") + name.trim().trimStart('/')
            gh.newFile(full)
            nav.navigate("file")
        }
    }
    uploadUri?.let { u ->
        val defName = remember(u) { Media.queryName(ctx, u) }
        TextInputDialog(
            "Repo mein upload", initial = (if (path.isEmpty()) "" else "$path/") + defName,
            label = "Repo path", onDismiss = { uploadUri = null },
        ) { target ->
            uploadUri = null
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { Media.readUri(ctx, u) }
                gh.stage(Change(repo.fullName, gh.branch, target.trim().trimStart('/'), bytes, isNew = true))
                toast(ctx, "Staged ✓ — ab Commit & Push karo")
            }
        }
    }
}

@Composable
private fun CommitsTab() {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val uri = LocalUriHandler.current
    var list by remember { mutableStateOf<List<GhCommit>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(repo.fullName, gh.branch, gh.refreshTick) {
        loading = true
        error = null
        try {
            list = gh.api.commits(repo.owner, repo.name, gh.branch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        } finally {
            loading = false
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorBox(it, Modifier.padding(8.dp)) }
        }
        items(list, key = { it.sha }) { c ->
            ListItem(
                headlineContent = { Text(c.message.lines().first(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${c.sha.take(7)} · ${c.author} · ${timeAgo(c.date)}") },
                leadingContent = { Icon(Icons.Filled.History, null) },
                modifier = Modifier.clickable { uri.openUri(c.url) },
            )
        }
    }
}

@Composable
private fun ReleasesTab() {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<GhRelease>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var create by remember { mutableStateOf(false) }
    var uploadFor by remember { mutableStateOf<GhRelease?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf<GhRelease?>(null) }

    LaunchedEffect(repo.fullName, reload) {
        loading = true
        error = null
        try {
            list = gh.api.releases(repo.owner, repo.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        } finally {
            loading = false
        }
    }
    val pickAsset = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        val rel = uploadFor
        if (u != null && rel != null) {
            scope.launch {
                uploading = true
                try {
                    gh.api.uploadAsset(ctx, rel, u)
                    toast(ctx, "Upload ho gaya ✓")
                    reload++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "Upload failed")
                } finally {
                    uploading = false
                    uploadFor = null
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { create = true }) {
                    Icon(Icons.Filled.NewReleases, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Nayi release")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (loading || uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (uploading) Text("File upload ho rahi hai…", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium)
            error?.let { ErrorBox(it, Modifier.padding(8.dp)) }
            if (!loading && list.isEmpty() && error == null) InfoBox("Abhi koi release nahi.", Modifier.padding(8.dp))
        }
        items(list, key = { it.id }) { r ->
            ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name.ifBlank { r.tag }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (r.draft) AssistChip(onClick = {}, label = { Text("Draft") })
                        if (r.prerelease) AssistChip(onClick = {}, label = { Text("Pre") })
                    }
                    Text("🏷 ${r.tag} · ${timeAgo(r.created)}", style = MaterialTheme.typography.labelSmall)
                    if (r.body.isNotBlank()) Text(r.body.take(300), style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    r.assets.forEach { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AttachFile, null, Modifier.size(16.dp))
                            Text(
                                "${a.name} · ${humanSize(a.size)} · ⬇${a.downloads}",
                                Modifier.weight(1f).clickable { uri.openUri(a.url) },
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = {
                                scope.launch {
                                    try {
                                        gh.api.deleteAsset(repo.owner, repo.name, a.id)
                                        reload++
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        toast(ctx, e.message ?: "Error")
                                    }
                                }
                            }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Delete asset", Modifier.size(16.dp)) }
                        }
                    }
                    Row {
                        TextButton(onClick = {
                            uploadFor = r
                            pickAsset.launch(arrayOf("*/*"))
                        }, enabled = !uploading) { Text("⬆ File/APK upload") }
                        TextButton(onClick = { uri.openUri(r.htmlUrl) }) { Text("Open") }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { confirmDel = r }) { Icon(Icons.Filled.DeleteOutline, "Delete release") }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }

    if (create) {
        NewReleaseDialog(latestTag = list.firstOrNull()?.tag, onDismiss = { create = false }) {
            create = false
            reload++
        }
    }
    confirmDel?.let { r ->
        ConfirmDialog("Release delete karein?", "${r.tag} (tag nahi hatega)", onDismiss = { confirmDel = null }) {
            confirmDel = null
            scope.launch {
                try {
                    gh.api.deleteRelease(repo.owner, repo.name, r.id)
                    reload++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "Error")
                }
            }
        }
    }
}

@Composable
private fun NewReleaseDialog(latestTag: String?, onDismiss: () -> Unit, onCreated: () -> Unit) {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tag by remember { mutableStateOf(nextVersion(latestTag)) }
    var target by remember { mutableStateOf(gh.branch) }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf(false) }
    var pre by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nayi release") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = tag, onValueChange = { tag = it.trim() }, label = { Text("Tag (jaise v1.0.1)") }, singleLine = true)
                OutlinedTextField(value = target, onValueChange = { target = it.trim() }, label = { Text("Branch / commit") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (optional)") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release notes") }, minLines = 3, maxLines = 10)
                Row {
                    TextButton(enabled = !aiBusy, onClick = {
                        scope.launch {
                            aiBusy = true
                            try {
                                val commits = if (latestTag != null) gh.api.compare(repo.owner, repo.name, latestTag, target)
                                else gh.api.commits(repo.owner, repo.name, target).take(30)
                                val log = commits.joinToString("\n") { "- " + it.message.lines().first() }
                                notes = AiTasks.complete(
                                    "You write short, friendly GitHub release notes in Markdown with sections like " +
                                        "✨ New, 🐛 Fixes, 🔧 Other. Skip empty sections. Output only the notes.",
                                    "Release $tag of ${repo.fullName}. Commits:\n$log",
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(ctx, e.message ?: "AI error")
                            } finally {
                                aiBusy = false
                            }
                        }
                    }) { Text(if (aiBusy) "Likh raha hai…" else "✨ AI notes") }
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                notes = gh.api.generateNotes(repo.owner, repo.name, tag, target, latestTag)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(ctx, e.message ?: "Error")
                            }
                        }
                    }) { Text("GitHub notes") }
                }
                CheckRow("Draft", draft) { draft = it }
                CheckRow("Pre-release", pre) { pre = it }
                CheckRow("Notes ke saath GitHub auto-notes bhi jodo", auto) { auto = it }
                Text("Release banne ke baad 'File/APK upload' se file lagao.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = tag.isNotBlank() && !busy, onClick = {
                scope.launch {
                    busy = true
                    try {
                        gh.api.createRelease(repo.owner, repo.name, tag, target, title, notes, draft, pre, auto)
                        toast(ctx, "Release ban gayi ✓")
                        onCreated()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast(ctx, e.message ?: "Error")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "…" else "Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ActionsTab() {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var runs by remember { mutableStateOf<List<GhRun>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var workflows by remember { mutableStateOf<List<GhWorkflow>?>(null) }
    var artifactsFor by remember { mutableStateOf<GhRun?>(null) }

    LaunchedEffect(repo.fullName, reload) {
        loading = true
        error = null
        try {
            runs = gh.api.runs(repo.owner, repo.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        } finally {
            loading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    scope.launch {
                        try {
                            workflows = gh.api.workflows(repo.owner, repo.name)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast(ctx, e.message ?: "Error")
                        }
                    }
                }) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Workflow chalao")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { ErrorBox(it, Modifier.padding(8.dp)) }
            if (!loading && runs.isEmpty() && error == null) InfoBox("Koi Actions run nahi mila.", Modifier.padding(8.dp))
        }
        items(runs, key = { it.id }) { run ->
            val (icon, color) = when {
                run.status != "completed" -> Icons.Filled.HourglassEmpty to MaterialTheme.colorScheme.tertiary
                run.conclusion == "success" -> Icons.Filled.CheckCircle to Color(0xFF2E7D32)
                run.conclusion == "failure" -> Icons.Filled.Cancel to MaterialTheme.colorScheme.error
                else -> Icons.Filled.RemoveCircleOutline to MaterialTheme.colorScheme.outline
            }
            ListItem(
                headlineContent = { Text(run.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Text("${run.name} · ${run.branch} · ${run.conclusion.ifBlank { run.status }} · ${timeAgo(run.created)}")
                },
                leadingContent = { Icon(icon, null, tint = color) },
                trailingContent = {
                    Row {
                        if (run.status == "completed") {
                            IconButton(onClick = { artifactsFor = run }) { Icon(Icons.Filled.Archive, "Artifacts") }
                            IconButton(onClick = {
                                scope.launch {
                                    try {
                                        gh.api.rerun(repo.owner, repo.name, run.id)
                                        toast(ctx, "Re-run shuru ✓")
                                        reload++
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        toast(ctx, e.message ?: "Error")
                                    }
                                }
                            }) { Icon(Icons.Filled.Replay, "Re-run") }
                        }
                    }
                },
                modifier = Modifier.clickable { uri.openUri(run.htmlUrl) },
            )
        }
        item { Spacer(Modifier.height(80.dp)) }
    }

    workflows?.let { wf ->
        AlertDialog(
            onDismissRequest = { workflows = null },
            title = { Text("Kaunsa workflow (${gh.branch} par)?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (wf.isEmpty()) Text("Is repo mein koi workflow nahi (.github/workflows).")
                    wf.forEach { w ->
                        ListItem(
                            headlineContent = { Text(w.name) },
                            supportingContent = { Text(w.path) },
                            modifier = Modifier.clickable {
                                workflows = null
                                scope.launch {
                                    try {
                                        gh.api.dispatch(repo.owner, repo.name, w.id, gh.branch)
                                        toast(ctx, "Workflow shuru ✓")
                                        reload++
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        toast(ctx, (e.message ?: "Error") + " (workflow mein 'workflow_dispatch' chahiye)")
                                    }
                                }
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { workflows = null }) { Text("Close") } },
        )
    }
    artifactsFor?.let { run -> ArtifactsDialog(run) { artifactsFor = null } }
}

@Composable
private fun ArtifactsDialog(run: GhRun, onDismiss: () -> Unit) {
    val gh = AppGraph.github
    val repo = gh.repo ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<GhArtifact>?>(null) }
    var busy by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(run.id) {
        list = try {
            gh.api.artifacts(repo.owner, repo.name, run.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast(ctx, e.message ?: "Error")
            emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Artifacts") },
        text = {
            Column {
                val l = list
                when {
                    l == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    l.isEmpty() -> Text("Is run mein koi artifact nahi.")
                    else -> l.forEach { a ->
                        ListItem(
                            headlineContent = { Text(a.name) },
                            supportingContent = { Text(if (a.expired) "Expired" else humanSize(a.size) + " · zip") },
                            trailingContent = { if (busy == a.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
                            modifier = Modifier.clickable(enabled = !a.expired && busy == null) {
                                scope.launch {
                                    busy = a.id
                                    try {
                                        val f = File(ctx.cacheDir, "${a.name}.zip")
                                        gh.api.downloadArtifact(repo.owner, repo.name, a.id, f)
                                        val ok = withContext(Dispatchers.IO) { Media.saveToDownloads(ctx, f, f.name, "application/zip") }
                                        toast(ctx, if (ok) "Download/AIPlus mein save ✓" else "Save failed")
                                        f.delete()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        toast(ctx, e.message ?: "Download failed")
                                    } finally {
                                        busy = null
                                    }
                                }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ============================ FILE VIEW / EDIT ============================

@Composable
fun FileScreen(nav: NavController) {
    val gh = AppGraph.github
    val repo = gh.repo
    val f = gh.file
    if (repo == null || f == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var editing by remember(f.path) { mutableStateOf(f.isNew) }
    var aiDialog by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val bytes = f.bytes
    val isText = bytes == null || isProbablyText(bytes)
    val isImage = bytes != null && !isText && Media.mimeOf(f.path).startsWith("image/")
    val changed = isText && (f.isNew || gh.editorText != f.original)

    fun stageNow() {
        gh.stage(
            Change(
                repo.fullName, gh.branch, f.path, gh.editorText.toByteArray(),
                isNew = f.isNew, oldText = if (f.isNew) null else f.original,
            )
        )
        toast(ctx, "Staged ✓ — Commit & Push karna na bhoolo")
        nav.popBackStack()
    }

    BackHandler(enabled = aiBusy) { toast(ctx, "AI kaam kar raha hai, ruko…") }

    ScreenScaffold(
        title = f.path.substringAfterLast('/'),
        subtitle = "${repo.name} ⎇ ${gh.branch}" + if (gh.stagedFor(f.path) != null) " · staged" else "",
        onBack = { nav.popBackStack() },
        actions = {
            if (isText) {
                IconButton(onClick = { aiDialog = true }, enabled = !aiBusy && !gh.fileLoading) {
                    if (aiBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.AutoAwesome, "AI edit")
                }
                IconButton(onClick = { editing = !editing }) {
                    Icon(if (editing) Icons.Filled.Visibility else Icons.Filled.Edit, if (editing) "View" else "Edit")
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (isText) {
                        DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }, onClick = {
                            menu = false
                            clip.setText(AnnotatedString(gh.editorText))
                            toast(ctx, "Copied")
                        })
                        DropdownMenuItem(text = { Text("AI se poochho (chat)") }, leadingIcon = { Icon(Icons.Filled.Forum, null) }, onClick = {
                            menu = false
                            val chat = AppGraph.chats.create(
                                system = "You are an expert code reviewer and software engineer.",
                                title = "📄 " + f.path.substringAfterLast('/'),
                            )
                            AppGraph.drafts[chat.id] = ("File `${f.path}` (repo ${repo.fullName}):\n```\n${gh.editorText.take(60000)}\n```\n\nSawal: ") to emptyList()
                            nav.navigate("chat/${chat.id}")
                        })
                    }
                    if (!f.isNew) {
                        DropdownMenuItem(text = { Text("File delete (stage)") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = {
                            menu = false
                            confirmDelete = true
                        })
                    }
                }
            }
        },
        bottomBar = {
            if (changed) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (f.isNew) "Nayi file" else "Badlaav hue hain", Modifier.weight(1f))
                        Button(onClick = { stageNow() }) { Text("Stage change") }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            when {
                gh.fileLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                gh.fileError != null -> ErrorBox(gh.fileError ?: "", Modifier.padding(12.dp))
                isImage -> {
                    val bmp = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                    if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().padding(12.dp))
                    else Text("Image dikhayi nahi ja sakti", Modifier.padding(16.dp))
                }
                !isText -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Binary file (${humanSize((bytes?.size ?: 0).toLong())})")
                    Button(onClick = {
                        scope.launch {
                            val tmp = File(ctx.cacheDir, f.path.substringAfterLast('/'))
                            val ok = withContext(Dispatchers.IO) {
                                tmp.writeBytes(bytes ?: ByteArray(0))
                                Media.saveToDownloads(ctx, tmp, tmp.name, Media.mimeOf(tmp.name))
                            }
                            toast(ctx, if (ok) "Download/AIPlus mein save ✓" else "Save failed")
                        }
                    }) { Text("Phone mein download karo") }
                }
                editing -> BasicTextField(
                    value = gh.editorText,
                    onValueChange = { gh.editorText = it },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
                )
                else -> SelectionContainer {
                    Text(
                        gh.editorText.ifEmpty { "(khaali file)" },
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()).padding(10.dp),
                    )
                }
            }
        }
    }

    if (aiDialog) {
        TextInputDialog(
            "✨ AI se file badlo", label = "Kya change karna hai? (jaise: dark mode add karo, bug fix karo)",
            multiline = true, confirm = "Karo", onDismiss = { aiDialog = false },
        ) { instruction ->
            aiDialog = false
            scope.launch {
                aiBusy = true
                try {
                    val result = AiTasks.complete(
                        "You are a senior software engineer editing one file. Apply the user's instruction and return ONLY " +
                            "the complete updated file content. No explanations, no markdown fences.",
                        "File path: ${f.path}\n\nInstruction: $instruction\n\nCurrent content:\n```\n${gh.editorText}\n```",
                    )
                    if (result.isBlank()) toast(ctx, "AI ne khaali jawab diya")
                    else {
                        gh.editorText = stripFence(result)
                        editing = true
                        toast(ctx, "AI changes aa gaye — check karke 'Stage change' dabao")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "AI error")
                } finally {
                    aiBusy = false
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog("File delete karein?", "${f.path} delete stage hogi. Commit & Push par hategi.", onDismiss = { confirmDelete = false }) {
            confirmDelete = false
            gh.stage(Change(repo.fullName, gh.branch, f.path, null, delete = true))
            toast(ctx, "Delete staged ✓")
            nav.popBackStack()
        }
    }
}

// ============================ COMMIT & PUSH ============================

@Composable
fun CommitScreen(nav: NavController) {
    val gh = AppGraph.github
    val repo = gh.repo
    if (repo == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val staged = gh.stagedHere()
    var msg by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    fun summary(): String = staged.joinToString("\n\n") { c ->
        when {
            c.delete -> "Deleted: ${c.path}"
            c.isNew || c.oldText == null -> "Added: ${c.path}\n" + (c.bytes?.let { b ->
                if (isProbablyText(b)) String(b).take(1500) else "(binary ${b.size} bytes)"
            } ?: "")
            else -> "Modified: ${c.path}\n" + miniDiff(c.oldText ?: "", String(c.bytes ?: ByteArray(0)))
        }
    }.take(12000)

    ScreenScaffold(title = "Commit & Push", subtitle = "${repo.fullName} ⎇ ${gh.branch}", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = msg, onValueChange = { msg = it }, label = { Text("Commit message") },
                        minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(enabled = !aiBusy && staged.isNotEmpty(), onClick = {
                        scope.launch {
                            aiBusy = true
                            try {
                                msg = stripFence(
                                    AiTasks.complete(
                                        "Write a git commit message in conventional-commits style for these changes. " +
                                            "First line max 72 chars, then an optional short body. Output only the message.",
                                        summary(),
                                    )
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast(ctx, e.message ?: "AI error")
                            } finally {
                                aiBusy = false
                            }
                        }
                    }) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (aiBusy) "Likh raha hai…" else "AI se message likhwao")
                    }
                    Button(
                        enabled = !busy && staged.isNotEmpty() && msg.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                busy = true
                                err = null
                                try {
                                    val sha = gh.commit(msg.trim())
                                    toast(ctx, "Push ho gaya ✓ ${sha.take(7)}")
                                    nav.popBackStack()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    err = e.message ?: e.toString()
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Filled.CloudUpload, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (busy) "Push ho raha hai…" else "Commit & Push (${staged.size})")
                    }
                    err?.let { ErrorBox(it) }
                    if (staged.isEmpty()) InfoBox("Koi change staged nahi hai.")
                }
            }
            items(staged, key = { it.path }) { c ->
                ListItem(
                    headlineContent = { Text(c.path, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            when {
                                c.delete -> "🗑 Delete"
                                c.isNew -> "➕ Nayi file"
                                else -> "✏️ Modified"
                            } + (c.bytes?.let { " · ${humanSize(it.size.toLong())}" } ?: "")
                        )
                    },
                    trailingContent = { IconButton(onClick = { gh.unstage(c) }) { Icon(Icons.Filled.Close, "Unstage") } },
                )
            }
        }
    }
}
