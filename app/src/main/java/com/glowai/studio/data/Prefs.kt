package com.glowai.studio.data

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("glowai", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("key", "") ?: ""
        set(v) = sp.edit().putString("key", v.trim()).apply()

    var imageModel: String
        get() = sp.getString("image_model", IMAGE_MODELS.first()) ?: IMAGE_MODELS.first()
        set(v) = sp.edit().putString("image_model", v.trim()).apply()

    var textModel: String
        get() = sp.getString("text_model", TEXT_MODELS.first()) ?: TEXT_MODELS.first()
        set(v) = sp.edit().putString("text_model", v.trim()).apply()

    /** Send the Face ID pictures with every AI edit (keeps the face accurate) */
    var useFaceId: Boolean
        get() = sp.getBoolean("use_face_id", true)
        set(v) = sp.edit().putBoolean("use_face_id", v).apply()

    companion object {
        val IMAGE_MODELS = listOf(
            "gemini-nano-banana-2.1",
            "gemini-3.1-flash-image",
            "gemini-3-pro-image",
            "gemini-2.5-flash-image",
            "gemini-3.1-flash-lite-image",
        )
        val TEXT_MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-3.6-flash")
    }
}
