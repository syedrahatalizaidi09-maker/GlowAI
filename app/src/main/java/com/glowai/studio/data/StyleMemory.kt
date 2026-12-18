package com.glowai.studio.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Pref(val text: String, val pinned: Boolean = false)
data class HistoryItem(val prompt: String, val date: Long)

/** What the app remembers about the user's taste, so they never have to explain twice. */
object StyleMemory {
    private fun file(ctx: Context) = File(ctx.filesDir, "style.json")

    val defaults = listOf(
        Pref("Never change my eyes, nose, lips, jaw, face shape or skin tone", pinned = true),
        Pref("Keep edits natural and photorealistic, not plastic or over-smoothed", pinned = true),
    )

    private fun read(ctx: Context): JSONObject = try {
        val f = file(ctx); if (f.exists()) JSONObject(f.readText()) else JSONObject()
    } catch (e: Exception) { JSONObject() }

    private fun write(ctx: Context, prefs: List<Pref>, history: List<HistoryItem>) {
        val o = JSONObject()
        o.put("prefs", JSONArray().apply { prefs.forEach { put(JSONObject().put("t", it.text).put("p", it.pinned)) } })
        o.put("history", JSONArray().apply { history.forEach { put(JSONObject().put("t", it.prompt).put("d", it.date)) } })
        try { file(ctx).writeText(o.toString()) } catch (_: Exception) {}
    }

    @Synchronized
    fun prefs(ctx: Context): List<Pref> {
        val o = read(ctx)
        if (!o.has("prefs")) return defaults
        val a = o.optJSONArray("prefs") ?: return defaults
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Pref(it.optString("t"), it.optBoolean("p")) }
    }

    @Synchronized
    fun history(ctx: Context): List<HistoryItem> {
        val a = read(ctx).optJSONArray("history") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { HistoryItem(it.optString("t"), it.optLong("d")) }
    }

    @Synchronized
    fun setPrefs(ctx: Context, list: List<Pref>) = write(ctx, list.distinctBy { it.text.lowercase().trim() }.take(40), history(ctx))

    @Synchronized
    fun addPrefs(ctx: Context, new: List<String>) {
        val cur = prefs(ctx)
        val add = new.map { it.trim() }.filter { n -> n.isNotBlank() && cur.none { it.text.equals(n, true) } }.map { Pref(it) }
        if (add.isNotEmpty()) setPrefs(ctx, cur + add)
    }

    @Synchronized
    fun addHistory(ctx: Context, prompt: String) =
        write(ctx, prefs(ctx), (listOf(HistoryItem(prompt, System.currentTimeMillis())) + history(ctx)).distinctBy { it.prompt }.take(60))

    fun clearHistory(ctx: Context) = write(ctx, prefs(ctx), emptyList())

    fun promptBlock(ctx: Context): String = prefs(ctx).joinToString("\n") { "- " + it.text }
}
