package com.gamerunner.sdk

import android.content.Context
import android.net.Uri
import com.gamerunner.importer.*
import com.gamerunner.storage.GameInfo
import java.io.File
import org.json.JSONObject
import org.json.JSONArray
import java.security.MessageDigest

class ContentPacks(private val ctx: Context, private val game: GameInfo) {
    val root = File(ctx.filesDir,"packs/"+game.id)
    val target = runCatching {
        require(game.format=="ZIP")
        val manifest=File(game.content,"game.json")
        require(manifest.length() in 1L..65536L)
        PackRules.id(JSONObject(manifest.readText()).getString("gameId"))
    }.getOrNull()
    inner class Pack(val dir:File) {
        val info=JSONObject(File(dir,"data/mod.json").readText())
        val id=PackRules.id(info.getString("id"))
        val label=info.getString("name").also { require(it.isNotBlank() && it.length<=80 && it.none { c -> c.isISOControl() }) }
        val version=info.getString("version").also { require(it.length in 1..40) }
        val compatible=info.getString("targetGame")==target && info.getString("compatibleGameVersion")==game.version
        val off=File(dir,"disabled")
        val enabled get()=compatible && !off.exists()
        init { require(info.getString("type") in setOf("mod","dlc")) }
    }
    fun list()=root.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }
        .map { Pack(it) }.sortedBy { it.id }
    fun active()=JSONArray().apply {
        list().filter { it.enabled }.forEach { p ->
            put(JSONObject().put("id",p.id).put("name",p.label).put("version",p.version).put("type",p.info.getString("type")))
        }
    }
    fun fingerprint():String {
        val enabled=list().filter { it.enabled }
        if(enabled.isEmpty()) return game.fingerprint
        val combined=game.fingerprint+enabled.joinToString("") { File(it.dir,"hash").readText() }
        return hash(combined.byteInputStream())
    }
    private fun hash(input:java.io.InputStream):String {
        val digest=MessageDigest.getInstance("SHA-256")
        input.use { stream ->
            val buf=ByteArray(65536)
            while(true){ val n=stream.read(buf); if(n<0) break; digest.update(buf,0,n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    fun asset(id:String,path:String):File {
        val p=Pack(File(root,PackRules.id(id)))
        require(p.enabled && p.id==id)
        return PackRules.asset(File(p.dir,"data"),path)
    }
    fun install(uri:Uri) {
        require(target!=null && list().size<16) { "This game needs a gameId and fewer than 16 packs." }
        root.mkdirs()
        val tmp=File(root,".import")
        check(tmp.deleteRecursively() && tmp.mkdir())
        try {
            val zip=File(tmp,"source.zip")
            requireNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
                zip.outputStream().use { out ->
                    val buf=ByteArray(65536)
                    var total=0L
                    while(true) {
                        val n=input.read(buf)
                        if(n<0) break
                        total+=n
                        require(total<=SafeZip.MAX_ARCHIVE) { "ZIP exceeds 100 MiB" }
                        out.write(buf,0,n)
                    }
                }
            }
            val data=File(tmp,"data")
            SafeZip.extract(zip,data)
            PackRules.validate(data)
            val pack=Pack(tmp)
            require(pack.compatible) { "Expected $target version ${game.version}" }
            val dest=File(root,pack.id)
            require(!dest.exists()) { "Remove the existing pack with this ID first." }
            File(tmp,"hash").writeText(hash(zip.inputStream()))
            check(zip.delete() && pack.off.createNewFile() && tmp.renameTo(dest))
        } finally { tmp.deleteRecursively() }
    }
}
