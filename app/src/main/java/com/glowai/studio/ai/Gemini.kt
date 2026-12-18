package com.glowai.studio.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class AiError(msg: String, val code: Int) : IOException(msg)

data class AiImage(val bitmap: Bitmap, val note: String, val model: String)

/** Google Gemini: image editing ("Nano Banana" models) and small text tasks. Blocking – call on Dispatchers.IO. */
object Gemini {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    fun jpegB64(b: Bitmap, maxSide: Int = 1600, q: Int = 90): String {
        val s = scaleDown(b, maxSide)
        val out = ByteArrayOutputStream()
        s.compress(Bitmap.CompressFormat.JPEG, q, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun scaleDown(b: Bitmap, maxSide: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= maxSide) return b
        val f = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    private fun post(url: String, key: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url(url).header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string() ?: ""
            if (!r.isSuccessful) {
                val msg = try { JSONObject(txt).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw AiError(msg ?: "HTTP ${r.code}", r.code)
            }
            return JSONObject(txt)
        }
    }

    private fun modelMissing(e: AiError): Boolean {
        val m = (e.message ?: "").lowercase()
        return e.code == 404 || "not found" in m || "not supported" in m || "is not available" in m || "unknown model" in m
    }

    /** One image part to send: a label line plus the picture. */
    data class Part(val label: String?, val bitmap: Bitmap)

    /**
     * Edits/creates an image. [parts] are sent in order after [instruction].
     * Tries each model in order (skipping ones this key can't use).
     */
    fun editImage(key: String, models: List<String>, instruction: String, parts: List<Part>): AiImage {
        var last: Exception? = null
        for (model in models.distinct().filter { it.isNotBlank() }) {
            try {
                return viaGenerateContent(key, model, instruction, parts)
            } catch (e: AiError) {
                last = e
                if (!modelMissing(e) && e.code != 400) throw e   // key, quota or server problem
            }
            // some newer image models are served only through the Interactions API
            try {
                return viaInteractions(key, model, instruction, parts)
            } catch (e: AiError) {
                if (!modelMissing(e) && e.code != 400) throw e
                if (last == null || modelMissing(last as AiError)) last = e
            }
        }
        throw last ?: AiError("No image model available for this key", -1)
    }

    private fun viaGenerateContent(key: String, model: String, instruction: String, parts: List<Part>): AiImage {
        val p = JSONArray()
        p.put(JSONObject().put("text", instruction))
        for (part in parts) {
            if (part.label != null) p.put(JSONObject().put("text", part.label))
            p.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpegB64(part.bitmap))))
        }
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", p)))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
        val res = post("$BASE/models/$model:generateContent", key, body)
        return extract(res, model)
    }

    private fun viaInteractions(key: String, model: String, instruction: String, parts: List<Part>): AiImage {
        val input = JSONArray()
        input.put(JSONObject().put("type", "text").put("text", instruction))
        for (part in parts) {
            if (part.label != null) input.put(JSONObject().put("type", "text").put("text", part.label))
            input.put(JSONObject().put("type", "image").put("mime_type", "image/jpeg").put("data", jpegB64(part.bitmap)))
        }
        val body = JSONObject().put("model", model).put("input", input)
        val res = post("$BASE/interactions", key, body)
        return extract(res, model)
    }

    /** Finds the first returned image (and any text) anywhere in the response. */
    private fun extract(res: JSONObject, model: String): AiImage {
        var img: String? = null
        val text = StringBuilder()
        fun walk(v: Any?, parentKey: String) {
            when (v) {
                is JSONObject -> {
                    val mime = v.optString("mimeType", v.optString("mime_type", ""))
                    val data = v.optString("data", "")
                    if (img == null && data.length > 200 && (mime.startsWith("image") || parentKey.contains("image", true) || parentKey.contains("inline", true))) {
                        img = data
                    }
                    if (v.optBoolean("thought")) return
                    val t = v.optString("text", "")
                    if (t.isNotBlank() && t.length < 2000) text.append(t).append(' ')
                    for (k in v.keys()) walk(v.opt(k), k)
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i), parentKey)
            }
        }
        walk(res, "")
        val b64 = img ?: run {
            val reason = res.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason")
            throw AiError(
                text.toString().trim().ifBlank { "The AI didn't return an image" + (if (!reason.isNullOrBlank()) " ($reason)" else "") + ". Try rephrasing." },
                -2
            )
        }
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw AiError("Couldn't read the AI image", -3)
        return AiImage(bmp, text.toString().trim(), model)
    }

    /** Small text task (JSON). */
    fun text(key: String, models: List<String>, prompt: String, json: Boolean = true): String {
        var last: Exception? = null
        for (model in models.distinct()) {
            try {
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                val res = post("$BASE/models/$model:generateContent", key, body)
                val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
                return (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text") ?: "" }
            } catch (e: AiError) {
                last = e
                if (!modelMissing(e)) throw e
            }
        }
        throw last ?: AiError("No text model available", -1)
    }
}
