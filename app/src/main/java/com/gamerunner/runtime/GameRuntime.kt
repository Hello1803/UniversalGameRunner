package com.gamerunner.runtime

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import com.gamerunner.storage.GameInfo
import com.gamerunner.storage.GameStore
import com.gamerunner.importer.SafeZip
import java.io.File
import java.io.ByteArrayInputStream
import java.util.Locale

class GameRuntime(context: Context, gameId: String?, builtin: String?) {
    companion object {
        const val EXTRA_GAME_ID = "game_id"
        const val EXTRA_BUILTIN = "builtin"
        const val BUILTIN_DOMAIN = "appassets.androidplatform.net"
        private const val CSP = "default-src 'self' data: blob:; script-src 'self' 'unsafe-inline' 'unsafe-eval' blob:; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' data: blob:; font-src 'self' data:; connect-src 'self' blob: data:; worker-src 'self' blob:; object-src 'none'; frame-src 'self' blob:; base-uri 'self'; form-action 'none'"
        private fun response(code: Int, reason: String, text: String) =
            WebResourceResponse("text/plain", "UTF-8", code, reason,
                mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(text.toByteArray()))
        fun blocked() = response(403, "Forbidden", "Access blocked")
        fun missing() = response(404, "Not Found", "Game resource not found")
        fun methodNotAllowed() = response(405, "Method Not Allowed", "Only local GET requests are supported")
    }

    val game: GameInfo? = gameId?.let { GameStore(context).get(it) }
    val domain = game?.let { "game-${it.id}.invalid" } ?: BUILTIN_DOMAIN
    val origin = "https://$domain"
    private val prefix = if (game == null) "/assets/games/" else if (game.format == "HTML") "/game/" else "/"
    val gameUrl: String
    private val assetLoader: WebViewAssetLoader

    init {
        val builder = WebViewAssetLoader.Builder().setDomain(domain)
        if (game == null) {
            val page = when (builtin) {
                "strike" -> "neon-strike/index.html"
                "gpu" -> "neon-strike/gpu-test.html"
                "benchmark" -> "neon-strike/benchmark.html"
                "instanced" -> "neon-strike/benchmark-instanced.html"
                else -> "index.html"
            }
            gameUrl = "$origin$prefix$page"
            builder.addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        } else {
            val content = game.content.canonicalFile
            val entry = game.entry.split("/").joinToString("/") { Uri.encode(it) }
            gameUrl = "$origin$prefix$entry"
            builder.addPathHandler(prefix, WebViewAssetLoader.PathHandler { path ->
                try {
                    // Resolve directory index pages only for directory URLs (including root).
                    val relative = if (path.isEmpty() || path.endsWith("/")) {
                        val directory = if (path.isEmpty()) content else File(content, SafeZip.cleanPath(path)).canonicalFile
                        if (directory != content && !directory.path.startsWith(content.path + File.separator)) return@PathHandler blocked()
                        val index = if (File(directory, "index.html").isFile) "index.html" else "index.htm"
                        path + index
                    } else SafeZip.cleanPath(path)
                    // Never expose metadata in old HTML import directories.
                    if (game.content == game.directory && relative != "index.html") return@PathHandler blocked()
                    val file = File(content, SafeZip.cleanPath(relative)).canonicalFile
                    if (!file.path.startsWith(content.path + File.separator)) return@PathHandler blocked()
                    if (!file.isFile) return@PathHandler missing()
                    val mime = mimeType(file.name)
                    WebResourceResponse(mime, if (mime.startsWith("text/") || mime in setOf("application/javascript", "application/json", "application/xml", "application/manifest+json")) "UTF-8" else null,
                        200, "OK", mapOf("Cache-Control" to "no-store", "Content-Security-Policy" to CSP,
                            "X-Content-Type-Options" to "nosniff"), file.inputStream())
                } catch (_: Exception) { blocked() }
            })
        }
        assetLoader = builder.build()
    }

    fun allows(uri: Uri): Boolean = uri.scheme == "https" && uri.host == domain &&
        (uri.port == -1 || uri.port == 443) && uri.userInfo == null &&
        uri.path.orEmpty().startsWith(prefix)

    fun intercept(uri: Uri, method: String): WebResourceResponse {
        if (!allows(uri)) return blocked()
        if (method != "GET") return methodNotAllowed()
        return assetLoader.shouldInterceptRequest(uri) ?: missing()
    }

    private fun mimeType(name: String): String = when (name.substringAfterLast(".", "").lowercase(Locale.ROOT)) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json", "gltf", "map" -> "application/json"
        "xml" -> "application/xml"
        "webmanifest" -> "application/manifest+json"
        "csv" -> "text/csv"
        "vtt" -> "text/vtt"
        "md" -> "text/markdown"
        "wasm" -> "application/wasm"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        "ktx" -> "image/ktx"
        "ktx2" -> "image/ktx2"
        "ico" -> "image/x-icon"
        "mp3" -> "audio/mpeg"
        "ogg", "oga", "opus" -> "audio/ogg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "ogv" -> "video/ogg"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "glb" -> "model/gltf-binary"
        "txt", "obj", "mtl" -> "text/plain"
        else -> "application/octet-stream"
    }
}
