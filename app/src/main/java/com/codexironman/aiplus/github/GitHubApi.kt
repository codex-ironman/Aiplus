package com.codexironman.aiplus.github

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.codexironman.aiplus.core.ApiException
import com.codexironman.aiplus.core.Http
import com.codexironman.aiplus.core.Media
import com.codexironman.aiplus.core.jarrOf
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.parseIso
import com.codexironman.aiplus.core.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class GhRepo(
    val owner: String, val name: String, val fullName: String, val isPrivate: Boolean, val defaultBranch: String,
    val description: String, val htmlUrl: String, val updated: Long,
) {
    companion object {
        fun from(o: JSONObject) = GhRepo(
            o.optJSONObject("owner")?.str("login") ?: o.optString("full_name").substringBefore('/'),
            o.optString("name"), o.optString("full_name"), o.optBoolean("private"),
            o.str("default_branch") ?: "main", o.str("description") ?: "", o.optString("html_url"),
            parseIso(o.str("pushed_at") ?: o.str("updated_at")),
        )
    }
}

data class GhItem(val name: String, val path: String, val type: String, val size: Long, val sha: String)
data class GhFileData(val sha: String, val bytes: ByteArray, val htmlUrl: String)

data class GhCommit(val sha: String, val message: String, val author: String, val date: Long, val url: String) {
    companion object {
        fun from(c: JSONObject): GhCommit {
            val cm = c.optJSONObject("commit")
            return GhCommit(
                c.optString("sha"), cm?.str("message") ?: "",
                cm?.optJSONObject("author")?.str("name") ?: c.optJSONObject("author")?.str("login") ?: "",
                parseIso(cm?.optJSONObject("author")?.str("date")), c.optString("html_url"),
            )
        }
    }
}

data class GhAsset(val id: Long, val name: String, val size: Long, val downloads: Int, val url: String)

data class GhRelease(
    val id: Long, val tag: String, val name: String, val body: String, val draft: Boolean, val prerelease: Boolean,
    val htmlUrl: String, val uploadUrl: String, val created: Long, val assets: List<GhAsset>,
) {
    companion object {
        fun from(o: JSONObject) = GhRelease(
            o.optLong("id"), o.optString("tag_name"), o.str("name") ?: "", o.str("body") ?: "", o.optBoolean("draft"),
            o.optBoolean("prerelease"), o.optString("html_url"), o.optString("upload_url"),
            parseIso(o.str("published_at") ?: o.str("created_at")),
            o.optJSONArray("assets").objects().map {
                GhAsset(it.optLong("id"), it.optString("name"), it.optLong("size"), it.optInt("download_count"), it.optString("browser_download_url"))
            },
        )
    }
}

data class GhRun(
    val id: Long, val name: String, val title: String, val branch: String, val status: String,
    val conclusion: String, val htmlUrl: String, val created: Long,
)

data class GhWorkflow(val id: Long, val name: String, val path: String, val state: String)
data class GhArtifact(val id: Long, val name: String, val size: Long, val expired: Boolean)

/** A staged change waiting for "Commit & Push". */
data class Change(
    val repo: String, val branch: String, val path: String, val bytes: ByteArray?,
    val delete: Boolean = false, val isNew: Boolean = false, val oldText: String? = null,
)

/** GitHub REST API with a personal access token. */
class GitHubApi(private val token: () -> String) {
    private val base = "https://api.github.com"

    private fun h(): Map<String, String> = mapOf(
        "Authorization" to "Bearer ${token()}",
        "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28",
        "User-Agent" to "AIPlus-Android",
    )

