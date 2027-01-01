package com.gamerunner.lan

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import java.net.URI
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HttpsURLConnection
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** One independent high-entropy key and routing ID per pair. */
class Friends(context: Context) {
    private val prefs=context.getSharedPreferences("friends1",Context.MODE_PRIVATE)
    private val keys=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(id:String)="ugr.friend.$id"
    fun names()=prefs.all.keys.filter { it.matches(Regex("[a-f0-9]{32}")) }.sortedBy { name(it) }
    fun name(id:String)=prefs.getString(id,"").orEmpty()
    fun endpoint(id:String)=prefs.getString("url$id","").orEmpty()
    fun lastUrl()=prefs.getString("last","").orEmpty()
    fun host(id:String)=prefs.getBoolean("host$id",false)
    fun remove(id:String) {
        keys.deleteEntry(alias(id))
        prefs.edit().remove(id).remove("url$id").remove("host$id").apply()
    }
    fun create(url:String):String {
        val uri=URI(url.trim())
        require(uri.scheme=="https" && uri.host!=null && uri.userInfo==null &&
            uri.path.orEmpty() in listOf("","/") && uri.query==null && uri.fragment==null && url.length<250)
        val raw=ByteArray(32).also { SecureRandom().nextBytes(it) }
        val enc=Base64.getUrlEncoder().withoutPadding()
        return "UGRF1:"+enc.encodeToString(url.trim().trimEnd('/').toByteArray())+":"+RoomInvite.randomToken()+":"+enc.encodeToString(raw)
    }
    fun inspect(token:String):String {
        val a=token.trim().split(':')
        require(a.size==4 && a[0]=="UGRF1" && a[2].matches(Regex("[a-f0-9]{32}")))
        val url=String(Base64.getUrlDecoder().decode(a[1]),Charsets.UTF_8)
        val uri=URI(url)
        require(uri.scheme=="https" && uri.host!=null && uri.userInfo==null && uri.path.isEmpty() &&
            uri.query==null && uri.fragment==null && url.length<250 && Base64.getUrlDecoder().decode(a[3]).size==32)
        return url
    }
    fun save(label:String,token:String,owner:Boolean) {
        val url=inspect(token)
        val a=token.trim().split(':')
        val id=a[2]
        require(label.trim().length in 1..40 && !prefs.contains(id) && names().none { name(it)==label.trim() })
        val key=SecretKeySpec(Base64.getUrlDecoder().decode(a[3]),"AES")
        val protection=KeyProtection.Builder(KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        keys.setEntry(alias(id),KeyStore.SecretKeyEntry(key),protection)
        prefs.edit().putString(id,label.trim()).putBoolean("host$id",owner).putString("url$id",url).putString("last",url).apply()
    }
    fun key(id:String)=keys.getKey(alias(id),null) as SecretKey
}

class FriendLink(private val url:String,private val id:String,private val key:SecretKey,
                 private val game:String,private val host:Boolean,
                 private val receive:(String)->Unit,private val failed:()->Unit) {
    private val worker=Executors.newSingleThreadExecutor()
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var closed=false
    @Volatile var outbound=""
    fun close(){closed=true;worker.shutdownNow()}
    private fun exchange(slot:String,send:String?=null):String? {
        check(!closed)
        val route=RoomInvite.hex(java.security.MessageDigest.getInstance("SHA-256").digest("$id/$slot".toByteArray()))
        val c=URI("$url/v1/$route").toURL().openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false
            c.useCaches=false
            c.connectTimeout=5000
            c.readTimeout=6000
            val aad="UGRF1/$url/$id/$game/$slot".toByteArray()
            if(send!=null) {
                val bytes=SignalEnvelope.seal(key,aad,send.toByteArray())
                c.requestMethod="PUT"
                c.doOutput=true
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                check(c.responseCode==204)
                return null
            }
            val status=c.responseCode
            if(status==204)return null
            check(status==200 && c.contentLength<=40000)
            val bytes=c.inputStream.use { stream ->
                val buffer=ByteArray(40001)
                var used=0
                while(used<buffer.size) {
                    val n=stream.read(buffer,used,buffer.size-used)
                    if(n<0)break
                    check(n>0)
                    used+=n
                }
                check(used in 28..40000)
                buffer.copyOf(used)
            }
            return String(SignalEnvelope.open(key,aad,bytes),Charsets.UTF_8)
        } finally { c.disconnect() }
    }
    fun start() {
        worker.execute {
            val challenge=RoomInvite.randomToken()
            var delivered=false
            var errors=0
            val end=android.os.SystemClock.elapsedRealtime()+150000
            while(!closed && android.os.SystemClock.elapsedRealtime()<end) {
                try {
                    val code=outbound
                    if(host && code.isNotEmpty()){
                        val nonce=exchange("hello")
                        if(nonce!=null && nonce.matches(Regex("[a-f0-9]{32}"))) {
                            exchange("offer/$nonce",code)
                            val answer=exchange("answer/"+code.split(':')[2])
                            if(answer!=null) {
                                RtcSignal.validate(answer,game,false)
                                require(answer.split(':')[2]==code.split(':')[2])
                                main.post { if(!closed)receive(answer) }
                                return@execute
                            }
                        }
                    } else if(!host) {
                        if(!delivered) {
                            exchange("hello",challenge)
                            val offer=exchange("offer/$challenge")
                            if(offer!=null) {
                                RtcSignal.validate(offer,game,true)
                                delivered=true
                                main.post { if(!closed)receive(offer) }
                            }
                        } else if(code.isNotEmpty())exchange("answer/"+code.split(':')[2],code)
                    }
                    errors=0
                }catch(e:Exception){ if(++errors>=5)break }
                try { Thread.sleep(1800) }catch(e:InterruptedException){return@execute}
            }
            main.post { if(!closed)failed() }
        }
    }
}
