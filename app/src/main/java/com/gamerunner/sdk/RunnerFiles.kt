package com.gamerunner.sdk

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.widget.Toast
import androidx.core.content.FileProvider
import com.gamerunner.storage.GameInfo
import com.gamerunner.ui.LanRoomPanel
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.Executors
import org.json.JSONObject

private typealias Answer = (Boolean,Any)->Unit

@Suppress("DEPRECATION")
class RunnerFiles(private val a:Activity, private val game:GameInfo,
                  private val inRoom:()->Boolean, private val reload:()->Unit) {
    private val packs=ContentPacks(a,game)
    val fingerprint get()=packs.fingerprint()
    private val worker=Executors.newSingleThreadExecutor()
    private var picker:ValueCallback<Array<Uri>>?=null
    private var multiple=false
    private var busy=false
    private var transfer:File?=null
    private var saving:Answer?=null
    private var queued=0
    private var closed=false
    private val shared=File(a.cacheDir,"shared-games")
    private var expected=0L
    private fun alive()=!closed && !a.isFinishing && !a.isDestroyed
    private fun toast(s:String) { if(alive()) Toast.makeText(a,s,Toast.LENGTH_LONG).show() }
    private fun valid(u:Uri)=u.scheme=="content" && u.authority!=null &&
        u.authority?.substringAfterLast('@')!=a.packageName+".files"
    private fun open(types:List<String>,many:Boolean,code:Int) {
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        i.type=types.singleOrNull()?:"*/*"
        if(types.size>1) i.putExtra(Intent.EXTRA_MIME_TYPES,types.toTypedArray())
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,many)
        a.startActivityForResult(i,code)
    }
    fun choose(cb:ValueCallback<Array<Uri>>,p:FileChooserParams):Boolean {
        if(!alive() || picker!=null || saving!=null || busy ||
            p.mode !in listOf(FileChooserParams.MODE_OPEN,FileChooserParams.MODE_OPEN_MULTIPLE)) return false
        multiple=p.mode==FileChooserParams.MODE_OPEN_MULTIPLE
        picker=cb
        try {
            val types=p.acceptTypes.orEmpty().flatMap { it.split(',') }.map { it.trim() }
                .filter { it.matches(Regex("[a-zA-Z0-9.+*-]+/[a-zA-Z0-9.+*-]+")) }.take(24)
            open(types,multiple,8501)
        } catch(_:Exception) { picker=null; cb.onReceiveValue(null); toast("No document picker available") }
        return true
    }
    fun result(code:Int,ok:Boolean,i:Intent?):Boolean {
        if(code !in 8501..8503) return false
        val uri=i?.data?.takeIf { ok && valid(it) }
        when(code) {
            8501 -> {
                val cb=picker ?: return true
                picker=null
                val clip=i?.clipData
                val items=if(!ok) emptyList() else if(clip!=null)
                    (0 until minOf(33,clip.itemCount)).mapNotNull { clip.getItemAt(it).uri }
                    else listOfNotNull(uri)
                if(items.size>32) toast("Select up to 32 files")
                cb.onReceiveValue(if(items.size in 1..(if(multiple) 32 else 1) && items.all { valid(it) })
                    items.toTypedArray() else null)
            }
            8502 -> if(uri!=null) change(false) { packs.install(uri) }
            8503 -> {
                val reply=saving ?: return true
                val file=transfer ?: return true
                if(uri==null) { clear(); reply(false,"Save cancelled") }
                else worker.execute {
                    val success=runCatching {
                        requireNotNull(a.contentResolver.openOutputStream(uri,"wt")).use { out ->
                            file.inputStream().use { it.copyTo(out) }
                        }
                    }.isSuccess
                    a.runOnUiThread { clear(); reply(success,if(success) true else "Cannot write document") }
                }
            }
        }
        return true
    }
    private fun clear() {
        transfer?.let { it.delete(); it.parentFile?.delete() }
        transfer=null; saving=null
    }
    private fun change(refresh:Boolean,action:()->Unit) {
        if(inRoom() || busy) { toast("Leave the room or wait for the current operation"); return }
        busy=true
        worker.execute {
            val error=runCatching(action).exceptionOrNull()
            a.runOnUiThread {
                busy=false
                if(alive()) {
                    if(error!=null) toast(error.message?:"Pack operation failed")
                    else if(refresh) reload() else toast("Pack installed. Enable it to play.")
                    menu()
                }
            }
        }
    }
    fun menu() {
        if(inRoom() || busy) { toast("Leave the room or wait before managing packs"); return }
        val panel=LanRoomPanel(a,"Mods & DLC","${game.name} · v${game.version}")
        if(packs.target==null) panel.text("This game needs a gameId in game.json and support for content packs.")
        else {
            panel.text("Target: ${packs.target} · Enabling or removing active content reloads the game. Save first.")
            panel.button("Install pack ZIP",true) {
                panel.dialog.dismiss()
                runCatching { open(listOf("*/*"),false,8502) }.onFailure { toast("Cannot open picker") }
            }
        }
        for(pack in packs.list()) {
            panel.text("${pack.label} · ${pack.version}",16f,bold=true)
            panel.text(pack.id + if(!pack.compatible) " · Incompatible" else if(pack.enabled) " · Enabled" else " · Off")
            if(pack.compatible) panel.button(if(pack.enabled) "Disable & reload" else "Enable & reload") {
                panel.dialog.dismiss()
                change(true) { check(if(pack.enabled) pack.off.createNewFile() else pack.off.delete()) }
            }
            panel.button("Remove") {
                android.app.AlertDialog.Builder(a).setMessage("Remove ${pack.label}?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Remove") { _,_ ->
                        panel.dialog.dismiss()
                        change(pack.enabled) {
                            val trash=File(packs.root,".trash")
                            check(trash.deleteRecursively() && pack.dir.renameTo(trash))
                            trash.deleteRecursively()
                        }
                    }.show()
            }
        }
        panel.show()
    }
    fun canJoin()=!busy
    fun request(q:JSONObject,reply:Answer) {
        val op=q.getString("op")
        if(!alive() || busy || saving!=null || queued>=4) { reply(false,"File service busy"); return }
        if(op=="fileBegin") {
            if(transfer!=null && queued>0) { reply(false,"Export in progress"); return }
            clear()
            val name=q.optString("name")
            expected=q.optLong("size",-1)
            if(!name.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_. -]{0,99}")) || expected !in 0L..33554432L) {
                reply(false,"Invalid filename or size"); return
            }
            val dir=File(shared,UUID.randomUUID().toString())
            if(!dir.mkdirs()) { reply(false,"Cannot prepare export"); return }
            transfer=File(dir,name)
            reply(true,true); return
        }
        val f=transfer
        if(op=="fileFinish") {
            if(f==null || queued!=0 || !f.isFile || f.length()!=expected) { reply(false,"Incomplete export"); return }
            try {
                val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())?:"application/octet-stream"
                if(q.optBoolean("share")) {
                    val uri=FileProvider.getUriForFile(a,a.packageName+".files",f)
                    val i=Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    a.startActivity(Intent.createChooser(i,"Share file"))
                    transfer=null
                    reply(true,true)
                } else {
                    saving=reply
                    a.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(mime).putExtra(Intent.EXTRA_TITLE,f.name),8503)
                }
            } catch(_:Exception) { clear(); reply(false,"Cannot open Android file action") }
            return
        }
        queued++
        worker.execute {
            val result: Result<Any> = runCatching {
                when(op) {
                    "packList" -> packs.active()
                    "packRead" -> {
                        val file=packs.asset(q.getString("pack"),q.getString("path"))
                        val offset=q.getLong("offset")
                        require(offset in 0L..file.length())
                        val bytes=ByteArray(minOf(131072L,file.length()-offset).toInt())
                        RandomAccessFile(file,"r").use { it.seek(offset); it.readFully(bytes) }
                        JSONObject().put("data",Base64.encodeToString(bytes,Base64.NO_WRAP)).put("size",file.length())
                    }
                    "fileChunk" -> {
                        requireNotNull(f)
                        val bytes=Base64.decode(q.getString("data"),Base64.DEFAULT)
                        require(bytes.size<=131072 && f.length()==q.getLong("offset") && f.length()+bytes.size<=expected)
                        java.io.FileOutputStream(f,true).use { it.write(bytes) }
                        true
                    }
                    else -> error("Unknown operation")
                }
            }
            a.runOnUiThread { queued--; reply(result.isSuccess,result.getOrNull()?:"Cannot access file or pack") }
        }
    }
    fun close() {
        closed=true
        picker?.onReceiveValue(null); picker=null
        val abandoned=transfer
        worker.execute { abandoned?.delete(); abandoned?.parentFile?.delete() }
        worker.shutdown()
    }
}
