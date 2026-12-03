package com.ghosty.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import java.io.File

/** One place where the user plugs in their own model file. */
enum class Slot(val group: String, val label: String, val hint: String) {
    CHAT("Chat", "Chat model", "Small and fast .gguf: Qwen2.5-1.5B or Llama-3.2-3B (see MODELS.md)"),
    IMG_MODEL("Image", "Image model", "Fast: SD-Turbo or LCM-Dreamshaper .safetensors (see MODELS.md)"),
    IMG_VAE("Image", "Image VAE (optional)", "Only if your model needs a separate VAE"),
    IMG_CLIP("Image", "Image CLIP-L (optional)", "For SD3 / Flux style models"),
    IMG_T5("Image", "Image T5-XXL (optional)", "For SD3 / Flux style models"),
    IMG_LLM("Image", "Image text encoder LLM (optional)", "For models that use an LLM text encoder"),
    VID_MODEL("Video", "Video diffusion model", "e.g. Wan 2.x (.gguf / .safetensors)"),
    VID_VAE("Video", "Video VAE", "The VAE that goes with the video model"),
    VID_T5("Video", "Video text encoder (T5 / umT5)", "The text encoder for the video model"),
}

/**
 * Opens the user's files in place (no copy) and hands native code a /proc/self/fd path.
 * If a file can't be used in place, it is copied into the app once.
 */
object ModelFiles {
    private val open = HashMap<Slot, ParcelFileDescriptor>()

    fun ramGb(ctx: Context): Double {
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        return mi.totalMem / 1_073_741_824.0
    }

    fun displayName(ctx: Context, uri: Uri): String = try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: uri.lastPathSegment ?: "model"
    } catch (e: Exception) { uri.lastPathSegment ?: "model" }

    /** Remember the user's pick (keeps read permission across restarts). */
    fun link(ctx: Context, store: Store, slot: Slot, uri: Uri) {
        try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        close(slot)
        store.setSlotUri(slot.name, uri.toString())
        store.setSlotName(slot.name, displayName(ctx, uri))
    }

    fun clear(store: Store, slot: Slot) {
        close(slot)
        File(store.slotUri(slot.name).removePrefix("file://")).takeIf { it.path.contains("/copies/") }?.delete()
        store.setSlotUri(slot.name, ""); store.setSlotName(slot.name, "")
    }

    fun has(store: Store, slot: Slot) = store.slotUri(slot.name).isNotEmpty()

    /** Path native code can open, or "" if the slot is empty. Throws with a readable message on failure. */
    fun path(ctx: Context, store: Store, slot: Slot): String {
        val u = store.slotUri(slot.name)
        if (u.isEmpty()) return ""
        if (u.startsWith("file://")) return u.removePrefix("file://")
        open[slot]?.let { return "/proc/self/fd/${it.fd}" }
        val pfd = ctx.contentResolver.openFileDescriptor(Uri.parse(u), "r")
            ?: throw IllegalStateException("Can't open ${store.slotName(slot.name)}")
        val regular = try { OsConstants.S_ISREG(Os.fstat(pfd.fileDescriptor).st_mode) } catch (e: Exception) { false }
        if (!regular) {
            // provider streams the file: copy it into the app once, then use the copy
            pfd.close()
            val dst = File(File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "copies").apply { mkdirs() }, store.slotName(slot.name))
            ctx.contentResolver.openInputStream(Uri.parse(u))!!.use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
            store.setSlotUri(slot.name, "file://" + dst.absolutePath)
            return dst.absolutePath
        }
        open[slot] = pfd
        return "/proc/self/fd/${pfd.fd}"
    }

    fun close(slot: Slot) { open.remove(slot)?.close() }
}
