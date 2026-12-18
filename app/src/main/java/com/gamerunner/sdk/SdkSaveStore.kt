package com.gamerunner.sdk

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Separate app-private namespace, not part of a game package or its WebView origin. */
class SdkSaveStore(context: Context, id: String) {
    companion object {
        private const val MAX_TOTAL = 64 * 1024
        private const val MAX_VALUE = 16 * 1024
        private const val MAX_KEYS = 32
        private val lock = Any()
        private val validKey = Regex("[A-Za-z0-9_.-]{1,64}")
        private fun path(context: Context, id: String): File {
            require(UUID.fromString(id).toString() == id) { "Invalid game identifier" }
            return File(File(context.filesDir, "sdk-saves"), "$id.json")
        }
        fun deleteGame(context: Context, id: String) = synchronized(lock) {
            AtomicFile(path(context, id)).delete()
        }
    }
    private val base = path(context, id)
    private val file = AtomicFile(base)
    private fun validate(key: String) {
        require(validKey.matches(key)) { "Invalid save key" }
    }
    private fun read(): JSONObject {
        if (!base.exists() && !File(base.path + ".bak").exists()) return JSONObject()
        return file.openRead().use { input ->
            val bytes = ByteArray(MAX_TOTAL + 1)
            var total = 0
            while (total < bytes.size) {
                val n = input.read(bytes, total, bytes.size - total)
                if (n <= 0) break
                total += n
            }
            require(total <= MAX_TOTAL) { "Save data exceeds quota" }
            JSONObject(String(bytes, 0, total, Charsets.UTF_8))
        }
    }
    private fun write(data: JSONObject) {
        val bytes = data.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_TOTAL && data.length() <= MAX_KEYS) { "Save quota exceeded" }
        val parent = base.parentFile!!
        check(parent.isDirectory || parent.mkdirs()) { "Could not create save directory" }
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }
    fun save(key: String, value: Any): Boolean = synchronized(lock) {
        validate(key)
        require(JSONObject().put("value", value).toString().toByteArray(Charsets.UTF_8).size <= MAX_VALUE) { "Save value exceeds quota" }
        val data = read()
        data.put(key, value)
        write(data)
        true
    }
    fun load(key: String): JSONObject = synchronized(lock) {
        validate(key)
        val data = read()
        JSONObject().put("found", data.has(key)).put("value", data.opt(key) ?: JSONObject.NULL)
    }
    fun remove(key: String): Boolean = synchronized(lock) {
        validate(key)
        val data = read()
        if (!data.has(key)) false else { data.remove(key); write(data); true }
    }
    fun keys(): JSONArray = synchronized(lock) {
        val data = read()
        JSONArray(data.keys().asSequence().toList().sorted())
    }
}
