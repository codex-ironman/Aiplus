package com.codexironman.aiplus.ai

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.codexironman.aiplus.AppGraph
import com.codexironman.aiplus.core.ApiException
import com.codexironman.aiplus.core.jarr
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.uid
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.VideoJob
import com.codexironman.aiplus.data.jobFrom
import com.codexironman.aiplus.data.toJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Keeps video jobs running in the background (app scope) and survives app restarts. */
class VideoJobManager(ctx: Context, private val scope: CoroutineScope) {
    private val prefs = ctx.getSharedPreferences("videos", Context.MODE_PRIVATE)
    val jobs = mutableStateListOf<VideoJob>()

    init {
        try {
            JSONArray(prefs.getString("jobs", "[]") ?: "[]").objects().forEach { jobs.add(jobFrom(it)) }
        } catch (e: Exception) {
        }
    }

    private fun save() {
        prefs.edit().putString("jobs", jarr(jobs.map { it.toJson() }).toString()).apply()
    }

    private fun update(id: String, f: (VideoJob) -> VideoJob) {
        val i = jobs.indexOfFirst { it.id == id }
        if (i >= 0) {
            jobs[i] = f(jobs[i])
            save()
        }
    }

    /** Resume polling for unfinished jobs after the app restarts. */
    fun resume() {
        jobs.filter { it.status == "running" || it.status == "starting" }.forEach { j ->
            if (j.remoteId.isBlank()) update(j.id) { it.copy(status = "failed", error = "Beech mein ruk gaya") }
            else scope.launch { pollLoop(j.id) }
        }
    }

    /** Returns an error message, or null when the job was queued. */
    fun submit(p: Provider, m: ModelInfo, vp: VideoParams): String? {
        val api = VideoClient.apiFor(p) ?: return "Is provider mein video API nahi hai (Settings → provider → video style)"
        val job = VideoJob(uid(), p.id, m.id, m.name, vp.prompt, api.name, params = vp.toJson().toString())
        jobs.add(0, job)
        save()
        scope.launch {
            try {
                val rid = VideoClient.start(p, m, api, vp)
                update(job.id) { it.copy(remoteId = rid, status = "running") }
                pollLoop(job.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update(job.id) { it.copy(status = "failed", error = e.message ?: e.toString()) }
            }
        }
        return null
    }

    fun retry(job: VideoJob): String? {
        val p = AppGraph.providers.get(job.providerId) ?: return "Provider nahi mila"
        val m = AppGraph.providers.model("${job.providerId}|${job.modelId}") ?: ModelInfo(job.providerId, job.modelId)
        val vp = try {
            VideoParams.from(JSONObject(job.params))
        } catch (e: Exception) {
            VideoParams(job.prompt)
        }
        delete(job)
        return submit(p, m, vp)
    }

    fun delete(job: VideoJob) {
        jobs.removeAll { it.id == job.id }
        save()
    }

    private suspend fun pollLoop(id: String) {
        val started = System.currentTimeMillis()
        var failures = 0
        while (true) {
            delay(7000)
            val job = jobs.firstOrNull { it.id == id } ?: return
            if (job.status != "running") return
            val p = AppGraph.providers.get(job.providerId)
            if (p == null) {
                update(id) { it.copy(status = "failed", error = "Provider delete ho gaya") }
                return
            }
            val api = try {
                VideoApi.valueOf(job.api)
            } catch (e: Exception) {
                return
            }
            val r = try {
                VideoClient.poll(p, api, job.remoteId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures++
                val fatal = e is ApiException && e.code in 400..499 && e.code != 429 && e.code != 408
                if (fatal || failures > 20) {
                    update(id) { it.copy(status = "failed", error = e.message ?: e.toString()) }
                    return
                }
                continue
            }
            failures = 0
            if (r.failed) {
                update(id) { it.copy(status = "failed", error = r.error) }
                return
            }
            if (r.done) {
                try {
                    val f = AppGraph.media.newVideoFile()
                    VideoClient.download(p, r, f)
                    update(id) { it.copy(status = "done", path = f.absolutePath, progress = 100) }
                    AppGraph.media.addVideo(f, job.prompt, job.modelName)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    update(id) { it.copy(status = "failed", error = "Download failed: ${e.message}") }
                }
                return
            }
            if (r.progress != job.progress) update(id) { it.copy(progress = r.progress) }
            if (System.currentTimeMillis() - started > 60 * 60_000L) {
                update(id) { it.copy(status = "failed", error = "Timeout (60 min)") }
                return
            }
        }
    }
}
