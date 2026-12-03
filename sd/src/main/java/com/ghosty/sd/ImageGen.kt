package com.ghosty.sd

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Paths of the user's own model files. Empty = not used. */
data class SdFiles(
    val model: String = "", val diffusion: String = "", val vae: String = "",
    val clipL: String = "", val t5xxl: String = "", val llm: String = ""
) { val isEmpty get() = model.isEmpty() && diffusion.isEmpty() }

/** Generation settings. 0 / empty = model default. */
data class SdParams(
    val width: Int = 512, val height: Int = 512, val steps: Int = 0, val cfg: Float = 0f,
    val method: String = "", val negative: String = "", val strength: Float = 0.6f,
    val frames: Int = 0, val fps: Int = 0
)

/** On-device image and video generation (stable-diffusion.cpp). */
object ImageGen {
    init { System.loadLibrary("ghostysd") }

    interface StepCallback { fun onStep(step: Int, steps: Int) }

    private external fun nativeLoad(model: String, diff: String, vae: String, clip: String, t5: String, llm: String, threads: Int): Boolean
    private external fun nativeFree()
    private external fun nativeCancel()
    private external fun nativeLastError(): String
    private external fun nativeGenerate(
        prompt: String, neg: String, w: Int, h: Int, steps: Int, cfg: Float, method: String,
        seed: Long, strength: Float, initRgb: ByteArray?, cb: StepCallback?
    ): ByteArray?
    private external fun nativeGenerateVideo(
        prompt: String, neg: String, w: Int, h: Int, frames: Int, fps: Int, steps: Int, cfg: Float, method: String,
        seed: Long, initRgb: ByteArray?, cb: StepCallback?
    ): ByteArray?

    @Volatile var loaded: SdFiles? = null
        private set

    suspend fun load(files: SdFiles): Boolean = withContext(Dispatchers.Default) {
        if (loaded == files) return@withContext true
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val ok = nativeLoad(files.model, files.diffusion, files.vae, files.clipL, files.t5xxl, files.llm, threads)
        loaded = if (ok) files else null
        ok
    }

    fun free() { nativeFree(); loaded = null }
    fun cancel() = nativeCancel()
    fun lastError() = nativeLastError()

    private fun cb(onStep: (Int, Int) -> Unit) = object : StepCallback { override fun onStep(step: Int, steps: Int) = onStep(step, steps) }

    suspend fun image(prompt: String, p: SdParams, seed: Long, reference: Bitmap?, onStep: (Int, Int) -> Unit): Bitmap? =
        withContext(Dispatchers.Default) {
            val init = reference?.let { toRgb(Bitmap.createScaledBitmap(it, p.width, p.height, true)) }
            val raw = nativeGenerate(prompt, p.negative, p.width, p.height, p.steps, p.cfg, p.method, seed, p.strength, init, cb(onStep))
                ?: return@withContext null
            val h = header(raw)
            frame(raw, h[0], h[1], 0)
        }

    /** Generates a video and writes it to [out] as MP4. Returns false on failure. */
    suspend fun video(prompt: String, p: SdParams, seed: Long, reference: Bitmap?, out: File, onStep: (Int, Int) -> Unit): Boolean =
        withContext(Dispatchers.Default) {
            val init = reference?.let { toRgb(Bitmap.createScaledBitmap(it, p.width, p.height, true)) }
            val raw = nativeGenerateVideo(prompt, p.negative, p.width, p.height, p.frames, p.fps, p.steps, p.cfg, p.method, seed, init, cb(onStep))
                ?: return@withContext false
            val h = header(raw)
            Mp4.write(out, raw, 16, h[0], h[1], h[2], if (h[3] > 0) h[3] else 16)
            true
        }

    private fun header(raw: ByteArray): IntArray {
        val b = ByteBuffer.wrap(raw, 0, 16).order(ByteOrder.LITTLE_ENDIAN)
        return IntArray(4) { b.int }
    }

    private fun toRgb(b: Bitmap): ByteArray {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val out = ByteArray(px.size * 3)
        for (i in px.indices) { val c = px[i]; out[i * 3] = (c shr 16).toByte(); out[i * 3 + 1] = (c shr 8).toByte(); out[i * 3 + 2] = c.toByte() }
        return out
    }

    fun frame(raw: ByteArray, w: Int, h: Int, index: Int): Bitmap {
        val base = 16 + index * w * h * 3
        val px = IntArray(w * h)
        for (i in px.indices) {
            val o = base + i * 3
            px[i] = (0xFF shl 24) or ((raw[o].toInt() and 0xFF) shl 16) or ((raw[o + 1].toInt() and 0xFF) shl 8) or (raw[o + 2].toInt() and 0xFF)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** Minimal H.264/MP4 writer from raw RGB frames, using the phone's hardware encoder. */
object Mp4 {
    fun write(out: File, raw: ByteArray, offset: Int, srcW: Int, srcH: Int, frames: Int, fps: Int) {
        val w = srcW and 1.inv(); val h = srcH and 1.inv()   // encoder needs even sizes
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * fps * 0.25).toInt().coerceAtLeast(500_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        val info = MediaCodec.BufferInfo()
        var sent = 0
        var done = false
        val frameUs = 1_000_000L / fps
        while (!done) {
            if (sent <= frames) {
                val ii = codec.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    if (sent == frames) {
                        codec.queueInputBuffer(ii, 0, 0, sent * frameUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        val img = codec.getInputImage(ii)!!
                        fillYuv(img, raw, offset + sent * srcW * srcH * 3, srcW, w, h)
                        codec.queueInputBuffer(ii, 0, w * h * 3 / 2, sent * frameUs, 0)
                    }
                    sent++
                }
            }
            val oi = codec.dequeueOutputBuffer(info, 10_000)
            when {
                oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                oi >= 0 -> {
                    val buf = codec.getOutputBuffer(oi)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && track >= 0) muxer.writeSampleData(track, buf, info)
                    codec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
        }
        codec.stop(); codec.release()
        if (track >= 0) muxer.stop()
        muxer.release()
    }

    private fun fillYuv(img: android.media.Image, raw: ByteArray, base: Int, srcW: Int, w: Int, h: Int) {
        val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
        for (r in 0 until h) for (c in 0 until w) {
            val o = base + (r * srcW + c) * 3
            val R = raw[o].toInt() and 0xFF; val G = raw[o + 1].toInt() and 0xFF; val B = raw[o + 2].toInt() and 0xFF
            y.buffer.put(r * y.rowStride + c * y.pixelStride, (((66 * R + 129 * G + 25 * B + 128) shr 8) + 16).toByte())
            if (r % 2 == 0 && c % 2 == 0) {
                u.buffer.put((r / 2) * u.rowStride + (c / 2) * u.pixelStride, (((-38 * R - 74 * G + 112 * B + 128) shr 8) + 128).toByte())
                v.buffer.put((r / 2) * v.rowStride + (c / 2) * v.pixelStride, (((112 * R - 94 * G - 18 * B + 128) shr 8) + 128).toByte())
            }
        }
    }
}
