package com.ghosty.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bridge to the on-device llama.cpp engine. Everything runs on the phone. */
object Llama {
    init { System.loadLibrary("ghosty") }

    interface TokenCallback { fun onToken(bytes: ByteArray) }

    private external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeUnload()
    private external fun nativeStop()
    private external fun nativeGenerate(
        roles: Array<String>, contents: Array<ByteArray>,
        maxTokens: Int, temp: Float, cb: TokenCallback
    ): ByteArray

    @Volatile var loadedPath: String? = null
        private set

    suspend fun load(path: String, nCtx: Int): Boolean = withContext(Dispatchers.Default) {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val ok = nativeLoad(path, nCtx, threads)
        loadedPath = if (ok) path else null
        ok
    }

    fun unload() { nativeUnload(); loadedPath = null }
    fun stop() = nativeStop()

    /** Streams the reply; onPiece is called on a background thread. */
    suspend fun chat(
        messages: List<Pair<String, String>>, maxTokens: Int, temp: Float,
        onPiece: (String) -> Unit
    ): String = withContext(Dispatchers.Default) {
        val roles = messages.map { it.first }.toTypedArray()
        val contents = messages.map { it.second.toByteArray(Charsets.UTF_8) }.toTypedArray()
        val out = nativeGenerate(roles, contents, maxTokens, temp, object : TokenCallback {
            override fun onToken(bytes: ByteArray) = onPiece(String(bytes, Charsets.UTF_8))
        })
        String(out, Charsets.UTF_8)
    }
}
