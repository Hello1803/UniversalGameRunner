package com.gamerunner.storage

import android.content.Context
import com.gamerunner.importer.SafeZip
import java.io.File
import java.util.UUID
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

object GameExport {
    /** Exports content only, never WebView saves or private app metadata. */
    fun prepare(context: Context, game: GameInfo): File {
        val root = File(context.cacheDir, "shared-games")
        check(root.isDirectory || root.mkdirs())
        // Keep recently shared files readable for asynchronous Android share targets.
        root.listFiles().orEmpty().filter {
            System.currentTimeMillis() - it.lastModified() > 24L * 60 * 60 * 1000
        }.forEach { it.deleteRecursively() }
        val dir = File(root, UUID.randomUUID().toString())
        check(dir.mkdir())
        val safeName = game.name.replace(Regex("[^A-Za-z0-9 _.-]"), "_")
            .trim('.', ' ').take(70).ifBlank { "game" }
        val out = File(dir, "$safeName." + if (game.format == "ZIP") "zip" else "html")
        try {
            if (game.format == "HTML") {
                File(game.content, game.entry).copyTo(out)
            } else {
                val source = File(game.directory, "source.zip")
                if (source.isFile) source.copyTo(out)
                else {
                    // Old imports did not retain the original archive. Repack only content.
                    ZipOutputStream(out.outputStream().buffered()).use { zip ->
                        game.content.walkTopDown().filter { it.isFile }.sortedBy {
                            it.relativeTo(game.content).invariantSeparatorsPath
                        }.forEach { f ->
                            val name = SafeZip.cleanPath(f.relativeTo(game.content).invariantSeparatorsPath)
                            zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
                require(out.length() <= SafeZip.MAX_ARCHIVE) { "Exported ZIP exceeds the import limit." }
            }
            return out
        } catch (e: Exception) { dir.deleteRecursively(); throw e }
    }
}
