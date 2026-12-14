package com.codexironman.aiplus.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import com.codexironman.aiplus.ai.CapDetect
import com.codexironman.aiplus.ai.ModelLister
import com.codexironman.aiplus.core.SecureStore
import com.codexironman.aiplus.core.jarr
import com.codexironman.aiplus.core.jobj
import com.codexironman.aiplus.core.objects
import com.codexironman.aiplus.core.strings
import org.json.JSONArray
import org.json.JSONObject

/** API providers (keys encrypted), their model lists, user capability overrides and favourites. */
class ProviderRepo(ctx: Context, private val secure: SecureStore) {
    private val prefs = ctx.getSharedPreferences("providers", Context.MODE_PRIVATE)

    val providers = mutableStateListOf<Provider>()
    val models = mutableStateMapOf<String, List<ModelInfo>>()
    val overrides = mutableStateMapOf<String, Caps>()
    val favorites = mutableStateListOf<String>()
    val manual = mutableStateListOf<ModelInfo>()

    init {
        load()
    }

    private fun load() {
        try {
            JSONArray(prefs.getString("list", "[]") ?: "[]").objects().forEach { o ->
                val type = try {
                    ProviderType.valueOf(o.optString("type"))
                } catch (e: Exception) {
                    ProviderType.OPENAI_COMPAT
                }
                val vs = try {
                    VideoStyle.valueOf(o.optString("vs", "NONE"))
                } catch (e: Exception) {
                    VideoStyle.NONE
                }
                providers.add(
                    Provider(
                        o.optString("id"), o.optString("name"), type, o.optString("base"),
                        secure.decrypt(o.optString("key")), vs, o.optString("headers"),
                    )
                )
            }
            val mo = JSONObject(prefs.getString("models", "{}") ?: "{}")
            for (k in mo.keys()) models[k] = mo.optJSONArray(k).objects().map { modelFrom(it) }
            val meta = JSONObject(prefs.getString("meta", "{}") ?: "{}")
            meta.optJSONObject("ov")?.let { ov -> for (k in ov.keys()) overrides[k] = capsFrom(ov.optJSONObject(k)) }
            favorites.addAll(meta.optJSONArray("fav").strings())
            manual.addAll(meta.optJSONArray("manual").objects().map { modelFrom(it) })
        } catch (e: Exception) {
            // corrupted prefs: start clean
        }
    }

    private fun saveProviders() {
        val a = JSONArray()
        providers.forEach { p ->
            a.put(
                jobj(
                    "id" to p.id, "name" to p.name, "type" to p.type.name, "base" to p.baseUrl,
                    "key" to secure.encrypt(p.apiKey), "vs" to p.videoStyle.name, "headers" to p.extraHeaders,
                )
            )
        }
        prefs.edit().putString("list", a.toString()).apply()
    }

    private fun saveModels() {
        val o = JSONObject()
        for ((k, v) in models) o.put(k, jarr(v.map { it.toJson() }))
        prefs.edit().putString("models", o.toString()).apply()
    }

    private fun saveMeta() {
        val ov = JSONObject()
        for ((k, v) in overrides) ov.put(k, v.toJson())
        val meta = jobj("ov" to ov, "fav" to jarr(favorites), "manual" to jarr(manual.map { it.toJson() }))
        prefs.edit().putString("meta", meta.toString()).apply()
    }

    fun get(id: String): Provider? = providers.firstOrNull { it.id == id }

    fun upsert(p: Provider) {
        val i = providers.indexOfFirst { it.id == p.id }
        if (i >= 0) providers[i] = p else providers.add(p)
        saveProviders()
    }

    fun delete(id: String) {
        providers.removeAll { it.id == id }
        models.remove(id)
        manual.removeAll { it.providerId == id }
        saveProviders()
        saveModels()
        saveMeta()
    }

    private fun withOverride(m: ModelInfo): ModelInfo = overrides[m.key]?.let { m.copy(caps = it) } ?: m

    fun allModels(): List<ModelInfo> {
        val out = ArrayList<ModelInfo>()
        val seen = HashSet<String>()
        for (p in providers) {
            for (m in models[p.id] ?: emptyList()) if (seen.add(m.key)) out.add(withOverride(m))
        }
        for (m in manual) if (get(m.providerId) != null && seen.add(m.key)) out.add(withOverride(m))
        return out
    }

    /** Finds a model by "providerId|modelId", even if the cached list was not refreshed. */
    fun model(key: String): ModelInfo? {
        if (key.isBlank() || !key.contains('|')) return null
        allModels().firstOrNull { it.key == key }?.let { return it }
        val pid = key.substringBefore('|')
        val mid = key.substringAfter('|')
        val p = get(pid) ?: return null
        if (mid.isBlank()) return null
        return ModelInfo(pid, mid, mid, overrides[key] ?: CapDetect.detect(p.type, mid))
    }

    suspend fun refresh(p: Provider): Int {
        val list = ModelLister.list(p)
        models[p.id] = list
        saveModels()
        return list.size
    }

    fun setModels(pid: String, list: List<ModelInfo>) {
        models[pid] = list
        saveModels()
    }

    fun setOverride(key: String, caps: Caps) {
        overrides[key] = caps
        saveMeta()
    }

    fun toggleFav(key: String) {
        if (favorites.contains(key)) favorites.remove(key) else favorites.add(key)
        saveMeta()
    }

    fun isFav(key: String): Boolean = favorites.contains(key)

    fun addManual(pid: String, id: String, caps: Caps) {
        manual.removeAll { it.key == "$pid|$id" }
        manual.add(ModelInfo(pid, id, id, caps, manual = true))
        saveMeta()
    }
}
