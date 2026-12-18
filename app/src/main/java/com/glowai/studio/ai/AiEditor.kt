package com.glowai.studio.ai

import android.content.Context
import android.graphics.Bitmap
import com.glowai.studio.data.FaceId
import com.glowai.studio.data.Prefs
import com.glowai.studio.data.StyleMemory
import org.json.JSONObject

/** Builds identity-safe AI edits from the user's instruction, Face ID and style memory. */
object AiEditor {

    private fun instruction(user: String, prefs: String, refs: Int, marked: Boolean): String = """
You are a world-class professional photo retoucher and photographer. Edit the PHOTO (the first image) exactly as the user asks.

IDENTITY RULES (most important)
- The person must stay 100% recognisable as the same real person: keep the exact face shape, eyes, eyebrows, nose, lips, jawline, ears, skin tone, age, moles and facial proportions.
${if (refs > 0) "- The following $refs reference photos show this SAME person's face from different angles. Use them only to keep the face accurate and consistent (especially if the head angle or pose changes). Do not copy their background, clothes or lighting." else ""}
- Do not beautify, slim or reshape the face unless the user explicitly asks for that.

QUALITY RULES
- Photorealistic result, like a real camera photo: natural skin texture (no plastic look), consistent lighting, shadows and perspective, correct anatomy and hands, no distortions of the background, no text or watermarks.
- Change only what the instruction asks; keep everything else the same.
- Keep the same image framing and aspect ratio unless asked otherwise.
${if (marked) "- The image labelled MARKED shows the same photo with RED brush marks. Apply the instruction only to the area under the red marks (for example remove that object and fill it naturally). The output must NOT contain any red marks." else ""}

THE USER'S SAVED PREFERENCES (follow them unless the instruction says otherwise)
$prefs

USER INSTRUCTION (may be in Urdu, Roman Urdu or English)
$user

Return the edited photo.
""".trimIndent()

    /** Blocking. */
    fun run(ctx: Context, photo: Bitmap, userInstruction: String, marked: Bitmap? = null): AiImage {
        val prefs = Prefs(ctx)
        val refs = if (prefs.useFaceId) FaceId.references(ctx, 4) else emptyList()
        val parts = mutableListOf(Gemini.Part("PHOTO to edit:", photo))
        if (marked != null) parts.add(Gemini.Part("MARKED (same photo, red marks show the area to change):", marked))
        refs.forEach { (angle, b) -> parts.add(Gemini.Part("Reference photo of the same person's face ($angle):", b)) }
        val text = instruction(userInstruction, StyleMemory.promptBlock(ctx), refs.size, marked != null)
        val models = listOf(prefs.imageModel) + Prefs.IMAGE_MODELS
        val result = Gemini.editImage(prefs.apiKey, models, text, parts)
        StyleMemory.addHistory(ctx, userInstruction)
        return result
    }

    /** Learns lasting style preferences from an instruction (best effort, quiet). */
    fun learn(ctx: Context, userInstruction: String) {
        try {
            val prefs = Prefs(ctx)
            val known = StyleMemory.promptBlock(ctx)
            val prompt = """
A user of a photo-editing app gave this instruction: "$userInstruction"
Already saved preferences:
$known

Extract only LASTING personal style preferences that should apply to future edits too (e.g. "Prefers natural skin texture", "Likes navy formal suits for office photos", "Wants subtle body changes only"). Ignore one-off requests that only apply to this photo. Write each in short English. If none, return an empty list.
Return JSON: {"preferences": ["..."]}
""".trimIndent()
            val raw = Gemini.text(prefs.apiKey, listOf(prefs.textModel) + Prefs.TEXT_MODELS, prompt)
            val s = raw.substring(raw.indexOf('{').coerceAtLeast(0), (raw.lastIndexOf('}') + 1).coerceAtLeast(0))
            val a = JSONObject(s).optJSONArray("preferences") ?: return
            StyleMemory.addPrefs(ctx, (0 until a.length()).map { a.optString(it) })
        } catch (_: Exception) {
        }
    }
}
