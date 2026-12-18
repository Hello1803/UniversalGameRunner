package com.gamerunner.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gamerunner.storage.GameInfo
import com.gamerunner.storage.GameStore
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class GameImporter(private val context: Context) {
    companion object { const val MAX_HTML = 20L * 1024 * 1024 }

    fun importGame(uri: Uri, replaceId: String? = null): GameInfo {
        val resolver = context.contentResolver
        var name = ""
        var declared = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) name = cursor.getString(ni).orEmpty()
                if (si >= 0 && !cursor.isNull(si)) declared = cursor.getLong(si)
            }
        }
        val isZip = name.endsWith(".zip", true)
        require(isZip || name.endsWith(".html", true) || name.endsWith(".htm", true)) {
            "Choose an HTML or ZIP file."
        }
        val limit = if (isZip) SafeZip.MAX_ARCHIVE else MAX_HTML
        require(declared <= limit) { "File exceeds the import size limit." }
        val store = GameStore(context)
        check(store.root.isDirectory || store.root.mkdirs()) { "Cannot create games directory" }
        val previous = replaceId?.let { store.get(it) }
        require(previous == null || previous.format == (if (isZip) "ZIP" else "HTML")) {
            "Update must use the same file type as the installed game."
        }
        val id = previous?.id ?: UUID.randomUUID().toString()
        val stage = File(store.root, ".import-${UUID.randomUUID()}")
        val final = File(store.root, id)
        check(stage.mkdir()) { "Cannot create temporary directory" }
        try {
            val content = File(stage, "content")
            val inputFile = if (isZip) File(stage, "source.zip") else File(content, "index.html")
            check(content.mkdir())
            var bytes = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            (resolver.openInputStream(uri) ?: error("Cannot read selected file")).use { input ->
                inputFile.outputStream().use { output ->
                    val buffer = ByteArray(32768)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        bytes += n
                        require(bytes <= limit) { "File exceeds the import size limit." }
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
            require(bytes > 0) { "Empty game file." }
            if (isZip) {
                SafeZip.extract(inputFile, content)
                // Retain original archive outside WebView content for exact-byte sharing.
            }

            // Preserve sibling directories/assets; unwrap only a sole package wrapper.
            if (isZip) EntryResolver.wrapper(content)?.let { wrapper ->
                val relocated = File(stage, "unwrapped")
                check(wrapper.renameTo(relocated)) { "Cannot unwrap game folder" }
                check(content.deleteRecursively() && relocated.renameTo(content)) { "Cannot unwrap game folder" }
            }
            val manifestFile = File(content, "game.json")
            val manifest = if (isZip && manifestFile.isFile) {
                require(manifestFile.length() <= 64 * 1024) { "game.json is too large." }
                JSONObject(manifestFile.readText())
            } else JSONObject()
            val entry = SafeZip.cleanPath(if (manifest.has("entry")) manifest.getString("entry")
                else if (isZip) EntryResolver.choose(content) else "index.html")
            require(entry.endsWith(".html", true) || entry.endsWith(".htm", true)) {
                "Game entry must be an HTML page."
            }
            val entryFile = File(content, entry).canonicalFile
            require(entryFile.path.startsWith(content.canonicalPath + File.separator) &&
                entryFile.isFile && entryFile.length() > 0) { "Game entry page is missing or empty." }
            val orientation = manifest.optString("orientation", "auto")
            require(orientation in setOf("auto", "portrait", "landscape")) { "Invalid orientation in game.json" }
            val gameName = manifest.optString("name", name.substringBeforeLast("."))
                .trim().take(100).ifBlank { "Imported game" }
            val size = content.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            val thumbnail = manifest.optString("thumbnail", "").takeIf { it.isNotBlank() }?.let {
                val path = SafeZip.cleanPath(it)
                val image = File(content, path).canonicalFile
                require(image.path.startsWith(content.canonicalPath + File.separator) && image.isFile &&
                    image.length() <= 8 * 1024 * 1024 && image.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")) {
                    "Thumbnail must be a local PNG, JPEG or WebP file (max 8 MiB)."
                }
                path
            } ?: ""
            val metadata = JSONObject().put("name", gameName)
                .put("format", if (isZip) "ZIP" else "HTML")
                .put("entry", entry).put("orientation", orientation)
                .put("version", manifest.optString("version", "1").take(40))
                .put("multiplayer", isZip && manifest.optBoolean("multiplayer", false))
                .put("fingerprint", digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) })
                .put("size", size).put("thumbnail", thumbnail)
            File(stage, "metadata.json").writeText(metadata.toString())
            if (previous == null) {
                check(stage.renameTo(final)) { "Cannot finalize game import" }
                return try { store.get(id) } catch (e: Exception) {
                    final.deleteRecursively(); throw e
                }
            }
            // Swap directories only after the new package has been validated.
            // The UUID stays unchanged, preserving the WebView origin and local storage.
            val backup = File(store.root, ".backup-$id")
            return PackageSwap.replace(stage, final, backup) { store.get(id) }
        } catch (e: Exception) {
            stage.deleteRecursively()
            throw e
        }
    }

}