    private fun url(path: String, query: Map<String, String> = emptyMap()): String {
        val b: HttpUrl.Builder = base.toHttpUrl().newBuilder().addPathSegments(path.trim('/'))
        for ((k, v) in query) b.addQueryParameter(k, v)
        return b.build().toString()
    }

    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): JSONObject = Http.getJson(url(path, query), h())
    private suspend fun send(method: String, path: String, body: JSONObject?): JSONObject = Http.sendJson(method, url(path), h(), body)

    suspend fun user(): JSONObject = get("user")

    suspend fun repos(): List<GhRepo> {
        val out = ArrayList<GhRepo>()
        for (page in 1..5) {
            val arr = get("user/repos", mapOf("per_page" to "100", "sort" to "pushed", "page" to "$page")).optJSONArray("data").objects()
            out.addAll(arr.map { GhRepo.from(it) })
            if (arr.size < 100) break
        }
        return out
    }

    suspend fun createRepo(name: String, desc: String, isPrivate: Boolean): GhRepo = GhRepo.from(
        send("POST", "user/repos", jobj("name" to name, "description" to desc, "private" to isPrivate, "auto_init" to true))
    )

    suspend fun branches(o: String, r: String): List<String> =
        get("repos/$o/$r/branches", mapOf("per_page" to "100")).optJSONArray("data").objects().mapNotNull { it.str("name") }

    suspend fun createBranch(o: String, r: String, name: String, from: String) {
        val sha = get("repos/$o/$r/git/ref/heads/$from").optJSONObject("object")?.str("sha")
            ?: throw ApiException(404, "Branch $from nahi mila")
        send("POST", "repos/$o/$r/git/refs", jobj("ref" to "refs/heads/$name", "sha" to sha))
    }

    suspend fun list(o: String, r: String, path: String, ref: String): List<GhItem> {
        val res = try {
            get("repos/$o/$r/contents/$path", mapOf("ref" to ref))
        } catch (e: ApiException) {
            if (e.code == 404 && path.isEmpty()) return emptyList() else throw e
        }
        val arr = res.optJSONArray("data") ?: return emptyList()
        return arr.objects().map {
            GhItem(it.optString("name"), it.optString("path"), it.optString("type", "file"), it.optLong("size"), it.optString("sha"))
        }.sortedWith(compareBy<GhItem>({ it.type != "dir" }, { it.name.lowercase() }))
    }

    suspend fun file(o: String, r: String, path: String, ref: String): GhFileData {
        val res = get("repos/$o/$r/contents/$path", mapOf("ref" to ref))
        if (res.has("data")) throw ApiException(400, "Ye folder hai, file nahi")
        val sha = res.optString("sha")
        val content = res.str("content") ?: ""
        val bytes = if (content.isNotEmpty() && res.str("encoding") == "base64") Base64.decode(content, Base64.DEFAULT) else blob(o, r, sha)
        return GhFileData(sha, bytes, res.optString("html_url"))
    }

    private suspend fun blob(o: String, r: String, sha: String): ByteArray =
        Base64.decode(get("repos/$o/$r/git/blobs/$sha").str("content") ?: "", Base64.DEFAULT)

    suspend fun commits(o: String, r: String, branch: String): List<GhCommit> =
        get("repos/$o/$r/commits", mapOf("sha" to branch, "per_page" to "40")).optJSONArray("data").objects().map { GhCommit.from(it) }

    suspend fun compare(o: String, r: String, baseRef: String, head: String): List<GhCommit> =
        get("repos/$o/$r/compare/$baseRef...$head").optJSONArray("commits").objects().map { GhCommit.from(it) }

    /** Commits all staged changes in ONE commit and moves the branch (= push). */
    suspend fun commit(o: String, r: String, branch: String, message: String, changes: List<Change>): String {
        val ref = try {
            get("repos/$o/$r/git/ref/heads/$branch")
        } catch (e: ApiException) {
            if (e.code == 404 || e.code == 409) null else throw e
        }
        if (ref == null) {
            // Empty repo: the contents API can create the first commits.
            var last = ""
            for (c in changes.filter { !it.delete }) {
                val body = jobj("message" to message, "content" to Base64.encodeToString(c.bytes ?: ByteArray(0), Base64.NO_WRAP))
                last = send("PUT", "repos/$o/$r/contents/${c.path}", body).optJSONObject("commit")?.str("sha") ?: last
            }
            return last
        }
        val head = ref.optJSONObject("object")?.str("sha") ?: throw ApiException(500, "Branch ref missing")
        val baseTree = get("repos/$o/$r/git/commits/$head").optJSONObject("tree")?.str("sha")
            ?: throw ApiException(500, "Tree missing")
        val tree = JSONArray()
        for (c in changes) {
            if (c.delete) {
                tree.put(JSONObject().put("path", c.path).put("mode", "100644").put("type", "blob").put("sha", JSONObject.NULL))
            } else {
                val blob = send(
                    "POST", "repos/$o/$r/git/blobs",
                    jobj("content" to Base64.encodeToString(c.bytes ?: ByteArray(0), Base64.NO_WRAP), "encoding" to "base64"),
                )
                tree.put(jobj("path" to c.path, "mode" to (if (c.path.endsWith("gradlew")) "100755" else "100644"), "type" to "blob", "sha" to blob.str("sha")))
            }
        }
        val newTree = send("POST", "repos/$o/$r/git/trees", jobj("base_tree" to baseTree, "tree" to tree)).str("sha")
            ?: throw ApiException(500, "Tree create failed")
        val newCommit = send("POST", "repos/$o/$r/git/commits", jobj("message" to message, "tree" to newTree, "parents" to jarrOf(head)))
            .str("sha") ?: throw ApiException(500, "Commit failed")
        send("PATCH", "repos/$o/$r/git/refs/heads/$branch", jobj("sha" to newCommit, "force" to false))
        return newCommit
    }

    suspend fun releases(o: String, r: String): List<GhRelease> =
        get("repos/$o/$r/releases", mapOf("per_page" to "30")).optJSONArray("data").objects().map { GhRelease.from(it) }

    suspend fun createRelease(
        o: String, r: String, tag: String, target: String, name: String, body: String,
        draft: Boolean, pre: Boolean, autoNotes: Boolean,
    ): GhRelease = GhRelease.from(
        send(
            "POST", "repos/$o/$r/releases",
            jobj(
                "tag_name" to tag, "target_commitish" to target, "name" to name.ifBlank { tag }, "body" to body,
                "draft" to draft, "prerelease" to pre, "generate_release_notes" to autoNotes,
            ),
        )
    )

    suspend fun generateNotes(o: String, r: String, tag: String, target: String, prev: String?): String =
        send(
            "POST", "repos/$o/$r/releases/generate-notes",
            jobj("tag_name" to tag, "target_commitish" to target, "previous_tag_name" to prev),
        ).optString("body")

    suspend fun deleteRelease(o: String, r: String, id: Long) {
        send("DELETE", "repos/$o/$r/releases/$id", null)
    }

    suspend fun deleteAsset(o: String, r: String, id: Long) {
        send("DELETE", "repos/$o/$r/releases/assets/$id", null)
    }

    /** Streams a picked file straight to the release (works for big APKs). */
    suspend fun uploadAsset(ctx: Context, rel: GhRelease, uri: Uri): JSONObject = withContext(Dispatchers.IO) {
        val name = Media.queryName(ctx, uri).replace(' ', '_')
        val size = Media.querySize(ctx, uri)
        val mime: MediaType? = (ctx.contentResolver.getType(uri) ?: Media.mimeOf(name)).toMediaTypeOrNull()
        val body: RequestBody = if (size > 0) {
            object : RequestBody() {
                override fun contentType(): MediaType? = mime
                override fun contentLength(): Long = size
                override fun writeTo(sink: BufferedSink) {
                    ctx.contentResolver.openInputStream(uri)?.use { ins -> sink.writeAll(ins.source()) }
                }
            }
        } else {
            Media.readUri(ctx, uri).toRequestBody(mime)
        }
        val up = rel.uploadUrl.substringBefore("{").toHttpUrl().newBuilder().addQueryParameter("name", name).build().toString()
        Http.json(Http.request(up, h()).post(body).build())
    }

    suspend fun runs(o: String, r: String): List<GhRun> =
        get("repos/$o/$r/actions/runs", mapOf("per_page" to "25")).optJSONArray("workflow_runs").objects().map {
            GhRun(
                it.optLong("id"), it.optString("name"), it.str("display_title") ?: it.optString("name"),
                it.optString("head_branch"), it.optString("status"), it.str("conclusion") ?: "",
                it.optString("html_url"), parseIso(it.str("created_at")),
            )
        }

    suspend fun workflows(o: String, r: String): List<GhWorkflow> =
        get("repos/$o/$r/actions/workflows").optJSONArray("workflows").objects().map {
            GhWorkflow(it.optLong("id"), it.optString("name"), it.optString("path"), it.optString("state"))
        }

    suspend fun dispatch(o: String, r: String, workflowId: Long, ref: String) {
        send("POST", "repos/$o/$r/actions/workflows/$workflowId/dispatches", jobj("ref" to ref))
    }

    suspend fun rerun(o: String, r: String, runId: Long) {
        send("POST", "repos/$o/$r/actions/runs/$runId/rerun", JSONObject())
    }

    suspend fun artifacts(o: String, r: String, runId: Long): List<GhArtifact> =
        get("repos/$o/$r/actions/runs/$runId/artifacts").optJSONArray("artifacts").objects().map {
            GhArtifact(it.optLong("id"), it.optString("name"), it.optLong("size_in_bytes"), it.optBoolean("expired"))
        }

    suspend fun downloadArtifact(o: String, r: String, id: Long, dest: File) {
        Http.download(url("repos/$o/$r/actions/artifacts/$id/zip"), h(), dest)
    }
}
