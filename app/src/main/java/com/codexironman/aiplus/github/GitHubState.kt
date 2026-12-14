package com.codexironman.aiplus.github

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.SecureStore
import com.codexironman.aiplus.core.isProbablyText
import kotlinx.coroutines.launch

data class OpenFile(val path: String, val sha: String, val bytes: ByteArray?, val isNew: Boolean, val original: String)

/** GitHub login, selected repo/branch/folder, open file and staged changes. */
class GitHubState(ctx: Context, private val secure: SecureStore) {
    private val prefs = ctx.getSharedPreferences("github", Context.MODE_PRIVATE)

    var token by mutableStateOf(secure.decrypt(prefs.getString("token", "") ?: ""))
        private set
    var login by mutableStateOf(prefs.getString("login", "") ?: "")
        private set

    val api = GitHubApi { token }
    val repos = mutableStateListOf<GhRepo>()
    var repo by mutableStateOf<GhRepo?>(null)
        private set
    var branch by mutableStateOf("")
        private set
    val branches = mutableStateListOf<String>()
    var path by mutableStateOf("")
    var refreshTick by mutableIntStateOf(0)

    var file by mutableStateOf<OpenFile?>(null)
        private set
    var fileLoading by mutableStateOf(false)
        private set
    var fileError by mutableStateOf<String?>(null)
        private set
    var editorText by mutableStateOf("")

    val staged = mutableStateListOf<Change>()

    suspend fun signIn(t: String) {
        val old = token
        token = t
        try {
            val u = api.user()
            login = u.optString("login")
            prefs.edit().putString("token", secure.encrypt(t)).putString("login", login).apply()
        } catch (e: Exception) {
            token = old
            throw e
        }
    }

    fun logout() {
        token = ""
        login = ""
        repos.clear()
        repo = null
        staged.clear()
        prefs.edit().clear().apply()
    }

    suspend fun loadRepos() {
        val list = api.repos()
        repos.clear()
        repos.addAll(list)
    }

    fun open(r: GhRepo) {
        repo = r
        branch = r.defaultBranch
        path = ""
        branches.clear()
        branches.add(r.defaultBranch)
        AppGraph.scope.launch {
            try {
                val b = api.branches(r.owner, r.name)
                if (b.isNotEmpty() && repo?.fullName == r.fullName) {
                    branches.clear()
                    branches.addAll(b)
                }
            } catch (e: Exception) {
            }
        }
    }

    fun switchBranch(b: String) {
        branch = b
        path = ""
        refreshTick++
    }

    fun addBranch(b: String) {
        if (!branches.contains(b)) branches.add(b)
        switchBranch(b)
    }

    fun openFile(p: String) {
        val r = repo ?: return
        file = OpenFile(p, "", null, false, "")
        editorText = ""
        fileError = null
        fileLoading = true
        AppGraph.scope.launch {
            try {
                val f = api.file(r.owner, r.name, p, branch)
                val text = if (isProbablyText(f.bytes)) String(f.bytes) else ""
                file = OpenFile(p, f.sha, f.bytes, false, text)
                editorText = stagedFor(p)?.bytes?.let { String(it) } ?: text
            } catch (e: Exception) {
                fileError = e.message ?: e.toString()
            } finally {
                fileLoading = false
            }
        }
    }

    fun newFile(p: String) {
        file = OpenFile(p, "", null, true, "")
        editorText = ""
        fileError = null
        fileLoading = false
    }

    fun stage(c: Change) {
        staged.removeAll { it.repo == c.repo && it.branch == c.branch && it.path == c.path }
        staged.add(c)
    }

    fun unstage(c: Change) {
        staged.removeAll { it.repo == c.repo && it.branch == c.branch && it.path == c.path }
    }

    fun stagedHere(): List<Change> = staged.filter { it.repo == repo?.fullName && it.branch == branch }

    fun stagedFor(p: String): Change? = stagedHere().firstOrNull { it.path == p }

    suspend fun commit(message: String): String {
        val r = repo ?: throw IllegalStateException("Repo select karo")
        val changes = stagedHere()
        val sha = api.commit(r.owner, r.name, branch, message, changes)
        val done = changes.map { it.path }.toSet()
        staged.removeAll { it.repo == r.fullName && it.branch == branch && it.path in done }
        refreshTick++
        return sha
    }
}
