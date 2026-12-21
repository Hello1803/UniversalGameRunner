package com.gamerunner.storage

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.UUID
import com.gamerunner.importer.SafeZip

data class GameInfo(
    val id: String,
    val name: String,
    val format: String,
    val directory: File,
    val content: File,
    val entry: String,
    val orientation: String = "auto",
    val version: String = "1",
    val multiplayer: Boolean = false,
    val fingerprint: String = "",
    val size: Long = 0L,
    val thumbnail: String = ""
)

class GameStore(private val context: Context) {
    val root = File(context.filesDir, "games").canonicalFile

    fun get(id: String): GameInfo {
        require(UUID.fromString(id).toString() == id) { "Invalid game identifier" }
        val dir = File(root, id).canonicalFile
        require(dir.parentFile == root && dir.isDirectory) { "Game not found" }
        val metadata = File(dir, "metadata.json")
        // Preserve Phase 2.0 HTML imports and their existing origin/path.
        if (!metadata.isFile) {
            val html = File(dir, "index.html")
            require(html.isFile && File(dir, "name.txt").isFile) { "Incomplete game" }
            return GameInfo(id, File(dir, "name.txt").readText().take(100), "HTML",
                dir, dir, "index.html", size = html.length())
        }
        require(metadata.length() <= 64 * 1024) { "Invalid metadata" }
        val info = JSONObject(metadata.readText())
        val content = File(dir, "content").canonicalFile
        require(content.parentFile == dir && content.isDirectory) { "Missing game content" }
        val entry = SafeZip.cleanPath(info.getString("entry"))
        val entryFile = File(content, entry).canonicalFile
        require(entryFile.path.startsWith(content.path + File.separator) && entryFile.isFile) {
            "Missing entry page"
        }
        return GameInfo(id, info.getString("name"), info.getString("format"), dir, content,
            entry, info.optString("orientation", "auto"), info.optString("version", "1"),
            info.optBoolean("multiplayer", false), info.optString("fingerprint", ""),
            info.optLong("size", 0), info.optString("thumbnail", ""))
    }

    fun recoverUpdates() {
        root.listFiles().orEmpty().filter { it.isDirectory && it.name.startsWith(".backup-") }.forEach { backup ->
            val id = backup.name.removePrefix(".backup-")
            if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) {
                val target = File(root, id)
                if (target.exists() && runCatching { get(id) }.isSuccess) backup.deleteRecursively()
                else {
                    if (target.exists()) target.deleteRecursively()
                    backup.renameTo(target)
                }
            }
        }
    }

    fun list(): List<GameInfo> = root.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") }
        .mapNotNull { runCatching { get(it.name) }.getOrNull() }
        .sortedByDescending { it.directory.lastModified() }

    fun delete(id: String): Boolean {
        val removed = get(id).directory.deleteRecursively()
        if (removed) File(context.filesDir,"packs/$id").deleteRecursively()
        if (removed) runCatching { com.gamerunner.sdk.SdkSaveStore.deleteGame(context, id) }
        return removed
    }
}
